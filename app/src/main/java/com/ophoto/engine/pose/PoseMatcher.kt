package com.ophoto.engine.pose

import kotlin.math.abs

/**
 * 姿势模板匹配 · PoseMatcher（端侧）
 *
 * 把实时骨架与姿势库模板比对，最高分即推荐姿势——这是「白模离线提取模板 +
 * 端侧零额外模型开销」方案的端侧一半（PC 提取脚本见 tools/rtmpose_validate.py）：
 *
 * 1. 骨架先归一化（髋中点为原点、肩宽为尺度，见 [SkeletonNormalizer]）；
 * 2. 与每个模板算关节角距离（主）+ 归一化点余弦相似度（辅）；
 * 3. 最高分模板即推荐姿势，落位评分直接复用 CompositionAssist 的逻辑。
 *
 * 内置模板用「关节角画像」表达（对平移/尺度/体型鲁棒），与 PoseGuide 的
 * 12 个剪影一一对应；离线提取的 JSON 模板（ai-photo-poses 白模经 rtmlib
 * 提取）走 [matchAgainstKeypointTemplates]，格式见 docs/pose-model-upgrade.md。
 *
 * 纯 Kotlin、无 Android 依赖，可 JVM 全测。
 */
object PoseMatcher {

    /** 一次匹配的结果（按分数降序）。 */
    data class PoseMatch(val poseId: PoseId, val score: Float)

    /**
     * 关节角画像：每个姿势在关键关节上的期望角度（度）。
     * 键为关节名，值取自对应剪影模板的几何（近似即可，匹配只做排序）。
     * 实际骨架缺某关节时跳过该项，不惩罚。
     */
    private val ANGLE_PROFILES: Map<PoseId, Map<Joint, Float>> = mapOf(
        // 站姿正面：双臂下垂（肘近乎伸直）、双腿伸直、躯干挺直
        PoseId.STAND_FRONT to mapOf(
            Joint.LEFT_ELBOW to 170f, Joint.RIGHT_ELBOW to 170f,
            Joint.LEFT_KNEE to 175f, Joint.RIGHT_KNEE to 175f,
            Joint.LEFT_HIP to 175f, Joint.RIGHT_HIP to 175f,
        ),
        // 站姿侧身：近侧肘微屈、双腿伸直
        PoseId.STAND_SIDE to mapOf(
            Joint.LEFT_ELBOW to 150f, Joint.RIGHT_ELBOW to 160f,
            Joint.LEFT_KNEE to 170f, Joint.RIGHT_KNEE to 175f,
        ),
        // 倚墙：靠墙臂屈曲搭墙、双腿交叉（膝角偏小）
        PoseId.LEAN_WALL to mapOf(
            Joint.LEFT_ELBOW to 140f, Joint.RIGHT_ELBOW to 90f,
            Joint.LEFT_KNEE to 165f, Joint.RIGHT_KNEE to 150f,
        ),
        // 坐姿：髋/膝均约 90°
        PoseId.SIT_CHAIR to mapOf(
            Joint.LEFT_HIP to 90f, Joint.RIGHT_HIP to 90f,
            Joint.LEFT_KNEE to 90f, Joint.RIGHT_KNEE to 90f,
            Joint.LEFT_ELBOW to 120f, Joint.RIGHT_ELBOW to 120f,
        ),
        // 行走：前腿屈、后腿伸，肘部一前一后摆动
        PoseId.WALK to mapOf(
            Joint.LEFT_ELBOW to 110f, Joint.RIGHT_ELBOW to 140f,
            Joint.LEFT_KNEE to 150f, Joint.RIGHT_KNEE to 175f,
        ),
        // 半跪：前腿 90°、后腿跪地（膝角很小）
        PoseId.HALF_KNEEL to mapOf(
            Joint.LEFT_HIP to 90f, Joint.RIGHT_HIP to 60f,
            Joint.LEFT_KNEE to 90f, Joint.RIGHT_KNEE to 40f,
            Joint.LEFT_ELBOW to 110f, Joint.RIGHT_ELBOW to 130f,
        ),
        // 托腮：托腮臂肘部约 90°、前臂竖起
        PoseId.HANDS_FACE to mapOf(
            Joint.LEFT_ELBOW to 150f, Joint.RIGHT_ELBOW to 90f,
            Joint.LEFT_HIP to 175f, Joint.RIGHT_HIP to 175f,
        ),
        // 插兜：双肘屈曲向内（约 60°）
        PoseId.HANDS_POCKET to mapOf(
            Joint.LEFT_ELBOW to 60f, Joint.RIGHT_ELBOW to 60f,
            Joint.LEFT_KNEE to 175f, Joint.RIGHT_KNEE to 170f,
        ),
        // 回眸：一臂抬至发际（肘屈曲）、双腿伸直
        PoseId.LOOK_BACK to mapOf(
            Joint.LEFT_ELBOW to 170f, Joint.RIGHT_ELBOW to 80f,
            Joint.LEFT_KNEE to 175f, Joint.RIGHT_KNEE to 175f,
        ),
        // 双人：匹配只看主体的单人画像（双人模板不参与单人骨架匹配）
        PoseId.COUPLE to emptyMap(),
        // 剪影：四肢舒展（肘/膝近乎伸直）
        PoseId.SILHOUETTE to mapOf(
            Joint.LEFT_ELBOW to 165f, Joint.RIGHT_ELBOW to 165f,
            Joint.LEFT_KNEE to 175f, Joint.RIGHT_KNEE to 175f,
        ),
        // 背影：2D 关键点没有朝向信息，几何上与「站姿正面」完全一致，
        // 因此不参与自动推荐（也不做「已到位」判断），只靠离线点模板区分。
        PoseId.BACK_VIEW to emptyMap(),
    )

