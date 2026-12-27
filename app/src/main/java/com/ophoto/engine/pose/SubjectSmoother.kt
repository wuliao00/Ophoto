package com.ophoto.engine.pose

import com.ophoto.engine.scene.SubjectSummary

/**
 * 主体摘要时序平滑器 · SubjectSmoother（端侧）
 *
 * 把逐轮（约 1.5s）独立推理的 [SubjectSummary] 变成稳定的信号：
 * 位置/肩宽/身高走 OneEuro 滤波，肩倾斜角先解缠绕再滤波，置信度走 EMA。
 * 连续漏检时置信度衰减，超过 [maxMissedFrames] 轮后返回 null，
 * 让上层（焦段顾问/智能构图）如实退回「仅场景信号」而不是拿着过期数据硬撑。
 *
 * 纯 Kotlin、无 Android 依赖，可 JVM 全测。
 *
 * @param maxMissedFrames 连续漏检多少轮后判定主体消失（默认 3 轮 ≈ 4.5s）。
 */
class SubjectSmoother(
    private val maxMissedFrames: Int = 3,
    minCutoff: Float = 1.5f,
    beta: Float = 0.02f,
) {
    private val centerX = OneEuroFilter(minCutoff, beta)
    private val centerY = OneEuroFilter(minCutoff, beta)
    private val headX = OneEuroFilter(minCutoff, beta)
    private val headY = OneEuroFilter(minCutoff, beta)
    private val shoulderWidth = OneEuroFilter(minCutoff, beta)
    private val heightNorm = OneEuroFilter(minCutoff, beta)
    private val tilt = OneEuroFilter(minCutoff, beta)

    private var confidenceEma: Float? = null
    private var lastTiltDeg: Float? = null
    private var missedFrames = 0
    private var last: SubjectSummary? = null

    /**
     * 喂入一轮原始摘要（null 表示本轮未检出主体），返回平滑后摘要。
     * 漏检时返回带衰减置信度的上一帧；连续漏检超限后返回 null。
     */
    fun update(raw: SubjectSummary?, timestampMs: Long = 0L): SubjectSummary? {
        if (raw == null) {
            missedFrames++
            val prev = last ?: return null
            if (missedFrames > maxMissedFrames) {
                reset()
                return null
            }
            val decayed = prev.copy(confidence = (prev.confidence * 0.7f).coerceAtLeast(0f))
            last = decayed
            return decayed
        }
        missedFrames = 0

        // 肩倾斜角解缠绕：-90..90 边界附近的跳变（如 89° → -89°）先对齐再滤波
        val unwrappedTilt = unwrapTilt(raw.shoulderTiltDeg, lastTiltDeg)
        lastTiltDeg = unwrappedTilt

        val smoothed = SubjectSummary(
            centerX = centerX.filter(raw.centerX, timestampMs),
            centerY = centerY.filter(raw.centerY, timestampMs),
            headX = headX.filter(raw.headX, timestampMs),
            headY = headY.filter(raw.headY, timestampMs),
            shoulderWidthNorm = shoulderWidth.filter(raw.shoulderWidthNorm, timestampMs),
            heightNorm = heightNorm.filter(raw.heightNorm, timestampMs),
            confidence = confidenceEma?.let { it * 0.6f + raw.confidence * 0.4f } ?: raw.confidence,
            shoulderTiltDeg = wrapTilt(tilt.filter(unwrappedTilt, timestampMs)),
        )
        confidenceEma = smoothed.confidence
        last = smoothed
        return smoothed
    }

    /** 清空全部状态（模型切换/取景重启时调用）。 */
    fun reset() {
        centerX.reset()
        centerY.reset()
        headX.reset()
        headY.reset()
        shoulderWidth.reset()
        heightNorm.reset()
        tilt.reset()
        confidenceEma = null
        lastTiltDeg = null
        missedFrames = 0
        last = null
    }

    private fun unwrapTilt(current: Float, previous: Float?): Float {
        if (previous == null) return current
        var delta = current - previous
        while (delta > 90f) delta -= 180f
        while (delta < -90f) delta += 180f
        return previous + delta
    }

    private fun wrapTilt(deg: Float): Float {
        var d = deg
        while (d > 90f) d -= 180f
        while (d < -90f) d += 180f
        return d
    }
}
