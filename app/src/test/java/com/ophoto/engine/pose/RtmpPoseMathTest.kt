package com.ophoto.engine.pose

import com.ophoto.engine.scene.SubjectDistance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RTMPose-m 端侧接入的纯逻辑回归：letterbox、det 解码、SimCC、裁切反变换、17 点摘要。 */
class RtmpPoseMathTest {

    @Test
    fun `letterbox keeps 416 long edge and the left-top origin of rtmlib`() {
        val lb = rtmLetterbox(1600, 1200, 416)
        assertEquals(0.26f, lb.scale, 1e-4f)
        assertEquals(416, lb.width)
        assertEquals(312, lb.height)

        val wide = rtmLetterbox(400, 200, 416)
        assertEquals(1.04f, wide.scale, 1e-4f)
        assertEquals(416, wide.width)
        assertEquals(208, wide.height)

        val square = rtmLetterbox(416, 416, 416)
        assertEquals(1f, square.scale, 1e-5f)
        assertEquals(416, square.width)
        assertEquals(416, square.height)
    }

    @Test
    fun `detector decoder keeps only persons above threshold sorted and scaled back`() {
        // [N,5] = x1,y1,x2,y2,score; labels: 0=person
        val dets = floatArrayOf(
            10f, 20f, 30f, 60f, 0.90f,
            5f, 5f, 50f, 90f, 0.90f,
            0f, 0f, 10f, 10f, 0.20f,
            100f, 100f, 200f, 200f, 0.99f, // bicycle -> ignored
            20f, 30f, 40f, 60f, 0.60f,
        )
        val labels = longArrayOf(0, 0, 0, 2, 0)
        val parsed = parseYoloXPersonDetections(dets, labels, 5, scale = 0.5f, scoreThreshold = 0.3f, limit = 4)
        assertEquals(3, parsed.size)
        assertEquals(0.90f, parsed[0].score, 1e-5f)
        // 两个 0.90 分数并列时 sortedByDescending 稳定，原顺序在前的 (10,20,30,60) 仍排第一
        assertEquals(20f, parsed[0].x1, 1e-4f) // scaled back by 1/0.5
        assertEquals(60f, parsed[0].x2, 1e-4f)
        assertEquals(10f, parsed[1].x1, 1e-4f)
        assertEquals(parsed.map { it.score }, parsed.map { it.score }.sortedDescending())
        assertTrue(parsed.all { it.score >= 0.3f })
        // limit works
        assertEquals(1, parseYoloXPersonDetections(dets, labels, 5, 0.5f, limit = 1).size)
        // missing labels -> skipped safely
        assertEquals(0, parseYoloXPersonDetections(dets, longArrayOf(), 5, 0.5f).size)
    }

    @Test
    fun `crop padding 1_25 and 4 by 3 aspect expansion match rtmlib top_down_affine`() {
        val wide = RtmDetection(0f, 0f, 100f, 50f, 0.8f)
        val cw = rtmCropFor(wide)
        assertEquals(50f, cw.cx, 1e-4f)
        assertEquals(25f, cw.cy, 1e-4f)
        assertEquals(125f, cw.w, 1e-4f)
        assertEquals(125f / 0.75f, cw.h, 1e-3f)

        val tall = RtmDetection(0f, 0f, 50f, 100f, 0.8f)
        val ct = rtmCropFor(tall)
        assertEquals(25f, ct.cx, 1e-4f)
        assertEquals(50f, ct.cy, 1e-4f)
        assertEquals(125f * 0.75f, ct.w, 1e-3f)
        assertEquals(125f, ct.h, 1e-4f)
    }

    @Test
    fun `simcc argmax decodes x and y on the half pixel grid and averages both scores`() {
        val sx = FloatArray(RTM_KEYPOINTS * RTM_SIMCC_X_BINS) { -1f }
        val sy = FloatArray(RTM_KEYPOINTS * RTM_SIMCC_Y_BINS) { -1f }
        for (k in 0 until RTM_KEYPOINTS) {
            sx[k * RTM_SIMCC_X_BINS + (k * 10 + 3)] = 2.0f
            sy[k * RTM_SIMCC_Y_BINS + (k * 20 + 5)] = 3.0f
        }
        val pose = decodeSimcc17(sx, sy)
        for (k in 0 until RTM_KEYPOINTS) {
            assertEquals((k * 10 + 3) / 2f, pose.xs[k], 1e-5f)
            assertEquals((k * 20 + 5) / 2f, pose.ys[k], 1e-5f)
            assertEquals(2.5f, pose.scores[k], 1e-5f)
        }
    }

    @Test
    fun `mapping crop coords back to normalized image coordinates is centered and scaled`() {
        val decoded = Pose17(
            xs = FloatArray(RTM_KEYPOINTS) { 96f },
            ys = FloatArray(RTM_KEYPOINTS) { 128f },
            scores = FloatArray(RTM_KEYPOINTS) { 0.9f },
        )
        val crop = RtmCrop(cx = 500f, cy = 400f, w = 200f, h = 266.6667f)
        val mapped = mapSimccToNormalized(decoded, crop, imageWidth = 1000, imageHeight = 800)
        for (k in 0 until RTM_KEYPOINTS) {
            assertEquals(0.5f, mapped.xs[k], 1e-4f)
            assertEquals(0.5f, mapped.ys[k], 1e-4f)
        }
        val corner = Pose17(
            xs = FloatArray(RTM_KEYPOINTS) { 0f },
            ys = FloatArray(RTM_KEYPOINTS) { 256f },
            scores = FloatArray(RTM_KEYPOINTS) { 0.9f },
        )
        val edge = mapSimccToNormalized(corner, crop, 1000, 800)
        assertEquals(0.4f, edge.xs[0], 1e-4f) // (0 + 500 - 100) / 1000
        assertEquals((266.6667f + 400f - 133.3333f) / 800f, edge.ys[0], 1e-3f)
    }

