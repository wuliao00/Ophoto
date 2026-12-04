package com.ophoto.engine.pose

/**
 * 关键点映射 · LandmarkMapper
 *
 * 把姿态检测模型输出的关键点，换算成取景画面上的 [BodyPose]。
 *
 * 纯 Kotlin、无 Android 依赖，坐标换算可以完整单测——这是整条链路里最容易出错的一步：
 * - 模型的归一化坐标以「送进模型的那张图」为基准，不是以屏幕为基准。
 * - 前摄预览在屏幕上是镜像显示的，而取到的帧本身没有镜像，所以 x 需要翻转。
 * - 画面有旋转时，x、y 需要按旋转角度换算。
 */
object LandmarkMapper {

    /** 我们用到的关键点在模型输出里的索引（MediaPipe Pose Landmarker，33 点）。 */
    val MODEL_INDEX: Map<Joint, Int> = mapOf(
        Joint.NOSE to 0,
        Joint.LEFT_EYE to 2,
        Joint.RIGHT_EYE to 5,
        Joint.LEFT_EAR to 7,
        Joint.RIGHT_EAR to 8,
        Joint.LEFT_SHOULDER to 11,
        Joint.RIGHT_SHOULDER to 12,
        Joint.LEFT_ELBOW to 13,
        Joint.RIGHT_ELBOW to 14,
        Joint.LEFT_WRIST to 15,
        Joint.RIGHT_WRIST to 16,
        Joint.LEFT_HIP to 23,
        Joint.RIGHT_HIP to 24,
        Joint.LEFT_KNEE to 25,
        Joint.RIGHT_KNEE to 26,
        Joint.LEFT_ANKLE to 27,
        Joint.RIGHT_ANKLE to 28,
    )

    /**
     * 模型输入图相对屏幕预览的旋转。
     *
     * 含义：把模型输入图**顺时针旋转 [degrees] 度**之后，方向与屏幕上的预览一致。
     * 取景帧通常已经摆正（ROTATION_0）；设备横持且帧跟着传感器方向时才需要其它值。
     */
    enum class FrameRotation(val degrees: Int) {
        ROTATION_0(0),
        ROTATION_90(90),
        ROTATION_180(180),
        ROTATION_270(270),
    }

    /**
     * 把模型输出的一组关键点换算成画面上的 [BodyPose]。
     *
     * 坐标基准：送进模型的那张图就是 `PreviewView.getBitmap()` 的返回值，它已经应用了
     * PreviewView 的裁剪、缩放、旋转与前摄镜像，所以位图上的归一化坐标**就是屏幕预览区域的
     * 归一化坐标**，不需要再翻转 x。
     *
     * 左右对应：模型报告的是**解剖学**左右。模特面对镜头时，其解剖学左肩出现在画面右侧；
     * 而模板与 [BodyPose] 的约定是屏幕方向（LEFT_* 在画面左侧）。两者相反，
     * 所以面对镜头的场景 [swapSides] 应为 true；背对镜头（背影）时不换。
     *
     * @param landmarks 模型输出的关键点，每项是 [x, y, visibility]（x、y ∈ 0..1，以模型输入图为基准）。
     * @param frameWidth 送进模型的图的宽；[frameHeight] 为高。
     * @param rotation 模型输入图相对屏幕的旋转。
     * @param mirrored 位图是否需要在 x 方向翻转后才与屏幕一致（仅当取帧路径没有沿用
     *   PreviewView 的镜像变换时才需要，例如某些 GPU 回读路径）。
     * @param swapSides 是否把解剖学左右换成屏幕左右。
     */
    fun toBodyPose(
        landmarks: List<FloatArray>,
        frameWidth: Int,
        frameHeight: Int,
        rotation: FrameRotation = FrameRotation.ROTATION_0,
        mirrored: Boolean = false,
        swapSides: Boolean = true,
    ): BodyPose? {
        if (landmarks.isEmpty() || frameWidth <= 0 || frameHeight <= 0) return null
        val joints = LinkedHashMap<Joint, JointPoint>()
        MODEL_INDEX.forEach { (joint, index) ->
            val lm = landmarks.getOrNull(index) ?: return@forEach
            if (lm.size < 2) return@forEach
            val visibility = if (lm.size >= 3) lm[2].coerceIn(0f, 1f) else 1f
            val rotated = rotate(lm[0], lm[1], rotation)
            val x = if (mirrored) 1f - rotated.first else rotated.first
            val mappedJoint = if (swapSides) PoseCoach.swap(joint) else joint
            joints[mappedJoint] = JointPoint(x.coerceIn(0f, 1f), rotated.second.coerceIn(0f, 1f), visibility)
        }
        if (joints.isEmpty()) return null
        return BodyPose(joints)
    }

    /**
     * 把输入图上的归一化点换到屏幕坐标。
     *
     * [rotation] 表示「输入图顺时针转 degrees 度后与屏幕方向一致」。点在归一化的单位方框里
     * 随图一起转，转完后 x、y 仍落在 0..1：
     * - 顺时针 90°：(x, y) → (1 − y, x)
     * - 180°：(x, y) → (1 − x, 1 − y)
     * - 顺时针 270°（即逆时针 90°）：(x, y) → (y, 1 − x)
     */
    private fun rotate(x: Float, y: Float, rotation: FrameRotation): Pair<Float, Float> = when (rotation) {
        FrameRotation.ROTATION_0 -> x to y
        FrameRotation.ROTATION_90 -> (1f - y) to x
        FrameRotation.ROTATION_180 -> (1f - x) to (1f - y)
        FrameRotation.ROTATION_270 -> y to (1f - x)
    }

    /** 关键点是否足够可信，值得画出来。 */
    fun isUsable(body: BodyPose): Boolean = body.hasUpperBody && body.shoulderWidth >= PoseFitter.MIN_SHOULDER_WIDTH
}
