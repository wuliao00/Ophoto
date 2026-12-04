package com.ophoto.engine.pose

/**
 * 姿势教练 · PoseCoach
 *
 * 把对齐后的模板与真人的骨骼逐关节比较，给出「像不像」的分数和一句具体的纠正提示。
 * 这一层是纯几何，不含任何界面逻辑，可在 JVM 上完整测试。
 *
 * 约定：
 * - 模板与真人的关节都以「屏幕方向」命名：LEFT_* 指画面左侧，RIGHT_* 指画面右侧。
 *   模特正面、背面、前摄镜像时解剖学左右会互换，由调用方按肩线倾斜方向选择
 *   是否镜像模板（[PoseFitter.shouldMirror]），这里只管逐关节比较。
 * - 提示里的方向也是屏幕方向，摄影师照着屏幕就能指导模特。
 *
 * 评分思路：
 * - 误差以「肩宽」为单位归一化，人离镜头远近不影响同一姿势的得分。
 * - 肩膀用来做对齐，不参与打分；模板没标注的关节不要求。
 * - 去掉误差最大的那一部分再求平均，一只手没对上不会让整体不及格。
 *
 * 阈值是按几何推算的起始值，需在真机上按实际检测抖动微调。
 */
object PoseCoach {

    /** 单个关节误差超过这个肩宽倍数，就值得单独提醒。 */
    const val JOINT_TOLERANCE: Float = 0.40f

    /** 达标分数（0..1）。 */
    const val MATCH_THRESHOLD: Float = 0.72f

    /**
     * 达标的第二个条件：任何一个关节的误差都不能超过这个肩宽倍数。
     *
     * 只看平均分是不够的——全身 12 个关节里只有一只手放错了 1.2 个肩宽（约 25 cm），
     * 平均下来误差很小，分数照样过线，教练却会对着一只明显放错的手说「很好」。
     * 所以达标 = 平均分过线 **且** 没有哪个部位错得离谱。
     */
    const val MATCH_MAX_JOINT_ERROR: Float = 1.0f

    /** 至少比较这么多关节，结论才算数。 */
    const val MIN_COMPARED_JOINTS: Int = 3

    /** 一句提示最多包含几个纠正点（清晰：一次只说最要紧的事）。 */
    const val MAX_HINTS: Int = 2

    /** 至少有这么多关节才做离群判断。 */
    const val OUTLIER_MIN_SAMPLE: Int = 5

    /** 最大误差超过其余中位数的这么多倍，才算离群（检测抖动）。 */
    const val OUTLIER_RATIO: Float = 3.0f

    /** 其余关节的中位误差至少这么大（单位：肩宽），才认为画面存在普遍抖动、允许剔除离群点。 */
    const val OUTLIER_FLOOR: Float = 0.08f

    /** 单个关节的比较结果。 */
    data class JointDelta(
        val joint: Joint,
        /** 归一化误差（单位：肩宽）。 */
        val error: Float,
        /** 真人这个关节需要朝哪个方向移动才能对上模板（画面坐标，y 向下）。 */
        val moveX: Float,
        val moveY: Float,
    )

    /** 一次比较的结论。 */
    data class Verdict(
        /** 0..1，越高越贴合。 */
        val score: Float,
        /** 是否达标；只有参与比较的关节数足够时才可能为 true。 */
        val matched: Boolean,
        /** 最需要纠正的关节，按误差从大到小。 */
        val deltas: List<JointDelta>,
        /** 给模特的一句人话提示；贴合时为 null。 */
        val hint: String?,
        /** 参与比较的关节数。 */
        val comparedCount: Int,
        /** 参与比较的关节数是否足够。 */
        val confident: Boolean,
    )

