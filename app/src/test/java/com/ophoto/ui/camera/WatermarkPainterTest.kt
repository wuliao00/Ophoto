package com.ophoto.ui.camera

import android.graphics.Bitmap
import android.graphics.Color
import com.ophoto.data.local.WatermarkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** v2 水印的纯文字规则与像素绘制回归。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WatermarkPainterTest {

    @Test
    fun `watermark text follows mode and truncates custom text to 20 chars`() {
        assertEquals("", WatermarkPainter.textFor(WatermarkMode.OFF, "anything", 24))
        assertEquals("OPHOTO · 48mm", WatermarkPainter.textFor(WatermarkMode.MODEL, "", 48))
        assertEquals(
            "12345678901234567890",
            WatermarkPainter.textFor(WatermarkMode.CUSTOM, "12345678901234567890extra", 24),
        )
        assertEquals("OPHOTO", WatermarkPainter.textFor(WatermarkMode.CUSTOM, "  OPHOTO  ", 24))
    }

    @Test
    fun `disabled watermark returns the same bitmap without copying`() {
        val src = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        val out = WatermarkPainter.draw(src, "")
        assertSame(src, out)
    }

    @Test
    fun `watermark draws visible pixels in the bottom right and preserves size`() {
        val src = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.rgb(10, 20, 30))
        val out = WatermarkPainter.draw(src, "OPHOTO · 24mm")
        assertEquals(400, out.width)
        assertEquals(300, out.height)
        assertTrue(out !== src)
        var bright = 0
        for (x in 200 until 400) {
            for (y in 200 until 300) {
                val c = out.getPixel(x, y)
                if (Color.red(c) > 120 && Color.green(c) > 120 && Color.blue(c) > 120) bright++
            }
        }
        assertTrue("右下角应出现水印亮像素，实际 $bright", bright > 20)
        // 左上区域保持原样
        assertEquals(Color.rgb(10, 20, 30), out.getPixel(5, 5))
    }
}
