package com.ophoto.engine.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import com.ophoto.BuildConfig
import com.ophoto.data.local.PoseEngine
import com.ophoto.engine.scene.SubjectSummary

/**
 * RTMPose-m + YOLOX-tiny 的 ncnn 端侧实现（v2.3.0）。
 *
 * 与 ONNX Runtime 版使用同一套预处理 / 解码（[RtmpPoseMath]）与 [SubjectSummary] 语义：
 * 416 letterbox → YOLOX raw（NMS 在 Kotlin 做，ncnn 无 TopK/NMS 层）→ 4:3 裁切 → RTMPose SimCC。
 * 加速：优先 Vulkan（ncnn GPU），不可用或加载失败自动退回 CPU。
 */
class NcnnPoseEstimator(
    context: Context,
    preferVulkan: Boolean = false,
    threads: Int = DEFAULT_THREADS,
) : PoseEstimator {

    override val engine: PoseEngine get() = PoseEngine.RTMPOSE_M

    @Volatile
    override var delegateName: String = "none"
        private set

    private val appContext: Context = context.applicationContext
    private var handle: Long = 0L

    /** 最近一次初始化的耗时（含加载两个 ncnn 模型）。 */
    @Volatile
    var lastInitMs: Long = 0L
        private set

    /** 最近一次 estimate 的耗时（detector + 最多 4 个 pose 候选）。 */
    @Volatile
    var lastEstimateMs: Long = 0L
        private set

    /** 最近一次 estimate 中最佳候选的归一化 17 点姿态（调试 / 真机验证用）。 */
    @Volatile
    var lastBestPose: Pose17? = null
        private set

    /** 本轮检测器最高 person 分（阈值过滤前，调试用）。 */
    @Volatile
    var lastDetTopScore: Float = 0f
        private set

    /** 本轮通过阈值 + NMS 的候选框。 */
    @Volatile
    var lastDetections: List<RtmDetection> = emptyList()
        private set

    /** 最终摘要对应的检测框。 */
    @Volatile
    var lastBestDet: RtmDetection? = null
        private set

    /**
     * nativeCreate 返回的调试信息：
     * 0 请求 Vulkan / 1 实际 Vulkan / 2 GPU 数 / 3..6 最终 load rc /
     * 7 可用 / 8 尝试 Vulkan / 9 Vulkan 加载成功 / 10 线程数 / 11..14 Vulkan 尝试的 load rc。
     */
    val initInfo: IntArray

    private val detPixels = IntArray(RTM_DET_SIZE * RTM_DET_SIZE)
    // Focus stem 之后：12 通道 × 208 × 208（总元素数与 3×416×416 相同）
    private val detInputData = FloatArray(RTM_DET_FOCUS_CHANNELS * RTM_DET_FOCUS_SIZE * RTM_DET_FOCUS_SIZE)
    private val detBoxOut = FloatArray(RTM_DET_ANCHORS * 4)
    private val detScoreOut = FloatArray(RTM_DET_ANCHORS)
    private val detMeta = IntArray(16)

    private val posePixels = IntArray(RTM_POSE_W * RTM_POSE_H)
    private val poseInputData = FloatArray(3 * RTM_POSE_W * RTM_POSE_H)
    private val poseXOut = FloatArray(RTM_KEYPOINTS * RTM_SIMCC_X_BINS)
    private val poseYOut = FloatArray(RTM_KEYPOINTS * RTM_SIMCC_Y_BINS)
    private val poseMeta = IntArray(16)

    private val poseMatrix = Matrix()
    private val posePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var detCanvasBitmap: Bitmap? = null
    private var poseCanvasBitmap: Bitmap? = null

    init {
        val started = SystemClock.elapsedRealtime()
        val info = IntArray(16)
        handle = runCatching {
            NcnnPoseNative.nativeCreate(appContext.assets, preferVulkan, threads, info)
        }.getOrDefault(0L)
        initInfo = info
        lastInitMs = SystemClock.elapsedRealtime() - started
        delegateName = when {
            handle == 0L -> "none"
            info[1] == 1 -> "NCNN-VULKAN"
            else -> "NCNN-CPU"
        }
        log("init ${lastInitMs}ms delegate=$delegateName info=${info.joinToString(",")}")
    }

    override val isReady: Boolean
        get() = handle != 0L

    @Synchronized
    override fun estimate(bitmap: Bitmap): SubjectSummary? {
        if (handle == 0L) return null
        if (bitmap.width < 8 || bitmap.height < 8) return null
        return runCatching { estimateInternal(bitmap) }
            .onFailure { log("infer failed: ${it.javaClass.simpleName}: ${it.message}") }
            .getOrNull()
    }

    private fun estimateInternal(bitmap: Bitmap): SubjectSummary? {
        val started = SystemClock.elapsedRealtime()
        val detections = detect(bitmap)
        var best: SubjectSummary? = null
        var bestPose: Pose17? = null
        var bestDet: RtmDetection? = null
        for (det in detections) {
            val crop = rtmCropFor(det)
            val decoded = poseFor(bitmap, crop) ?: continue
            val normalized = mapSimccToNormalized(decoded, crop, bitmap.width, bitmap.height)
            val summary = summarizeCoco17Normalized(normalized) ?: continue
            if (best == null || summary.confidence > best.confidence) {
                best = summary
                bestPose = normalized
                bestDet = det
            }
        }
        lastBestPose = bestPose
        lastBestDet = bestDet
        lastEstimateMs = SystemClock.elapsedRealtime() - started
        log(
            "dets=${detections.size} best=${best?.let { "%.2f".format(it.confidence) } ?: "-"} " +
                "ms=$lastEstimateMs frame=${bitmap.width}x${bitmap.height} " +
                "detMeta=${detMeta.take(13).joinToString(",")} poseMeta=${poseMeta.take(13).joinToString(",")}",
        )
        return best
    }

    /** 416×416 letterbox → YOLOX raw（boxes [3549,4] + person 分数 [3549]）→ Kotlin NMS。 */
    private fun detect(bitmap: Bitmap): List<RtmDetection> {
        lastDetTopScore = 0f
        lastDetections = emptyList()
        if (handle == 0L) return emptyList()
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

        // YOLOX Focus：Reshape[1,3,208,2,208,2] → Transpose[0,5,3,1,2,4] → Reshape[1,12,208,208]。
        // 原图 (h=2*hc+hf, w=2*wc+wf, c) → 输出通道 (wf*2+hf)*3+c，空间位置 (hc,wc)。
        // 即：p00→0..2，p10（hf=1,wf=0）→3..5，p01（hf=0,wf=1）→6..8，p11→9..11。
        val plane = RTM_DET_FOCUS_SIZE * RTM_DET_FOCUS_SIZE
        for (hc in 0 until RTM_DET_FOCUS_SIZE) {
            val rowTop = hc * 2 * RTM_DET_SIZE
            val rowBottom = rowTop + RTM_DET_SIZE
            for (wc in 0 until RTM_DET_FOCUS_SIZE) {
                val p00 = detPixels[rowTop + wc * 2]
                val p01 = detPixels[rowTop + wc * 2 + 1]
                val p10 = detPixels[rowBottom + wc * 2]
                val p11 = detPixels[rowBottom + wc * 2 + 1]
                val o = hc * RTM_DET_FOCUS_SIZE + wc
                detInputData[o] = (p00 and 0xFF).toFloat()
                detInputData[plane + o] = ((p00 ushr 8) and 0xFF).toFloat()
                detInputData[2 * plane + o] = ((p00 ushr 16) and 0xFF).toFloat()
                detInputData[3 * plane + o] = (p10 and 0xFF).toFloat()
                detInputData[4 * plane + o] = ((p10 ushr 8) and 0xFF).toFloat()
                detInputData[5 * plane + o] = ((p10 ushr 16) and 0xFF).toFloat()
                detInputData[6 * plane + o] = (p01 and 0xFF).toFloat()
                detInputData[7 * plane + o] = ((p01 ushr 8) and 0xFF).toFloat()
                detInputData[8 * plane + o] = ((p01 ushr 16) and 0xFF).toFloat()
                detInputData[9 * plane + o] = (p11 and 0xFF).toFloat()
                detInputData[10 * plane + o] = ((p11 ushr 8) and 0xFF).toFloat()
                detInputData[11 * plane + o] = ((p11 ushr 16) and 0xFF).toFloat()
            }
        }

        val ok = NcnnPoseNative.nativeDetect(handle, detInputData, detBoxOut, detScoreOut, detMeta)
        if (!ok) {
            log("detect failed meta=${detMeta.take(13).joinToString(",")}")
            return emptyList()
        }
        val boxesTotal = detMeta[0]
        val scoresTotal = detMeta[5]
        // ncnn 的 1D Mat 可能按对齐后的 cstep 计算 total（3549 → 3552），有效数量取 boxes 行数。
        val count = minOf(scoresTotal, boxesTotal / 4)
        if (count <= 0 || boxesTotal < count * 4) {
            log("unexpected det totals boxes=$boxesTotal scores=$scoresTotal")
            return emptyList()
        }
        lastDetTopScore = (0 until count).maxOfOrNull { detScoreOut[it] } ?: 0f
        // ncnn 期望 w=4（每 anchor 4 个坐标连续）；若被表示为 [4,3549] 则转置。
        val boxes: FloatArray = when {
            detMeta[2] == 4 -> detBoxOut
            detMeta[2] == count && detMeta[3] == 4 -> {
                val transposed = FloatArray(count * 4)
                for (i in 0 until count) {
                    transposed[i * 4] = detBoxOut[i]
                    transposed[i * 4 + 1] = detBoxOut[count + i]
                    transposed[i * 4 + 2] = detBoxOut[2 * count + i]
                    transposed[i * 4 + 3] = detBoxOut[3 * count + i]
                }
                transposed
            }
            else -> {
                log("unexpected det layout meta=${detMeta.take(13).joinToString(",")}")
                return emptyList()
            }
        }
        val parsed = parseYoloXRawPersonDetections(
            boxes = boxes,
            personScores = detScoreOut,
            count = count,
            scale = lb.scale,
            scoreThreshold = RTM_DET_SCORE_THRESHOLD,
            limit = RTM_MAX_POSE_CANDIDATES,
            nmsIoU = RTM_NMS_IOU,
        )
        lastDetections = parsed
        return parsed
    }

    /** 4:3 外扩裁切 → 192×256 归一化 → RTMPose SimCC 输出。 */
    private fun poseFor(bitmap: Bitmap, crop: RtmCrop): Pose17? {
        if (handle == 0L) return null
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

        val ok = NcnnPoseNative.nativePose(handle, poseInputData, poseXOut, poseYOut, poseMeta)
        if (!ok) {
            log("pose failed meta=${poseMeta.take(13).joinToString(",")}")
            return null
        }
        val simccX = canonicalSimcc(poseXOut, poseMeta, 0, RTM_KEYPOINTS, RTM_SIMCC_X_BINS) ?: return null
        val simccY = canonicalSimcc(poseYOut, poseMeta, 5, RTM_KEYPOINTS, RTM_SIMCC_Y_BINS) ?: return null
        return decodeSimcc17(simccX, simccY)
    }

    /**
     * ncnn Mat 的 [keypoints, bins] 可能是 w=bins 的二维 / c=keypoints 的三维（均已是逐关键点连续），
     * 也可能是转置后的 w=keypoints。统一整理成 [keypoints * bins]。
     */
    private fun canonicalSimcc(raw: FloatArray, meta: IntArray, offset: Int, keypoints: Int, bins: Int): FloatArray? {
        val total = meta[offset]
        if (total < keypoints * bins) return null
        val dims = meta[offset + 1]
        val w = meta[offset + 2]
        val h = meta[offset + 3]
        val c = meta[offset + 4]
        val expected = keypoints * bins
        val dst = FloatArray(expected)
        val canonical = (w == bins && h == keypoints) ||
            (dims == 3 && w == bins && h == 1 && c == keypoints)
        if (canonical) {
            System.arraycopy(raw, 0, dst, 0, expected)
            return dst
        }
        if (w == keypoints && h == bins) {
            for (k in 0 until keypoints) {
                for (j in 0 until bins) {
                    dst[k * bins + j] = raw[j * keypoints + k]
                }
            }
            return dst
        }
        log("unexpected simcc layout meta=${meta.sliceArray(offset until offset + 5).joinToString(",")}")
        return null
    }

    override fun close() {
        if (handle != 0L) {
            runCatching { NcnnPoseNative.nativeDestroy(handle) }
            handle = 0L
        }
        delegateName = "none"
    }

    private fun log(message: String) {
        com.ophoto.core.log.SafeLogger.info("PoseEstimator", "NCNN: $message")
        if (BuildConfig.DEBUG) {
            runCatching { Log.i("OphotoPose", "NCNN $message") }
        }
    }

    companion object {
        const val DET_PARAM_ASSET = "ai/yolox_tiny_person_416_focus.ncnn.param"
        const val DET_MODEL_ASSET = "ai/yolox_tiny_person_416_focus.ncnn.bin"
        const val POSE_PARAM_ASSET = "ai/rtmpose_m_body7_256x192.ncnn.param"
        const val POSE_MODEL_ASSET = "ai/rtmpose_m_body7_256x192.ncnn.bin"
        const val RTM_DET_SIZE = 416
        const val RTM_DET_FOCUS_SIZE = 208
        const val RTM_DET_FOCUS_CHANNELS = 12
        const val RTM_DET_ANCHORS = 3549
        // 14 图负例最高分仅 0.105；fp16 检测器在真机重采样下 street 的 0.34 会略降，降到 0.25 留余量。
        const val RTM_DET_SCORE_THRESHOLD = 0.25f
        const val RTM_MAX_POSE_CANDIDATES = 4
        const val RTM_NMS_IOU = 0.65f
        const val DEFAULT_THREADS = 2

        // rtmlib RTMPose 的 mean/std（按 cv2 BGR 顺序施加，与 ONNX Runtime 版一致）
        private val RTM_MEAN_BGR = floatArrayOf(123.675f, 116.28f, 103.53f)
        private val RTM_STD_BGR = floatArrayOf(58.395f, 57.12f, 57.375f)
    }
}
