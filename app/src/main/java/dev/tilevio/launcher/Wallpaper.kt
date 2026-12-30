package dev.tilevio.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withClip
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** The image types an import can decode: those [BitmapRegionDecoder] reads. */
val wallpaperImageTypes = arrayOf("image/jpeg", "image/png", "image/webp", "image/heic", "image/heif")

/** Names what the user can choose as Wallpaper, without holding the image. */
sealed interface WallpaperChoice {
    /** The last imported image, whichever it is by now. */
    data object ImportedImage : WallpaperChoice
}

sealed interface WallpaperSelection {
    /**
     * An HSL color: [hue] in degrees from 0 to 359, [saturation] and [lightness] in percent.
     * Kept as such rather than as RGB, in which a grey has no hue.
     */
    data class Solid(val hue: Int, val saturation: Int, val lightness: Int) : WallpaperSelection, WallpaperChoice {
        companion object {
            /** Charcoal, #1A1A1A. */
            val Default = Solid(hue = 0, saturation = 0, lightness = 10)
        }
    }

    /** Derives the image's average color once: construct it off the main thread. */
    data class Image(val bitmap: Bitmap) : WallpaperSelection {
        val averageColor: Color = bitmap.averageColor()
    }
}

/** The choice that [this] Wallpaper comes from. */
val WallpaperSelection.choice: WallpaperChoice
    get() = when (this) {
        is WallpaperSelection.Solid -> this
        is WallpaperSelection.Image -> WallpaperChoice.ImportedImage
    }

/** The color of [this] Wallpaper: its solid color, or the image's average color. */
val WallpaperSelection.color: Color
    get() = when (this) {
        is WallpaperSelection.Solid -> Color.hsl(hue.toFloat(), saturation / 100f, lightness / 100f)
        is WallpaperSelection.Image -> averageColor
    }

/** The color as the user reads it, such as #1A1A1A. */
val WallpaperSelection.Solid.hexCode: String
    get() = String.format(Locale.ROOT, "#%06X", color.toArgb() and 0xFFFFFF)

/** The mean of the pixels' channels, read a row at a time. A decoded Wallpaper image is opaque. */
private fun Bitmap.averageColor(): Color {
    val row = IntArray(width)
    var red = 0L
    var green = 0L
    var blue = 0L
    for (y in 0 until height) {
        getPixels(row, 0, width, 0, y, width, 1)
        for (pixel in row) {
            red += pixel shr 16 and 0xFF
            green += pixel shr 8 and 0xFF
            blue += pixel and 0xFF
        }
    }
    val count = width.toLong() * height
    return Color(red = (red / count).toInt(), green = (green / count).toInt(), blue = (blue / count).toInt())
}

/** Owns the Wallpaper selection. Reads and imports may decode an image: call them off the main thread. */
interface WallpaperStore {
    val selection: WallpaperSelection

    /** The selection when it is known without decoding an image, else null. Safe on the main thread. */
    val knownSelection: WallpaperSelection?

    /** The last solid color selected, even while an image is. Never decodes an image: safe on the main thread. */
    val savedColor: WallpaperSelection.Solid

    fun select(color: WallpaperSelection.Solid)

    /** The last imported image, selected or not, or null when none was imported. May decode it. */
    val image: WallpaperSelection.Image?

    /** Selects the last imported image again and returns it, or returns null when none was imported. May decode it. */
    fun selectImage(): WallpaperSelection.Image?

    /**
     * Calls [onChange] after every change of the selection, from whichever thread made it, until the returned
     * function is called. This includes an import that completes after its caller is gone. Read the new selection
     * from [knownSelection], which a change always leaves known. Hand over and return: it runs with the store's lock held.
     */
    fun watchSelection(onChange: () -> Unit): () -> Unit

    /**
     * Copies the image at [uri], bounded to a [width] x [height] screen, and selects it. Returns null,
     * keeping nothing, when a later choice was made before the import completed: the last choice wins.
     */
    fun importImage(uri: Uri, width: Int, height: Int): WallpaperSelection.Image?
}

