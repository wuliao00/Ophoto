package com.ophoto.engine.scene

import kotlin.math.max
import kotlin.math.min

/**
 * 场景判定器：把 [SceneSignal] 映射到 [SmartScene]。
 *
 * 每个场景有一个 0..1 的置信度，最高且超过阈值者胜出；
 * 都不够确定时返回 STANDARD（不乱猜）。
 */
object SceneClassifier {

    /** 置信度阈值：低于它视为「不确定」。 */
    const val CONFIRM_THRESHOLD = 0.50f

    /** 单个场景的置信度 0..1。 */
    fun confidence(scene: SmartScene, s: SceneSignal): Float = when (scene) {
        // 夜景 = 暗场 + 亮斑（灯源）。亮斑加分只在暗场下计入，亮画面反差再大也不是夜景
        SmartScene.NIGHT -> {
            val dark = ((0.24f - s.mean) / 0.14f).coerceIn(0f, 1f)
            val lamps = max(0f, s.highlightClip - 0.02f) * 30f + max(0f, s.p95 - s.mean) * 2.5f
            (dark * 0.6f + lamps) * ((0.34f - s.mean) / 0.10f).coerceIn(0f, 1f)
        }
        // 弱光：整体偏暗且没有明显亮斑（有亮斑说明是夜景灯源，交给 NIGHT）
        SmartScene.LOW_LIGHT ->
            min(1f, max(0f, (0.34f - s.mean) / 0.20f)) *
                (1f - (max(s.highlightClip, max(0f, s.p95 - s.mean)) / 0.25f).coerceIn(0f, 1f))
        SmartScene.BACKLIGHT -> min(1f, max(0f, s.highlightClip / 0.12f))
        SmartScene.INDOOR_TUNGSTEN -> min(1f, max(0f, (s.warmColorRatio - 0.30f) / 0.30f) * 0.7f + max(0f, s.avgR - s.avgB) * 3f)
        // 阴天 = 低饱和 + 低反差 + 中间曝光；过暗（弱光/夜景）和过亮（雪景）都不算
        SmartScene.OVERCAST -> {
            val lowSat = ((0.30f - s.saturation) / 0.16f).coerceIn(0f, 1f)
            val flat = ((0.45f - (s.p95 - s.p05)) / 0.30f).coerceIn(0f, 1f)
            val midExposure = ((s.mean - 0.35f) / 0.12f).coerceIn(0f, 1f) *
                ((0.66f - s.mean) / 0.10f).coerceIn(0f, 1f)
            // 真实阴天仍有明暗过渡；完全平的灰卡 / 白墙不算阴天
            val hasStructure = ((s.p95 - s.p05 - 0.04f) / 0.10f).coerceIn(0f, 1f)
            (lowSat * 0.6f + flat * 0.4f) * midExposure * hasStructure
        }
        SmartScene.PORTRAIT -> min(1f, s.skinToneRatio / 0.12f)
        // 美食与室内暖光同源，但把握更低，避免大片暖色被误判为美食
        SmartScene.FOOD -> ((s.warmColorRatio - 0.10f) / 0.35f).coerceIn(0f, 1f) * 0.85f
        SmartScene.GREENERY -> min(1f, s.greenDominantRatio / 0.22f)
        SmartScene.SUNSET -> min(1f, max(0f, (s.warmColorRatio - 0.18f) / 0.22f) * 0.6f + max(0f, s.topBrightRatio - 1.1f) * 0.8f)
        SmartScene.SNOW_HIGH_KEY -> min(1f, max(0f, (s.mean - 0.60f) / 0.25f))
        SmartScene.BLUE_SKY -> min(1f, s.skyBlueScore / 0.30f)
        SmartScene.STANDARD -> 0f
    }

    /** 主入口：返回最可信的场景，都不确定时返回 STANDARD。 */
    fun classify(s: SceneSignal): SmartScene {
        var best = SmartScene.STANDARD
        var bestScore = CONFIRM_THRESHOLD
        for (scene in SmartScene.entries) {
            if (scene == SmartScene.STANDARD) continue
            val score = confidence(scene, s)
            if (score > bestScore) {
                bestScore = score
                best = scene
            }
        }
        return best
    }

    /** 生成最终建议。[maxEv] 为设备支持的曝光补偿上限。 */
    fun decide(s: SceneSignal, maxEv: Float = 2f): SceneDecision = decide(s, classify(s), maxEv)

    /** 按指定场景（通常已经过防抖）生成建议。 */
    fun decide(s: SceneSignal, scene: SmartScene, maxEv: Float): SceneDecision {
        val recipe = SceneRecipes.forScene(scene)
        val limit = maxEv.coerceAtLeast(0f)
        return SceneDecision(
            scene = scene,
            presetId = recipe.presetId,
            strength = recipe.strength,
            exposure = recipe.exposure.copy(
                evCompensation = recipe.exposure.evCompensation.coerceIn(-limit, limit),
            ),
            whiteBalance = recipe.whiteBalance,
            headline = recipe.headline,
        )
    }
}
