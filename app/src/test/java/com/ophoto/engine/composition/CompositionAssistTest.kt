package com.ophoto.engine.composition

import com.ophoto.data.local.CompositionGuideType
import com.ophoto.engine.scene.SmartScene
import com.ophoto.engine.scene.SubjectSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositionAssistTest {

    private fun subjectAt(x: Float, y: Float, confidence: Float = 0.9f) = SubjectSummary(
        centerX = x, centerY = y, headX = x, headY = y,
        shoulderWidthNorm = 0.15f, heightNorm = 0.5f, confidence = confidence,
    )

    @Test
    fun subjectOnThirdsPointScoresHigh() {
        val plan = CompositionAssist.plan(
            mode = CompositionAssistMode.SMART,
            scene = SmartScene.PORTRAIT,
            subject = subjectAt(2f / 3f, 1f / 3f),
            preferredGuide = CompositionGuideType.RULE_OF_THIRDS,
        )
        assertTrue(plan.placementScore > 0.9f)
        assertTrue(plan.hint.contains("保持") || plan.hint.contains("微调"))
    }

    @Test
    fun subjectAtCenterGetsMoveHint() {
        val plan = CompositionAssist.plan(
            mode = CompositionAssistMode.SMART,
            scene = SmartScene.PORTRAIT,
            subject = subjectAt(0.5f, 0.5f),
            preferredGuide = CompositionGuideType.RULE_OF_THIRDS,
        )
        assertNotNull(plan.suggestedPoint)
        assertTrue(plan.placementScore < 0.25f)
        assertTrue(
            plan.hint.contains("左") || plan.hint.contains("右") ||
                plan.hint.contains("上") || plan.hint.contains("下"),
        )
    }

    @Test
    fun noSubjectSmartModeStillPicksGuideByScene() {
        val plan = CompositionAssist.plan(
            mode = CompositionAssistMode.SMART,
            scene = SmartScene.SUNSET,
            subject = null,
            preferredGuide = CompositionGuideType.RULE_OF_THIRDS,
        )
        assertEquals(listOf(CompositionGuideType.GOLDEN_SPIRAL), plan.guides)
        assertNull(plan.suggestedPoint)
        assertTrue(plan.hint.isNotBlank())
    }

    @Test
    fun multiModeShowsAllGuides() {
        val plan = CompositionAssist.plan(
            mode = CompositionAssistMode.MULTI,
            scene = SmartScene.PORTRAIT,
            subject = subjectAt(0.5f, 0.5f),
            preferredGuide = CompositionGuideType.DIAGONAL,
        )
        assertEquals(4, plan.guides.size)
        assertTrue(plan.guides.contains(CompositionGuideType.RULE_OF_THIRDS))
        assertTrue(plan.guides.contains(CompositionGuideType.DIAGONAL))
    }

    @Test
    fun singleModeRespectsUserGuideAndFiltersNone() {
        val thirds = CompositionAssist.plan(
            mode = CompositionAssistMode.SINGLE,
            scene = null,
            subject = null,
            preferredGuide = CompositionGuideType.RULE_OF_THIRDS,
        )
        assertEquals(listOf(CompositionGuideType.RULE_OF_THIRDS), thirds.guides)

        val none = CompositionAssist.plan(
            mode = CompositionAssistMode.SINGLE,
            scene = null,
            subject = null,
            preferredGuide = CompositionGuideType.NONE,
        )
        assertTrue(none.guides.isEmpty())
    }

    @Test
    fun offModeDrawsNothing() {
        val plan = CompositionAssist.plan(
            mode = CompositionAssistMode.OFF,
            scene = SmartScene.PORTRAIT,
            subject = subjectAt(0.4f, 0.4f),
            preferredGuide = CompositionGuideType.RULE_OF_THIRDS,
        )
        assertTrue(plan.guides.isEmpty())
        assertNull(plan.suggestedPoint)
    }

    @Test
    fun lowConfidenceSubjectIgnoredBySmartMode() {
        val plan = CompositionAssist.plan(
            mode = CompositionAssistMode.SMART,
            scene = SmartScene.PORTRAIT,
            subject = subjectAt(0.5f, 0.5f, confidence = 0.1f),
            preferredGuide = CompositionGuideType.RULE_OF_THIRDS,
        )
        assertNull(plan.suggestedPoint)
    }

    @Test
    fun nearestThirdsPointMath() {
        assertEquals(0f, CompositionAssist.distanceToNearestThirdsPoint(1f / 3f, 2f / 3f), 0.001f)
        val centerDist = CompositionAssist.distanceToNearestThirdsPoint(0.5f, 0.5f)
        assertTrue(centerDist in 0.23f..0.24f) // sqrt(2) * 1/6 ≈ 0.2357
        val (sx, sy) = CompositionAssist.nearestThirdsPoint(0.9f, 0.1f)
        assertEquals(2f / 3f, sx, 0.001f)
        assertEquals(1f / 3f, sy, 0.001f)
    }

    @Test
    fun defaultGuidesByScene() {
        assertEquals(CompositionGuideType.RULE_OF_THIRDS, CompositionAssist.defaultGuideFor(SmartScene.PORTRAIT))
        assertEquals(CompositionGuideType.GOLDEN_SPIRAL, CompositionAssist.defaultGuideFor(SmartScene.SUNSET))
        assertEquals(CompositionGuideType.CENTER_CROSS, CompositionAssist.defaultGuideFor(SmartScene.NIGHT))
        assertEquals(CompositionGuideType.RULE_OF_THIRDS, CompositionAssist.defaultGuideFor(null))
    }
}
