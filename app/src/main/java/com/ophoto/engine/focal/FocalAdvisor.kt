package com.ophoto.engine.focal

import com.ophoto.engine.pose.PoseFraming
import com.ophoto.engine.scene.SceneClassifier
import com.ophoto.engine.scene.SceneSignal
import com.ophoto.engine.scene.SmartScene
import com.ophoto.engine.scene.SubjectDistance
import com.ophoto.engine.scene.SubjectSummary
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * AI 焦段顾问 · FocalAdvisor（端侧决策模型）
 *
 * 旧版只有 5 档固定变焦钮（0.6×/1×/2×/3×/5×），系统永远不会主动告诉你
 * 「这一刻该用什么焦段」。本顾问把三类信号合成为一条明确的建议：
 *
 * 1. **场景信号**（[SceneSignal]）：亮度/色温/肤色占比 → 当前更像人像/夜景/风光…；
 * 2. **主体信号**（[SubjectSummary]，来自端侧 MediaPipe 姿态模型）：主体在画面里
 *    有多大、离多远 —— 距离决定了「长焦压缩」与「广角畸变」之间该往哪边站；
 * 3. **设备信号**（可用变焦比列表）：建议必须落到这台机器真实够得到的光学/数码档位上。
 *
 * 输出永远是一条主建议（带置信度与一句话理由）+ 两条备选；信号不足时回落到
 * 24mm 主摄并降低置信度，而不是乱猜。纯函数、无 Android 依赖，可 JVM 全测。
 */
object FocalAdvisor {

    /** 等效换算基准：手机主摄按 24mm 等效计，zoom = 等效焦距 / 24。 */
    const val BASE_MAIN_MM = 24

    /** 顾问可推荐的等效焦距阶梯（mm，35mm 全画幅等效）。 */
    val LADDER_MM: List<Int> = listOf(14, 16, 24, 35, 50, 65, 85, 105, 135)

    fun mmToZoom(mm: Int): Float = mm.toFloat() / BASE_MAIN_MM.toFloat()

    fun zoomToMm(zoom: Float): Int = (zoom * BASE_MAIN_MM).roundToInt().coerceIn(10, 400)

    /** 是否在阶梯上（±0 表示恰好是推荐阶梯值）。 */
    fun nearestLadderMm(mm: Int): Int =
        LADDER_MM.minByOrNull { abs(it - mm) } ?: BASE_MAIN_MM

    /**
     * 把理想等效焦距吸附到设备真实可达的变焦比上（对数尺度就近原则——
     * 焦段的感知是乘性的，2× 与 4× 的差距和 1× 与 2× 一样大）。
     * [availableZooms] 为空时按理论 zoom 原样返回。
     */
    fun snapToDevice(targetMm: Int, availableZooms: List<Float>): Float {
        if (availableZooms.isEmpty()) return mmToZoom(targetMm)
        val target = ln(mmToZoom(targetMm).coerceAtLeast(0.1f))
        return availableZooms.minByOrNull { abs(ln(it.coerceAtLeast(0.1f)) - target) }
            ?: mmToZoom(targetMm)
    }

    /** 给定场景在「主体距离未知」时的基础焦段（mm 等效）。 */
    private fun baseMmFor(scene: SmartScene): Int = when (scene) {
        SmartScene.PORTRAIT -> 85
        SmartScene.FOOD -> 85
        SmartScene.SUNSET -> 85
        SmartScene.BACKLIGHT -> 50
        SmartScene.GREENERY -> 70
        SmartScene.INDOOR_TUNGSTEN -> 35
        SmartScene.OVERCAST -> 35
        SmartScene.SNOW_HIGH_KEY -> 35
        SmartScene.NIGHT -> 24
        SmartScene.LOW_LIGHT -> 24
        SmartScene.BLUE_SKY -> 24
        SmartScene.STANDARD -> BASE_MAIN_MM
    }

    private fun headlineFor(mm: Int, scene: SmartScene): String {
        val mood = when (scene) {
            SmartScene.PORTRAIT -> "人像压缩感"
            SmartScene.FOOD -> "静物特写"
            SmartScene.SUNSET -> "金边剪影"
            SmartScene.BACKLIGHT -> "主体与光分离"
            SmartScene.GREENERY -> "林间压缩层叠"
            SmartScene.INDOOR_TUNGSTEN -> "室内自然"
            SmartScene.OVERCAST -> "通透纪实"
            SmartScene.SNOW_HIGH_KEY -> "高调干净"
            SmartScene.NIGHT -> "保亮高光"
            SmartScene.LOW_LIGHT -> "大光圈优先"
            SmartScene.BLUE_SKY -> "色彩饱满"
            SmartScene.STANDARD -> "自然透视"
        }
        return "${mm}mm · $mood"
    }

