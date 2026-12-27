package com.ophoto.engine.pose

import com.ophoto.engine.scene.SubjectDistance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CocoKeypointsTest {

    /** 构造一个正对镜头的标准人形（COCO 17 点）。 */
    private fun standingPerson(): List<CocoPoint> {
        val pts = MutableList(CocoKeypoints.COUNT) { CocoPoint(0.5f, 0.5f, 0f) }
        fun set(i: Int, x: Float, y: Float, s: Float = 0.95f) { pts[i] = CocoPoint(x, y, s) }
        set(CocoKeypoints.NOSE, 0.50f, 0.10f)
        set(CocoKeypoints.LEFT_EYE, 0.48f, 0.09f)
        set(CocoKeypoints.RIGHT_EYE, 0.52f, 0.09f)
        set(CocoKeypoints.LEFT_EAR, 0.46f, 0.10f)
        set(CocoKeypoints.RIGHT_EAR, 0.54f, 0.10f)
        set(CocoKeypoints.LEFT_SHOULDER, 0.40f, 0.20f)
        set(CocoKeypoints.RIGHT_SHOULDER, 0.60f, 0.20f)
        set(CocoKeypoints.LEFT_ELBOW, 0.36f, 0.35f)
        set(CocoKeypoints.RIGHT_ELBOW, 0.64f, 0.35f)
        set(CocoKeypoints.LEFT_WRIST, 0.35f, 0.50f)
        set(CocoKeypoints.RIGHT_WRIST, 0.65f, 0.50f)
        set(CocoKeypoints.LEFT_HIP, 0.45f, 0.52f)
        set(CocoKeypoints.RIGHT_HIP, 0.55f, 0.52f)
        set(CocoKeypoints.LEFT_KNEE, 0.45f, 0.74f)
        set(CocoKeypoints.RIGHT_KNEE, 0.55f, 0.74f)
        set(CocoKeypoints.LEFT_ANKLE, 0.45f, 0.95f)
        set(CocoKeypoints.RIGHT_ANKLE, 0.55f, 0.95f)
        return pts
    }

    @Test fun summarizeStandingPerson() {
        val s = requireNotNull(RtmpPoseAdapter.summarize(standingPerson())) { "应能识别出站立人形" }
        // 肩宽 0.20 → 约 1.5m → NEAR
        assertEquals(0.20f, s.shoulderWidthNorm, 0.01f)
        assertEquals(SubjectDistance.NEAR, s.distance)
        // 躯干中心在肩胯之间
        assertTrue(s.centerX in 0.45f..0.55f)
        assertTrue(s.centerY in 0.30f..0.40f)
        // 头部在顶部
        assertTrue(s.headY < 0.15f)
        // 身高占比：头顶到踝点
        assertTrue(s.heightNorm > 0.75f)
        // 肩线水平
        assertEquals(0f, s.shoulderTiltDeg, 1f)
        assertTrue(s.confidence > 0.8f)
    }

    @Test fun summarizeRejectsTooFewPoints() {
        assertNull(RtmpPoseAdapter.summarize(standingPerson().take(10)))
        assertNull(RtmpPoseAdapter.summarize(emptyList()))
    }

    @Test fun summarizeRejectsLowConfidence() {
        val low = standingPerson().map { it.copy(score = 0.1f) }
        assertNull(RtmpPoseAdapter.summarize(low))
    }

    @Test fun summarizeHeadOnlyFallsBackToNose() {
        // 极近特写：只有鼻子可用（肩胯全部缺失），中心应退化为鼻子位置而不是 NaN
        val noseOnly = MutableList(CocoKeypoints.COUNT) { CocoPoint(-1f, -1f, 0f) }
        noseOnly[CocoKeypoints.NOSE] = CocoPoint(0.48f, 0.42f, 0.9f)
        val s = requireNotNull(RtmpPoseAdapter.summarize(noseOnly)) { "只有鼻子时也应有主体摘要" }
        assertEquals(0.48f, s.centerX, 1e-6f)
        assertEquals(0.42f, s.centerY, 1e-6f)
        assertEquals(0f, s.shoulderWidthNorm, 1e-6f)
        assertEquals(0f, s.heightNorm, 1e-6f)
    }

    @Test fun simCcDecodeArgmax() {
        // x 峰在第 10/48，y 峰在第 32/64
        val xs = FloatArray(48) { if (it == 10) 1f else 0f }
        val ys = FloatArray(64) { if (it == 32) 1f else 0f }
        val (x, y) = SimCcDecoder.decode(xs, ys, 192f, 256f)
        assertEquals(10.5f / 48f, x, 1e-6f)
        assertEquals(32.5f / 64f, y, 1e-6f)
    }

    @Test fun normalizerCentersOnHipsAndScalesByShoulders() {
        val skeleton = RtmpPoseAdapter.toSkeleton(standingPerson())
        val norm = requireNotNull(SkeletonNormalizer.normalize(skeleton)) { "肩/髋齐全时应可归一化" }
        // 髋中点 (0.5, 0.52) → 原点；肩宽 0.20 → 肩点 x = ±0.5
        assertEquals(0f, norm[CocoKeypoints.LEFT_HIP].x + norm[CocoKeypoints.RIGHT_HIP].x, 0.01f)
        assertEquals(0f, norm[CocoKeypoints.LEFT_HIP].y + norm[CocoKeypoints.RIGHT_HIP].y, 0.01f)
        assertEquals(1f, kotlin.math.abs(norm[CocoKeypoints.LEFT_SHOULDER].x - norm[CocoKeypoints.RIGHT_SHOULDER].x), 0.01f)
    }

    @Test fun jointAngleStraightLineIs180() {
        val a = PosePoint2D(0f, 0f)
        val b = PosePoint2D(1f, 0f)
        val c = PosePoint2D(2f, 0f)
        assertEquals(180f, SkeletonNormalizer.jointAngle(a, b, c)!!, 0.01f)
        val bent = PosePoint2D(1f, 1f)
        assertEquals(90f, SkeletonNormalizer.jointAngle(a, b, bent)!!, 0.01f)
    }

    @Test fun cosineSimilarityIdenticalIsOne() {
        val pts = listOf(PosePoint2D(1f, 0f), PosePoint2D(0f, 1f))
        assertEquals(1f, SkeletonNormalizer.cosineSimilarity(pts, pts), 1e-6f)
    }
}
