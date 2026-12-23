package com.ophoto.ui.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.ophoto.data.local.WatermarkMode
import kotlin.math.max

/**
 * v2 成片水印：只在快门后保存的那一张 JPEG 上画右下角一行小字。
 * 不改取景预览、不改 DNG、不改原图；关闭时返回原 bitmap（零拷贝）。
 */
object WatermarkPainter {

    fun textFor(mode: WatermarkMode, customText: String, focalMm: Int): String = when (mode) {
        WatermarkMode.OFF -> ""
        WatermarkMode.MODEL -> "OPHOTO · ${focalMm}mm"
        WatermarkMode.CUSTOM -> customText.trim().take(20)
    }

    /**
     * 在右下角画一行白字 + 轻阴影。文字过长会自动缩小到画面宽度 60% 以内。
     * 返回的 bitmap 可能是原对象（无文字 / 无法复制时），调用方需自行判断是否释放。
     */
    fun draw(source: Bitmap, text: String): Bitmap {
        if (text.isBlank()) return source
        val out = try {
            source.copy(Bitmap.Config.ARGB_8888, true)
        } catch (_: Throwable) {
            null
        } ?: return source

        val canvas = Canvas(out)
        val width = out.width.toFloat()
        val height = out.height.toFloat()
        val longEdge = max(out.width, out.height).toFloat()
        var textSize = longEdge * 0.024f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            this.textSize = textSize
            setShadowLayer(textSize * 0.35f, 0f, textSize * 0.06f, Color.argb(200, 0, 0, 0))
        }
        val maxWidth = width * 0.6f
        while (paint.measureText(text) > maxWidth && textSize > 12f) {
            textSize *= 0.9f
            paint.textSize = textSize
            paint.setShadowLayer(textSize * 0.35f, 0f, textSize * 0.06f, Color.argb(200, 0, 0, 0))
        }
        val margin = longEdge * 0.035f
        val x = (width - margin - paint.measureText(text)).coerceAtLeast(0f)
        val y = height - margin - paint.fontMetrics.descent
        canvas.drawText(text, x, y, paint)
        return out
    }
}
