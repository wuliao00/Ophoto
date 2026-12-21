package com.ophoto.engine.focal

import com.ophoto.engine.scene.SceneSignal
import com.ophoto.engine.scene.SmartScene
import com.ophoto.engine.scene.SubjectSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FocalAdvisorTest {

    private val deviceZooms = listOf(0.6f, 1.0f, 2.0f, 3.0f, 5.0f)

    private fun subject(shoulder: Float, confidence: Float = 0.9f) = SubjectSummary(
        centerX = 0.5f, centerY = 0.5f, headX = 0.5f, headY = 0.3f,
        shoulderWidthNorm = shoulder, heightNorm = 0f, confidence = confidence,
    )

    @Test
    fun portraitAtMidDistanceRecommends85mm() {
        val advice = FocalAdvisor.advise(
            scene = SmartScene.PORTRAIT,
            signal = SceneSignal(skinToneRatio = 0.3f),
            subject = subject(shoulder = 0.1f), // 约 3m
            availableZooms = deviceZooms,
        )
        // 85mm 理想值吸附到设备 3.5x 附近（5.0x=120mm 与 3.0x=72mm 中取对数更近者）
        assertEquals(85, advice.targetMm)
        assertTrue(advice.recommendedMm in listOf(72, 120))
        assertTrue(advice.confidence >= 0.6f)
        assertTrue(advice.headline.contains("85mm") || advice.headline.contains("${advice.recommendedMm}mm"))
    }

    @Test
    fun portraitTooCloseBacksOffTo50mm() {
        val advice = FocalAdvisor.advise(
            scene = SmartScene.PORTRAIT,
            signal = SceneSignal(skinToneRatio = 0.3f),
            subject = subject(shoulder = 0.45f), // 约 <1m
            availableZooms = deviceZooms,
        )
        assertEquals(50, advice.targetMm)
        assertTrue(advice.reason.contains("1m"))
    }

    @Test
    fun farSubjectPushesTelephoto() {
        val advice = FocalAdvisor.advise(
            scene = SmartScene.PORTRAIT,
            signal = SceneSignal(skinToneRatio = 0.1f),
            subject = subject(shoulder = 0.02f), // 5m 以外
            availableZooms = deviceZooms,
        )
        assertEquals(105, advice.targetMm)
    }

    @Test
    fun nightNeverRecommendsTelephoto() {
        val advice = FocalAdvisor.advise(
            scene = SmartScene.NIGHT,
            signal = SceneSignal(mean = 0.15f),
            subject = subject(shoulder = 0.1f),
            availableZooms = deviceZooms,
        )
        assertEquals(24, advice.targetMm)
    }

    @Test
    fun standardSceneKeepsCurrentFocal() {
        val advice = FocalAdvisor.advise(
            scene = SmartScene.STANDARD,
            signal = SceneSignal(),
            subject = null,
            availableZooms = deviceZooms,
            currentZoom = 2.0f,
        )
        assertEquals(48, advice.recommendedMm)
        assertTrue(advice.confidence < 0.5f)
    }

    @Test
    fun snapUsesLogScaleAndDeviceSteps() {
        // 85mm -> 3.54x：对数距离上离 3.0x(72mm) 比 5.0x(120mm) 近
        assertEquals(3.0f, FocalAdvisor.snapToDevice(85, deviceZooms), 0.001f)
        // 24mm 精确命中 1.0x
        assertEquals(1.0f, FocalAdvisor.snapToDevice(24, deviceZooms), 0.001f)
        // 无设备档位时按理论值
        assertEquals(85f / 24f, FocalAdvisor.snapToDevice(85, emptyList()), 0.001f)
    }

    @Test
    fun alternativesAreDistinctAndExcludePrimary() {
        val advice = FocalAdvisor.advise(
            scene = SmartScene.PORTRAIT,
            signal = SceneSignal(skinToneRatio = 0.3f),
            subject = subject(shoulder = 0.1f),
            availableZooms = deviceZooms,
        )
        assertEquals(advice.alternatives.size, advice.alternatives.distinct().size)
        assertFalse(advice.alternatives.contains(advice.recommendedMm))
        assertTrue(advice.alternatives.size <= 2)
    }

    @Test
    fun confidenceAlwaysWithinBounds() {
        for (scene in SmartScene.entries) {
            val a = FocalAdvisor.advise(scene = scene, signal = SceneSignal(), subject = null)
            assertTrue("$scene", a.confidence in 0.30f..0.96f)
            assertTrue("$scene", a.recommendedMm > 0)
            assertTrue("$scene", a.headline.isNotBlank())
        }
    }

    @Test
    fun mmZoomRoundTrip() {
        assertEquals(24, FocalAdvisor.zoomToMm(1.0f))
        assertEquals(48, FocalAdvisor.zoomToMm(2.0f))
        assertEquals(14, FocalAdvisor.zoomToMm(FocalAdvisor.mmToZoom(14)))
    }
}
