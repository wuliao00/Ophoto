package com.ophoto.engine.scene

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * 从预览帧像素提取 [SceneSignal]。
 * 输入为 ARGB 像素数组，约 2 万像素时耗时在毫秒级。
 */
object SceneSignalExtractor {

    fun fromPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        highlightClipPercent: Float = 0f,
        shadowClipPercent: Float = 0f,
    ): SceneSignal {
        if (pixels.isEmpty() || width <= 0 || height <= 0) return SceneSignal()
        val n = pixels.size
        val luma = IntArray(n)
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var sumL = 0L
        var sumSat = 0f
        var warm = 0
        var green = 0
        var skin = 0
        for (i in 0 until n) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            sumR += r
            sumG += g
            sumB += b
            val l = (0.2126f * r + 0.7152f * g + 0.0722f * b).toInt()
            luma[i] = l
            sumL += l
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val sat = if (mx == 0) 0f else (mx - mn) / mx.toFloat()
            sumSat += sat
            if (r > b + 24 && sat > 0.30f) warm++
            if (g > r + 10 && g > b + 10 && sat > 0.18f) green++
            // 肤色近似：红色明显占优的暖橙调、中等亮度、非高饱和；灰褐色（r≈g）不算
            if (r > 95 && g > 40 && b > 20 && r - g >= 18 && g > b && (r - b) in 10..90 &&
                sat in 0.18f..0.55f && l in 60..235
            ) skin++
        }

        // 分区亮度：上 1/3 对比下 2/3；右上角蓝天占比
        val third = height / 3
        var topL = 0L
        var topCount = 0L
        var bottomL = 0L
        var bottomCount = 0L
        var skyBlue = 0
        var skyCount = 0
        for (y in 0 until height) {
            val rowStart = y * width
            val isTop = y < third
            for (x in 0 until width) {
                if (isTop) {
                    topL += luma[rowStart + x]
                    topCount++
                } else {
                    bottomL += luma[rowStart + x]
                    bottomCount++
                }
                if (isTop && x >= width / 2) {
                    val p = pixels[rowStart + x]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    if (b > r + 18 && b > g + 6 && b > 90) skyBlue++
                    skyCount++
                }
            }
        }
        val topMean = if (topCount == 0L) 0f else topL.toFloat() / topCount
        val bottomMean = if (bottomCount == 0L) 0f else bottomL.toFloat() / bottomCount
        val topBrightRatio = if (bottomMean <= 4f) 1f else topMean / bottomMean

        val sorted = luma.copyOf().also { it.sort() }
        val p05 = sorted[(n * 0.05f).toInt().coerceIn(0, n - 1)] / 255f
        val p95 = sorted[(n * 0.95f).toInt().coerceIn(0, n - 1)] / 255f

        return SceneSignal(
            mean = sumL.toFloat() / n / 255f,
            p05 = p05,
            p95 = p95,
            highlightClip = (highlightClipPercent / 100f).coerceIn(0f, 1f),
            shadowClip = (shadowClipPercent / 100f).coerceIn(0f, 1f),
            avgR = sumR.toFloat() / n / 255f,
            avgG = sumG.toFloat() / n / 255f,
            avgB = sumB.toFloat() / n / 255f,
            saturation = sumSat / n,
            topBrightRatio = topBrightRatio,
            skyBlueScore = if (skyCount == 0) 0f else skyBlue.toFloat() / skyCount,
            skinToneRatio = skin.toFloat() / n,
            warmColorRatio = warm.toFloat() / n,
            greenDominantRatio = green.toFloat() / n,
        )
    }

    /** 两个信号是否显著不同，用于避免每帧重新判定。 */
    fun isSignificantlyDifferent(a: SceneSignal, b: SceneSignal): Boolean {
        return abs(a.mean - b.mean) > 0.08f ||
            abs(a.avgR - b.avgR) > 0.06f ||
            abs(a.avgB - b.avgB) > 0.06f ||
            abs(a.saturation - b.saturation) > 0.10f ||
            abs(a.highlightClip - b.highlightClip) > 0.05f
    }
}
