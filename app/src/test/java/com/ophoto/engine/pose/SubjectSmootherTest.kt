package com.ophoto.engine.pose

import com.ophoto.engine.scene.SubjectSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectSmootherTest {

    private fun summary(shoulder: Float, tilt: Float = 0f, confidence: Float = 0.9f) = SubjectSummary(
        centerX = 0.5f, centerY = 0.5f, headX = 0.5f, headY = 0.3f,
        shoulderWidthNorm = shoulder, heightNorm = 0.6f,
        confidence = confidence, shoulderTiltDeg = tilt,
    )

    @Test fun firstFramePassesThrough() {
        val s = SubjectSmoother()
        val out = s.update(summary(0.2f), 1000L)
        assertNotNull(out)
        assertEquals(0.2f, out!!.shoulderWidthNorm, 1e-6f)
    }

    @Test fun jitteryShoulderWidthIsSmoothed() {
        val s = SubjectSmoother(minCutoff = 1.0f, beta = 0.01f)
        var t = 0L
        val raw = mutableListOf<Float>()
        val smoothed = mutableListOf<Float>()
        repeat(30) { i ->
            t += 500L
            val v = 0.2f + if (i % 2 == 0) 0.05f else -0.05f
            raw += v
            smoothed += s.update(summary(v), t)!!.shoulderWidthNorm
        }
        fun variance(xs: List<Float>): Float {
            val mean = xs.average()
            return xs.map { ((it - mean) * (it - mean)).toFloat() }.average().toFloat()
        }
        assertTrue(variance(smoothed) < variance(raw))
    }

    @Test fun missedFramesDecayThenReturnNull() {
        val s = SubjectSmoother(maxMissedFrames = 2)
        assertNotNull(s.update(summary(0.2f), 1000L))
        val d1 = s.update(null, 1500L)
        assertNotNull(d1)
        assertTrue(d1!!.confidence < 0.9f)
        assertNotNull(s.update(null, 2000L))
        assertNull(s.update(null, 2500L))
        // 恢复后重新工作
        assertNotNull(s.update(summary(0.25f), 3000L))
    }

    @Test fun tiltWrapDoesNotSpin() {
        val s = SubjectSmoother()
        s.update(summary(0.2f, tilt = 89f), 1000L)
        val out = s.update(summary(0.2f, tilt = -89f), 1500L)
        assertNotNull(out)
        // 89° → -89° 是 2° 的小跳变（经 180° 对齐）：滤波后仍应接近竖直（|角度| > 80°），
        // 而不是绕过 0° 大幅旋转
        assertTrue(kotlin.math.abs(out!!.shoulderTiltDeg) > 80f)
    }

    @Test fun resetClearsState() {
        val s = SubjectSmoother()
        s.update(summary(0.2f), 1000L)
        s.reset()
        val out = s.update(summary(0.3f), 1500L)
        assertEquals(0.3f, out!!.shoulderWidthNorm, 1e-6f)
    }
}
