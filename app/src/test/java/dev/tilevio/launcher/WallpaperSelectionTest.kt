package dev.tilevio.launcher

import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallpaperSelectionTest {
    @Test
    fun colorOfAnImageIsTheAverageOfItsPixels() {
        val image = solidImage(4, 2, Color.RED).apply {
            for (x in 2 until 4) for (y in 0 until 2) setPixel(x, y, Color.BLUE)
        }

        // Half red, half blue.
        assertEquals(0xFF7F007F.toInt(), WallpaperSelection.Image(image).color.toArgb())
    }
}
