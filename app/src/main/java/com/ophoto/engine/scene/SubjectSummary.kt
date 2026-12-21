package com.ophoto.engine.scene

/**
 * 端侧视觉模型（MediaPipe Pose Landmarker）从一帧画面里提炼的「主体摘要」。
 *
 * 纯数据、无 Android / MediaPipe 依赖：导演层（焦段顾问、智能构图）只消费这个摘要，
 * 姿态模型的细节（33 个关键点、可见性阈值等）留在适配器内部。
 * 全部坐标为归一化值（0..1，相对取景画幅），与预览方向一致（所见即所得）。
 */
data class SubjectSummary(
    /** 主体中心（躯干质心）归一化坐标。 */
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    /** 头部中心（双眼连线中点），智能构图用它对齐三分点。 */
    val headX: Float = 0.5f,
    val headY: Float = 0.35f,
    /** 双肩宽度占画面宽度的比例（估计距离的主要信号）。 */
    val shoulderWidthNorm: Float = 0f,
    /** 头顶到脚底占画面高度的比例（全身入镜时有效）。 */
    val heightNorm: Float = 0f,
    /** 关键点检测整体置信度 0..1。 */
    val confidence: Float = 0f,
    /** 双肩连线相对水平的倾斜角（度），人像倾斜检测。 */
    val shoulderTiltDeg: Float = 0f,
) {
    /** 估计主体距离档位（由肩宽推断，见 [estimateDistance]）。 */
    val distance: SubjectDistance get() = estimateDistance(shoulderWidthNorm, heightNorm)

    companion object {
        /**
         * 肩宽（占画宽）→ 距离档位。成人肩宽约 0.45m，主摄横向视场角约 74°：
         * 距离 ≈ 0.45 / (2 · 肩宽比 · tan(37°)) ≈ 0.30 / 肩宽比（米）。
         * 肩宽比 0.30 → 约 1m；0.15 → 约 2m；0.06 → 约 5m。
         */
        fun estimateDistance(shoulderWidthNorm: Float, heightNorm: Float = 0f): SubjectDistance {
            val w = maxOf(shoulderWidthNorm, heightNorm * 0.26f)
            return when {
                w <= 0.001f -> SubjectDistance.UNKNOWN
                w >= 0.30f -> SubjectDistance.CLOSE      // 约 1m 内
                w >= 0.15f -> SubjectDistance.NEAR       // 约 1–2m
                w >= 0.055f -> SubjectDistance.MID       // 约 2–5m
                else -> SubjectDistance.FAR              // 5m 以外
            }
        }
    }
}

/** 主体距离档位：决定「该用长焦压缩还是广角收全」的关键变量。 */
enum class SubjectDistance(val label: String, val hint: String) {
    UNKNOWN("距离未知", "未检测到主体"),
    CLOSE("约 1m 内", "离得太近，广角会拉伸五官"),
    NEAR("约 1–2m", "半身到全身的安全距离"),
    MID("约 2–5m", "中景距离"),
    FAR("5m 以外", "远处主体，需要长焦拉近"),
}