    private fun compressionNoteFor(mm: Int): String = when {
        mm <= 16 -> "超广角会拉伸边缘、放大透视，建筑边缘容易倾斜"
        mm <= 24 -> "透视自然，畸变最小的主摄视角"
        mm <= 35 -> "接近人眼余光视角，场景与主体关系真实"
        mm <= 50 -> "弱透视，主体与背景开始分离"
        mm <= 85 -> "背景被压缩贴近主体，适合人像与静物特写"
        else -> "强压缩：远山/灯海会堆叠成墙，适合打鸟与舞台"
    }

    /**
     * 主入口。所有信号都可为空（例如姿态模型未检出主体时），此时退化为
     * 「仅场景」顾问，但置信度和理由会如实下调。
     */
    fun advise(
        scene: SmartScene,
        signal: SceneSignal? = null,
        subject: SubjectSummary? = null,
        availableZooms: List<Float> = emptyList(),
        currentZoom: Float = 1f,
    ): FocalAdvice {
        var targetMm = baseMmFor(scene)
        val reasons = mutableListOf<String>()

        // ── 距离修正：同一场景，距离不同，正确焦段可以差一倍 ──────────
        val distance = subject?.distance ?: SubjectDistance.UNKNOWN
        when (distance) {
            SubjectDistance.CLOSE -> {
                // 1m 内用长焦等于没有退路：85mm 拍不下主体还会把五官压扁。
                // 退回 50mm 保证全身可拍，并提示后退后切长焦。
                if (targetMm >= 85) {
                    targetMm = 50
                    reasons += "主体约在 1m 内，85mm 拍不全，先用 50mm 并后退一步"
                } else if (targetMm <= 16) {
                    targetMm = 24
                    reasons += "主体很近，超广角会拉伸变形，回收到 24mm"
                }
            }
            SubjectDistance.NEAR -> {
                if (scene == SmartScene.PORTRAIT && targetMm == 85) {
                    reasons += "主体在 1–2m，85mm 正好取半身带肩的经典人像景别"
                }
            }
            SubjectDistance.MID -> {
                if (targetMm < 50 && (scene == SmartScene.PORTRAIT || scene == SmartScene.FOOD)) {
                    targetMm = 65
                    reasons += "主体在 2–5m，推到 65mm 把背景压缩干净"
                }
            }
            SubjectDistance.FAR -> {
                // 远处的主体在 24mm 下只剩几个像素，必须长焦拉近。
                if (scene == SmartScene.PORTRAIT || scene == SmartScene.FOOD ||
                    scene == SmartScene.SUNSET || scene == SmartScene.BACKLIGHT
                ) {
                    targetMm = 105
                    reasons += "主体在 5m 以外，广角只剩小点，推到 105mm 拉近"
                } else if (scene == SmartScene.BLUE_SKY) {
                    reasons += "远景大场面保持 24mm 收全，层次靠前景引导线"
                }
            }
            SubjectDistance.UNKNOWN -> Unit
        }

        // ── 场景内的补充信号 ────────────────────────────────────────
        if (signal != null) {
            when (scene) {
                SmartScene.PORTRAIT -> {
                    if (signal.skinToneRatio > 0.25f) reasons += "画面肤色占比高，人像成立"
                    if (subject != null && subject.heightNorm > 0.85f && targetMm >= 50) {
                        reasons += "主体已接近满画幅，避免再拉长以免出框"
                    }
                }
                SmartScene.LOW_LIGHT, SmartScene.NIGHT -> {
                    if (targetMm > 24) {
                        targetMm = 24
                        reasons += "暗光优先保进光量，回收到主摄"
                    }
                }
                SmartScene.SUNSET -> reasons += "日落低角度光线适合长焦压缩金边与剪影"
                SmartScene.BACKLIGHT -> reasons += "逆光时拉长焦可收窄耀斑范围、抬高主体占比"
                else -> Unit
            }
        }
        if (scene == SmartScene.STANDARD) {
            // 无把握时保持设备现状附近，而不是强行跳一档
            targetMm = nearestLadderMm(zoomToMm(currentZoom))
            reasons += "场景信号不明确，保持当前焦段附近最稳妥"
        }
        if (reasons.isEmpty()) {
            reasons += scene.reason
        }

        // ── 置信度：场景判定置信度为主，主体检出为辅 ────────────────
        var confidence = when (scene) {
            SmartScene.STANDARD -> 0.35f
            else -> 0.62f
        }
        if (signal != null && scene != SmartScene.STANDARD) {
            val sceneConf = SceneClassifier.confidence(scene, signal)
            confidence = 0.45f + sceneConf * 0.45f
        }
        if (subject != null && subject.confidence >= 0.5f) {
            confidence += 0.08f
            reasons += "已锁定主体位置（端侧姿态模型）"
        }
        confidence = confidence.coerceIn(0.30f, 0.96f)

        // ── 吸附到设备真实档位 ──────────────────────────────────────
        val snappedZoom = snapToDevice(targetMm, availableZooms)
        val snappedMm = zoomToMm(snappedZoom)
        val native = availableZooms.any { abs(it - mmToZoom(targetMm)) < 0.06f }

        val alternatives = alternativesFor(scene, targetMm).map { mm ->
            val z = snapToDevice(mm, availableZooms)
            zoomToMm(z)
        }.filter { it != snappedMm }
            .distinct()
            .take(2)

        return FocalAdvice(
            targetMm = targetMm,
            recommendedMm = snappedMm,
            recommendedZoom = snappedZoom,
            confidence = confidence,
            headline = headlineFor(snappedMm, scene),
            reason = reasons.distinct().joinToString("；"),
            compressionNote = compressionNoteFor(snappedMm),
            alternatives = alternatives,
            isOpticallyNative = native,
        )
    }

