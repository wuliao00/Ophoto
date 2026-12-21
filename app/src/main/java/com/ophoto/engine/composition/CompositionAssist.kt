package com.ophoto.engine.composition

import com.ophoto.data.local.CompositionGuideType
import com.ophoto.engine.scene.SmartScene
import com.ophoto.engine.scene.SubjectSummary
import kotlin.math.abs
import kotlin.math.hypot

/**
 * 智能构图规划器 · CompositionAssist（端侧）
 *
 * 旧版构图辅助只有「一种网格任选其一」：三分归三分、螺旋归螺旋，
 * 它从不看你正在拍什么、主体在哪里。新版的规划器同时吃三样东西：
 *
 * - 当前场景（人像/建筑感强的场景用对角线、风光用三分…）；
 * - 端侧姿态模型给出的主体位置（头/躯干在哪）；
 * - 用户偏好的网格。
 *
 * 输出一份 [CompositionPlan]：该画哪些辅助线、建议把主体放到哪个三分点、
 * 以及一句人话提示（如「主体偏画面正中，建议移到右下三分点」）。
 * 纯函数，可 JVM 全测；绘制层只负责把计划画出来。
 */
object CompositionAssist {

    /** 四个三分点（归一化坐标）的键：左上/右上/左下/右下。 */
    val THIRDS_POINTS: List<Pair<Float, Float>> = listOf(
        1f / 3f to 1f / 3f,
        2f / 3f to 1f / 3f,
        1f / 3f to 2f / 3f,
        2f / 3f to 2f / 3f,
    )

    /** 与最近三分点的归一化距离（0 = 正落在点上）。 */
    fun distanceToNearestThirdsPoint(x: Float, y: Float): Float {
        var best = Float.MAX_VALUE
        for ((px, py) in THIRDS_POINTS) {
            val d = hypot(x - px, y - py)
            if (d < best) best = d
        }
        return best
    }

    /** 判定主体落位：正落在三分点附近（±0.06）为「合规」，否则给出最近点。 */
    fun nearestThirdsPoint(x: Float, y: Float): Pair<Float, Float> =
        THIRDS_POINTS.minByOrNull { (px, py) -> hypot(x - px, y - py) }
            ?: (0.5f to 0.5f)

    private fun directionHint(from: Pair<Float, Float>, to: Pair<Float, Float>): String {
        val dx = to.first - from.first
        val dy = to.second - from.second
        val horizontal = when {
            dx < -0.05f -> "左"
            dx > 0.05f -> "右"
            else -> ""
        }
        val vertical = when {
            dy < -0.05f -> "上"
            dy > 0.05f -> "下"
            else -> ""
        }
        val where = when {
            horizontal.isNotEmpty() && vertical.isNotEmpty() -> horizontal + vertical
            horizontal.isNotEmpty() -> horizontal
            vertical.isNotEmpty() -> vertical
            else -> ""
        }
        val pointName = when {
            to.first < 0.5f && to.second < 0.5f -> "左上三分点"
            to.first > 0.5f && to.second < 0.5f -> "右上三分点"
            to.first < 0.5f && to.second > 0.5f -> "左下三分点"
            else -> "右下三分点"
        }
        return if (where.isEmpty()) "建议把主体放在$pointName"
        else "建议把主体往${where}移，落在$pointName"
    }

    /**
     * 按场景挑选默认网格：人像/美食看三分与黄金螺旋，建筑与街拍靠对角线张力，
     * 日落/夜景用中心十字保地平线，风光回三分。
     */
    fun defaultGuideFor(scene: SmartScene?): CompositionGuideType = when (scene) {
        SmartScene.PORTRAIT, SmartScene.FOOD -> CompositionGuideType.RULE_OF_THIRDS
        SmartScene.SUNSET -> CompositionGuideType.GOLDEN_SPIRAL
        SmartScene.NIGHT, SmartScene.LOW_LIGHT -> CompositionGuideType.CENTER_CROSS
        SmartScene.BACKLIGHT -> CompositionGuideType.CINEMA_SAFE
        SmartScene.SNOW_HIGH_KEY, SmartScene.BLUE_SKY, SmartScene.GREENERY -> CompositionGuideType.RULE_OF_THIRDS
        else -> CompositionGuideType.RULE_OF_THIRDS
    }

