package dev.tilevio.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharedPreferencesWallpaperStoreTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "wallpaper-image").delete()
    }

    @Test
    fun defaultsToCharcoal() {
        val selection = SharedPreferencesWallpaperStore(context).selection

        assertEquals(WallpaperSelection.Solid(hue = 0, saturation = 0, lightness = 10), selection)
        assertEquals(0xFF1A1A1A.toInt(), selection.color.toArgb())
    }

    @Test
    fun storedIdentifierOfARemovedWallpaperShowsCharcoal() {
        context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
            .edit()
            .putString("selected", "ink_blue")
            .commit()

        val store = SharedPreferencesWallpaperStore(context)

        assertEquals(WallpaperSelection.Solid.Default, store.selection)
        assertEquals(WallpaperSelection.Solid.Default, store.savedColor)
    }

    @Test
    fun freshStoreKeepsTheHueOfAGrey() {
        val grey = WallpaperSelection.Solid(hue = 218, saturation = 0, lightness = 50)
        SharedPreferencesWallpaperStore(context).select(grey)

        assertEquals(grey, SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun savedColorIsKeptWhileAnImageIsSelectedAndAfterARestart() {
        val store = SharedPreferencesWallpaperStore(context)
        store.select(InkBlue)
        store.importImage(
            registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED)).uri,
            width = 1920,
            height = 1080,
        )

        assertEquals(InkBlue, store.savedColor)
        val restoredStore = SharedPreferencesWallpaperStore(context)
        assertEquals(InkBlue, restoredStore.savedColor)
        // Reading the color decoded nothing: the image is still unknown.
        assertNull(restoredStore.knownSelection)
    }

    @Test
    fun freshStoreRestoresSelectedWallpaper() {
        SharedPreferencesWallpaperStore(context).select(InkBlue)

        val restoredStore = SharedPreferencesWallpaperStore(context)

        assertEquals(InkBlue, restoredStore.selection)
    }

    @Test
    fun freshStoreRestoresImportedImageFromPrivateCopy() {
        Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.RED)
            FileOutputStream(File(context.filesDir, "wallpaper-image")).use { output ->
                compress(Bitmap.CompressFormat.PNG, 100, output)
            }
        }
        context.getSharedPreferences("wallpaper", Context.MODE_PRIVATE)
            .edit()
            .putString("selected", "image")
            .commit()

        val restored = SharedPreferencesWallpaperStore(context).selection as WallpaperSelection.Image

        assertEquals(100, restored.bitmap.width)
        assertEquals(50, restored.bitmap.height)
        assertEquals(Color.RED, restored.bitmap.getPixel(50, 25))
    }

    @Test
    fun importedImageIsAppliedAndRestoredByAFreshStoreWithoutItsDocument() {
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))

        val imported = SharedPreferencesWallpaperStore(context).importImage(document.uri, width = 1920, height = 1080) as WallpaperSelection.Image

        assertEquals(Color.RED, imported.bitmap.getPixel(0, 0))
        val openCount = document.openCount
        document.isAvailable = false
        val restored = SharedPreferencesWallpaperStore(context).selection as WallpaperSelection.Image
        assertColorNear(Color.RED, restored.bitmap.getPixel(0, 0))
        assertEquals(openCount, document.openCount)
    }

    @Test
    fun watcherIsToldOfEverySelectionUntilItStopsWatching() {
        val store = SharedPreferencesWallpaperStore(context)
        val selections = mutableListOf<WallpaperSelection?>()
        val unwatch = store.watchSelection { selections += store.knownSelection }

        store.select(InkBlue)
        val imported = store.importImage(
            registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED)).uri,
            width = 1920,
            height = 1080,
        )
        unwatch()
        store.select(Green)

        assertEquals(listOf(InkBlue, imported), selections)
    }

    @Test
    fun selectingASolidWallpaperAfterAnImageReplacesTheImage() {
        val store = SharedPreferencesWallpaperStore(context)
        store.importImage(
            registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED)).uri,
            width = 1920,
            height = 1080,
        )

        store.select(Green)

        assertEquals(Green, store.selection)
        assertEquals(Green, SharedPreferencesWallpaperStore(context).selection)
    }

    @Test
    fun importedImageStaysAvailableAfterASolidWallpaperAndCanBeSelectedAgain() {
        val store = SharedPreferencesWallpaperStore(context)
        assertNull(store.image)
        assertNull(store.selectImage())
        store.importImage(
            registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED)).uri,
            width = 1920,
            height = 1080,
        )
        store.select(Green)

        val restoredStore = SharedPreferencesWallpaperStore(context)
        assertColorNear(Color.RED, (restoredStore.image as WallpaperSelection.Image).bitmap.getPixel(0, 0))
        assertEquals(Green, restoredStore.selection)

        val selected = restoredStore.selectImage()

        assertSame(restoredStore.image, selected)
        assertSame(selected, restoredStore.selection)
        val reopened = SharedPreferencesWallpaperStore(context).selection as WallpaperSelection.Image
        assertColorNear(Color.RED, reopened.bitmap.getPixel(0, 0))
    }

    @Test
    fun solidWallpaperSelectedDuringAnImportWins() {
        val store = SharedPreferencesWallpaperStore(context)
        val document = registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED))
        document.onOpen = { store.select(InkBlue) }

        val imported = store.importImage(document.uri, width = 1920, height = 1080)

        assertNull(imported)
        assertEquals(InkBlue, store.selection)
        assertEquals(InkBlue, SharedPreferencesWallpaperStore(context).selection)
        assertEquals(emptyList<String>(), wallpaperFileNames())
    }

    @Test
    fun imageImportedDuringAnotherImportWins() {
        val store = SharedPreferencesWallpaperStore(context)
        val first = registerTestImage(context, "content://example/first", solidImage(4, 4, Color.RED))
        val second = registerTestImage(context, "content://example/second", solidImage(4, 4, Color.GREEN))
        var secondImport: WallpaperSelection.Image? = null
        first.onOpen = { secondImport = store.importImage(second.uri, width = 1920, height = 1080) }

        val firstImport = store.importImage(first.uri, width = 1920, height = 1080)

        assertNull(firstImport)
        assertEquals(Color.GREEN, (secondImport as WallpaperSelection.Image).bitmap.getPixel(0, 0))
        assertEquals(Color.GREEN, (store.selection as WallpaperSelection.Image).bitmap.getPixel(0, 0))
        val restored = SharedPreferencesWallpaperStore(context).selection as WallpaperSelection.Image
        assertColorNear(Color.GREEN, restored.bitmap.getPixel(0, 0))
        assertEquals(listOf("wallpaper-image"), wallpaperFileNames())
    }

    @Test
    fun storedImageIsDecodedOnlyOnce() {
        val store = SharedPreferencesWallpaperStore(context)
        store.importImage(
            registerTestImage(context, "content://example/wallpaper", solidImage(4, 4, Color.RED)).uri,
            width = 1920,
            height = 1080,
        )
        val restoredStore = SharedPreferencesWallpaperStore(context)

        val first = restoredStore.selection as WallpaperSelection.Image
        val second = restoredStore.selection as WallpaperSelection.Image

        assertSame(first.bitmap, second.bitmap)
    }

    @Test
    fun wideImageKeepsOnlyItsCenteredScreenPart() {
        val image = Bitmap.createBitmap(4000, 1000, Bitmap.Config.ARGB_8888)
        for (x in 0 until image.width) {
            for (y in 0 until image.height) {
                image.setPixel(x, y, if (x < 1000 || x >= 3000) Color.RED else Color.GREEN)
            }
        }
        val uri = registerTestImage(context, "content://example/wide", image).uri

        val imported = SharedPreferencesWallpaperStore(context).importImage(uri, width = 1920, height = 1080) as WallpaperSelection.Image

        assertEquals(1778, imported.bitmap.width)
        assertEquals(1000, imported.bitmap.height)
        assertEquals(Color.GREEN, imported.bitmap.getPixel(0, 500))
        assertEquals(Color.GREEN, imported.bitmap.getPixel(1777, 500))
    }

    @Test
    fun largeImageIsScaledDownToCoverTheScreenAndCentered() {
        val image = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        for (x in 0 until image.width) {
            for (y in 0 until image.height) {
                image.setPixel(x, y, if (y < 30 || y >= 270) Color.RED else Color.GREEN)
            }
        }
        val uri = registerTestImage(context, "content://example/large", image).uri

        val imported = SharedPreferencesWallpaperStore(context).importImage(uri, width = 192, height = 108) as WallpaperSelection.Image

        assertEquals(192, imported.bitmap.width)
        assertEquals(108, imported.bitmap.height)
        assertEquals(Color.GREEN, imported.bitmap.getPixel(96, 0))
        assertEquals(Color.GREEN, imported.bitmap.getPixel(96, 107))
    }

    @Test
    fun portrait4kImageKeepsItsCenteredScreenPartWithoutGaps() {
        val image = solidImage(2160, 3840, Color.RED)
        Canvas(image).drawRect(0f, 1300f, 2160f, 2540f, Paint().apply { color = Color.GREEN })
        val uri = registerTestImage(context, "content://example/portrait", image).uri

        val imported = SharedPreferencesWallpaperStore(context).importImage(uri, width = 1920, height = 1080) as WallpaperSelection.Image

        assertEquals(1920, imported.bitmap.width)
        assertEquals(1080, imported.bitmap.height)
        val pixels = IntArray(1920 * 1080).also { pixels -> imported.bitmap.getPixels(pixels, 0, 1920, 0, 0, 1920, 1080) }
        assertEquals(setOf(Color.GREEN), pixels.toSet())
    }

    @Test
    fun rotatedPhotoIsShownUpright() {
        val image = solidImage(200, 100, Color.RED)
        Canvas(image).drawRect(0f, 50f, 200f, 100f, Paint().apply { color = Color.BLUE })
        val file = File(context.cacheDir, "rotated.jpg")
        FileOutputStream(file).use { output -> image.compress(Bitmap.CompressFormat.JPEG, 100, output) }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val uri = registerTestDocument(context, "content://example/rotated", file.readBytes()).uri

        val imported = SharedPreferencesWallpaperStore(context).importImage(uri, width = 1920, height = 1080) as WallpaperSelection.Image

        assertEquals(100, imported.bitmap.width)
        assertEquals(56, imported.bitmap.height)
        assertColorNear(Color.BLUE, imported.bitmap.getPixel(10, 28))
        assertColorNear(Color.RED, imported.bitmap.getPixel(90, 28))
    }

    @Test
    fun transparentImageIsShownOverTheWindowBackground() {
        val uri = registerTestImage(context, "content://example/transparent", solidImage(4, 4, Color.TRANSPARENT)).uri

        SharedPreferencesWallpaperStore(context).importImage(uri, width = 1920, height = 1080)

        val restored = SharedPreferencesWallpaperStore(context).selection as WallpaperSelection.Image
        assertColorNear(0xFF1A1A1A.toInt(), restored.bitmap.getPixel(0, 0))
    }

    @Test
    fun failedImportKeepsThePreviousWallpaper() {
        val store = SharedPreferencesWallpaperStore(context)
        store.select(InkBlue)
        val uri = registerInvalidImage(context, "content://example/invalid").uri

        assertThrows(IOException::class.java) {
            store.importImage(uri, width = 1920, height = 1080)
        }

        assertEquals(InkBlue, store.selection)
        assertEquals(InkBlue, SharedPreferencesWallpaperStore(context).selection)
    }

    private fun wallpaperFileNames(): List<String> =
        context.filesDir.list().orEmpty().filter { name -> name.startsWith("wallpaper-image") }.sorted()
}
