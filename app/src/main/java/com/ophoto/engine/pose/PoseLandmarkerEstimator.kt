package com.ophoto.engine.pose

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.ophoto.data.local.PoseEngine
import com.ophoto.engine.scene.SubjectSummary
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * 端侧姿态模型适配器 · MediaPipe Tasks Vision Pose Landmarker（Heavy）
 *
 * 模型文件 `assets/ai/pose_landmarker_heavy.task`（Google 官方 BlazePose GHUM
 * float16 捆绑包，30,664,242 字节，Apache-2.0，见同目录 MODEL_NOTICE.txt）。
 * v2.1.0 由 lite 升级到 heavy：同一个 PoseLandmarker API、同一套 33 点索引，
 * 上层汇总逻辑零改动。首次优先请求 GPU delegate，拒绝该委托的设备自动退回 CPU。
 * 完全离线运行：不联网、不上传任何画面。
 *
 * 职责边界：只把一帧 Bitmap 变成 [SubjectSummary]（主体中心/头/肩宽/身高占比），
 * 距离估计、构图落位、焦段建议都在上层纯逻辑（FocalAdvisor / CompositionAssist）里。
 *
 * 鲁棒性：构造失败（模型缺失/设备不支持）或推理异常一律返回 null 并吞掉，
 * 绝不让端侧模型拖垮相机主流程——上层会自动退回到「仅场景信号」的顾问模式。
 */
class PoseLandmarkerEstimator(context: Context) : PoseEstimator {

    override val engine: PoseEngine get() = PoseEngine.MEDIAPIPE_HEAVY

    private val appContext: Context = context.applicationContext
    private var landmarker: PoseLandmarker? = null
    private var lastTimestampMs: Long = 0L

    /** 实际加载成功的委托：GPU / CPU / none（没加载出模型）。 */
    @Volatile
    override var delegateName: String = "none"
        private set

    init {
        landmarker = createLandmarker(appContext, Delegate.GPU)?.also { delegateName = "GPU" }
            ?: createLandmarker(appContext, Delegate.CPU)?.also { delegateName = "CPU" }
        if (landmarker == null) {
            com.ophoto.core.log.SafeLogger.warn("PoseEstimator", "model init failed (GPU+CPU)")
        } else {
            com.ophoto.core.log.SafeLogger.info("PoseEstimator", "pose $MODEL_ASSET_PATH ready · delegate=$delegateName")
        }
    }

    private fun createLandmarker(context: Context, delegate: Delegate): PoseLandmarker? = runCatching {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath(MODEL_ASSET_PATH)
            .setDelegate(delegate)
            .build()
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(1)
            .setMinPoseDetectionConfidence(0.4f)
            .setMinPosePresenceConfidence(0.4f)
            .setMinTrackingConfidence(0.4f)
            .build()
        PoseLandmarker.createFromOptions(context, options)
    }.onFailure {
        com.ophoto.core.log.SafeLogger.warn("PoseEstimator", "init ${delegate.name} failed: ${it.javaClass.simpleName}")
    }.getOrNull()

    /** 模型是否成功加载。 */
    override val isReady: Boolean get() = landmarker != null

    /**
     * 对一帧已摆正（所见即所得方向）的 Bitmap 做姿态推理。
     * 调用方应先把 Bitmap 缩到宽 ≤ 320px 再传入，控制单帧耗时。
     * 检测不到主体、模型未就绪、任何异常 → 返回 null。
     */
    @Synchronized
    override fun estimate(bitmap: Bitmap): SubjectSummary? {
        val detector = landmarker ?: return null
        val outcome = runCatching {
            val image = BitmapImageBuilder(bitmap).build()
            val nowMs = System.nanoTime() / 1_000_000L
            val timestampMs = if (nowMs > lastTimestampMs) nowMs else lastTimestampMs + 1
            lastTimestampMs = timestampMs
            val result = detector.detectForVideo(image, timestampMs)
            val landmarks = result.landmarks().firstOrNull() ?: return null
            if (landmarks.size < 33) return null
            summarize(landmarks)
        }
        outcome.exceptionOrNull()?.let { error ->
            com.ophoto.core.log.SafeLogger.warn("PoseEstimator", "infer failed: ${error.javaClass.simpleName}")
            if (delegateName == "GPU") {
                // 初始化成功但首帧推理失败（委托不支持该图流）：退出 GPU，改用 CPU 再试一次。
                com.ophoto.core.log.SafeLogger.warn("PoseEstimator", "GPU infer failed → falling back to CPU")
                switchToCpu()
                return estimate(bitmap)
            }
            return null
        }
        return outcome.getOrNull()
    }

