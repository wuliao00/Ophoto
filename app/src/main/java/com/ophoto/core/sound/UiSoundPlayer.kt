package com.ophoto.core.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import com.ophoto.R
import com.ophoto.core.log.SafeLogger

/**
 * 界面音效 · UiSoundPlayer
 *
 * 只负责「模式切换」这类有明确结果的轻提示音：
 * - SoundPool 预加载，延迟在几十毫秒内，不会拖慢交互；
 * - 完全尊重系统：静音 / 振动模式不响，媒体音量为 0 不响，耳机照常播放；
 * - [enabled] 为 false（用户在设置里关闭）时完全静默。
 *
 * Deference：音效只确认操作，不喧宾夺主——短、轻、单声道。
 */
class UiSoundPlayer(context: Context) {

    enum class Cue { MODE_LAZY, MODE_PRO, POSE_SWITCH, POSE_MATCHED }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    var enabled: Boolean = true

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val lazyId: Int = soundPool.load(context, R.raw.mode_lazy, 1)
    private val proId: Int = soundPool.load(context, R.raw.mode_pro, 1)
    private val poseId: Int = soundPool.load(context, R.raw.pose_switch, 1)
    private val matchId: Int = soundPool.load(context, R.raw.pose_matched, 1)

    fun play(cue: Cue) {
        if (!enabled) return
        val manager = audioManager
        if (manager != null) {
            // 静音 / 振动模式下不发声
            if (manager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        }
        val id = when (cue) {
            Cue.MODE_LAZY -> lazyId
            Cue.MODE_PRO -> proId
            Cue.POSE_SWITCH -> poseId
            Cue.POSE_MATCHED -> matchId
        }
        // 姿势切换是高频轻操作，音量比模式切换更收敛（Deference）；
        // 达标音是「可以拍了」的确认，给足音量但只响一次
        val volume = when (cue) {
            Cue.POSE_SWITCH -> 0.55f
            Cue.POSE_MATCHED -> 0.8f
            else -> 0.9f
        }
        runCatching { soundPool.play(id, volume, volume, 1, 0, 1f) }
            .onFailure { SafeLogger.warn(TAG, "play failed: ${it.javaClass.simpleName}") }
    }

    fun release() {
        runCatching { soundPool.release() }
    }

    private companion object {
        const val TAG = "UiSoundPlayer"
    }
}