    /**
     * @param template 姿势模板（需带关节标注）。
     * @param fit 已算好的对齐。
     * @param body 真人骨骼。
     */
    fun judge(template: PoseTemplate, fit: PoseFit, body: BodyPose): Verdict {
        val unit = body.shoulderWidth
        if (unit <= 0f) return Verdict(0f, false, emptyList(), "请离镜头近一点", 0, false)
        if (template.joints.isEmpty()) {
            return Verdict(0f, false, emptyList(), null, 0, false)
        }

        val errors = mutableListOf<Float>()
        val deltas = mutableListOf<JointDelta>()
        template.joints.forEach { (joint, targetInTemplate) ->
            // 肩膀用于对齐，不参与打分
            if (joint == Joint.LEFT_SHOULDER || joint == Joint.RIGHT_SHOULDER) return@forEach
            val actual = body.joint(joint) ?: return@forEach
            val target = fit.map(targetInTemplate)
            val dx = target.x - actual.x
            val dy = target.y - actual.y
            val err = BodyPose.distance(0f, 0f, dx, dy) / unit
            errors += err
            if (err > JOINT_TOLERANCE) deltas += JointDelta(joint, err, dx, dy)
        }

        val compared = errors.size
        val confident = compared >= MIN_COMPARED_JOINTS
        if (compared == 0) {
            // 模板需要的关节一个都看不见：只能给取景建议
            return Verdict(0f, false, emptyList(), "请让模特的肩膀和手臂进入画面", 0, false)
        }

        val meanError = robustMean(errors)

        val score = (1f / (1f + meanError * 1.6f)).coerceIn(0f, 1f)
        // 平均分过线还不够：不能有哪个部位错得离谱（见 MATCH_MAX_JOINT_ERROR）
        val worstJointError = errors.max()
        val matched = confident && score >= MATCH_THRESHOLD && worstJointError <= MATCH_MAX_JOINT_ERROR
        val ordered = deltas.sortedByDescending { it.error }
        val hint = when {
            matched -> null
            !confident -> "再往后退一点，让全身进入画面"
            ordered.isEmpty() -> "就差一点点了，保持住"
            else -> composeHint(ordered)
        }
        return Verdict(score, matched, ordered, hint, compared, confident)
    }

    /**
     * 稳健平均：至多剔除一个「检测抖动」造成的离群关节。
     *
     * 判定离群需要同时满足：
     * 1. 其余关节本身也有可见误差（中位数 ≥ [OUTLIER_FLOOR]）——说明画面存在普遍抖动；
     * 2. 最差的那个远超其余（> 中位数 × [OUTLIER_RATIO]）。
     *
     * 条件 1 是关键：如果其它关节都几乎完美对上，那唯一的偏差就不是抖动，
     * 而是模特确实把那只手 / 脚放错了，必须计入分数并给出提示。
     *
     * 不做「一律去掉最大的 20%」——那会让一只明显放错的手被当成噪声忽略。
     */
    private fun robustMean(errors: List<Float>): Float {
        if (errors.size < OUTLIER_MIN_SAMPLE) return errors.average().toFloat()
        val sorted = errors.sorted()
        val worst = sorted.last()
        val rest = sorted.dropLast(1)
        val median = rest[rest.size / 2]
        val noisyFrame = median >= OUTLIER_FLOOR
        val isOutlier = noisyFrame && worst > median * OUTLIER_RATIO
        return if (isOutlier) rest.average().toFloat() else errors.average().toFloat()
    }

    /** 取景建议：不看姿势，只看人在画面里的位置是否合理。 */
    fun framingAdvice(body: BodyPose): String? {
        val shoulders = body.shoulderCenter ?: return null
        val nose = body.nose
        if (nose != null) {
            if (nose.y < 0.07f) return "头顶太贴边了，镜头稍微往后退"
            if (nose.y > 0.55f) return "头顶留白太多，镜头靠近一点"
        }
        val offCenter = kotlin.math.abs(shoulders.x - 0.5f)
        if (offCenter < 0.07f) return "人物在正中，移到三分线更生动"
        return null
    }

