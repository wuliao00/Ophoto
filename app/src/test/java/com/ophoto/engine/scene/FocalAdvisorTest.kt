package com.ophoto.engine.scene

import com.ophoto.engine.pose.BodyPose
import com.ophoto.engine.pose.Joint
import com.ophoto.engine.pose.JointPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 焦段建议规则测试。
 *
 * 构造人体的辅助函数 [person]：把双肩摆在给定宽度上，其余关节不影响焦段判断，不参与。
 */
class FocalAdvisorTest {

    private fun person(shoulderWidth: Float): BodyPose {
        val half = shoulderWidth / 2f
        return BodyPose(
            joints = mapOf(
                Joint.LEFT_SHOULDER to JointPoint(0.5f - half, 0.4f),
                Joint.RIGHT_SHOULDER to JointPoint(0.5f + half, 0.4f),
            ),
        )
    }

    @Test fun closePersonGetsPortraitFocal() {
        val advice = FocalAdvisor.recommend(SmartScene.STANDARD, person(0.50f))
        assertNotNull("近距离的人应推荐人像焦段", advice)
        assertEquals(FocalAdvisor.PORTRAIT_MM, advice!!.equivalentMm)
        assertEquals("人像", advice.label)
    }

    @Test fun portraitSceneWithPersonGetsPortraitFocal() {
        val advice = FocalAdvisor.recommend(SmartScene.PORTRAIT, person(0.20f))
        assertNotNull(advice)
        assertEquals(FocalAdvisor.PORTRAIT_MM, advice!!.equivalentMm)
    }

    @Test fun landscapeScenesGetUltraWide() {
        val scenes = listOf(SmartScene.BLUE_SKY, SmartScene.SUNSET, SmartScene.GREENERY)
        for (scene in scenes) {
            val advice = FocalAdvisor.recommend(scene, null)
            assertNotNull("风景场景 $scene 应推荐超广角", advice)
            assertEquals("场景 $scene", FocalAdvisor.ULTRA_WIDE_MM, advice!!.equivalentMm)
            assertEquals("超广角", advice.label)
        }
    }

    @Test fun foodGetsPortraitFocal() {
        val advice = FocalAdvisor.recommend(SmartScene.FOOD, null)
        assertNotNull(advice)
        assertEquals(FocalAdvisor.PORTRAIT_MM, advice!!.equivalentMm)
    }

    @Test fun farPersonDoesNotForceZoom() {
        // 人离得很远：不换焦段（返回 null），但给出走近的提醒
        val far = person(0.04f)
        assertNull(FocalAdvisor.recommend(SmartScene.STANDARD, far))
        assertNotNull(FocalAdvisor.tooFarHint(far))
    }

    @Test fun tooFarHintIsNullWhenPersonIsCloseEnough() {
        assertNull(FocalAdvisor.tooFarHint(person(0.30f)))
        assertNull(FocalAdvisor.tooFarHint(null))
    }

    @Test fun standardSceneWithoutPersonStaysUntouched() {
        // 普通场景、画面里没人：什么都不做（Deference：不乱换焦段）
        assertNull(FocalAdvisor.recommend(SmartScene.STANDARD, null))
        assertNull(FocalAdvisor.recommend(SmartScene.OVERCAST, null))
    }

    @Test fun midDistancePersonInNeutralSceneStaysUntouched() {
        // 中等距离的人，场景是阴天 / 室内：不干预（可能是在拍环境人像）
        assertNull(FocalAdvisor.recommend(SmartScene.OVERCAST, person(0.20f)))
        assertNull(FocalAdvisor.recommend(SmartScene.INDOOR_TUNGSTEN, person(0.20f)))
    }

    @Test fun landscapeSceneWinsOverMidDistancePerson() {
        // 风景场景即使画面里有人也推超广角（人不够近，不触发人像规则）
        val advice = FocalAdvisor.recommend(SmartScene.BLUE_SKY, person(0.20f))
        assertNotNull(advice)
        assertEquals(FocalAdvisor.ULTRA_WIDE_MM, advice!!.equivalentMm)
    }

    @Test fun closePersonWinsOverLandscapeScene() {
        // 人离得很近时，人像规则优先于风景规则：面部不变形更重要
        val advice = FocalAdvisor.recommend(SmartScene.BLUE_SKY, person(0.50f))
        assertNotNull(advice)
        assertEquals(FocalAdvisor.PORTRAIT_MM, advice!!.equivalentMm)
    }

    @Test fun zoomRatioUsesDeviceBase() {
        assertEquals(2f, FocalAdvisor.zoomRatioFor(50, 25), 1e-4f)
        assertEquals(1f, FocalAdvisor.zoomRatioFor(24, 24), 1e-4f)
        assertEquals(0.5f, FocalAdvisor.zoomRatioFor(14, 28), 1e-4f)
    }

    @Test fun zoomRatioFallsBackTo24WhenBaseIsInvalid() {
        assertEquals(2f, FocalAdvisor.zoomRatioFor(48, 0), 1e-4f)
        assertEquals(2f, FocalAdvisor.zoomRatioFor(48, -5), 1e-4f)
    }

    @Test fun zoomRatioIsClamped() {
        assertTrue(FocalAdvisor.zoomRatioFor(14, 200) >= 0.5f)
        assertTrue(FocalAdvisor.zoomRatioFor(500, 24) <= 10f)
    }

    @Test fun sameFocalTreatsNearbyLengthsAsEqual() {
        assertTrue(FocalAdvisor.isSameFocal(50, 52))
        assertTrue(FocalAdvisor.isSameFocal(24, 24))
        assertTrue(!FocalAdvisor.isSameFocal(14, 50))
    }
}
