package com.ophoto.engine.pose

import com.ophoto.engine.scene.SubjectSummary
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * RTMPose-m（SimCC，17 点 COCO）+ YOLOX-tiny 的纯逻辑：letterbox、det 输出解码、
 * SimCC argmax、crop 反变换、17 点 → [SubjectSummary]。全部无 Android 依赖，可 JVM 单测。
 */

internal const val RTM_POSE_W = 192
internal const val RTM_POSE_H = 256
internal const val RTM_SIMCC_X_BINS = 384
internal const val RTM_SIMCC_Y_BINS = 512
internal const val RTM_KEYPOINTS = 17
internal const val RTM_CONFIDENCE_GATE = 0.35f

// COCO-17 索引
private const val K_NOSE = 0
private const val K_L_EAR = 3
private const val K_R_EAR = 4
private const val K_L_SHOULDER = 5
private const val K_R_SHOULDER = 6
private const val K_L_HIP = 11
private const val K_R_HIP = 12
private const val K_L_ANKLE = 15
private const val K_R_ANKLE = 16

internal data class RtmLetterbox(val scale: Float, val width: Int, val height: Int)

/** YOLOX 预处理：等比缩到长边 ≤ size，左上角对齐，余下用 RGB(114) 填充。 */
internal fun rtmLetterbox(srcWidth: Int, srcHeight: Int, size: Int = 416): RtmLetterbox {
    require(srcWidth > 0 && srcHeight > 0 && size > 0)
    val scale = min(size.toFloat() / srcWidth, size.toFloat() / srcHeight)
    return RtmLetterbox(
        scale = scale,
        width = max(1, (srcWidth * scale).toInt()),
        height = max(1, (srcHeight * scale).toInt()),
    )
}

data class RtmDetection(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val score: Float,
)

/**
 * YOLOX end2end 输出：dets [N,5] = x1,y1,x2,y2,score（输入像素坐标），labels [N]。
 * 只留 COCO person(0) 且 score ≥ 阈值，按 score 降序取前 limit 个，坐标 / scale 回原图。
 */
internal fun parseYoloXPersonDetections(
    dets: FloatArray,
    labels: LongArray,
    count: Int,
    scale: Float,
    scoreThreshold: Float = 0.30f,
    limit: Int = 4,
): List<RtmDetection> {
    val safeScale = if (scale > 0f && scale.isFinite()) scale else 1f
    val out = ArrayList<RtmDetection>(min(count, 16))
    for (i in 0 until count) {
        val base = i * 5
        if (base + 4 >= dets.size) break
        if (i >= labels.size || labels[i] != 0L) continue
        val rawScore = dets[base + 4]
        if (!rawScore.isFinite() || rawScore < scoreThreshold) continue
        out += RtmDetection(
            x1 = dets[base] / safeScale,
            y1 = dets[base + 1] / safeScale,
            x2 = dets[base + 2] / safeScale,
            y2 = dets[base + 3] / safeScale,
            score = rawScore,
        )
    }
    return out.sortedByDescending { it.score }.take(limit.coerceAtLeast(0))
}

/**
 * YOLOX raw 输出（NMS 前）：boxes [count,4] = x1,y1,x2,y2（模型输入像素），personScores [count]。
 * 只保留 score ≥ 阈值，按 score 降序做 greedy NMS（IoU > [nmsIoU] 抑制），取前 [limit] 个。
 * 坐标 / [scale] 回原图。与旧 end2end ONNX 输出在阈值 0.30 / IoU 0.65 下等价。
 */