    /** 把误差翻译成人话，方向一律用屏幕方向。 */
    private fun composeHint(deltas: List<JointDelta>): String {
        val order = listOf(
            Joint.NOSE, Joint.LEFT_HIP, Joint.RIGHT_HIP,
            Joint.LEFT_WRIST, Joint.RIGHT_WRIST,
            Joint.LEFT_ELBOW, Joint.RIGHT_ELBOW,
            Joint.LEFT_KNEE, Joint.RIGHT_KNEE,
            Joint.LEFT_ANKLE, Joint.RIGHT_ANKLE,
        )
        val parts = mutableListOf<String>()
        for (j in order) {
            if (parts.size >= MAX_HINTS) break
            val d = deltas.firstOrNull { it.joint == j } ?: continue
            val text = movementPhrase(j, d.moveX, d.moveY) ?: continue
            parts += text
        }
        return if (parts.isEmpty()) "照着轮廓再调整一下" else parts.joinToString("，")
    }

    /**
     * 把「关节该往哪移」说成一句人话。dx、dy 是归一化画面坐标上的位移量，直接比较大小。
     * 左右与上下都明显时只说主导方向，避免「向右上」这种拗口的词。
     */
    private fun movementPhrase(joint: Joint, dx: Float, dy: Float): String? {
        val name = when (joint) {
            Joint.NOSE -> "头"
            Joint.LEFT_HIP, Joint.RIGHT_HIP -> "胯"
            Joint.LEFT_WRIST, Joint.RIGHT_WRIST -> "手"
            Joint.LEFT_ELBOW, Joint.RIGHT_ELBOW -> "手肘"
            Joint.LEFT_KNEE, Joint.RIGHT_KNEE -> "膝盖"
            Joint.LEFT_ANKLE, Joint.RIGHT_ANKLE -> "脚"
            else -> return null
        }
        val horizontal = kotlin.math.abs(dx)
        val vertical = kotlin.math.abs(dy)
        val mostlyDiagonal = horizontal < vertical * 1.5f && vertical < horizontal * 1.5f
        // 主方向：横竖位移哪个大就是哪个；程度按主方向的位移量分档。
        // 中文也算 Kotlin 标识符字符，写成 "$name往…" 会被解析成变量 name往，所以用 ${} 明确边界。
        val direction: String
        val dominant: Float
        if (horizontal >= vertical) {
            direction = if (dx > 0f) "右" else "左"
            dominant = horizontal
        } else {
            direction = if (dy > 0f) "下" else "上"
            dominant = vertical
        }
        // 斜向且横竖接近时，两个方向都在动，把程度说轻一点
        val degree = if (mostlyDiagonal) soften(degree(dominant)) else degree(dominant)
        return "${name}往${direction}${degree}"
    }

    private fun degree(amount: Float): String = when {
        amount > 0.25f -> "移一大步"
        amount > 0.12f -> "移一点"
        else -> "微微移"
    }

    private fun soften(degree: String): String = when (degree) {
        "移一大步" -> "移一点"
        else -> "微微移"
    }

    /** 左右互换；镜像模板时关节标签随之对调。 */
    fun swap(j: Joint): Joint = when (j) {
        Joint.LEFT_EYE -> Joint.RIGHT_EYE
        Joint.RIGHT_EYE -> Joint.LEFT_EYE
        Joint.LEFT_EAR -> Joint.RIGHT_EAR
        Joint.RIGHT_EAR -> Joint.LEFT_EAR
        Joint.LEFT_SHOULDER -> Joint.RIGHT_SHOULDER
        Joint.RIGHT_SHOULDER -> Joint.LEFT_SHOULDER
        Joint.LEFT_ELBOW -> Joint.RIGHT_ELBOW
        Joint.RIGHT_ELBOW -> Joint.LEFT_ELBOW
        Joint.LEFT_WRIST -> Joint.RIGHT_WRIST
        Joint.RIGHT_WRIST -> Joint.LEFT_WRIST
        Joint.LEFT_HIP -> Joint.RIGHT_HIP
        Joint.RIGHT_HIP -> Joint.LEFT_HIP
        Joint.LEFT_KNEE -> Joint.RIGHT_KNEE
        Joint.RIGHT_KNEE -> Joint.LEFT_KNEE
        Joint.LEFT_ANKLE -> Joint.RIGHT_ANKLE
        Joint.RIGHT_ANKLE -> Joint.LEFT_ANKLE
        else -> j
    }
}