    /**
     * 生成构图计划。
     *
     * @param mode 辅助模式（单网格/全网格/智能）。OFF 不由本函数处理，UI 直接不画。
     * @param preferredGuide 用户当前选的网格（单网格模式直接用它；智能模式作兜底）。
     * @param subject 端侧姿态模型的主体摘要；为空时智能模式退化为「只换网格不移人」。
     */
    fun plan(
        mode: CompositionAssistMode,
        scene: SmartScene?,
        subject: SubjectSummary?,
        preferredGuide: CompositionGuideType,
    ): CompositionPlan {
        return when (mode) {
            CompositionAssistMode.OFF -> CompositionPlan(
                guides = emptyList(),
                suggestedPoint = null,
                hint = "",
                placementScore = 1f,
            )

            CompositionAssistMode.SINGLE -> CompositionPlan(
                guides = listOf(preferredGuide).filter { it != CompositionGuideType.NONE },
                suggestedPoint = null,
                hint = "",
                placementScore = 1f,
            )

            CompositionAssistMode.MULTI -> CompositionPlan(
                guides = listOf(
                    CompositionGuideType.RULE_OF_THIRDS,
                    CompositionGuideType.GOLDEN_SPIRAL,
                    CompositionGuideType.DIAGONAL,
                    CompositionGuideType.CENTER_CROSS,
                ),
                suggestedPoint = null,
                hint = "全网格：三分定落位 · 螺旋看视线 · 对角线造张力",
                placementScore = 1f,
            )

            CompositionAssistMode.SMART -> planSmart(scene, subject, preferredGuide)
        }
    }

    private fun planSmart(
        scene: SmartScene?,
        subject: SubjectSummary?,
        preferredGuide: CompositionGuideType,
    ): CompositionPlan {
        val guide = if (scene != null && scene != SmartScene.STANDARD) {
            defaultGuideFor(scene)
        } else {
            preferredGuide
        }
        val activeGuides = listOf(guide).filter { it != CompositionGuideType.NONE }

        // 无主体：只切换网格，并在人像场景给出落位提示
        if (subject == null || subject.confidence < 0.35f) {
            val noSubjectHint = when (scene) {
                SmartScene.PORTRAIT -> "人像：眼睛落在上三分线，头顶留一点呼吸空间"
                SmartScene.FOOD -> "美食：主体放左下三分点，右上留负空间衬托"
                SmartScene.SUNSET -> "日落：地平线压在下三分线，天空占画面上半"
                SmartScene.NIGHT -> "夜景：地平线对准中心十字线可带出倒影"
                SmartScene.LOW_LIGHT -> "夜景：地平线对准中心十字线可带出倒影"
                else -> "按场景已切换构图网格：" + guide.label
            }
            return CompositionPlan(
                guides = activeGuides,
                suggestedPoint = null,
                hint = noSubjectHint,
                placementScore = 0f,
            )
        }

        // 有主体：用头部位置（人像看眼睛）或躯干中心判断落位
        val px = if (scene == SmartScene.PORTRAIT) subject.headX else subject.centerX
        val py = if (scene == SmartScene.PORTRAIT) subject.headY else subject.centerY
        val nearest = nearestThirdsPoint(px, py)
        val dist = distanceToNearestThirdsPoint(px, py)
        // 0.28（画面正中）≈ 0 分，0.06 以内 ≈ 满分，线性映射
        val score = ((0.28f - dist) / 0.22f).coerceIn(0f, 1f)

        val hint = when {
            scene == SmartScene.PORTRAIT && abs(subject.shoulderTiltDeg) > 4f ->
                "肩线倾斜 ${abs(subject.shoulderTiltDeg).toInt()}°，人像可扶正或刻意倾斜别扭"
            dist <= 0.06f -> "主体已落在三分点上，保持"
            dist <= 0.12f -> "主体接近三分点，微调一步即可"
            else -> directionHint(px to py, nearest) + if (scene == SmartScene.PORTRAIT) "，眼睛对齐上三分线" else ""
        }

        return CompositionPlan(
            guides = activeGuides,
            suggestedPoint = nearest,
            hint = hint,
            placementScore = score,
        )
    }
}

/** 构图辅助模式（持久化到偏好设置）。 */
enum class CompositionAssistMode(val label: String, val hint: String) {
    OFF("关闭", "不显示任何构图辅助线"),
    SINGLE("单网格", "只显示你选的一种网格"),
    MULTI("全网格", "三分/螺旋/对角/十字同时显示"),
    SMART("智能构图", "按场景与主体位置自动选线并提示落点"),
}

/** 一份构图计划（绘制层消费）。 */
data class CompositionPlan(
    /** 需要绘制的辅助线集合（空 = 不画）。 */
    val guides: List<CompositionGuideType>,
    /** 建议主体落点（归一化坐标）；null 表示本计划不给落点提示。 */
    val suggestedPoint: Pair<Float, Float>?,
    /** 给用户的一句话提示（空 = 不提示）。 */
    val hint: String,
    /** 主体落位评分 0..1（1 = 已在三分点上）。 */
    val placementScore: Float,
) {
    val hasSubjectHint: Boolean get() = suggestedPoint != null && hint.isNotBlank()
}