    private fun switchToCpu() {
        runCatching { landmarker?.close() }
        landmarker = null
        delegateName = "none"
        landmarker = createLandmarker(appContext, Delegate.CPU)?.also { delegateName = "CPU" }
    }

    override fun close() {
        runCatching { landmarker?.close() }
        landmarker = null
        delegateName = "none"
    }

    companion object {
        const val MODEL_ASSET_PATH = "ai/pose_landmarker_heavy.task"

        // BlazePose 33 点索引
        private const val NOSE = 0
        private const val LEFT_EAR = 7
        private const val RIGHT_EAR = 8
        private const val LEFT_SHOULDER = 11
        private const val RIGHT_SHOULDER = 12
        private const val LEFT_HIP = 23
        private const val RIGHT_HIP = 24
        private const val LEFT_ANKLE = 27
        private const val RIGHT_ANKLE = 28
        private const val LEFT_HEEL = 29
        private const val RIGHT_HEEL = 30

        private fun summarize(
            landmarks: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>,
        ): SubjectSummary? {
            fun pt(index: Int): Triple<Float, Float, Float>? {
                val lm = landmarks.getOrNull(index) ?: return null
                val x = lm.x(); val y = lm.y(); val v = lm.visibility().orElse(0f)
                if (x !in 0f..1f || y !in 0f..1f) return null
                return Triple(x, y, v)
            }

            val nose = pt(NOSE)
            val ls = pt(LEFT_SHOULDER)
            val rs = pt(RIGHT_SHOULDER)
            val lh = pt(LEFT_HIP)
            val rh = pt(RIGHT_HIP)
            if (nose == null && ls == null && rs == null) return null

            // 躯干中心：肩+胯的可用点均值
            val torsoPoints = listOfNotNull(ls, rs, lh, rh).filter { it.third >= 0.35f }
                .ifEmpty { listOfNotNull(ls, rs, lh, rh) }
            if (torsoPoints.isEmpty() && nose == null) return null
            val centerX = torsoPoints.map { it.first }.average().toFloat()
            val centerY = torsoPoints.map { it.second }.average().toFloat()

            // 头部：鼻子 + 双耳的可用点均值
            val headPoints = listOfNotNull(nose, pt(LEFT_EAR), pt(RIGHT_EAR))
            val headX = if (headPoints.isNotEmpty()) headPoints.map { it.first }.average().toFloat() else centerX
            val headY = if (headPoints.isNotEmpty()) headPoints.map { it.second }.average().toFloat() else centerY

            // 肩宽：双肩欧氏距离（肩倾斜时依然成立）；单肩可用时退化为 0 交给高度信号
            val shoulderWidth = if (ls != null && rs != null) {
                hypot(ls.first - rs.first, ls.second - rs.second)
            } else 0f

            // 身高占比：最高点（头顶近似 = 头部最高可见点）到最低脚部点的纵向跨度
            val topY = headPoints.minOfOrNull { it.second } ?: centerY
            val footPoints = listOfNotNull(pt(LEFT_ANKLE), pt(RIGHT_ANKLE), pt(LEFT_HEEL), pt(RIGHT_HEEL))
            val heightNorm = footPoints.minOfOrNull { it.second }
                ?.let { bottomY -> (bottomY - (topY - 0.07f)).coerceIn(0f, 1f) }
                ?: 0f

            // 肩线倾斜角（归一化到 -90..90）
            val tiltDeg = if (ls != null && rs != null) {
                var deg = Math.toDegrees(atan2((rs.second - ls.second).toDouble(), (rs.first - ls.first).toDouble())).toFloat()
                if (deg > 90f) deg -= 180f else if (deg < -90f) deg += 180f
                deg
            } else 0f

            val visPoints = listOfNotNull(nose, ls, rs).map { it.third }
            val confidence = if (visPoints.isNotEmpty()) visPoints.average().toFloat() else 0f
            if (confidence < 0.3f) return null

            return SubjectSummary(
                centerX = centerX.coerceIn(0f, 1f),
                centerY = centerY.coerceIn(0f, 1f),
                headX = headX.coerceIn(0f, 1f),
                headY = headY.coerceIn(0f, 1f),
                shoulderWidthNorm = shoulderWidth.coerceIn(0f, 1f),
                heightNorm = heightNorm,
                confidence = confidence.coerceIn(0f, 1f),
                shoulderTiltDeg = tiltDeg,
            )
        }
    }
}
