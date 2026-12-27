package com.ophoto.engine.pose

import com.ophoto.engine.scene.SubjectSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1€ 滤波与姿态摘要平滑的纯逻辑回归（v2.1.0 · heavy 姿态模型）。 */
class PoseSmoothingTest {

    @Test
    fun `constant signal passes through without drift`() {
        val f = OneEuroFilter(minCutoff = 1f, beta = 0.5f)
        var t = 0f
        repeat(30) {
            assertEquals(0.5f, f.filter(0.5f, t), 1e-5f)
            t += 1.5f
        }
    }

    @Test
    fun `jitter around a still pose is reduced by the default smoother`() {
        val smoother = PoseSmoother()
        val outputs = mutableListOf<Float>()
        var t = 0f
        repeat(24) { i ->
            val jitter = if (i % 2 == 0) 0.48f else 0.52f
            val sample = SubjectSummary(centerX = jitter, centerY = 0.5f, headX = 0.5f, headY = 0.35f)
            outputs += smoother.filter(sample, t).centerX
            t += 1.5f
        }
        val steady = outputs.drop(8)
        val peakToPeak = steady.maxOrNull()!! - steady.minOrNull()!!
        assertTrue("原始抖动 0.04，滤波后应明显变小：$peakToPeak", peakToPeak < 0.028f)
    }

    @Test
    fun `fast movement is followed without long lag`() {
        val smoother = PoseSmoother()
        smoother.filter(SubjectSummary(centerX = 0.3f), 0f)
        smoother.filter(SubjectSummary(centerX = 0.3f), 1.5f)
        val moved = smoother.filter(SubjectSummary(centerX = 0.7f), 3.0f).centerX
        assertTrue("大幅移动应立刻跟上，实际 $moved", moved > 0.62f)
    }

    @Test
    fun `reset clears history and non finite input is ignored`() {
        val f = OneEuroFilter(minCutoff = 1f, beta = 0.5f)
        f.filter(0.9f, 0f)
        f.filter(0.1f, 1f)
        val last = f.filter(0.1f, 2f)
        assertEquals(last, f.filter(Float.NaN, 3f), 1e-5f)
        f.reset()
        assertEquals(0.42f, f.filter(0.42f, 0f), 1e-5f)
    }

    @Test
    fun `time going backwards restarts the filter safely`() {
        val f = OneEuroFilter(minCutoff = 1f, beta = 0.5f)
        f.filter(0.1f, 10f)
        f.filter(0.1f, 11f)
        assertEquals(0.9f, f.filter(0.9f, 5f), 1e-5f)
    }

    @Test
    fun `smoother keeps confidence raw and clamps outputs to legal ranges`() {
        val smoother = PoseSmoother()
        val sample = SubjectSummary(
            centerX = 2.0f,
            centerY = -1.0f,
            headX = 0.5f,
            headY = 0.3f,
            shoulderWidthNorm = 0.4f,
            heightNorm = 0.8f,
            confidence = 0.73f,
            shoulderTiltDeg = 120f,
        )
        val out = smoother.filter(sample, 0f)
        assertEquals(1f, out.centerX, 1e-5f)
        assertEquals(0f, out.centerY, 1e-5f)
        assertEquals(0.73f, out.confidence, 1e-5f)
        assertTrue(out.shoulderTiltDeg in -90f..90f)
        smoother.reset()
        assertEquals(0.5f, smoother.filter(SubjectSummary(centerX = 0.5f), 0f).centerX, 1e-5f)
    }
}
