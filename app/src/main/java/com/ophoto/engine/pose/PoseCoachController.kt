package com.ophoto.engine.pose

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * 姿势教练 · PoseCoachController
 *
 * 把「取一帧 → 检测骨骼 → 套模板 → 给结论」这条循环收在一处，向界面暴露一小块只读状态。
 *
 * 设计取舍：
 * - **帧从哪来由调用方注入**（[frameSource]）。取帧涉及 GL 回读 / 主线程读 PreviewView，
 *   这些都是界面层的事，不该混进教练逻辑；注入之后循环本身可以脱离相机单测。
 * - **检测器懒加载**：模型约 5.5 MB，第一次真正需要时才读，从不开着白白占内存。
 * - **连续几帧检不到人就进入空闲**（[MISS_LIMIT]）：检测每帧都要跑一次模型，
 *   画面里没人时没必要一直烧电；界面此时退回静态蒙版，循环放慢重试。
 * - **达标提示音按「上升沿」触发**，并且要求连续两帧达标：检测有抖动，单帧达标就响会
 *   在临界姿势上反复「叮」，很吵。
 *
 * 帧的归属：[frameSource] 每次返回一张**新分配**的位图，由本类负责回收
 * （无论检测成功与否都会 recycle）。调用方不要返回自己还要用的位图。
 *
 * 所有失败都是静默降级——引导是锦上添花，任何一步出错都不能影响取景。
 */
class PoseCoachController(
    private val scope: CoroutineScope,
    private val frameSource: suspend () -> Bitmap?,
    private val detectorFactory: suspend () -> PoseFrameDetector?,
    private val onMatched: () -> Unit = {},
    private val intervalMs: Long = INTERVAL_MS,
    private val idleRetryMs: Long = IDLE_RETRY_MS,
) {
    /** 跟踪中：画面里有人，模板正套在这个人身上。 */
    data class Tracking(
        val body: BodyPose,
        val fit: PoseFit,
        val verdict: PoseCoach.Verdict,
        val framing: String?,
    )

    private val stateLock = Any()

    /** 检测器是否可用（模型加载成功）。为 false 时界面只显示静态蒙版。直接由 [detector] 派生，避免两处状态不同步。 */
    val detectorReady: Boolean
        get() = synchronized(stateLock) { detector != null }

    /** 当前跟踪结果；画面里没人、或还没检测到时为 null。 */
    var tracking: Tracking? = null
        get() = synchronized(stateLock) { field }
        private set

    private var template: PoseTemplate? = null
    private var detector: PoseFrameDetector? = null
    private var job: Job? = null
    private val loadLock = Mutex()

    /** 开始 / 换模板。重复调用只更新模板，不会重复起循环。 */
    fun start(template: PoseTemplate) {
        synchronized(stateLock) { this.template = template }
        if (synchronized(stateLock) { job }?.isActive == true) return
        val started = scope.launch(Dispatchers.Default) {
            if (!ensureDetector()) return@launch
            runLoop()
        }
        synchronized(stateLock) { job = started }
    }

    /** 停止循环并清空结论。模型留着，下次 [start] 立刻可用。 */
    fun stop() {
        // 先摘掉 job 再 cancel：保证下一次 start 不会被「旧 job 还没死透」挡住
        val j = synchronized(stateLock) { job.also { job = null } }
        j?.cancel()
        synchronized(stateLock) { tracking = null }
    }

    /** 释放模型。界面彻底离开时调用。 */
    fun release() {
        stop()
        val d = synchronized(stateLock) { detector.also { detector = null } }
        if (d != null) {
            scope.launch(Dispatchers.Default) { runCatching { d.close() } }
        }
    }

    /**
     * 主循环。每一轮：取帧 → 检测 → 对齐 → 评判。
     *
     * 状态只在循环里改，不依赖界面线程；界面通过 [tracking] 读取。
     */
    private suspend fun runLoop() {
        var misses = 0
        var matchedStreak = 0
        var idle = false
        // suspend 函数里没有 CoroutineScope 接收者，要显式取当前协程上下文
        while (coroutineContext.isActive) {
            val current = synchronized(stateLock) { template } ?: break
            val result = detectOnce(current)
            if (result == null) {
                misses++
                matchedStreak = 0
                if (!idle && misses >= MISS_LIMIT) {
                    // 连续几帧没人：退回静态蒙版，并放慢重试
                    idle = true
                    synchronized(stateLock) { tracking = null }
                }
            } else {
                misses = 0
                idle = false
                synchronized(stateLock) { tracking = result }
                if (result.verdict.matched) {
                    matchedStreak++
                    // 上升沿：恰好第 N 帧时响一次，之后保持达标不再响
                    if (matchedStreak == MATCH_CONFIRM_FRAMES) onMatched()
                } else {
                    matchedStreak = 0
                }
            }
            delay(if (idle) idleRetryMs else intervalMs)
        }
    }

    /** 取一帧并算出结论；任何一步失败都返回 null。帧用完即回收。 */
    private suspend fun detectOnce(template: PoseTemplate): Tracking? {
        val d = synchronized(stateLock) { detector } ?: return null
        val frame = runCatching { frameSource() }.getOrNull() ?: return null
        try {
            val body = withContext(Dispatchers.Default) {
                runCatching { d.detect(frame, System.nanoTime() / 1_000_000L) }.getOrNull()
            } ?: return null
            if (!LandmarkMapper.isUsable(body)) return null
            val fit = PoseFitter.fit(template, body) ?: return null
            val verdict = PoseCoach.judge(template, fit, body)
            return Tracking(body, fit, verdict, PoseCoach.framingAdvice(body))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { frame.recycle() }
        }
    }

    /** 加载模型；只加载一次。失败则保持不可用，界面退回静态蒙版。 */
    private suspend fun ensureDetector(): Boolean = loadLock.withLock {
        synchronized(stateLock) {
            if (detector != null) return@withLock true
        }
        val created = runCatching { detectorFactory() }.getOrNull()
        synchronized(stateLock) { detector = created }
        return@withLock created != null
    }

    companion object {
        /** 检测间隔。约 2.5 帧/秒：跟得上模特的动作，又不至于让手机发烫。 */
        const val INTERVAL_MS: Long = 400L

        /** 连续这么多帧检不到人，就认为画面里没人。 */
        const val MISS_LIMIT: Int = 3

        /** 连续这么多帧达标才响提示音（去抖）。 */
        const val MATCH_CONFIRM_FRAMES: Int = 2

        /** 没人时的重试间隔。 */
        const val IDLE_RETRY_MS: Long = 1500L

        /** 检测帧最长边。 */
        const val FRAME_EDGE: Int = 256
    }
}