class SharedPreferencesWallpaperStore(private val context: Context) : WallpaperStore {
    private val preferences = context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
    private val imageFile = File(context.filesDir, "wallpaper-image")
    private val lock = Any()
    private var cachedSelection: WallpaperSelection? = null
    private var cachedImage: WallpaperSelection.Image? = null
    private val watchers = CopyOnWriteArrayList<() -> Unit>()
    /** Incremented by every choice, so that an import can tell whether a later choice superseded it. */
    private var choiceCount = 0L

    override val selection: WallpaperSelection
        get() {
            synchronized(lock) { cachedSelection }?.let { selection -> return selection }
            val selection = readSelection()
            return synchronized(lock) {
                cachedSelection ?: selection.also {
                    cachedSelection = it
                    if (it is WallpaperSelection.Image) cachedImage = it
                }
            }
        }

    override val image: WallpaperSelection.Image?
        get() {
            synchronized(lock) { cachedImage }?.let { image -> return image }
            val image = readImage() ?: return null
            return synchronized(lock) { cachedImage ?: image.also { cachedImage = it } }
        }

    override val knownSelection: WallpaperSelection?
        get() = synchronized(lock) { cachedSelection } ?: readSolidSelection()

    /** The default color until one is stored, whatever else [SELECTED] may hold. */
    override val savedColor: WallpaperSelection.Solid
        get() = synchronized(lock) {
            val default = WallpaperSelection.Solid.Default
            WallpaperSelection.Solid(
                hue = preferences.getInt(HUE, default.hue),
                saturation = preferences.getInt(SATURATION, default.saturation),
                lightness = preferences.getInt(LIGHTNESS, default.lightness),
            )
        }

    override fun select(color: WallpaperSelection.Solid) {
        synchronized(lock) {
            choiceCount++
            update(color)
        }
    }

    override fun selectImage(): WallpaperSelection.Image? {
        val decoded = image ?: return null
        synchronized(lock) {
            // An import that completed meanwhile replaced the image.
            val current = cachedImage ?: decoded
            choiceCount++
            update(current)
            return current
        }
    }

    override fun watchSelection(onChange: () -> Unit): () -> Unit {
        watchers += onChange
        return { watchers -= onChange }
    }

    private fun readSelection(): WallpaperSelection {
        return readSolidSelection()
            ?: readImage()
            ?: savedColor
    }

    private fun readImage(): WallpaperSelection.Image? =
        BitmapFactory.decodeFile(imageFile.absolutePath)?.let(WallpaperSelection::Image)

    /** Null when an image is selected. */
    private fun readSolidSelection(): WallpaperSelection.Solid? =
        savedColor.takeUnless { preferences.getString(SELECTED, null) == IMAGE_ID }