    /** 关节定义：三点索引（按骨架来源解析，见 [jointAngle]）。 */
    private enum class Joint { LEFT_ELBOW, RIGHT_ELBOW, LEFT_KNEE, RIGHT_KNEE, LEFT_HIP, RIGHT_HIP }

    /**
     * 对一帧骨架打分排序。骨架不可归一化（肩/髋缺失）时返回空列表。
     * @param topN 最多返回几个（默认全部有画像的姿势）。
     */
    fun match(skeleton: PoseSkeleton, topN: Int = Int.MAX_VALUE): List<PoseMatch> {
        val normalized = SkeletonNormalizer.normalize(skeleton) ?: return emptyList()
        val angles = jointAngles(normalized, skeleton.source)
        if (angles.isEmpty()) return emptyList()
        return ANGLE_PROFILES.entries
            .mapNotNull { (id, profile) ->
                if (profile.isEmpty()) return@mapNotNull null
                val score = profileScore(profile, angles) ?: return@mapNotNull null
                PoseMatch(id, score)
            }
            .sortedByDescending { it.score }
            .take(topN)
    }

    /** 最高分姿势（无匹配时为 null）。 */
    fun bestMatch(skeleton: PoseSkeleton): PoseMatch? = match(skeleton, topN = 1).firstOrNull()

    /**
     * 给取景器的一句提示：当前摆的姿势与模板的接近程度。
     * @param currentId 当前展示的模板；匹配到同一姿势且分数高时报「已到位」。
     * 当前模板本身没有可验证的关节画像（背影/双人）时返回 null：宁可不提示，
     * 也不要在用户明明摆对的时候催他切换。
     */
    fun matchHint(skeleton: PoseSkeleton, currentId: PoseId): String? {
        val matches = match(skeleton)
        val current = matches.firstOrNull { it.poseId == currentId } ?: return null
        val best = matches.first() // 已按分数降序
        // 与最佳模板分数接近时（差距 <0.05）视为同一档，不催切换
        val aligned = current.score >= best.score - 0.05f
        return when {
            aligned && current.score >= 0.75f -> "姿势已到位，保持"
            aligned && current.score >= 0.55f -> "接近「${currentId.label}」，再微调一下"
            !aligned && best.score >= 0.75f -> "当前更像「${best.poseId.label}」，可切换看看"
            else -> null
        }
    }

