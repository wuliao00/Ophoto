package com.ophoto.engine.pose

/**
 * 端侧姿态模型档位 · PoseModelTier（MediaPipe Pose Landmarker）
 *
 * 同一套 PoseLandmarker API、同一套 33 点索引，只换 assets 里的 `.task` 文件：
 * - Lite（5.78MB）：现役默认，省电但容量最小，远景/半身特写/夜景/多人易漏检；
 * - Full（≈9MB）：均衡档；
 * - Heavy（≈30.7MB FP16）：容量最大，适合天玑 9400+ 这类旗舰机。
 *
 * 训练分布（单人、≤4m、头部可见）三档相同，换 heavy 只解决容量问题；
 * 分布问题要换 RTMPose 家族（见 docs/pose-model-upgrade.md 路线 B）。
 * 模型文件通过 tools/download_pose_model.sh 拉取，不直接提交进仓库。
 */
enum class PoseModelTier(
    val label: String,
    /** assets 相对路径（与 PoseLandmarkerEstimator 的 BaseOptions 对应）。 */
    val assetPath: String,
    /** 约字节数（0 表示以官方最新文件为准）。 */
    val approxBytes: Long,
    val hint: String,
) {
    LITE(
        "Lite · 省电",
        "ai/pose_landmarker_lite.task",
        5_777_746L,
        "5.78MB，功耗最低，远景与夜景检出较弱",
    ),
    FULL(
        "Full · 均衡",
        "ai/pose_landmarker_full.task",
        0L,
        "容量与速度均衡，旗舰机可直接上 Heavy",
    ),
    HEAVY(
        "Heavy · 高精度",
        "ai/pose_landmarker_heavy.task",
        0L,
        "约 30MB，检出最稳，建议旗舰机开启",
    ),
    ;

    /** 本档不可用时的回退链（当前档在首位，末位永远是已内置的 Lite）。 */
    fun fallbackChain(): List<PoseModelTier> = when (this) {
        HEAVY -> listOf(HEAVY, FULL, LITE)
        FULL -> listOf(FULL, LITE)
        LITE -> listOf(LITE)
    }

    companion object {
        /** 从 DataStore 字符串恢复；未知值回落到 [HEAVY]（缺文件时自动回退 Lite）。 */
        fun fromName(name: String?): PoseModelTier =
            entries.firstOrNull { it.name == name } ?: HEAVY
    }
}
