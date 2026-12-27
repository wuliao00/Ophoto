package com.ophoto.engine.pose

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.ophoto.core.log.SafeLogger
import com.ophoto.engine.scene.SubjectSummary
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * 端侧姿态模型适配器 · MediaPipe Tasks Vision Pose Landmarker（Lite/Full/Heavy）
 *
 * 模型文件 `assets/ai/pose_landmarker_*.task`（Google 官方 BlazePose GHUM
 * float16 捆绑包，Apache-2.0，见同目录 MODEL_NOTICE.txt），完全离线运行：
 * 不联网、不上传任何画面。三档同一套 API、同一套 33 点索引，只换文件。
 *
 * 档位与回退：按 [PoseModelTier.fallbackChain] 依次尝试（默认 Heavy，
 * 缺文件自动回退 Full → Lite，已内置的 Lite 永远兜底）；每档先试 GPU
 * delegate，失败再退 CPU。`activeTier` 记录实际命中的档位供诊断。
 *
 * 职责边界：只把一帧 Bitmap 变成 [SubjectSummary]（主体中心/头/肩宽/身高占比），
 * 距离估计、构图落位、焦段建议都在上层纯逻辑（FocalAdvisor / CompositionAssist）里。
 * 时序平滑（OneEuro）内置：[estimate] 返回平滑后摘要，原始骨架在 [lastSkeleton]。
 *
 * 鲁棒性：构造失败（模型缺失/设备不支持）或推理异常一律返回 null 并吞掉，
 * 绝不让端侧模型拖垮相机主流程——上层会自动退回到「仅场景信号」的顾问模式。
 */
class PoseLandmarkerEstimator(
    context: Context,
    val tier: PoseModelTier = PoseModelTier.HEAVY,
    val smoothingEnabled: Boolean = true,
    private val useGpuDelegate: Boolean = true,
) {

    private var landmarker: PoseLandmarker? = null
    private var lastTimestampMs: Long = 0L
    private val smoother = SubjectSmoother()

    /** 实际命中的模型档位（null 表示未就绪）。 */
    var activeTier: PoseModelTier? = null
        private set

    /** 最近一帧的原始骨架（33 点归一化，供 PoseMatcher 做模板匹配）。 */
    var lastSkeleton: PoseSkeleton? = null
        private set

    init {
        val appContext = context.applicationContext
        // 先看 assets 里实际有哪些模型文件：没打包的档位直接跳过，
        // 省掉一轮「文件不存在」异常（Heavy/Full 由 tools/download_pose_model.sh 拉取）
        val bundled = runCatching { context.assets.list(ASSET_DIR)?.toSet() ?: emptySet() }
            .getOrDefault(emptySet())
        for (candidate in tier.fallbackChain()) {
            val fileName = candidate.assetPath.substringAfterLast('/')
            if (bundled.isNotEmpty() && fileName !in bundled) {
                SafeLogger.info("PoseEstimator", "skip tier=${candidate.name}: $fileName not bundled")
                continue
            }
            val created = createLandmarker(appContext, candidate.assetPath)
            if (created != null) {
                landmarker = created
                activeTier = candidate
                SafeLogger.info("PoseEstimator", "active tier=${candidate.name} (requested=${tier.name})")
                break
            }
        }
        if (landmarker == null) {
            SafeLogger.warn("PoseEstimator", "model init failed for all tiers (requested=${tier.name})")
        }
    }

    private fun createLandmarker(context: Context, assetPath: String): PoseLandmarker? {
        // 先试 GPU delegate（旗舰机跑 Heavy 余量充足），失败退 CPU
        val delegates = if (useGpuDelegate) listOf(Delegate.GPU, Delegate.CPU) else listOf(Delegate.CPU)
        for (delegate in delegates) {
            val created = runCatching {
                val baseOptions = BaseOptions.builder()
                    .setModelAssetPath(assetPath)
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
                SafeLogger.warn(
                    "PoseEstimator",
                    "init failed tier=$assetPath delegate=$delegate: ${it.javaClass.simpleName}",
                )
            }.getOrNull()
            if (created != null) return created
        }
        return null
    }

    /** 模型是否成功加载。 */
    val isReady: Boolean get() = landmarker != null

    /**
     * 对一帧已摆正（所见即所得方向）的 Bitmap 做姿态推理。
     * 调用方应先把 Bitmap 缩到宽 ≤ 320px 再传入，控制单帧耗时。
     * 检测不到主体、模型未就绪、任何异常 → 返回 null。
     * 返回值为 OneEuro 平滑后摘要（关闭平滑时为原始值）。
     */
    @Synchronized
    fun estimate(bitmap: Bitmap): SubjectSummary? {
        val detector = landmarker ?: return null
        val raw = runCatching {
            val image = BitmapImageBuilder(bitmap).build()
            val nowMs = System.nanoTime() / 1_000_000L
            val timestampMs = if (nowMs > lastTimestampMs) nowMs else lastTimestampMs + 1
            lastTimestampMs = timestampMs
            val result = detector.detectForVideo(image, timestampMs)
            val landmarks = result.landmarks().firstOrNull()
            if (landmarks == null || landmarks.size < 33) {
                lastSkeleton = null
                null
            } else {
                lastSkeleton = toSkeleton(landmarks)
                summarize(landmarks)
            }
        }.onFailure {
            lastSkeleton = null
            SafeLogger.warn("PoseEstimator", "infer failed: ${it.javaClass.simpleName}")
        }.getOrNull()
        if (!smoothingEnabled) return raw
        // 漏检也喂 null：平滑器按轮次衰减（默认 3 轮后返回 null），而不是无限沿用旧帧
        return smoother.update(raw, lastTimestampMs)
    }

    fun close() {
        runCatching { landmarker?.close() }
        landmarker = null
        smoother.reset()
        lastSkeleton = null
    }

    companion object {
        /** 模型所在 assets 目录（同名文件由 PoseModelTier.assetPath 指定）。 */
        private const val ASSET_DIR = "ai"

        /** Lite 资产路径（历史常量，保留供兼容；新代码用 [PoseModelTier.assetPath]）。 */
        const val MODEL_ASSET_PATH = "ai/pose_landmarker_lite.task"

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

        private fun toSkeleton(
            landmarks: List<com.google.mediapipe.tasks.components.containers.NormalizedLandmark>,
        ): PoseSkeleton = PoseSkeleton(
            points = landmarks.map { lm ->
                val x = lm.x(); val y = lm.y()
                val v = lm.visibility().orElse(0f)
                PosePoint2D(x, y, visible = x in 0f..1f && y in 0f..1f && v >= 0.3f)
            },
            source = PoseSkeletonSource.BLAZEPOSE_33,
        )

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
            // 只有鼻子、没有肩胯（例如最近的特写）时用鼻子当锚点，避免空列表求均值得到 NaN
            val torsoPoints = listOfNotNull(ls, rs, lh, rh).filter { it.third >= 0.35f }
                .ifEmpty { listOfNotNull(ls, rs, lh, rh) }
                .ifEmpty { listOfNotNull(nose) }
            if (torsoPoints.isEmpty()) return null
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
