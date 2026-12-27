package com.ophoto.engine.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * v2.2.0 真机验证：RTMPose-m + YOLOX-tiny（ONNX Runtime CPU）在 640px 长边输入下的
 * 检出、耗时与 SubjectSummary 合理性。跑法：`gradlew connectedDebugAndroidTest`，
 * 用 `adb logcat -s OphotoPose` 看逐图日志。
 *
 * 期望来自 PC 上同一管线在 640px demo 图上的结果（见 docs/pose-model-eval.md）。
 */
@RunWith(AndroidJUnit4::class)
class RtmpPoseInstrumentedTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun loadDemo(name: String, maxEdge: Int = 640): Bitmap {
        val raw = context.assets.open("demo/$name").use { BitmapFactory.decodeStream(it) }
        val longEdge = maxOf(raw.width, raw.height)
        if (longEdge <= maxEdge) return raw
        val scale = maxEdge.toFloat() / longEdge
        return Bitmap.createScaledBitmap(
            raw,
            (raw.width * scale).toInt().coerceAtLeast(1),
            (raw.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    @Test
    fun rtmpPoseEngineDetectsPeopleOnDevice() {
        val initStart = SystemClock.elapsedRealtime()
        val estimator = RtmpPoseEstimator(context)
        val initMs = SystemClock.elapsedRealtime() - initStart
        Log.i(
            "OphotoPose",
            "ANDROIDTEST initMs=$initMs ready=${estimator.isReady} delegate=${estimator.delegateName}",
        )
        assertTrue("RTMPose estimator 必须在真机就绪（ORT CPU 加载两个 ONNX）", estimator.isReady)

        val trace = File(context.getExternalFilesDir(null), "diag-rtm-test.txt")
        trace.writeText("initMs=$initMs ready=${estimator.isReady} delegate=${estimator.delegateName}\n")

        val expectations = linkedMapOf(
            "portrait.jpg" to true,
            "portrait_softglow.jpg" to true,
            "portrait_sunlight.jpg" to true,
            "studio.jpg" to true,
            "travel.jpg" to true,
            "mono_street_slice.jpg" to true,
            "daystreet.jpg" to true,
            "night_neon_street.jpg" to true,
            "street.jpg" to true,
            "gourmet_artisan_bistro.jpg" to true,
            "architecture.jpg" to false,
            "landscape.jpg" to false,
            "gourmet.jpg" to false,
            "travel_coastal_cyan.jpg" to false,
        )

        for ((name, shouldDetect) in expectations) {
            val bitmap = loadDemo(name)
            val start = SystemClock.elapsedRealtime()
            val summary = estimator.estimate(bitmap)
            val ms = SystemClock.elapsedRealtime() - start
            trace.appendText(
                "$name expected=$shouldDetect got=${summary != null} ms=$ms " +
                    "conf=${summary?.let { "%.3f".format(it.confidence) } ?: "-"} " +
                    "sw=${summary?.let { "%.3f".format(it.shoulderWidthNorm) } ?: "-"} " +
                    "h=${summary?.let { "%.3f".format(it.heightNorm) } ?: "-"} " +
                    "cx=${summary?.let { "%.3f".format(it.centerX) } ?: "-"}\n",
            )
            Log.i(
                "OphotoPose",
                "ANDROIDTEST $name expected=$shouldDetect got=${summary != null} ms=$ms " +
                    "lastEstimateMs=${estimator.lastEstimateMs} " +
                    "summary=${summary?.let { "cx=${"%.3f".format(it.centerX)} cy=${"%.3f".format(it.centerY)} " +
                        "sw=${"%.3f".format(it.shoulderWidthNorm)} h=${"%.3f".format(it.heightNorm)} " +
                        "tilt=${"%.1f".format(it.shoulderTiltDeg)} conf=${"%.3f".format(it.confidence)}" } ?: "-"}",
            )
            if (shouldDetect) {
                assertNotNull("$name 应该检出主体", summary)
            } else {
                assertNull("$name 不应该检出主体", summary)
            }
            if (summary != null) {
                assertTrue(summary.centerX in 0f..1f && summary.centerY in 0f..1f)
                assertTrue(summary.headX in 0f..1f && summary.headY in 0f..1f)
                assertTrue(summary.shoulderWidthNorm in 0f..1f)
                assertTrue(summary.heightNorm in 0f..1f)
                assertTrue(summary.confidence in RtmpPoseEstimator.RTM_DET_SCORE_THRESHOLD..1f)
                assertTrue(summary.shoulderTiltDeg in -90f..90f)
            }
        }

        // 暖机后的耗时（取 3 次中位数，只打日志不硬断言——不同机型差异大）
        val warmBmp = loadDemo("portrait.jpg")
        val timings = mutableListOf<Long>()
        repeat(3) {
            val t = SystemClock.elapsedRealtime()
            estimator.estimate(warmBmp)
            timings += SystemClock.elapsedRealtime() - t
        }
        Log.i("OphotoPose", "ANDROIDTEST warm portrait timings=$timings")
        trace.appendText("warmPortraitMs=$timings\n")
        trace.appendText("done\n")
        estimator.close()
    }
}
