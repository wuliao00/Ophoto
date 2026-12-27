package com.ophoto.engine.pose

import com.ophoto.engine.scene.SubjectSummary
import kotlin.math.PI
import kotlin.math.abs

/**
 * 1€ Euro Filter（Casiez, Roussel, Vogel · CHI 2012）—— 自适应低通。
 *
 * 关键点序列的抖动不全来自模型容量：人站着不动时每帧仍有 ±几个像素的检测噪声。
 * 速度慢时用更低的截止频率压住抖动，快速移动时按 `beta × |速度|` 抬高截止频率，
 * 避免「糊、慢半拍」。纯时间归一化公式，1.5s 一轮或 5Hz 都适用。
 */
class OneEuroFilter(
    private val minCutoff: Float = 1.0f,
    private val beta: Float = 0.5f,
    private val dCutoff: Float = 1.0f,
) {
    private var primed = false
    private var lastTimestampSec = 0f
    private var lastRaw = 0f
    private var lastFiltered = 0f
    private var lastDerivative = 0f

    /** 输入非有限值或时间倒退时安全退化：不污染状态。 */
    fun filter(value: Float, timestampSec: Float): Float {
        if (!value.isFinite() || !timestampSec.isFinite()) {
            return if (primed) lastFiltered else if (value.isFinite()) value else 0f
        }
        if (primed && timestampSec < lastTimestampSec) reset()
        if (!primed) {
            primed = true
            lastTimestampSec = timestampSec
            lastRaw = value
            lastFiltered = value
            lastDerivative = 0f
            return value
        }

        val dt = (timestampSec - lastTimestampSec).coerceAtLeast(1e-4f)
        val derivative = (value - lastRaw) / dt
        val aD = smoothingFactor(dCutoff, dt)
        val derivativeHat = aD * derivative + (1f - aD) * lastDerivative
        val cutoff = minCutoff + beta * abs(derivativeHat)
        val alpha = smoothingFactor(cutoff, dt)
        val filtered = alpha * value + (1f - alpha) * lastFiltered

        lastTimestampSec = timestampSec
        lastRaw = value
        lastFiltered = filtered
        lastDerivative = derivativeHat
        return filtered
    }

    fun reset() {
        primed = false
        lastTimestampSec = 0f
        lastRaw = 0f
        lastFiltered = 0f
        lastDerivative = 0f
    }

    /** α = 1 / (1 + τ/dt)，τ = 1 / (2π·fc)。 */
    private fun smoothingFactor(cutoff: Float, dt: Float): Float {
        val r = 2f * PI.toFloat() * cutoff.coerceAtLeast(1e-3f) * dt
        return r / (1f + r)
    }
}

/**
 * 对 [SubjectSummary] 的 7 个连续量逐通道做 1€ 滤波；置信度保持原样（门槛判定不该被平滑改变）。
 * 输出仍夹回原来的合法范围，避免滤波器短暂过冲导致下游坐标越界。
 */
class PoseSmoother(
    // 取景扫描约 1.5s 一轮：0.2Hz 的静止截止压住 ±2% 的像素级抖动，beta 让大幅移动立刻跟上。
    minCutoff: Float = 0.2f,
    beta: Float = 1.0f,
    dCutoff: Float = 1.0f,
) {
    private val centerX = OneEuroFilter(minCutoff, beta, dCutoff)
    private val centerY = OneEuroFilter(minCutoff, beta, dCutoff)
    private val headX = OneEuroFilter(minCutoff, beta, dCutoff)
    private val headY = OneEuroFilter(minCutoff, beta, dCutoff)
    private val shoulderWidth = OneEuroFilter(minCutoff, beta, dCutoff)
    private val height = OneEuroFilter(minCutoff, beta, dCutoff)
    private val tilt = OneEuroFilter(minCutoff, beta, dCutoff)

    fun filter(sample: SubjectSummary, timestampSec: Float): SubjectSummary = SubjectSummary(
        centerX = centerX.filter(sample.centerX, timestampSec).coerceIn(0f, 1f),
        centerY = centerY.filter(sample.centerY, timestampSec).coerceIn(0f, 1f),
        headX = headX.filter(sample.headX, timestampSec).coerceIn(0f, 1f),
        headY = headY.filter(sample.headY, timestampSec).coerceIn(0f, 1f),
        shoulderWidthNorm = shoulderWidth.filter(sample.shoulderWidthNorm, timestampSec).coerceIn(0f, 1f),
        heightNorm = height.filter(sample.heightNorm, timestampSec).coerceIn(0f, 1f),
        confidence = sample.confidence.coerceIn(0f, 1f),
        shoulderTiltDeg = tilt.filter(sample.shoulderTiltDeg, timestampSec).coerceIn(-90f, 90f),
    )

    fun reset() {
        centerX.reset()
        centerY.reset()
        headX.reset()
        headY.reset()
        shoulderWidth.reset()
        height.reset()
        tilt.reset()
    }
}
