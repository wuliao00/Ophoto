package com.ophoto.engine.pose

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 姿势教练的循环状态机：达标去抖、空闲退回、换模板、失败降级。
 *
 * 用假检测器代替 MediaPipe——这里测的是「什么时候响、什么时候退回静态蒙版」，
 * 不是模型准不准。
 *
 * 控制器内部跑在 Dispatchers.Default 上（不接收测试调度器），所以这里把间隔调到 1 ms、
 * 空闲重试调到 10 ms，用真实时钟**等到状态稳定**再断言；断言的是「最终会发生什么」，
 * 不是精确到第几帧。不依赖「调用数」与「状态」在同一瞬间一致——它们之间没有
 * happens-before 关系，等到目标状态本身出现才是可靠的。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class PoseCoachControllerTest {

    /** 按脚本逐帧返回结果的假检测器。脚本用完后一直返回最后一项。 */
    private class ScriptedDetector(private val script: List<BodyPose?>) : PoseFrameDetector {
        @Volatile var calls = 0
        @Volatile var closed = false
        override fun detect(frame: Bitmap?, timestampMs: Long, mirrored: Boolean): BodyPose? {
            calls++
            return script[minOf(calls - 1, script.lastIndex)]
        }
        override fun close() { closed = true }
    }

    private val front = PoseGuide.template(PoseId.STAND_FRONT)
    private val fast = 1L
    private val fastIdle = 10L

    private fun frame(): Bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)

    /** 与模板完全一致的身体：必然达标。 */
    private fun perfectBody(template: PoseTemplate) =
        BodyPose(template.joints.mapValues { (_, p) -> JointPoint(p.x, p.y, 1f) })

    /** 轮询直到条件满足或超时；返回是否在期限内满足。 */
    private fun await(timeoutMs: Long = 3000L, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(10)
        }
        return condition()
    }

    private fun newScope() = CoroutineScope(Dispatchers.Default + Job())

    private fun controller(
        scope: CoroutineScope,
        detector: PoseFrameDetector?,
        frames: suspend () -> Bitmap? = { frame() },
        onMatched: () -> Unit = {},
    ) = PoseCoachController(scope, frames, { detector }, onMatched = onMatched, intervalMs = fast, idleRetryMs = fastIdle)

    @Test fun keepsMatchingRingsExactlyOnce() = runBlocking {
        // 一直达标：只在确认帧（第 2 帧）响一次，之后保持达标不再响
        val detector = ScriptedDetector(listOf(perfectBody(front)))
        var rings = 0
        val scope = newScope()
        val c = controller(scope, detector, onMatched = { rings++ })
        try {
            c.start(front)
            assertTrue(await { c.tracking?.verdict?.matched == true })
            assertTrue(c.detectorReady)
            // 再多跑一阵，确认不会反复响
            assertTrue(await { detector.calls >= 40 })
            assertEquals("保持达标只应响一次", 1, rings)
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun singleFrameMatchDoesNotRing() = runBlocking {
        // 达标一帧，随后一直检不到：凑不满连续 2 帧，不应响
        val detector = ScriptedDetector(listOf(perfectBody(front)) + List(200) { null })
        var rings = 0
        val scope = newScope()
        val c = controller(scope, detector, onMatched = { rings++ })
        try {
            c.start(front)
            assertTrue(await { detector.calls >= 30 })
            assertEquals("单帧达标不应响", 0, rings)
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun lostPersonFallsBackToStaticMaskThenKeepsRetrying() = runBlocking {
        val detector = ScriptedDetector(List(3) { perfectBody(front) } + List(2000) { null })
        val scope = newScope()
        val c = controller(scope, detector)
        try {
            c.start(front)
            assertTrue("先应跟踪上", await { c.tracking != null })
            // 连续 3 帧检不到人后应清空跟踪
            assertTrue("丢人后应退回静态蒙版", await { c.tracking == null })
            // 空闲后仍在重试（没有彻底停掉）
            val callsAtIdle = detector.calls
            assertTrue("空闲后应继续重试", await { detector.calls > callsAtIdle })
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun personComingBackResumesTracking() = runBlocking {
        val detector = ScriptedDetector(List(10) { null } + List(2000) { perfectBody(front) })
        val scope = newScope()
        val c = controller(scope, detector)
        try {
            c.start(front)
            assertTrue(await { c.tracking?.verdict?.matched == true })
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun detectorFailureDisablesTrackingSilently() = runBlocking {
        val scope = newScope()
        val c = controller(scope, detector = null)
        try {
            c.start(front)
            delay(200)
            assertFalse("模型加载失败时不应声称可用", c.detectorReady)
            assertNull(c.tracking)
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun frameSourceFailureIsHarmless() = runBlocking {
        val detector = ScriptedDetector(listOf(perfectBody(front)))
        val scope = newScope()
        val c = controller(scope, detector, frames = { throw IllegalStateException("no frame") })
        try {
            c.start(front)
            delay(200)
            // 取帧一直失败：有检测器但从未跟踪成功，且没崩
            assertTrue(c.detectorReady)
            assertNull(c.tracking)
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun stopClearsTracking() = runBlocking {
        val detector = ScriptedDetector(listOf(perfectBody(front)))
        val scope = newScope()
        val c = controller(scope, detector)
        try {
            c.start(front)
            assertTrue(await { c.tracking != null })
            c.stop()
            assertNull(c.tracking)
            // 停止后不再有新的检测
            val after = detector.calls
            delay(150)
            assertEquals(after, detector.calls)
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun changingTemplateWhileRunningDoesNotCreateSecondLoop() = runBlocking {
        val detector = ScriptedDetector(listOf(perfectBody(front)))
        val scope = newScope()
        val c = controller(scope, detector)
        try {
            c.start(front)
            assertTrue(await { detector.calls >= 5 })
            // 连续换模板：仍然只有一个循环在跑
            c.start(PoseGuide.template(PoseId.HANDS_FACE))
            c.start(PoseGuide.template(PoseId.LOOK_BACK))
            c.start(front)
            delay(100)
            val before = detector.calls
            delay(300)
            val after = detector.calls
            // 单循环 1 ms 间隔；若多起了循环，300 ms 内调用数会成倍增长
            assertTrue("疑似起了多个循环: before=$before after=$after", after - before < before * 5 + 400)
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun releaseClosesDetectorAndForcesReload() = runBlocking {
        val detector = ScriptedDetector(listOf(perfectBody(front)))
        var factories = 0
        val scope = newScope()
        val c = PoseCoachController(scope, { frame() }, { factories++; detector }, intervalMs = fast, idleRetryMs = fastIdle)
        try {
            c.start(front)
            assertTrue(await { c.tracking != null })
            c.release()
            assertTrue(await { detector.closed })
            assertFalse(c.detectorReady)
            // 释放后再启动：会重新走一次工厂
            c.start(front)
            assertTrue(await { factories == 2 })
        } finally {
            c.release(); scope.cancel()
        }
    }

    @Test fun constantsAreSane() {
        // 约 2.5 帧/秒；确认帧 ≥ 2 才有去抖意义
        assertTrue(PoseCoachController.INTERVAL_MS in 100L..1000L)
        assertTrue(PoseCoachController.MATCH_CONFIRM_FRAMES >= 2)
        assertTrue(PoseCoachController.FRAME_EDGE >= 256)
    }
}
