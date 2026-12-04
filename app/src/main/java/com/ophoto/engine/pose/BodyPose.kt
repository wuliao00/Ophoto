package com.ophoto.engine.pose

/**
 * 人体骨骼 · BodyPose
 *
 * 姿势引导的「真人」一侧：把姿态检测模型输出的关键点收拢成一组关节，
 * 供 [PoseFitter] 把模板套到真人身上，再由 [PoseCoach] 比较两者给出纠正提示。
 *
 * 设计约束：
 * - 纯 Kotlin、无 Android 依赖，坐标全部归一化到取景画面（x、y ∈ 0..1，原点左上）。
 * - 只保留构图与摆姿真正用得到的关节，检测后端可以替换而引导逻辑不受影响。
 */
enum class Joint {
    NOSE,
    LEFT_EYE,
    RIGHT_EYE,
    LEFT_EAR,
    RIGHT_EAR,
    LEFT_SHOULDER,
    RIGHT_SHOULDER,
    LEFT_ELBOW,
    RIGHT_ELBOW,
    LEFT_WRIST,
    RIGHT_WRIST,
    LEFT_HIP,
    RIGHT_HIP,
    LEFT_KNEE,
    RIGHT_KNEE,
    LEFT_ANKLE,
    RIGHT_ANKLE,
}

/** 一个被看见的关节：归一化坐标 + 可见度（0..1）。 */
data class JointPoint(val x: Float, val y: Float, val visibility: Float = 1f)

/** 画面里检测到的一个人。 */
data class BodyPose(
    val joints: Map<Joint, JointPoint>,
) {
    /** 取一个足够可见的关节；看不见返回 null，调用方必须处理「半身入镜」。 */
    fun joint(j: Joint, minVisibility: Float = VISIBILITY_THRESHOLD): JointPoint? =
        joints[j]?.takeIf { it.visibility >= minVisibility }

    val leftShoulder: JointPoint? get() = joint(Joint.LEFT_SHOULDER)
    val rightShoulder: JointPoint? get() = joint(Joint.RIGHT_SHOULDER)
    val leftHip: JointPoint? get() = joint(Joint.LEFT_HIP)
    val rightHip: JointPoint? get() = joint(Joint.RIGHT_HIP)
    val nose: JointPoint? get() = joint(Joint.NOSE)

    /** 肩线中点，上半身定位基准；双肩都看不见时为 null。 */
    val shoulderCenter: PosePoint?
        get() {
            val l = leftShoulder ?: return null
            val r = rightShoulder ?: return null
            return PosePoint((l.x + r.x) / 2f, (l.y + r.y) / 2f)
        }

    /** 髋线中点；任一髋看不见时为 null。 */
    val hipCenter: PosePoint?
        get() {
            val l = leftHip ?: return null
            val r = rightHip ?: return null
            return PosePoint((l.x + r.x) / 2f, (l.y + r.y) / 2f)
        }

    /** 肩宽（归一化画面单位）。 */
    val shoulderWidth: Float
        get() {
            val l = leftShoulder ?: return 0f
            val r = rightShoulder ?: return 0f
            return distance(l.x, l.y, r.x, r.y)
        }

    /** 髋宽（归一化画面单位）。 */
    val hipWidth: Float
        get() {
            val l = leftHip ?: return 0f
            val r = rightHip ?: return 0f
            return distance(l.x, l.y, r.x, r.y)
        }

    /** 躯干是否完整可见（双肩 + 双髋）。 */
    val hasTorso: Boolean
        get() = leftShoulder != null && rightShoulder != null && leftHip != null && rightHip != null

    /** 至少看得见上半身（双肩）。 */
    val hasUpperBody: Boolean
        get() = leftShoulder != null && rightShoulder != null

    companion object {
        const val VISIBILITY_THRESHOLD: Float = 0.5f

        fun distance(ax: Float, ay: Float, bx: Float, by: Float): Float =
            kotlin.math.hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
    }
}

/**
 * 骨骼对齐 · PoseFit
 *
 * 把「设计画框里的姿势模板」变换到「真人所在的位置与大小」，让蒙版套在模特身上，
 * 而不是孤零零地贴在画面正中——这是蒙版从「示意图」变成「引导」的关键一步。
 *
 * 对齐只用上半身：肩线中点定位置、肩宽定缩放、肩线倾角定旋转。
 * 不用下肢做基准，因为半身照、坐姿、被前景挡住时腿经常看不见。
 */
