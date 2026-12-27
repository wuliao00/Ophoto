package com.ophoto.engine.pose

import com.ophoto.engine.scene.SubjectSummary
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * COCO 17 关键点 + RTMPose 适配层 · CocoKeypoints / RtmpPoseAdapter
 *
 * 路线 B（RTMPose）的纯逻辑部分：ncnn 原生推理（RTMDet 检测 + RTMPose 姿态，
 * SimCC 解码）产出 17 个 COCO 点，本文件把它们翻译成 App 现有的
 * [SubjectSummary]，肩宽推断距离、构图落位、焦段建议全部零改动复用。
 *
 * 与 BlazePose 33 点的对应（见 docs/pose-model-upgrade.md）：
 * - 肩 11/12 → 5/6，髋 23/24 → 11/12，踝 27/28 → 15/16；
 * - COCO 没有脚跟/脚尖/嘴部点：身高改用踝点，头部用鼻子 + 双眼。
 *
 * 纯 Kotlin、无 Android / ncnn 依赖，可 JVM 全测；JNI 侧只负责产出
 * [CocoPoint] 列表（见 docs/pose-model-upgrade.md 的 ncnn 集成清单）。
 */

/** COCO 17 点索引（与 mmpose / rtmlib 一致）。 */
object CocoKeypoints {
    const val NOSE = 0
    const val LEFT_EYE = 1
    const val RIGHT_EYE = 2
    const val LEFT_EAR = 3
    const val RIGHT_EAR = 4
    const val LEFT_SHOULDER = 5
    const val RIGHT_SHOULDER = 6
    const val LEFT_ELBOW = 7
    const val RIGHT_ELBOW = 8
    const val LEFT_WRIST = 9
    const val RIGHT_WRIST = 10
    const val LEFT_HIP = 11
    const val RIGHT_HIP = 12
    const val LEFT_KNEE = 13
    const val RIGHT_KNEE = 14
    const val LEFT_ANKLE = 15
    const val RIGHT_ANKLE = 16
    const val COUNT = 17
}

/** 一个 COCO 关键点（归一化坐标 0..1，相对取景画幅；score 为关键点置信度）。 */
data class CocoPoint(val x: Float, val y: Float, val score: Float = 1f)

/** 骨架来源：决定点数与索引语义，模板匹配时不混用。 */
enum class PoseSkeletonSource(val label: String) {
    BLAZEPOSE_33("BlazePose 33 点"),
    COCO_17("COCO 17 点"),
    RTMW_133("RTMW 133 点（全身）"),
}

/** 归一化骨架点（供姿势模板匹配；坐标已按髋中点/肩宽归一化时见 [SkeletonNormalizer]）。 */
data class PosePoint2D(val x: Float, val y: Float, val visible: Boolean = true)

/** 一帧骨架：点列表 + 来源。点数取决于 [source]，索引语义见各适配器。 */
data class PoseSkeleton(
    val points: List<PosePoint2D>,
    val source: PoseSkeletonSource,
)

/**
 * SimCC 解码：x/y 两个一维分类向量各取 argmax，再按裁剪框尺寸还原坐标。
 * RTMPose 后处理即此而已（参考 zhouweigogogo/RTMPose-NCNN 的纯 C++ 实现）。
 *
 * @param xScores 宽度方向分类分数（长度 = widthBins）。
 * @param yScores 高度方向分类分数（长度 = heightBins）。
 * @param widthBins 宽度分箱数（如 48），@param heightBins 高度分箱数（如 64）。
 * @param cropWidth/Height 裁剪框宽高（像素）；输出为归一化 0..1 坐标。
 */
object SimCcDecoder {
    fun decode(
        xScores: FloatArray,
        yScores: FloatArray,
        cropWidth: Float,
        cropHeight: Float,
    ): Pair<Float, Float> {
        if (xScores.isEmpty() || yScores.isEmpty()) return 0.5f to 0.5f
        val xi = xScores.indices.maxByOrNull { xScores[it] } ?: 0
        val yi = yScores.indices.maxByOrNull { yScores[it] } ?: 0
        // 分箱中心 → 归一化坐标（与 mmpose SimCC 一致：(idx + 0.5) / bins）；
        // 归一化坐标与裁剪尺寸无关，需要像素坐标时用 x * cropWidth / y * cropHeight。
        val x = (xi + 0.5f) / xScores.size
        val y = (yi + 0.5f) / yScores.size
        return x to y
    }
}

