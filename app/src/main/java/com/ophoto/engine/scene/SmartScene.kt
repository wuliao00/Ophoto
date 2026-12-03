package com.ophoto.engine.scene

import com.ophoto.engine.camera.ExposureConfig
import com.ophoto.engine.camera.WhiteBalanceConfig

/**
 * 智能导播 · Smart Scene Director
 *
 * 「懒人 / 专业」双模式共用的决策核心：
 * 读取一帧取景统计，给出「此刻该用什么滤镜、什么曝光」。
 *
 * 纯函数、无 Android 依赖，可在 JVM 上完整测试。
 * 判定保守：信号不足时回到 STANDARD，避免画面来回跳变。
 */
enum class SmartScene(
    val label: String,
    /** 给用户看的一句判断依据（Clarity：说清楚为什么这么调）。 */
    val reason: String,
) {
    STANDARD("标准", "光线均匀，保持自然"),
    LOW_LIGHT("弱光", "光线偏暗，提亮并压噪点"),
    NIGHT("夜景", "灯多光少，压曝光保高光"),
    BACKLIGHT("逆光", "高光溢出，收回亮部"),
    INDOOR_TUNGSTEN("室内暖光", "灯光偏黄，校准白平衡"),
    OVERCAST("阴天", "光线平淡，增加通透感"),
    PORTRAIT("人像", "肤色优先，柔化并提亮"),
    FOOD("美食", "暖色为主，提升食欲感"),
    GREENERY("绿植", "绿色为主，压嫩黄提墨绿"),
    SUNSET("日落", "暖橙高光，强化金边"),
    SNOW_HIGH_KEY("雪景/高调", "大面积亮部，提黑位防灰"),
    BLUE_SKY("晴天", "蓝天占比高，色彩已饱满"),
}

/** 一帧取景的统计快照。全部为 0..1 归一化值。 */
data class SceneSignal(
    val mean: Float = 0.45f,
    val p05: Float = 0.05f,
    val p95: Float = 0.92f,
    /** 高光裁切像素占比 0..1。 */
    val highlightClip: Float = 0f,
    /** 暗部裁切像素占比 0..1。 */
    val shadowClip: Float = 0f,
    val avgR: Float = 0.45f,
    val avgG: Float = 0.45f,
    val avgB: Float = 0.45f,
    /** 平均饱和度 0..1。 */
    val saturation: Float = 0.25f,
    /** 上 1/3 画面相对下半部分的亮度比；大于 1 表示上方更亮（天空/灯源）。 */
    val topBrightRatio: Float = 1f,
    /** 右上区域偏蓝程度 0..1（蓝天检测）。 */
    val skyBlueScore: Float = 0f,
    /** 肤色像素占比 0..1。 */
    val skinToneRatio: Float = 0f,
    /** 暖色高饱和像素占比 0..1。 */
    val warmColorRatio: Float = 0f,
    /** 绿色主导像素占比 0..1。 */
    val greenDominantRatio: Float = 0f,
)

/** 自动调参结论。 */
data class SceneDecision(
    val scene: SmartScene,
    /** 懒人模式推荐的内置滤镜 id；null 表示原片直出。 */
    val presetId: String?,
    val strength: Float,
    /** 专业模式建议曝光。 */
    val exposure: ExposureConfig,
    /** 专业模式建议白平衡。 */
    val whiteBalance: WhiteBalanceConfig,
    /** 给用户看的一句话结论。 */
    val headline: String,
) {
    /** 结论是否足够确定。 */
    val isConfident: Boolean get() = scene != SmartScene.STANDARD
}
