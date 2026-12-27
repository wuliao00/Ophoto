package com.ophoto.engine.pose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OneEuroFilterTest {

    @Test fun firstSamplePassesThrough() {
        val f = OneEuroFilter()
        assertEquals(0.5f, f.filter(0.5f, 1000L), 1e-6f)
        assertTrue(f.isInitialized)
        assertEquals(0.5f, f.value, 1e-6f)
    }

    @Test fun constantSignalConvergesAndStays() {
        val f = OneEuroFilter()
        var t = 0L
        repeat(20) {
            t += 500L
            f.filter(0.42f, t)
        }
        assertEquals(0.42f, f.value, 0.01f)
    }

    @Test fun jitterIsAttenuated() {
        // 恒定真值 + 交替噪声：滤波输出的方差必须小于原始噪声方差
        val f = OneEuroFilter(minCutoff = 1.0f, beta = 0.01f)
        var t = 0L
        val raw = mutableListOf<Float>()
        val filtered = mutableListOf<Float>()
        repeat(40) { i ->
            t += 500L
            val v = 0.5f + if (i % 2 == 0) 0.08f else -0.08f
            raw += v
            filtered += f.filter(v, t)
        }
        fun variance(xs: List<Float>): Float {
            val mean = xs.average()
            return xs.map { ((it - mean) * (it - mean)).toFloat() }.average().toFloat()
        }
        assertTrue(
            "filtered variance ${variance(filtered)} should be < raw ${variance(raw)}",
            variance(filtered) < variance(raw),
        )
    }

    @Test fun resetRestoresFirstSampleBehavior() {
        val f = OneEuroFilter()
        f.filter(0.1f, 1000L)
        f.filter(0.9f, 1500L)
        f.reset()
        assertEquals(0.3f, f.filter(0.3f, 2000L), 1e-6f)
    }

    @Test fun pointFilterKeepsBothAxes() {
        val f = OneEuroPointFilter()
        val (x, y) = f.filter(0.2f, 0.8f, 1000L)
        assertEquals(0.2f, x, 1e-6f)
        assertEquals(0.8f, y, 1e-6f)
    }
}
