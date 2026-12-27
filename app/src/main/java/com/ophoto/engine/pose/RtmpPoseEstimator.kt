package com.ophoto.engine.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.ophoto.BuildConfig
import com.ophoto.data.local.PoseEngine
import com.ophoto.engine.scene.SubjectSummary
import java.nio.FloatBuffer

/**
 * RTMPose-m 端侧姿态（v2.2.0，可选项）。
 *
 * 管线：YOLOX-tiny person（416×416，end2end 输出）→ 4:3 裁切外扩 → RTMPose-m SimCC（192×256，17 点 COCO）
 * → [SubjectSummary]。模型文件见 assets/ai/ 与 MODEL_NOTICE.txt；运行时 ONNX Runtime Android（CPU）。
 *
 * 与 MediaPipe Heavy 共用 [PoseEstimator] 接口与下游的 1€ 滤波，不改变 FocalAdvisor / CompositionAssist。
 * 任一步异常都吞掉返回 null，绝不拖垮相机主流程。
 */
class RtmpPoseEstimator(context: Context) : PoseEstimator {

    override val engine: PoseEngine get() = PoseEngine.RTMPOSE_M

    @Volatile
    override var delegateName: String = "none"
        private set

    private val appContext: Context = context.applicationContext
    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private var detSession: OrtSession? = null
    private var poseSession: OrtSession? = null
    private var detInputName: String = ""
    private var poseInputName: String = ""

    /** 上一次 estimate() 的墙钟耗时（含检测 + 最多 4 个 pose）。 */
    @Volatile
    var lastEstimateMs: Long = 0L
        private set

    private val detPixels = IntArray(RTM_DET_SIZE * RTM_DET_SIZE)
    private val detInputData = FloatArray(3 * RTM_DET_SIZE * RTM_DET_SIZE)
    private val posePixels = IntArray(RTM_POSE_W * RTM_POSE_H)
    private val poseInputData = FloatArray(3 * RTM_POSE_W * RTM_POSE_H)
    private val poseMatrix = Matrix()
    private val posePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var detCanvasBitmap: Bitmap? = null
    private var poseCanvasBitmap: Bitmap? = null

    init {
        val started = SystemClock.elapsedRealtime()
        try {
            detSession = createSession(RTM_DET_ASSET).also { detInputName = it.inputNames.first() }
            poseSession = createSession(RTM_POSE_ASSET).also { poseInputName = it.inputNames.first() }
            delegateName = "ORT-CPU"
            log("ready in ${SystemClock.elapsedRealtime() - started}ms")
        } catch (t: Throwable) {
            log("init failed: ${t.javaClass.simpleName}: ${t.message}")
            close()
        }
    }

    private fun createSession(assetPath: String): OrtSession {
        val bytes = appContext.assets.open(assetPath).use { it.readBytes() }
        val options = OrtSession.SessionOptions()
        try {
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            options.setIntraOpNumThreads(RTM_ORT_THREADS)
            options.setInterOpNumThreads(1)
            return env.createSession(bytes, options)
        } finally {
            runCatching { options.close() }
        }
    }

    override val isReady: Boolean
        get() = detSession != null && poseSession != null

    @Synchronized
    override fun estimate(bitmap: Bitmap): SubjectSummary? {
        if (detSession == null || poseSession == null) return null
        if (bitmap.width < 8 || bitmap.height < 8) return null
        return runCatching { estimateInternal(bitmap) }
            .onFailure { log("infer failed: ${it.javaClass.simpleName}: ${it.message}") }
            .getOrNull()
    }

    private fun estimateInternal(bitmap: Bitmap): SubjectSummary? {
        val started = SystemClock.elapsedRealtime()
        val detections = detect(bitmap)
        var best: SubjectSummary? = null
        for (det in detections) {
            val crop = rtmCropFor(det)
            val decoded = poseFor(bitmap, crop) ?: continue
            val normalized = mapSimccToNormalized(decoded, crop, bitmap.width, bitmap.height)
            val summary = summarizeCoco17Normalized(normalized) ?: continue
            if (best == null || summary.confidence > best.confidence) best = summary
        }
        lastEstimateMs = SystemClock.elapsedRealtime() - started
        log(
            "dets=${detections.size} best=${best?.let { "%.2f".format(it.confidence) } ?: "-"} " +
                "ms=$lastEstimateMs frame=${bitmap.width}x${bitmap.height}",
        )
        return best
    }