/**
 * RTMPose（COCO 17）→ [SubjectSummary] 适配器。
 * 逻辑与 BlazePose 版 [PoseLandmarkerEstimator] 的 summarize 一一对应，
 * 只是索引与头部/脚部定义不同；上层（距离/落位/焦段）无感知。
 */
object RtmpPoseAdapter {

    /** COCO 点 → 主体摘要；关键点不足或置信度过低返回 null。 */
    fun summarize(points: List<CocoPoint>): SubjectSummary? {
        if (points.size < CocoKeypoints.COUNT) return null

        fun pt(index: Int): Triple<Float, Float, Float>? {
            val p = points.getOrNull(index) ?: return null
            if (p.x !in 0f..1f || p.y !in 0f..1f) return null
            return Triple(p.x, p.y, p.score)
        }

        val nose = pt(CocoKeypoints.NOSE)
        val ls = pt(CocoKeypoints.LEFT_SHOULDER)
        val rs = pt(CocoKeypoints.RIGHT_SHOULDER)
        val lh = pt(CocoKeypoints.LEFT_HIP)
        val rh = pt(CocoKeypoints.RIGHT_HIP)
        if (nose == null && ls == null && rs == null) return null

        // 躯干中心：肩+胯的可用点均值（与 BlazePose 版一致）
        // 只有鼻子、没有肩胯（例如最近的特写）时用鼻子当锚点，避免空列表求均值得到 NaN
        val torsoPoints = listOfNotNull(ls, rs, lh, rh).filter { it.third >= 0.35f }
            .ifEmpty { listOfNotNull(ls, rs, lh, rh) }
            .ifEmpty { listOfNotNull(nose) }
        if (torsoPoints.isEmpty()) return null
        val centerX = torsoPoints.map { it.first }.average().toFloat()
        val centerY = torsoPoints.map { it.second }.average().toFloat()

        // 头部：鼻子 + 双眼 + 双耳的可用点均值（COCO 无嘴部点）
        val headPoints = listOfNotNull(
            nose,
            pt(CocoKeypoints.LEFT_EYE), pt(CocoKeypoints.RIGHT_EYE),
            pt(CocoKeypoints.LEFT_EAR), pt(CocoKeypoints.RIGHT_EAR),
        )
        val headX = if (headPoints.isNotEmpty()) headPoints.map { it.first }.average().toFloat() else centerX
        val headY = if (headPoints.isNotEmpty()) headPoints.map { it.second }.average().toFloat() else centerY

        // 肩宽：双肩欧氏距离；单肩可用时退化为 0 交给高度信号
        val shoulderWidth = if (ls != null && rs != null) {
            hypot(ls.first - rs.first, ls.second - rs.second)
        } else 0f

        // 身高占比：头顶近似（头部最高可见点）到踝点（COCO 无脚跟点）
        val topY = headPoints.minOfOrNull { it.second } ?: centerY
        val footPoints = listOfNotNull(pt(CocoKeypoints.LEFT_ANKLE), pt(CocoKeypoints.RIGHT_ANKLE))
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

    /** COCO 点 → 通用骨架（供 [PoseMatcher] 做模板匹配）。 */
    fun toSkeleton(points: List<CocoPoint>): PoseSkeleton = PoseSkeleton(
        points = points.map { PosePoint2D(it.x, it.y, visible = it.score >= 0.3f) },
        source = PoseSkeletonSource.COCO_17,
    )
}

/**
 * 骨架归一化（供模板匹配）：髋中点为原点、肩宽为尺度。
 * 归一化后不同距离/体型的人可直接比关节角与余弦相似度。
 * 肩/髋缺失时返回 null（无法可靠归一化）。
 */
object SkeletonNormalizer {

