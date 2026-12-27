package com.ophoto.engine.pose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseMatcherTest {

    /** 站姿正面骨架（COCO 17 点）：双臂下垂、双腿伸直。 */
    private fun standingSkeleton(): PoseSkeleton {
        val pts = MutableList(CocoKeypoints.COUNT) { PosePoint2D(0.5f, 0.5f) }
        fun set(i: Int, x: Float, y: Float) { pts[i] = PosePoint2D(x, y) }
        set(CocoKeypoints.NOSE, 0.50f, 0.10f)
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
        return PoseSkeleton(pts, PoseSkeletonSource.COCO_17)
    }

    /** 坐姿骨架：髋/膝均约 90°。 */
    private fun sittingSkeleton(): PoseSkeleton {
        val pts = MutableList(CocoKeypoints.COUNT) { PosePoint2D(0.5f, 0.5f) }
        fun set(i: Int, x: Float, y: Float) { pts[i] = PosePoint2D(x, y) }
        set(CocoKeypoints.NOSE, 0.50f, 0.10f)
        set(CocoKeypoints.LEFT_SHOULDER, 0.40f, 0.20f)
        set(CocoKeypoints.RIGHT_SHOULDER, 0.60f, 0.20f)
        set(CocoKeypoints.LEFT_ELBOW, 0.36f, 0.35f)
        set(CocoKeypoints.RIGHT_ELBOW, 0.64f, 0.35f)
        set(CocoKeypoints.LEFT_WRIST, 0.35f, 0.50f)
        set(CocoKeypoints.RIGHT_WRIST, 0.65f, 0.50f)
        set(CocoKeypoints.LEFT_HIP, 0.45f, 0.52f)
        set(CocoKeypoints.RIGHT_HIP, 0.55f, 0.52f)
        // 大腿水平向前（y 不变），小腿垂直向下 → 髋/膝 90°
        set(CocoKeypoints.LEFT_KNEE, 0.60f, 0.52f)
        set(CocoKeypoints.RIGHT_KNEE, 0.70f, 0.52f)
        set(CocoKeypoints.LEFT_ANKLE, 0.60f, 0.80f)
        set(CocoKeypoints.RIGHT_ANKLE, 0.70f, 0.80f)
        return PoseSkeleton(pts, PoseSkeletonSource.COCO_17)
    }

    @Test fun standingMatchesStandFrontBest() {
        val best = PoseMatcher.bestMatch(standingSkeleton())
        assertNotNull(best)
        assertEquals(PoseId.STAND_FRONT, best!!.poseId)
        assertTrue(best.score > 0.8f)
    }

    @Test fun sittingMatchesSitChairBest() {
        val best = PoseMatcher.bestMatch(sittingSkeleton())
        assertNotNull(best)
        assertEquals(PoseId.SIT_CHAIR, best!!.poseId)
    }

    @Test fun matchIsSortedDescending() {
        val matches = PoseMatcher.match(standingSkeleton())
        assertTrue(matches.isNotEmpty())
        for (i in 1 until matches.size) {
            assertTrue(matches[i - 1].score >= matches[i].score)
        }
        // 双人模板不参与单人骨架匹配；背影几何上与正面不可区分，也不参与
        assertTrue(matches.none { it.poseId == PoseId.COUPLE })
        assertTrue(matches.none { it.poseId == PoseId.BACK_VIEW })
    }

    @Test fun matchHintSilentForUnverifiableTemplate() {
        // 背影没有可验证的关节画像：宁可不提示，也不催用户切换
        assertNull(PoseMatcher.matchHint(standingSkeleton(), PoseId.BACK_VIEW))
        assertNull(PoseMatcher.matchHint(standingSkeleton(), PoseId.COUPLE))
    }

    @Test fun matchHintReportsAlignedPose() {
        val hint = PoseMatcher.matchHint(standingSkeleton(), PoseId.STAND_FRONT)
        assertNotNull(hint)
        assertTrue(hint!!.contains("到位"))
    }

    @Test fun matchHintSuggestsSwitchWhenFar() {
        val hint = PoseMatcher.matchHint(sittingSkeleton(), PoseId.STAND_FRONT)
        assertNotNull(hint)
        assertTrue(hint!!.contains("坐姿"))
    }

    @Test fun framingHeuristic() {
        assertEquals(PoseFraming.CLOSE_UP, PoseMatcher.framingFor(0.95f, 0.45f))
        assertEquals(PoseFraming.HALF_BODY, PoseMatcher.framingFor(0.60f, 0.25f))
        assertEquals(PoseFraming.FULL_BODY, PoseMatcher.framingFor(0.30f, 0.08f))
    }

    @Test fun framingFocalMapping() {
        assertEquals(35, PoseMatcher.recommendedFocalMm(PoseFraming.FULL_BODY))
        assertEquals(85, PoseMatcher.recommendedFocalMm(PoseFraming.HALF_BODY))
        assertEquals(85, PoseMatcher.recommendedFocalMm(PoseFraming.CLOSE_UP))
    }

    @Test fun keypointTemplateMatching() {
        val skeleton = standingSkeleton()
        val normalized = SkeletonNormalizer.normalize(skeleton)!!
        val templates = mapOf(
            PoseId.STAND_FRONT to normalized,
            PoseId.SIT_CHAIR to SkeletonNormalizer.normalize(sittingSkeleton())!!,
        )
        val matches = PoseMatcher.matchAgainstKeypointTemplates(skeleton, templates)
        assertEquals(PoseId.STAND_FRONT, matches.first().poseId)
        assertEquals(1f, matches.first().score, 0.01f)
    }

    @Test fun missingShouldersReturnsEmpty() {
        val pts = MutableList(CocoKeypoints.COUNT) { PosePoint2D(0.5f, 0.5f, visible = false) }
        assertTrue(PoseMatcher.match(PoseSkeleton(pts, PoseSkeletonSource.COCO_17)).isEmpty())
        assertNull(PoseMatcher.bestMatch(PoseSkeleton(pts, PoseSkeletonSource.COCO_17)))
    }
}