    /** 416×416 letterbox → YOLOX-tiny → 高分 person 框（原图坐标）。 */
    private fun detect(bitmap: Bitmap): List<RtmDetection> {
        val session = detSession ?: return emptyList()
        val lb = rtmLetterbox(bitmap.width, bitmap.height, RTM_DET_SIZE)
        val scaled = if (lb.width == bitmap.width && lb.height == bitmap.height) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, lb.width, lb.height, true)
        }
        val canvasBitmap = detCanvasBitmap ?: Bitmap.createBitmap(
            RTM_DET_SIZE, RTM_DET_SIZE, Bitmap.Config.ARGB_8888,
        ).also { detCanvasBitmap = it }
        canvasBitmap.eraseColor(Color.rgb(114, 114, 114))
        Canvas(canvasBitmap).drawBitmap(scaled, 0f, 0f, null)
        if (scaled !== bitmap) scaled.recycle()
        canvasBitmap.getPixels(detPixels, 0, RTM_DET_SIZE, 0, 0, RTM_DET_SIZE, RTM_DET_SIZE)

        val plane = RTM_DET_SIZE * RTM_DET_SIZE
        for (i in 0 until plane) {
            val p = detPixels[i]
            detInputData[i] = (p and 0xFF).toFloat()                  // B（与 rtmlib/cv2 的 BGR 顺序一致）
            detInputData[plane + i] = ((p ushr 8) and 0xFF).toFloat()  // G
            detInputData[2 * plane + i] = ((p ushr 16) and 0xFF).toFloat() // R
        }

        val tensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(detInputData),
            longArrayOf(1, 3, RTM_DET_SIZE.toLong(), RTM_DET_SIZE.toLong()),
        )
        try {
            val result = session.run(mapOf(detInputName to tensor))
            try {
                val detsTensor = result.get(0) as OnnxTensor
                val labelsTensor = result.get(1) as OnnxTensor
                val shape = detsTensor.info.shape
                val count = if (shape.size >= 2) shape[1].toInt() else 0
                if (count <= 0) return emptyList()
                val dets = FloatArray(count * 5)
                detsTensor.floatBuffer.get(dets)
                val labels = LongArray(count)
                labelsTensor.longBuffer.get(labels)
                return parseYoloXPersonDetections(
                    dets = dets,
                    labels = labels,
                    count = count,
                    scale = lb.scale,
                    scoreThreshold = RTM_DET_SCORE_THRESHOLD,
                    limit = RTM_MAX_POSE_CANDIDATES,
                )
            } finally {
                result.close()
            }
        } finally {
            tensor.close()
        }
    }

    /** 对单个 person 框做 4:3 外扩裁切 → 192×256 归一化 → SimCC 解码。 */
    private fun poseFor(bitmap: Bitmap, crop: RtmCrop): Pose17? {
        val session = poseSession ?: return null
        val canvasBitmap = poseCanvasBitmap ?: Bitmap.createBitmap(
            RTM_POSE_W, RTM_POSE_H, Bitmap.Config.ARGB_8888,
        ).also { poseCanvasBitmap = it }
        canvasBitmap.eraseColor(Color.BLACK)
        poseMatrix.reset()
        poseMatrix.setTranslate(-(crop.cx - crop.w * 0.5f), -(crop.cy - crop.h * 0.5f))
        poseMatrix.postScale(RTM_POSE_W / crop.w, RTM_POSE_H / crop.h)
        Canvas(canvasBitmap).drawBitmap(bitmap, poseMatrix, posePaint)
        canvasBitmap.getPixels(posePixels, 0, RTM_POSE_W, 0, 0, RTM_POSE_W, RTM_POSE_H)

        val plane = RTM_POSE_W * RTM_POSE_H
        for (i in 0 until plane) {
            val p = posePixels[i]
            val b = (p and 0xFF).toFloat()
            val g = ((p ushr 8) and 0xFF).toFloat()
            val r = ((p ushr 16) and 0xFF).toFloat()
            poseInputData[i] = (b - RTM_MEAN_BGR[0]) / RTM_STD_BGR[0]
            poseInputData[plane + i] = (g - RTM_MEAN_BGR[1]) / RTM_STD_BGR[1]
            poseInputData[2 * plane + i] = (r - RTM_MEAN_BGR[2]) / RTM_STD_BGR[2]
        }

        val tensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(poseInputData),
            longArrayOf(1, 3, RTM_POSE_H.toLong(), RTM_POSE_W.toLong()),
        )
        try {
            val result = session.run(mapOf(poseInputName to tensor))
            try {
                val simccX = FloatArray(RTM_KEYPOINTS * RTM_SIMCC_X_BINS)
                val simccY = FloatArray(RTM_KEYPOINTS * RTM_SIMCC_Y_BINS)
                (result.get(0) as OnnxTensor).floatBuffer.get(simccX)
                (result.get(1) as OnnxTensor).floatBuffer.get(simccY)
                return decodeSimcc17(simccX, simccY)
            } finally {
                result.close()
            }
        } finally {
            tensor.close()
        }
    }

    override fun close() {
        runCatching { detSession?.close() }
        runCatching { poseSession?.close() }
        detSession = null
        poseSession = null
        delegateName = "none"
    }

    private fun log(message: String) {
        com.ophoto.core.log.SafeLogger.info("PoseEstimator", "RTM: $message")
        if (BuildConfig.DEBUG) {
            runCatching { Log.i("OphotoPose", "RTM $message") }
        }
    }

    companion object {
        const val RTM_DET_ASSET = "ai/yolox_tiny_person_416.onnx"
        const val RTM_POSE_ASSET = "ai/rtmpose_m_body7_256x192.onnx"
        const val RTM_DET_SIZE = 416
        const val RTM_DET_SCORE_THRESHOLD = 0.30f
        const val RTM_MAX_POSE_CANDIDATES = 4
        const val RTM_ORT_THREADS = 2

        // rtmlib RTMPose 的 mean/std（按 cv2 BGR 顺序施加，保持一致）
        private val RTM_MEAN_BGR = floatArrayOf(123.675f, 116.28f, 103.53f)
        private val RTM_STD_BGR = floatArrayOf(58.395f, 57.12f, 57.375f)
    }
}