    /** BlazePose 33 点索引（与 PoseLandmarkerEstimator 一致）。 */
    private const val BP_LEFT_SHOULDER = 11
    private const val BP_RIGHT_SHOULDER = 12
    private const val BP_LEFT_HIP = 23
    private const val BP_RIGHT_HIP = 24

    fun normalize(skeleton: PoseSkeleton): List<PosePoint2D>? {
        val (ls, rs, lh, rh) = when (skeleton.source) {
            PoseSkeletonSource.COCO_17 -> Quad(
                skeleton.points.getOrNull(CocoKeypoints.LEFT_SHOULDER),
                skeleton.points.getOrNull(CocoKeypoints.RIGHT_SHOULDER),
                skeleton.points.getOrNull(CocoKeypoints.LEFT_HIP),
                skeleton.points.getOrNull(CocoKeypoints.RIGHT_HIP),
            )
            PoseSkeletonSource.BLAZEPOSE_33 -> Quad(
                skeleton.points.getOrNull(BP_LEFT_SHOULDER),
                skeleton.points.getOrNull(BP_RIGHT_SHOULDER),
                skeleton.points.getOrNull(BP_LEFT_HIP),
                skeleton.points.getOrNull(BP_RIGHT_HIP),
            )
            // RTMW 133 点前 17 点与 COCO 一致（全身扩展），肩/髋索引相同
            PoseSkeletonSource.RTMW_133 -> Quad(
                skeleton.points.getOrNull(CocoKeypoints.LEFT_SHOULDER),
                skeleton.points.getOrNull(CocoKeypoints.RIGHT_SHOULDER),
                skeleton.points.getOrNull(CocoKeypoints.LEFT_HIP),
                skeleton.points.getOrNull(CocoKeypoints.RIGHT_HIP),
            )
        }
        if (ls == null || rs == null || lh == null || rh == null) return null
        val hipCx = (lh.x + rh.x) / 2f
        val hipCy = (lh.y + rh.y) / 2f
        val scale = hypot(ls.x - rs.x, ls.y - rs.y)
        if (scale < 1e-4f) return null
        return skeleton.points.map { p ->
            PosePoint2D((p.x - hipCx) / scale, (p.y - hipCy) / scale, p.visible)
        }
    }

    private data class Quad(
        val ls: PosePoint2D?, val rs: PosePoint2D?,
        val lh: PosePoint2D?, val rh: PosePoint2D?,
    )

    /**
     * 关节角（度）：以 b 为顶点，a-b-c 三点夹角，0..180。
     * 模板匹配用它（对平移/尺度/体型鲁棒）；点不可见返回 null。
     */
    fun jointAngle(a: PosePoint2D?, b: PosePoint2D?, c: PosePoint2D?): Float? {
        if (a == null || b == null || c == null) return null
        if (!a.visible || !b.visible || !c.visible) return null
        val v1x = a.x - b.x; val v1y = a.y - b.y
        val v2x = c.x - b.x; val v2y = c.y - b.y
        val n1 = hypot(v1x, v1y); val n2 = hypot(v2x, v2y)
        if (n1 < 1e-6f || n2 < 1e-6f) return null
        val cos = ((v1x * v2x + v1y * v2y) / (n1 * n2)).coerceIn(-1f, 1f)
        return Math.toDegrees(kotlin.math.acos(cos.toDouble())).toFloat()
    }

    /** 归一化点向量的余弦相似度（模板匹配的相似度核）。 */
    fun cosineSimilarity(a: List<PosePoint2D>, b: List<PosePoint2D>): Float {
        val n = minOf(a.size, b.size)
        if (n == 0) return 0f
        var dot = 0f; var na = 0f; var nb = 0f
        for (i in 0 until n) {
            if (!a[i].visible || !b[i].visible) continue
            dot += a[i].x * b[i].x + a[i].y * b[i].y
            na += a[i].x * a[i].x + a[i].y * a[i].y
            nb += b[i].x * b[i].x + b[i].y * b[i].y
        }
        if (na < 1e-9f || nb < 1e-9f) return 0f
        return dot / kotlin.math.sqrt(na * nb)
    }
}