data class PoseFit(
    /** 模板坐标 → 画面坐标的缩放。 */
    val scale: Float,
    /** 模板坐标 → 画面坐标的旋转（弧度）。 */
    val rotation: Float,
    /** 模板的肩线中点被搬到画面上的位置。 */
    val anchor: PosePoint,
    /** 模板肩线中点在设计画框里的位置。 */
    val templateAnchor: PosePoint,
    /** 对齐可信度；躯干完整时 1.0，只有上半身时 0.7。 */
    val confidence: Float,
) {
    /** 把模板里的一个点搬到画面坐标。 */
    fun map(p: PosePoint): PosePoint {
        val dx = p.x - templateAnchor.x
        val dy = p.y - templateAnchor.y
        val cos = kotlin.math.cos(rotation.toDouble()).toFloat()
        val sin = kotlin.math.sin(rotation.toDouble()).toFloat()
        return PosePoint(
            x = anchor.x + (dx * cos - dy * sin) * scale,
            y = anchor.y + (dx * sin + dy * cos) * scale,
        )
    }
}

object PoseFitter {

    /** 肩宽太小（人太远）或太大（人贴脸）时对齐不可靠，直接放弃。 */
    const val MIN_SHOULDER_WIDTH: Float = 0.035f
    const val MAX_SHOULDER_WIDTH: Float = 0.95f

    /**
     * 用真人的上半身把模板对齐到画面。
     *
     * 只做刚体对齐：肩线中点定位置、肩宽定缩放、肩线角度定旋转
     * （旋转角 = 真人肩线角度 − 模板肩线角度）。
     *
     * 左右镜像不在这里做。[PoseFit.map] 只平移、缩放、旋转，不会把模板上下颠倒；
     * 模特转身或前摄镜像时需要的左右互换，由调用方用
     * [PoseGuide.template] 的 mirror 参数在模板层面完成，再用 [shouldMirror] 判断。
     *
     * @param template 姿势模板（需带关节标注）。
     * @param body 画面里检测到的人。
     * @return 对齐结果；真人肩宽不合理、看不见双肩或模板没有肩标注时返回 null
     *   （此时应退回居中静态显示）。
     */
    fun fit(template: PoseTemplate, body: BodyPose): PoseFit? {
        val tLeft = template.joints[Joint.LEFT_SHOULDER] ?: return null
        val tRight = template.joints[Joint.RIGHT_SHOULDER] ?: return null
        val bLeft = body.leftShoulder ?: return null
        val bRight = body.rightShoulder ?: return null
        val width = BodyPose.distance(bLeft.x, bLeft.y, bRight.x, bRight.y)
        if (width < MIN_SHOULDER_WIDTH || width > MAX_SHOULDER_WIDTH) return null

        val templateSpan = BodyPose.distance(tLeft.x, tLeft.y, tRight.x, tRight.y)
        if (templateSpan < 1e-4f) return null

        val bodyAngle = angleOf(bRight.x - bLeft.x, bRight.y - bLeft.y)
        val templateAngle = angleOf(tRight.x - tLeft.x, tRight.y - tLeft.y)

        return PoseFit(
            scale = (width / templateSpan).coerceIn(0.25f, 8f),
            rotation = bodyAngle - templateAngle,
            anchor = PosePoint((bLeft.x + bRight.x) / 2f, (bLeft.y + bRight.y) / 2f),
            templateAnchor = PosePoint((tLeft.x + tRight.x) / 2f, (tLeft.y + tRight.y) / 2f),
            confidence = if (body.hasTorso) 1f else 0.7f,
        )
    }

    /**
     * 模板是否需要左右镜像才能贴合真人：肩线倾斜方向相反时需要。
     * 肩线接近水平时（两端高差不到肩宽的 12%）看不出方向，沿用 [current] 不反复翻转。
     */
    fun shouldMirror(template: PoseTemplate, body: BodyPose, current: Boolean): Boolean {
        val bLeft = body.leftShoulder ?: return current
        val bRight = body.rightShoulder ?: return current
        val tLeft = template.joints[Joint.LEFT_SHOULDER] ?: return current
        val tRight = template.joints[Joint.RIGHT_SHOULDER] ?: return current
        val bodySpan = BodyPose.distance(bLeft.x, bLeft.y, bRight.x, bRight.y)
        val templateSpan = BodyPose.distance(tLeft.x, tLeft.y, tRight.x, tRight.y)
        if (bodySpan < 1e-4f || templateSpan < 1e-4f) return current
        // 高差不足肩宽的 12% 视为水平，方向不可信
        if (kotlin.math.abs(bRight.y - bLeft.y) < bodySpan * 0.12f) return current
        if (kotlin.math.abs(tRight.y - tLeft.y) < templateSpan * 0.12f) return current
        val bodyRightLower = bRight.y >= bLeft.y
        // 模板镜像后左右对调，「镜像后的右肩」就是现在的左肩
        val templateRightLowerAfterMirror = tLeft.y >= tRight.y
        return bodyRightLower == templateRightLowerAfterMirror
    }

    private fun angleOf(dx: Float, dy: Float): Float =
        kotlin.math.atan2(dy.toDouble(), dx.toDouble()).toFloat()
}