    override fun importImage(uri: Uri, width: Int, height: Int): WallpaperSelection.Image? {
        require(width > 0 && height > 0)
        val importChoice = synchronized(lock) { ++choiceCount }
        val bitmap = decodeToScreen(uri, width, height)
        val temporaryFile = File(context.filesDir, "wallpaper-image-${SystemClock.elapsedRealtimeNanos()}")
        try {
            FileOutputStream(temporaryFile).use { output ->
                // The result is opaque. As JPEG, a photo takes a fraction of its PNG size and decodes faster.
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                    throw IOException("Could not encode Wallpaper")
                }
                output.fd.sync()
            }
            if (synchronized(lock) { importChoice != choiceCount }) {
                return null
            }
            val image = WallpaperSelection.Image(bitmap)
            synchronized(lock) {
                if (importChoice != choiceCount) {
                    return null
                }
                if (!temporaryFile.renameTo(imageFile)) {
                    throw IOException("Could not store Wallpaper")
                }
                return image.also(::update)
            }
        } finally {
            temporaryFile.delete()
        }
    }

    /** Call with [lock] held. */
    private fun update(selection: WallpaperSelection) {
        val editor = preferences.edit()
        when (selection) {
            is WallpaperSelection.Solid -> editor
                .putString(SELECTED, COLOR_ID)
                .putInt(HUE, selection.hue)
                .putInt(SATURATION, selection.saturation)
                .putInt(LIGHTNESS, selection.lightness)
            is WallpaperSelection.Image -> editor.putString(SELECTED, IMAGE_ID)
        }
        editor.apply()
        cachedSelection = selection
        if (selection is WallpaperSelection.Image) cachedImage = selection
        watchers.forEach { onChange -> onChange() }
    }

    /**
     * Decodes the centered part of the image at [uri] that covers the screen, scaled down to the
     * screen if larger, upright and over the window background. Only that part is decoded, a few
     * rows at a time straight into the result, so the import holds little more than one screen.
     */
    private fun decodeToScreen(uri: Uri, width: Int, height: Int): Bitmap {
        val decoder = openImage(uri).use { input ->
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(input, false)
        } ?: throw IOException("Could not decode image")
        try {
            val exifOrientation = openImage(uri).use { input ->
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
            val toResult = uprightMatrix(exifOrientation)
            val upright = RectF(0f, 0f, decoder.width.toFloat(), decoder.height.toFloat()).also(toResult::mapRect)
            val coverScale = maxOf(width / upright.width(), height / upright.height())
            val scale = minOf(coverScale, 1f)
            val scaledWidth = upright.width() * scale
            val scaledHeight = upright.height() * scale
            val resultWidth = minOf(scaledWidth.roundToInt(), (width * scale / coverScale).roundToInt()).coerceAtLeast(1)
            val resultHeight = minOf(scaledHeight.roundToInt(), (height * scale / coverScale).roundToInt()).coerceAtLeast(1)
            toResult.postTranslate(-upright.left, -upright.top)
            toResult.postScale(scale, scale)
            toResult.postTranslate((resultWidth - scaledWidth) / 2, (resultHeight - scaledHeight) / 2)

            // The part of the image that reaches the result, aligned on the sample grid so that strips meet exactly.
            val sampleSize = (1 / scale).toInt().coerceAtLeast(1)
            val visible = RectF(0f, 0f, resultWidth.toFloat(), resultHeight.toFloat())
                .also(Matrix().also(toResult::invert)::mapRect)
            fun alignDown(value: Float) = floor(value / sampleSize).toInt() * sampleSize
            fun alignUp(value: Float) = ceil(value / sampleSize).toInt() * sampleSize
            val region = Rect(
                alignDown(visible.left).coerceAtLeast(0),
                alignDown(visible.top).coerceAtLeast(0),
                alignUp(visible.right).coerceAtMost(decoder.width),
                alignUp(visible.bottom).coerceAtMost(decoder.height),
            )
            val stripPixels = resultWidth * resultHeight / STRIPS_PER_RESULT
            val stripHeight = (stripPixels / (region.width() / sampleSize).coerceAtLeast(1)).coerceAtLeast(1) * sampleSize

            val result = Bitmap.createBitmap(resultWidth, resultHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(result)
            // A transparent image shows the window background, as it did when displayed.
            canvas.drawColor(context.getColor(R.color.wallpaper))
            canvas.concat(toResult)
            val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            for (top in region.top until region.bottom step stripHeight) {
                val strip = Rect(region.left, top, region.right, minOf(top + stripHeight, region.bottom))
                // One more sample around the strip, so that filtering at its edges blends real neighbours.
                val decoded = Rect(
                    maxOf(strip.left - sampleSize, 0),
                    maxOf(strip.top - sampleSize, 0),
                    minOf(strip.right + sampleSize, decoder.width),
                    minOf(strip.bottom + sampleSize, decoder.height),
                )
                val pixels = decoder.decodeRegion(decoded, options) ?: throw IOException("Could not decode image")
                canvas.withClip(strip) { drawBitmap(pixels, null, decoded, paint) }
                pixels.recycle()
            }
            return result
        } finally {
            decoder.recycle()
        }
    }

    private fun openImage(uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: throw IOException("Could not open image")

    /** Maps stored pixels to how the image is meant to be seen, up to a translation. */
    private fun uprightMatrix(exifOrientation: Int): Matrix = Matrix().apply {
        when (exifOrientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                setRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                setRotate(270f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
        }
    }

    private companion object {
        const val SELECTED = "selected"
        const val COLOR_ID = "color"
        const val IMAGE_ID = "image"
        const val HUE = "hue"
        const val SATURATION = "saturation"
        const val LIGHTNESS = "lightness"
        const val JPEG_QUALITY = 90
        /** A strip decodes about the result's pixels divided by this. */
        const val STRIPS_PER_RESULT = 4
    }
}