internal fun parseYoloXRawPersonDetections(
    boxes: FloatArray,
    personScores: FloatArray,
    count: Int,
    scale: Float,
    scoreThreshold: Float = 0.30f,
    limit: Int = 4,
    nmsIoU: Float = 0.65f,
): List<RtmDetection> {
    val safeScale = if (scale > 0f && scale.isFinite()) scale else 1f
    val safeCount = min(count, min(personScores.size, boxes.size / 4)).coerceAtLeast(0)
    val keepLimit = limit.coerceAtLeast(0)
    if (safeCount == 0 || keepLimit == 0) return emptyList()

    val candidates = IntArray(safeCount)
    var n = 0
    for (i in 0 until safeCount) {
        val score = personScores[i]
        if (score.isFinite() && score >= scoreThreshold) candidates[n++] = i
    }
    if (n == 0) return emptyList()

    val ranked = candidates.copyOf(n).sortedByDescending { personScores[it] }
    val picked = ArrayList<RtmDetection>(keepLimit)
    val pickedIdx = ArrayList<Int>(keepLimit)
    for (i in ranked) {
        val base = i * 4
        val x1 = boxes[base]
        val y1 = boxes[base + 1]
        val x2 = boxes[base + 2]
        val y2 = boxes[base + 3]
        if (!(x1.isFinite() && y1.isFinite() && x2.isFinite() && y2.isFinite())) continue
        if (x2 <= x1 || y2 <= y1) continue
        var suppressed = false
        // greedy NMS against already selected anchors (anchors are in model-input pixels)
        for (k in pickedIdx.indices) {
            val j = pickedIdx[k]
            val jb = j * 4
            val ix1 = max(x1, boxes[jb])
            val iy1 = max(y1, boxes[jb + 1])
            val ix2 = min(x2, boxes[jb + 2])
            val iy2 = min(y2, boxes[jb + 3])
            val inter = max(0f, ix2 - ix1) * max(0f, iy2 - iy1)
            val areaA = (x2 - x1) * (y2 - y1)
            val areaB = (boxes[jb + 2] - boxes[jb]) * (boxes[jb + 3] - boxes[jb + 1])
            val union = areaA + areaB - inter
            if (union > 0f && inter / union > nmsIoU) {
                suppressed = true
                break
            }
        }
        if (suppressed) continue
        picked += RtmDetection(
            x1 = x1 / safeScale,
            y1 = y1 / safeScale,
            x2 = x2 / safeScale,
            y2 = y2 / safeScale,
            score = personScores[i],
        )
        pickedIdx += i
        if (picked.size >= keepLimit) break
    }
    return picked
}

internal data class RtmCrop(val cx: Float, val cy: Float, val w: Float, val h: Float)

/** bbox_xyxy2cs(padding=1.25) + top_down_affine 的 4:3 外扩，得到 192×256 的输入裁切。 */
internal fun rtmCropFor(
    det: RtmDetection,
    padding: Float = 1.25f,
    aspect: Float = RTM_POSE_W.toFloat() / RTM_POSE_H.toFloat(),
): RtmCrop {
    val cx = (det.x1 + det.x2) * 0.5f
    val cy = (det.y1 + det.y2) * 0.5f
    val bw = (det.x2 - det.x1) * padding
    val bh = (det.y2 - det.y1) * padding
    return if (bw > bh * aspect) {
        RtmCrop(cx, cy, bw, bw / aspect)
    } else {
        RtmCrop(cx, cy, bh * aspect, bh)
    }
}

/** 17 点姿态；坐标为模型输入空间像素（decode 后）或归一化空间，由调用方约定。 */
class Pose17(
    val xs: FloatArray,
    val ys: FloatArray,
    val scores: FloatArray,
) {
    init {
        require(xs.size == RTM_KEYPOINTS && ys.size == RTM_KEYPOINTS && scores.size == RTM_KEYPOINTS)
    }
}

/** SimCC 解码：对每个关键点在 384/512 的 1D 响应上取 argmax，再 /2 回到 192×256 的像素空间。 */
internal fun decodeSimcc17(
    simccX: FloatArray,
    simccY: FloatArray,
    xBins: Int = RTM_SIMCC_X_BINS,
    yBins: Int = RTM_SIMCC_Y_BINS,
): Pose17 {
    require(simccX.size >= RTM_KEYPOINTS * xBins)
    require(simccY.size >= RTM_KEYPOINTS * yBins)
    val xs = FloatArray(RTM_KEYPOINTS)
    val ys = FloatArray(RTM_KEYPOINTS)
    val scores = FloatArray(RTM_KEYPOINTS)
    for (k in 0 until RTM_KEYPOINTS) {
        val xBase = k * xBins
        val yBase = k * yBins
        var bestXi = 0
        var bestYi = 0
        var bestXv = Float.NEGATIVE_INFINITY
        var bestYv = Float.NEGATIVE_INFINITY
        for (i in 0 until xBins) {
            val v = simccX[xBase + i]
            if (v > bestXv) {
                bestXv = v
                bestXi = i
            }
        }
        for (i in 0 until yBins) {
            val v = simccY[yBase + i]
            if (v > bestYv) {
                bestYv = v
                bestYi = i
            }
        }
        xs[k] = bestXi / 2f
        ys[k] = bestYi / 2f
        val score = 0.5f * (bestXv + bestYv)
        scores[k] = if (score.isFinite()) score else 0f
    }
    return Pose17(xs, ys, scores)
}

