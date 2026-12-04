package com.ophoto.engine.pose

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult

/**
 * 一帧进去、一个 [BodyPose] 出来的检测器。
 *
 * 抽成接口只为一件事件：[PoseCoachController] 的循环、去抖与空闲逻辑是并发状态机，
 * 需要在 JVM 里用假实现单测，而真正的 MediaPipe 检测器持着原生对象，无法在单测里构造。
 */
interface PoseFrameDetector : AutoCloseable {
    /** 检测一帧；没检测到人或帧不可用返回 null。必须在后台线程调用。 */
    fun detect(frame: Bitmap?, timestampMs: Long, mirrored: Boolean = false): BodyPose?
}

/**
 * 姿态检测 · PoseLandmarkDetector
 *
 * 整个应用里唯一直接接触 MediaPipe 的地方。输入一张取景帧，输出画面里的 [BodyPose]。
 *
 * 为什么用 VIDEO 模式而不是 LIVE_STREAM：
 * 现有的取景链路是「主线程取一帧位图 → 后台处理」，VIDEO 模式的 [detect] 是同步调用，
 * 结果直接返回，可以原样嵌进这条链路，不需要再开 ImageAnalysis 用例——
 * 而多开一个用例会和厂商 HDR 扩展争抢相机流。
 *
 * 线程：[detect] 是阻塞调用，必须在后台线程调用；实例本身用锁保护，可被单个后台协程复用。
 * 任何一步失败都只返回 null，由调用方退回静态蒙版，绝不让引导功能影响取景。
 */
class PoseLandmarkDetector private constructor(
    private val landmarker: PoseLandmarker,
) : PoseFrameDetector {

    private val lock = Any()
    private var lastTimestampMs: Long = 0L
    private var closed = false

    /**
     * 检测一帧。
     *
     * @param frame 取景帧。MediaPipe 要求 ARGB_8888；其它配置会被拒绝并返回 null。
     * @param timestampMs 帧时间戳，必须单调递增（内部会自动保证不回退）。
     * @param mirrored 帧是否需要在 x 方向翻转后才与屏幕一致。
     *   取帧走 PreviewView.getBitmap() 或 GL 回读时，拿到的已经是「屏幕所见」
     *   （前摄镜像已经画进去了），此时传 false。
     * @return 画面里最显眼的人；没检测到、或帧不可用时返回 null。
     */
    override fun detect(frame: Bitmap?, timestampMs: Long, mirrored: Boolean): BodyPose? {
        if (frame == null || frame.isRecycled || frame.width <= 0 || frame.height <= 0) return null
        if (frame.config != Bitmap.Config.ARGB_8888) {
            SafeLog.w("unsupported bitmap config ${frame.config}")
            return null
        }
        synchronized(lock) {
            if (closed) return null
            return runCatching {
                val ts = if (timestampMs > lastTimestampMs) timestampMs else lastTimestampMs + 1L
                lastTimestampMs = ts
                val image: MPImage = BitmapImageBuilder(frame).build()
                val result: PoseLandmarkerResult = landmarker.detectForVideo(image, ts)
                val landmarks = result.landmarks()
                if (landmarks.isEmpty()) return@runCatching null
                // 0.10.29 的 visibility() 返回 Optional<Float>（后来版本才改成基本类型），这里显式取值
                fun NormalizedLandmark.visibilityOrZero(): Float = visibility().orElse(0f)
                // 只引导一个人：取肩线中点最靠近画面中心的那个
                val best = landmarks
                    .map { lm -> lm.map { floatArrayOf(it.x(), it.y(), it.visibilityOrZero()) } }
                    .minByOrNull { pts -> centerDistance(pts) }
                    ?: return@runCatching null
                LandmarkMapper.toBodyPose(
                    landmarks = best,
                    frameWidth = frame.width,
                    frameHeight = frame.height,
                    mirrored = mirrored,
                )
            }.onFailure { SafeLog.w("detect failed: ${it.javaClass.simpleName}") }
                .getOrNull()
        }
    }

    /** 这组关键点的肩线中点离画面中心多远（归一化）；没有肩膀的组排最后。 */
    private fun centerDistance(pts: List<FloatArray>): Float {
        val l = pts.getOrNull(LandmarkMapper.MODEL_INDEX.getValue(Joint.LEFT_SHOULDER)) ?: return Float.MAX_VALUE
        val r = pts.getOrNull(LandmarkMapper.MODEL_INDEX.getValue(Joint.RIGHT_SHOULDER)) ?: return Float.MAX_VALUE
        if (l[2] < BodyPose.VISIBILITY_THRESHOLD || r[2] < BodyPose.VISIBILITY_THRESHOLD) return Float.MAX_VALUE
        val cx = (l[0] + r[0]) / 2f
        val cy = (l[1] + r[1]) / 2f
        return BodyPose.distance(cx, cy, 0.5f, 0.5f)
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            runCatching { landmarker.close() }
        }
    }

    companion object {
        /** 打包在 assets 里的模型（Pose Landmarker lite，float16，约 5.5 MB）。 */
        const val MODEL_ASSET: String = "pose_landmarker_lite.task"

        /**
         * 创建检测器。首次调用会加载模型（约几百毫秒），必须在后台线程调用。
         * 模型加载失败或设备不支持时返回 null，调用方据此禁用贴合式引导。
         */
        fun create(context: Context): PoseLandmarkDetector? = runCatching {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET)
                .build()
            val options = PoseLandmarker.PoseLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumPoses(2)
                .setMinPoseDetectionConfidence(0.5f)
                .setMinPosePresenceConfidence(0.5f)
                .setMinTrackingConfidence(0.5f)
                .build()
            PoseLandmarkDetector(PoseLandmarker.createFromOptions(context, options))
        }.onFailure { SafeLog.w("create failed: ${it.javaClass.simpleName}") }
            .getOrNull()
    }

    /** 模型是否打包在安装包里（用于设置页显示功能是否可用）。 */
    fun modelAvailable(context: Context): Boolean =
        runCatching { context.assets.open(MODEL_ASSET).use { it.read() >= 0 } }.getOrDefault(false)
}

private object SafeLog {
    fun w(message: String) {
        // 只记异常类型，不记画面内容
        Log.w("PoseLandmarkDetector", message)
    }
}
