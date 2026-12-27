package com.ophoto.engine.pose

import kotlin.math.PI
import kotlin.math.abs

/**
 * OneEuro 滤波器 · OneEuroFilter（端侧关键点序列平滑）
 *
 * 抖动不全来自模型容量：姿态模型逐帧独立推理，肩宽/中心点天然带高频噪声，
 * 直接喂给距离推断会导致焦段建议来回横跳。OneEuro（Casiez et al.）是为此而生的
 * 一维低通滤波器：静止时截止频率低（平滑），运动时截止频率高（不滞后）。
 *
 * 纯 Kotlin、无 Android 依赖，可 JVM 全测。调用方按字段各持一个实例
 * （见 [SubjectSmoother]），或按坐标各持一个 [OneEuroPointFilter]。
 *
 * @param minCutoff 最低截止频率（Hz），越小越平滑；姿态取景建议 1.0–2.0。
 * @param beta 速度系数，越大在快速运动时越不滞后；建议 0.01–0.05。
 * @param dCutoff 导数截止频率（Hz），一般固定 1.0。
 */
class OneEuroFilter(
    private val minCutoff: Float = 1.5f,
    private val beta: Float = 0.02f,
    private val dCutoff: Float = 1.0f,
) {
    private var initialized = false
    private var xHatPrev = 0f
    private var dxHatPrev = 0f
    private var lastTimestampMs: Long = 0L

    /** 当前滤波输出（未初始化时为 0）。 */
    val value: Float get() = if (initialized) xHatPrev else 0f

    /** 是否已喂入至少一个样本。 */
    val isInitialized: Boolean get() = initialized

    /**
     * 喂入一个新样本，返回滤波后值。
     * @param timestampMs 单调时钟毫秒；传 0 或非递增时按默认帧间隔处理。
     */
    fun filter(value: Float, timestampMs: Long = 0L): Float {
        if (!initialized) {
            initialized = true
            xHatPrev = value
            dxHatPrev = 0f
            lastTimestampMs = timestampMs
            return value
        }
        val dtMs = if (timestampMs > lastTimestampMs) timestampMs - lastTimestampMs else DEFAULT_DT_MS
        lastTimestampMs = if (timestampMs > lastTimestampMs) timestampMs else lastTimestampMs + dtMs
        val dt = (dtMs / 1000f).coerceAtLeast(1e-3f)

        val dx = (value - xHatPrev) / dt
        val alphaD = alpha(dCutoff, dt)
        val dxHat = alphaD * dx + (1f - alphaD) * dxHatPrev
        val cutoff = minCutoff + beta * abs(dxHat)
        val alpha = alpha(cutoff, dt)
        val xHat = alpha * value + (1f - alpha) * xHatPrev

        dxHatPrev = dxHat
        xHatPrev = xHat
        return xHat
    }

    /** 清空状态，下一个样本按首样本处理。 */
    fun reset() {
        initialized = false
        xHatPrev = 0f
        dxHatPrev = 0f
        lastTimestampMs = 0L
    }

    private fun alpha(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoff)
        return 1f / (1f + tau / dt)
    }

    companion object {
        /** 默认帧间隔（ms）：姿态推理约 1.5s 一轮，滤波器按 500ms 兜底。 */
        const val DEFAULT_DT_MS = 500L
    }
}

/** 二维点滤波器：x/y 各一个 [OneEuroFilter]，保持点的一致性。 */
class OneEuroPointFilter(
    minCutoff: Float = 1.5f,
    beta: Float = 0.02f,
    dCutoff: Float = 1.0f,
) {
    private val fx = OneEuroFilter(minCutoff, beta, dCutoff)
    private val fy = OneEuroFilter(minCutoff, beta, dCutoff)

    val isInitialized: Boolean get() = fx.isInitialized

    fun filter(x: Float, y: Float, timestampMs: Long = 0L): Pair<Float, Float> =
        fx.filter(x, timestampMs) to fy.filter(y, timestampMs)

    fun reset() {
        fx.reset()
        fy.reset()
    }
}