/**
 * 把 SimCC 的裁切空间坐标映回原图并归一化到 0..1：
 * keypoints / model_input_size * crop_scale + center - crop_scale / 2。
 */
internal fun mapSimccToNormalized(
    decoded: Pose17,
    crop: RtmCrop,
    imageWidth: Int,
    imageHeight: Int,
): Pose17 {
    val xs = FloatArray(RTM_KEYPOINTS)
    val ys = FloatArray(RTM_KEYPOINTS)
    for (k in 0 until RTM_KEYPOINTS) {
        xs[k] = (decoded.xs[k] / RTM_POSE_W * crop.w + crop.cx - crop.w * 0.5f) / imageWidth
        ys[k] = (decoded.ys[k] / RTM_POSE_H * crop.h + crop.cy - crop.h * 0.5f) / imageHeight
    }
    return Pose17(xs, ys, decoded.scores.copyOf())
}

/**
 * 17 点 COCO → SubjectSummary，语义对齐 MediaPipe 的 summarize()：
 *  - 躯干中心 = 肩/胯（score ≥ 0.35 优先）均值；头 = 鼻 + 双耳均值
 *  - 肩宽 = 双肩归一化欧氏距离；身高占比 = 脚踝最高点 − 头顶上方 0.07
 *  - 肩倾角 = atan2(右肩−左肩)，归一到 −90..90
 *  - confidence = 17 点 score 均值（低于 0.35 视为没检出）
 */
internal fun summarizeCoco17Normalized(pose: Pose17): SubjectSummary? {
    val xs = pose.xs
    val ys = pose.ys
    val sc = pose.scores

    var scoreSum = 0f
    var scoreCount = 0
    for (k in 0 until RTM_KEYPOINTS) {
        if (sc[k].isFinite()) {
            scoreSum += sc[k]
            scoreCount++
        }
    }
    if (scoreCount == 0) return null
    val confidence = scoreSum / scoreCount
    if (confidence < RTM_CONFIDENCE_GATE) return null

    fun nx(k: Int): Float = if (xs[k].isFinite()) xs[k].coerceIn(0f, 1f) else 0.5f
    fun ny(k: Int): Float = if (ys[k].isFinite()) ys[k].coerceIn(0f, 1f) else 0.5f

    val torsoIdx = listOf(K_L_SHOULDER, K_R_SHOULDER, K_L_HIP, K_R_HIP)
    val visibleTorso = torsoIdx.filter { sc[it] >= 0.35f }
    val torso = visibleTorso.ifEmpty { torsoIdx }
    var centerX = 0f
    var centerY = 0f
    for (k in torso) {
        centerX += nx(k)
        centerY += ny(k)
    }
    centerX /= torso.size
    centerY /= torso.size

    val headIdx = listOf(K_NOSE, K_L_EAR, K_R_EAR)
    var headX = 0f
    var headY = 0f
    for (k in headIdx) {
        headX += nx(k)
        headY += ny(k)
    }
    headX /= headIdx.size
    headY /= headIdx.size

    val shoulderWidth = hypot(nx(K_L_SHOULDER) - nx(K_R_SHOULDER), ny(K_L_SHOULDER) - ny(K_R_SHOULDER))

    val topY = headIdx.minOf { ny(it) }
    val bottomY = minOf(ny(K_L_ANKLE), ny(K_R_ANKLE))
    val heightNorm = (bottomY - (topY - 0.07f)).coerceIn(0f, 1f)

    var tiltDeg = Math.toDegrees(
        atan2(
            (ny(K_R_SHOULDER) - ny(K_L_SHOULDER)).toDouble(),
            (nx(K_R_SHOULDER) - nx(K_L_SHOULDER)).toDouble(),
        ),
    ).toFloat()
    if (tiltDeg > 90f) tiltDeg -= 180f else if (tiltDeg < -90f) tiltDeg += 180f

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
