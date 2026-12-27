package com.ophoto.engine.pose

import com.ophoto.engine.focal.FocalAdvisor
import com.ophoto.engine.scene.SmartScene
import com.ophoto.engine.scene.SubjectSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseFramingTest {

    @Test fun everyTemplateHasFramingAndFocal() {
        PoseId.entries.forEach { id ->
            val t = PoseGuide.template(id)
            assertTrue("$id focal", t.recommendedFocalMm in listOf(35, 85))
            assertEquals(t.framing, PoseGuide.framingFor(id))
        }
    }

    @Test fun halfBodyPoseRecommends85mm() {
        assertEquals(PoseFraming.HALF_BODY, PoseGuide.framingFor(PoseId.HANDS_FACE))
        assertEquals(85, PoseGuide.template(PoseId.HANDS_FACE).recommendedFocalMm)
    }

    @Test fun fullBodyPosesRecommend35mm() {
        assertEquals(35, PoseGuide.template(PoseId.STAND_FRONT).recommendedFocalMm)
        assertEquals(35, PoseGuide.template(PoseId.WALK).recommendedFocalMm)
    }

    @Test fun mirrorPreservesFraming() {
        PoseId.entries.forEach { id ->
            assertEquals(PoseGuide.template(id).framing, PoseGuide.template(id, mirror = true).framing)
        }
    }

    @Test fun poseFocalMmMatchesTemplate() {
        PoseId.entries.forEach { id ->
            assertEquals(
                PoseGuide.template(id).recommendedFocalMm,
                FocalAdvisor.poseFocalMm(PoseGuide.framingFor(id)),
            )
        }
    }

    @Test fun adviseWithPoseOverridesSceneBaseline() {
        val subject = SubjectSummary(
            centerX = 0.5f, centerY = 0.5f, headX = 0.5f, headY = 0.3f,
            shoulderWidthNorm = 0.1f, heightNorm = 0.6f, confidence = 0.9f,
        )
        val zooms = listOf(0.6f, 1.0f, 2.0f, 3.0f, 5.0f)
        // 半身模板：85mm 优先于场景基线
        val half = FocalAdvisor.adviseWithPose(
            scene = SmartScene.BLUE_SKY,
            subject = subject,
            poseFraming = PoseFraming.HALF_BODY,
            availableZooms = zooms,
        )
        assertEquals(85, half.targetMm)
        assertTrue(half.reason.contains("半身"))
        // 全身模板：35mm
        val full = FocalAdvisor.adviseWithPose(
            scene = SmartScene.PORTRAIT,
            subject = subject,
            poseFraming = PoseFraming.FULL_BODY,
            availableZooms = zooms,
        )
        assertEquals(35, full.targetMm)
        // 无姿势时与 advise 完全一致
        val plain = FocalAdvisor.advise(
            scene = SmartScene.BLUE_SKY, subject = subject, availableZooms = zooms,
        )
        val noPose = FocalAdvisor.adviseWithPose(
            scene = SmartScene.BLUE_SKY, subject = subject, poseFraming = null, availableZooms = zooms,
        )
        assertEquals(plain, noPose)
    }

    @Test fun adviseWithPoseIgnoresFramingWithoutSubject() {
        val zooms = listOf(0.6f, 1.0f, 2.0f, 3.0f, 5.0f)
        val plain = FocalAdvisor.advise(scene = SmartScene.BLUE_SKY, subject = null, availableZooms = zooms)
        val noSubject = FocalAdvisor.adviseWithPose(
            scene = SmartScene.BLUE_SKY, subject = null,
            poseFraming = PoseFraming.HALF_BODY, availableZooms = zooms,
        )
        assertEquals(plain, noSubject)
    }

    @Test fun tierFallbackChainEndsAtLite() {
        assertEquals(
            listOf(PoseModelTier.HEAVY, PoseModelTier.FULL, PoseModelTier.LITE),
            PoseModelTier.HEAVY.fallbackChain(),
        )
        assertEquals(listOf(PoseModelTier.LITE), PoseModelTier.LITE.fallbackChain())
        assertEquals(PoseModelTier.HEAVY, PoseModelTier.fromName(null))
        assertEquals(PoseModelTier.LITE, PoseModelTier.fromName("LITE"))
    }
}