    private fun standingPose(
        leftShoulderY: Float = 0.3f,
        rightShoulderY: Float = 0.3f,
        score: Float = 0.8f,
    ): Pose17 {
        val xs = FloatArray(RTM_KEYPOINTS) { 0.5f }
        val ys = FloatArray(RTM_KEYPOINTS) { 0.5f }
        xs[0] = 0.5f; ys[0] = 0.2f
        xs[3] = 0.47f; ys[3] = 0.21f
        xs[4] = 0.53f; ys[4] = 0.21f
        xs[5] = 0.4f; ys[5] = leftShoulderY
        xs[6] = 0.6f; ys[6] = rightShoulderY
        xs[11] = 0.42f; ys[11] = 0.55f
        xs[12] = 0.58f; ys[12] = 0.55f
        xs[15] = 0.43f; ys[15] = 0.9f
        xs[16] = 0.57f; ys[16] = 0.9f
        return Pose17(xs, ys, FloatArray(RTM_KEYPOINTS) { score })
    }

    @Test
    fun `coco17 summary matches the subject semantics used by the advisor`() {
        val summary = summarizeCoco17Normalized(standingPose())
        assertNotNull(summary)
        summary!!
        assertEquals(0.5f, summary.centerX, 1e-4f)
        assertEquals(0.425f, summary.centerY, 1e-4f)
        assertEquals(0.5f, summary.headX, 1e-4f)
        assertEquals((0.2f + 0.21f + 0.21f) / 3f, summary.headY, 1e-4f)
        assertEquals(0.2f, summary.shoulderWidthNorm, 1e-4f)
        assertEquals(0.77f, summary.heightNorm, 1e-4f)
        assertEquals(0.8f, summary.confidence, 1e-4f)
        assertEquals(0f, summary.shoulderTiltDeg, 1e-3f)
        assertEquals(SubjectDistance.NEAR, summary.distance)
    }

    @Test
    fun `shoulder tilt uses the right-to-left vector and stays in minus 90 plus 90`() {
        val tilted = summarizeCoco17Normalized(standingPose(leftShoulderY = 0.35f, rightShoulderY = 0.25f))!!
        assertEquals(-26.565f, tilted.shoulderTiltDeg, 0.05f)
        assertTrue(tilted.shoulderTiltDeg in -90f..90f)
    }

    @Test
    fun `low keypoint confidence is gated out just like the mediapipe summary`() {
        assertNull(summarizeCoco17Normalized(standingPose(score = 0.34f)))
        // 0.35 正好卡在浮点均值边界，用 0.36 验证「过了门槛就能出摘要」
        assertNotNull(summarizeCoco17Normalized(standingPose(score = 0.36f)))
    }

    @Test
    fun `raw yolox parser filters scores scales coordinates and keeps top limit`() {
        val boxes = floatArrayOf(
            10f, 20f, 50f, 100f,     // .40
            100f, 100f, 200f, 300f,  // .80
            0f, 0f, 5f, 5f,          // .10 below threshold
            200f, 200f, 260f, 400f,  // .60
            300f, 300f, 400f, 500f,  // .55
        )
        val scores = floatArrayOf(0.40f, 0.80f, 0.10f, 0.60f, 0.55f)
        val out = parseYoloXRawPersonDetections(
            boxes = boxes,
            personScores = scores,
            count = 5,
            scale = 0.5f,
            scoreThreshold = 0.30f,
            limit = 2,
            nmsIoU = 0.65f,
        )
        assertEquals(2, out.size)
        assertEquals(0.80f, out[0].score, 1e-6f)
        assertEquals(200f, out[0].x1, 1e-4f)
        assertEquals(600f, out[0].y2, 1e-4f)
        assertEquals(0.60f, out[1].score, 1e-6f)
        assertEquals(400f, out[1].x1, 1e-4f)
        assertEquals(800f, out[1].y2, 1e-4f)
    }

    @Test
    fun `raw yolox parser applies greedy nms at iou 0_65 and skips overlapping boxes`() {
        val boxes = floatArrayOf(
            0f, 0f, 100f, 100f,      // .90 kept
            10f, 10f, 100f, 100f,    // .80 IoU .81 -> suppressed
            25f, 0f, 125f, 100f,     // .75 IoU .60 with first -> kept at 0.65
            300f, 0f, 400f, 100f,    // .70 separate -> kept
        )
        val scores = floatArrayOf(0.90f, 0.80f, 0.75f, 0.70f)
        val out = parseYoloXRawPersonDetections(boxes, scores, 4, 1f, limit = 4, nmsIoU = 0.65f)
        assertEquals(listOf(0.90f, 0.75f, 0.70f), out.map { it.score })
    }

    @Test
    fun `raw yolox parser ignores non finite and invalid boxes`() {
        val boxes = floatArrayOf(
            0f, 0f, 100f, 100f,
            50f, 50f, 40f, 40f,      // x2 < x1
            Float.NaN, 0f, 10f, 10f,
        )
        val scores = floatArrayOf(0.9f, 0.8f, 0.7f, Float.NaN, 0.5f)
        val out = parseYoloXRawPersonDetections(boxes, scores, 5, 1f)
        assertEquals(1, out.size)
        assertEquals(0.9f, out[0].score, 1e-6f)
    }
}