    /**
     * 与离线提取的 JSON 模板比对（归一化点余弦相似度）。
     * @param templates 模板 id → 归一化点列表（与 [SkeletonNormalizer.normalize] 同尺度）。
     * 点数/索引必须与实时骨架同来源；不匹配时相似度自然偏低。
     */
    fun matchAgainstKeypointTemplates(
        skeleton: PoseSkeleton,
        templates: Map<PoseId, List<PosePoint2D>>,
    ): List<PoseMatch> {
        val normalized = SkeletonNormalizer.normalize(skeleton) ?: return emptyList()
        return templates.entries
            .map { (id, tpl) -> PoseMatch(id, SkeletonNormalizer.cosineSimilarity(normalized, tpl)) }
            .sortedByDescending { it.score }
    }

    private fun profileScore(profile: Map<Joint, Float>, angles: Map<Joint, Float>): Float? {
        var sum = 0f
        var count = 0
        for ((joint, expected) in profile) {
            val actual = angles[joint] ?: continue
            sum += 1f - (abs(actual - expected) / 180f)
            count++
        }
        if (count == 0) return null
        return sum / count
    }

    private fun jointAngles(points: List<PosePoint2D>, source: PoseSkeletonSource): Map<Joint, Float> {
        // 索引表：(a, b, c) 三点，b 为顶点
        val idx: Map<Joint, Triple<Int, Int, Int>> = when (source) {
            PoseSkeletonSource.COCO_17, PoseSkeletonSource.RTMW_133 -> mapOf(
                Joint.LEFT_ELBOW to Triple(CocoKeypoints.LEFT_SHOULDER, CocoKeypoints.LEFT_ELBOW, CocoKeypoints.LEFT_WRIST),
                Joint.RIGHT_ELBOW to Triple(CocoKeypoints.RIGHT_SHOULDER, CocoKeypoints.RIGHT_ELBOW, CocoKeypoints.RIGHT_WRIST),
                Joint.LEFT_KNEE to Triple(CocoKeypoints.LEFT_HIP, CocoKeypoints.LEFT_KNEE, CocoKeypoints.LEFT_ANKLE),
                Joint.RIGHT_KNEE to Triple(CocoKeypoints.RIGHT_HIP, CocoKeypoints.RIGHT_KNEE, CocoKeypoints.RIGHT_ANKLE),
                Joint.LEFT_HIP to Triple(CocoKeypoints.LEFT_SHOULDER, CocoKeypoints.LEFT_HIP, CocoKeypoints.LEFT_KNEE),
                Joint.RIGHT_HIP to Triple(CocoKeypoints.RIGHT_SHOULDER, CocoKeypoints.RIGHT_HIP, CocoKeypoints.RIGHT_KNEE),
            )
            PoseSkeletonSource.BLAZEPOSE_33 -> mapOf(
                Joint.LEFT_ELBOW to Triple(11, 13, 15),
                Joint.RIGHT_ELBOW to Triple(12, 14, 16),
                Joint.LEFT_KNEE to Triple(23, 25, 27),
                Joint.RIGHT_KNEE to Triple(24, 26, 28),
                Joint.LEFT_HIP to Triple(11, 23, 25),
                Joint.RIGHT_HIP to Triple(12, 24, 26),
            )
        }
        val out = mutableMapOf<Joint, Float>()
        for ((joint, (a, b, c)) in idx) {
            SkeletonNormalizer.jointAngle(
                points.getOrNull(a), points.getOrNull(b), points.getOrNull(c),
            )?.let { out[joint] = it }
        }
        return out
    }

    /**
     * 由主体占比推断取景范围（启发式，模板自带 framing 优先）：
     * - 肩宽 ≥0.40 且身高占比 ≥0.90：脸部特写；
     * - 身高占比 ≥0.45：半身（近景全身也会落到这里，焦段上 85mm 仍可用）；
     * - 其余：全身。
     */
    fun framingFor(heightNorm: Float, shoulderWidthNorm: Float): PoseFraming = when {
        heightNorm >= 0.90f && shoulderWidthNorm >= 0.40f -> PoseFraming.CLOSE_UP
        heightNorm >= 0.45f -> PoseFraming.HALF_BODY
        else -> PoseFraming.FULL_BODY
    }

    /** 取景范围 → 等效焦距建议（半身 85mm、全身 35mm，与 FocalAdvisor 打通）。 */
    fun recommendedFocalMm(framing: PoseFraming): Int = framing.recommendedFocalMm
}
