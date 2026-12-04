package com.ophoto.engine.scene

/**
 * 自动 HDR 决策 · HdrAdvisor
 *
 * 判断「现在该不该开 HDR」，并且记住上一次的决定。
 *
 * 为什么需要状态机而不是每帧独立判断：
 * 开关 HDR 扩展要重新绑定相机会话，画面会黑一下（约 100–300 毫秒）。
 * 在逆光与顺光的临界处来回摆动时，逐帧判断会让取景器不停闪烁。
 * 所以这里用**滞回**：进入要连续几帧确认，退出要等场景稳定一会儿。
 *
 * 这一层是纯 Kotlin，不含任何相机调用，可在 JVM 上完整测试。
 */
class HdrAdvisor(
    /** 连续这么多帧判定为高光比场景，才开启 HDR。 */
    private val confirmFrames: Int = CONFIRM_FRAMES,
    /** 连续这么多帧不再需要 HDR，才关闭。比开启更慢，避免闪烁。 */
    private val releaseFrames: Int = RELEASE_FRAMES,
) {

    /** 当前是否应该开启 HDR。 */
    var active: Boolean = false
        private set

    private var confirmStreak = 0
    private var releaseStreak = 0

    /** 当前是否有本会话中曾启用过（用于诊断显示）。 */
    var everActivated: Boolean = false
        private set

    /**
     * 提交一帧的判断结果，更新状态。
     *
     * @param wantsHdr 本帧的原始判断（见 [wantsHdr]）。
     * @return 状态是否发生了变化；变化时调用方需要重新绑定会话。
     */
    fun submit(wantsHdr: Boolean): Boolean {
        val before = active
        if (wantsHdr) {
            confirmStreak++
            releaseStreak = 0
            if (!active && confirmStreak >= confirmFrames) {
                active = true
                everActivated = true
            }
        } else {
            releaseStreak++
            confirmStreak = 0
            if (active && releaseStreak >= releaseFrames) {
                active = false
            }
        }
        return before != active
    }

    /** 复位到关闭状态（切换镜头 / 模式时调用）。 */
    fun reset() {
        active = false
        confirmStreak = 0
        releaseStreak = 0
    }

    companion object {

        const val CONFIRM_FRAMES: Int = 2
        const val RELEASE_FRAMES: Int = 4

        /** 高光裁切像素占比超过这个值：亮部已经死白，需要 HDR 拉回细节。 */
        const val HIGHLIGHT_CLIP: Float = 0.06f

        /** 暗部裁切像素占比超过这个值：暗部已经死黑，需要 HDR 拉回细节。 */
        const val SHADOW_CLIP: Float = 0.12f

        /** 亮暗两端同时裁切的最小占比：说明场景的动态范围超出了传感器。 */
        const val BOTH_CLIP_MIN: Float = 0.03f

        /** 动态范围（p95 − p05）超过这个值：画面反差大。 */
        const val WIDE_DYNAMIC_RANGE: Float = 0.78f

        /**
         * 单帧判断：这一帧的场景是否需要 HDR。
         *
         * 规则（命中任意一条）：
         * 1. 高光与暗部**同时**大面积裁切——最典型的逆光 / 大光比，传感器装不下；
         * 2. 高光单独严重裁切（≥ [HIGHLIGHT_CLIP]）——窗边、日出日落、雪地；
         * 3. 反差极大（动态范围 ≥ [WIDE_DYNAMIC_RANGE]）且暗部有裁切。
         *
         * 夜景故意不触发：厂商的 HDR 多帧合成在极暗场景容易拖影，夜景交给 NIGHT 场景处理。
         */
        fun wantsHdr(signal: SceneSignal, scene: SmartScene): Boolean {
            // 夜景 / 弱光不走 HDR：多帧合成在暗光下容易拖影、人脸糊掉
            if (scene == SmartScene.NIGHT || scene == SmartScene.LOW_LIGHT) return false
            val bothClipped = signal.highlightClip >= BOTH_CLIP_MIN && signal.shadowClip >= BOTH_CLIP_MIN
            if (bothClipped) return true
            if (signal.highlightClip >= HIGHLIGHT_CLIP) return true
            val wideRange = (signal.p95 - signal.p05) >= WIDE_DYNAMIC_RANGE
            return wideRange && signal.shadowClip >= SHADOW_CLIP * 0.5f
        }
    }
}
