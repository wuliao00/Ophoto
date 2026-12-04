package com.ophoto.engine.scene

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 自动 HDR 决策测试：单帧判断 + 滞回状态机。 */
class HdrAdvisorTest {

    private fun signal(
        highlightClip: Float = 0f,
        shadowClip: Float = 0f,
        p05: Float = 0.05f,
        p95: Float = 0.92f,
    ) = SceneSignal(highlightClip = highlightClip, shadowClip = shadowClip, p05 = p05, p95 = p95)

    // ── 单帧判断 ────────────────────────────────────────────────────

    @Test fun balancedSceneDoesNotWantHdr() {
        assertFalse(HdrAdvisor.wantsHdr(signal(), SmartScene.STANDARD))
        assertFalse(HdrAdvisor.wantsHdr(signal(), SmartScene.PORTRAIT))
    }

    @Test fun bothEndsClippedWantsHdr() {
        // 逆光：亮部死白、暗部死黑，传感器装不下
        assertTrue(HdrAdvisor.wantsHdr(signal(highlightClip = 0.10f, shadowClip = 0.15f), SmartScene.BACKLIGHT))
    }

    @Test fun severeHighlightClipAloneWantsHdr() {
        // 窗边 / 雪地：主要是亮部溢出
        assertTrue(HdrAdvisor.wantsHdr(signal(highlightClip = 0.08f), SmartScene.SNOW_HIGH_KEY))
    }

    @Test fun wideRangeWithShadowsWantsHdr() {
        assertTrue(HdrAdvisor.wantsHdr(signal(p05 = 0.02f, p95 = 0.90f, shadowClip = 0.10f), SmartScene.STANDARD))
    }

    @Test fun nightNeverWantsHdr() {
        // 夜景即使亮暗都裁切也不走 HDR：多帧合成在暗光下容易拖影
        assertFalse(HdrAdvisor.wantsHdr(signal(highlightClip = 0.20f, shadowClip = 0.30f), SmartScene.NIGHT))
        assertFalse(HdrAdvisor.wantsHdr(signal(highlightClip = 0.20f, shadowClip = 0.30f), SmartScene.LOW_LIGHT))
    }

    @Test fun mildHighlightDoesNotWantHdr() {
        // 轻微高光溢出是正常的，不该触发
        assertFalse(HdrAdvisor.wantsHdr(signal(highlightClip = 0.03f), SmartScene.STANDARD))
    }

    // ── 滞回状态机 ──────────────────────────────────────────────────

    @Test fun needsConsecutiveFramesToActivate() {
        val a = HdrAdvisor(confirmFrames = 2, releaseFrames = 4)
        assertFalse("单帧不应触发（避免误判）", a.submit(true))
        assertFalse(a.active)
        assertTrue("第二帧才开启，并通知调用方重新绑定", a.submit(true))
        assertTrue(a.active)
    }

    @Test fun interruptedStreakDoesNotActivate() {
        val a = HdrAdvisor(confirmFrames = 2, releaseFrames = 4)
        a.submit(true)
        a.submit(false) // 中间插入一帧不需要 HDR
        assertFalse(a.submit(true))
        assertFalse(a.active)
    }

    @Test fun releasingIsSlowerThanActivating() {
        val a = HdrAdvisor(confirmFrames = 2, releaseFrames = 4)
        a.submit(true); a.submit(true)
        assertTrue(a.active)
        // 关闭要等 4 帧，比开启更慢，避免临界光线下闪烁
        assertFalse(a.submit(false)); assertFalse(a.submit(false)); assertFalse(a.submit(false))
        assertTrue("才 3 帧，仍未关闭", a.active)
        assertTrue("第 4 帧关闭并通知调用方", a.submit(false))
        assertFalse(a.active)
    }

    @Test fun oneContradictingFrameRestartsReleaseStreak() {
        val a = HdrAdvisor(confirmFrames = 2, releaseFrames = 4)
        a.submit(true); a.submit(true)
        a.submit(false); a.submit(false)
        a.submit(true) // 又出现一帧高光比
        assertFalse(a.submit(false)); assertFalse(a.submit(false)); assertFalse(a.submit(false))
        assertTrue("释放计数被重置，需要重新数满 4 帧", a.active)
        assertTrue(a.submit(false))
        assertFalse(a.active)
    }

    @Test fun resetRestoresInactive() {
        val a = HdrAdvisor(confirmFrames = 2, releaseFrames = 4)
        a.submit(true); a.submit(true)
        assertTrue(a.active)
        a.reset()
        assertFalse(a.active)
        // 复位后重新数
        assertFalse(a.submit(true))
        assertFalse(a.active)
    }

    @Test fun everActivatedSurvivesReset() {
        val a = HdrAdvisor(confirmFrames = 1, releaseFrames = 1)
        a.submit(true)
        assertTrue(a.active)
        a.reset()
        assertFalse(a.active)
        assertTrue("曾启用过是诊断信息，复位不清", a.everActivated)
    }

    @Test fun noChangeReportsNoRebind() {
        val a = HdrAdvisor(confirmFrames = 2, releaseFrames = 4)
        a.submit(true); a.submit(true)
        // 已开启后继续收到「需要」：状态不变，不该重新绑定
        assertFalse(a.submit(true))
        assertFalse(a.submit(true))
    }
}