    /** 取景范围 → 等效焦距（半身 85mm / 全身 35mm / 特写 85mm）。 */
    fun poseFocalMm(framing: PoseFraming): Int = framing.recommendedFocalMm

    /**
     * 带姿势取景范围的顾问：姿势蒙版打开且主体已检出时，取景范围优先于场景基线
     * （半身模板直接给 85mm、全身模板给 35mm），再吸附到设备真实档位。
     * [poseFraming] 为 null 或主体未检出时与 [advise] 完全一致。
     */
    fun adviseWithPose(
        scene: SmartScene,
        signal: SceneSignal? = null,
        subject: SubjectSummary? = null,
        poseFraming: PoseFraming? = null,
        availableZooms: List<Float> = emptyList(),
        currentZoom: Float = 1f,
    ): FocalAdvice {
        val base = advise(scene, signal, subject, availableZooms, currentZoom)
        if (poseFraming == null || subject == null) return base
        val poseMm = poseFocalMm(poseFraming)
        if (poseMm == base.targetMm) return base
        val snappedZoom = snapToDevice(poseMm, availableZooms)
        val snappedMm = zoomToMm(snappedZoom)
        val native = availableZooms.any { abs(it - mmToZoom(poseMm)) < 0.06f }
        val reason = (base.reason + "；姿势「${poseFraming.label}」取景建议 ${poseMm}mm")
            .trimStart('；')
        return base.copy(
            targetMm = poseMm,
            recommendedMm = snappedMm,
            recommendedZoom = snappedZoom,
            headline = headlineFor(snappedMm, scene),
            reason = reason,
            compressionNote = compressionNoteFor(snappedMm),
            alternatives = alternativesFor(scene, poseMm)
                .map { mm -> zoomToMm(snapToDevice(mm, availableZooms)) }
                .filter { it != snappedMm }
                .distinct()
                .take(2),
            isOpticallyNative = native,
        )
    }

    /** 每场景的备选焦段（mm 理想值，未吸附）。 */
    fun alternativesFor(scene: SmartScene, primaryMm: Int): List<Int> {
        val candidates = when (scene) {
            SmartScene.PORTRAIT -> listOf(65, 85, 105)
            SmartScene.FOOD -> listOf(50, 85)
            SmartScene.SUNSET -> listOf(50, 85, 135)
            SmartScene.BACKLIGHT -> listOf(35, 50, 85)
            SmartScene.GREENERY -> listOf(35, 50, 70, 105)
            SmartScene.NIGHT -> listOf(24, 35)
            SmartScene.LOW_LIGHT -> listOf(16, 24)
            SmartScene.INDOOR_TUNGSTEN -> listOf(24, 35, 50)
            SmartScene.OVERCAST -> listOf(24, 35, 50)
            SmartScene.SNOW_HIGH_KEY -> listOf(24, 35, 50)
            SmartScene.BLUE_SKY -> listOf(16, 24, 35)
            SmartScene.STANDARD -> listOf(24, 35)
        }
        return candidates.filter { it != primaryMm }
    }
}

/** 焦段顾问结论（UI 只消费这一份数据）。 */
data class FocalAdvice(
    /** 模型理想焦段（mm 等效，未吸附到设备档位）。 */
    val targetMm: Int,
    /** 吸附到设备真实变焦比后的等效焦距（mm）。 */
    val recommendedMm: Int,
    /** 吸附后的变焦比，可直接喂给相机引擎。 */
    val recommendedZoom: Float,
    /** 置信度 0..1。 */
    val confidence: Float,
    /** 如「85mm · 人像压缩感」。 */
    val headline: String,
    /** 一句话依据（信号化表达）。 */
    val reason: String,
    /** 透视/压缩特性说明。 */
    val compressionNote: String,
    /** 备选等效焦距（mm，已吸附去重，最多 2 个）。 */
    val alternatives: List<Int>,
    /** 推荐焦段是否恰好落在设备物理镜头射程内。 */
    val isOpticallyNative: Boolean,
) {
    val confidencePercent: Int get() = (confidence * 100).roundToInt()

    /** 是否与当前焦段足够接近（避免 UI 对已经对了的焦段反复横跳）。 */
    fun isCloseTo(currentZoom: Float, toleranceMm: Int = 3): Boolean =
        abs(FocalAdvisor.zoomToMm(currentZoom) - recommendedMm) <= toleranceMm
}
