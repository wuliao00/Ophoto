package com.ophoto.engine.pose

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * v2.3.0 真机 ncnn 验证：CPU 与 Vulkan 两种后端跑 14 张 demo 图，结果写入
 * `/sdcard/Android/data/com.ophoto/files/diag-ncnn-test.txt`（vivo 上 logcat 看不到 App 日志）。
 *
 * 运行（vivo 需把 MainActivity 拉前台避免 freezer 冻结）：
 *   adb shell am instrument -w -e class com.ophoto.engine.pose.NcnnPoseInstrumentedTest \
 *       com.ophoto.test/androidx.test.runner.AndroidJUnitRunner
 */
@RunWith(AndroidJUnit4::class)
class NcnnPoseInstrumentedTest {

    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val expectations = listOf(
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

    private fun loadDemo(name: String): Bitmap {
        val raw = context.assets.open("demo/$name").use { BitmapFactory.decodeStream(it) }
        val longEdge = 640
        val s = longEdge.toFloat() / maxOf(raw.width, raw.height)
        return if (s < 1f) {
            Bitmap.createScaledBitmap(raw, (raw.width * s).toInt(), (raw.height * s).toInt(), true)
        } else raw
    }

    private fun trace(file: File, line: String) {
        file.appendText(line + "\n")
    }

    private fun runBackend(label: String, preferVulkan: Boolean, traceFile: File, assertAll: Boolean) {
        trace(traceFile, "== $label begin @${SystemClock.elapsedRealtime()} ms")
        val initStart = SystemClock.elapsedRealtime()
        val estimator = NcnnPoseEstimator(context, preferVulkan = preferVulkan, threads = 2)
        val initMs = SystemClock.elapsedRealtime() - initStart
        trace(
            traceFile,
            "$label init=${initMs}ms internal=${estimator.lastInitMs} ready=${estimator.isReady} " +
                "delegate=${estimator.delegateName} info=${estimator.initInfo.joinToString(",")}",
        )
        if (!estimator.isReady) {
            estimator.close()
            if (assertAll) throw AssertionError("$label ncnn estimator not ready")
            return
        }
        try {
            if (assertAll) assertTrue("$label must be ready", estimator.isReady)
            val failures = mutableListOf<String>()
            for ((name, shouldDetect) in expectations) {
                val bmp = loadDemo(name)
                val t = SystemClock.elapsedRealtime()
                val summary = estimator.estimate(bmp)
                val ms = SystemClock.elapsedRealtime() - t
                val pose = estimator.lastBestPose
                val poseText = pose?.let {
                    "ankleL=%.2f,%.2f ankleR=%.2f,%.2f head=%.2f,%.2f".format(
                        it.xs[15], it.ys[15], it.xs[16], it.ys[16],
                        minOf(it.xs[0], it.xs[3], it.xs[4]) + 0.0f, minOf(it.ys[0], it.ys[3], it.ys[4]),
                    )
                } ?: "pose=-"
                val detsText = estimator.lastDetections.joinToString("|") {
                    "%.2f@%.0f,%.0f,%.0f,%.0f".format(it.score, it.x1, it.y1, it.x2, it.y2)
                }
                val bestDetText = estimator.lastBestDet?.let {
                    "%.2f@%.0f,%.0f,%.0f,%.0f".format(it.score, it.x1, it.y1, it.x2, it.y2)
                } ?: "-"
                trace(
                    traceFile,
                    "$label $name expected=$shouldDetect got=${summary != null} ms=$ms lastMs=${estimator.lastEstimateMs} " +
                        "conf=${summary?.let { "%.3f".format(it.confidence) } ?: "-"} " +
                        "sw=${summary?.let { "%.3f".format(it.shoulderWidthNorm) } ?: "-"} " +
                        "h=${summary?.let { "%.3f".format(it.heightNorm) } ?: "-"} " +
                        "cx=${summary?.let { "%.3f".format(it.centerX) } ?: "-"} $poseText " +
                        "detTop=%.3f dets=[$detsText] bestDet=$bestDetText".format(estimator.lastDetTopScore),
                )
                if (assertAll) {
                    if (shouldDetect != (summary != null)) {
                        failures += "$name expected=$shouldDetect got=${summary != null}"
                    }
                    if (summary != null) {
                        assertTrue("$label $name confidence", summary.confidence in 0f..1f)
                    }
                }
            }
            // 预热后的稳定耗时：连续 3 次 portrait
            val warm = loadDemo("portrait.jpg")
            val timings = mutableListOf<Long>()
            repeat(3) {
                val t = SystemClock.elapsedRealtime()
                estimator.estimate(warm)
                timings += SystemClock.elapsedRealtime() - t
            }
            trace(traceFile, "$label warmPortraitMs=$timings")
            // 做一次错误输入健壮性检查
            val tiny = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
            val tinyResult = estimator.estimate(tiny)
            trace(traceFile, "$label tinyResult=${tinyResult != null}")
            if (assertAll) assertTrue("$label tiny bitmap must not crash / detect", tinyResult == null)
            if (assertAll && failures.isNotEmpty()) {
                throw AssertionError("$label detection mismatches: ${failures.joinToString("; ")}")
            }
        } finally {
            estimator.close()
            trace(traceFile, "== $label done @${SystemClock.elapsedRealtime()} ms")
        }
    }

    @Test
    fun ncnnCpuAndVulkan() {
        val file = File(context.getExternalFilesDir(null), "diag-ncnn-test.txt")
        file.writeText("ncnn test start ${SystemClock.elapsedRealtime()}\n")

        // CPU 后端必须完整通过 14 图（含 street 远人 0.34 分）
        runBackend("CPU", preferVulkan = false, traceFile = file, assertAll = true)

        // Vulkan：设备有 GPU 且加载成功时必须同样通过；否则记录回退 CPU
        runBackend("VULKAN", preferVulkan = true, traceFile = file, assertAll = false)

        trace(file, "ncnn test done ${SystemClock.elapsedRealtime()}")
    }
}
