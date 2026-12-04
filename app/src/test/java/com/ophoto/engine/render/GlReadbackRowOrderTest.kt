package com.ophoto.engine.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GL 回读的行序。
 *
 * 这组测试锁住一个曾经存在、且很难在真机上靠肉眼发现的方向性 bug：
 * 回读出的像素上下颠倒。场景识别只统计亮度与色彩，对颠倒不敏感，
 * 所以问题一直没暴露；直到姿势检测接进来——人会头朝下，模板永远对不上。
 */
class GlReadbackRowOrderTest {

    @Test fun topOutputRowReadsTheBottomGlRow() {
        // GL 原点在左下：屏幕最上面一行 = GL 最底行
        assertEquals(191, GlLutPreviewView.readbackSourceRow(y = 0, h = 192, srcH = 192))
    }

    @Test fun bottomOutputRowReadsGlRowZero() {
        // 屏幕最下面一行 = GL 第 0 行
        assertEquals(0, GlLutPreviewView.readbackSourceRow(y = 191, h = 192, srcH = 192))
    }

    @Test fun rowsAreStrictlyReversedSoNothingIsDuplicated() {
        val rows = (0 until 64).map { GlLutPreviewView.readbackSourceRow(it, 64, 64) }
        // 一一对应、没有重复：否则会出现某一行被读两次、另一行丢失
        assertEquals(64, rows.toSet().size)
        // 自上而下严格递减：输出的行号越大，读的 GL 行号越小
        assertEquals(rows.sortedDescending(), rows)
    }

    @Test fun downscalingKeepsTopAndBottomAnchors() {
        // 输出 32 行、源 192 行：每一输出行代表源图 6 行宽的一条带。
        // 首行读的是「最顶那条带」(186..191) 的底行，末行读的是「最底那条带」(0..5) 的顶行 0。
        assertEquals(186, GlLutPreviewView.readbackSourceRow(0, 32, 192))
        assertEquals(0, GlLutPreviewView.readbackSourceRow(31, 32, 192))
        // 条带内自上而下仍严格递减
        assertEquals(180, GlLutPreviewView.readbackSourceRow(1, 32, 192))
    }

    @Test fun resultNeverLeavesTheSource() {
        for (h in intArrayOf(1, 7, 256)) {
            for (srcH in intArrayOf(1, 100, 1920)) {
                for (y in 0 until h) {
                    val r = GlLutPreviewView.readbackSourceRow(y, h, srcH)
                    assertTrue("y=$y h=$h srcH=$srcH -> $r", r in 0 until srcH)
                }
            }
        }
    }

    @Test fun degenerateSizesDoNotCrash() {
        assertEquals(0, GlLutPreviewView.readbackSourceRow(0, 0, 100))
        assertEquals(0, GlLutPreviewView.readbackSourceRow(0, 10, 0))
    }

    @Test fun maxReadbackEdgeIsLargeEnoughForPoseDetection() {
        // 姿势检测要求肩宽 ≥ 3.5% 画面宽；最长边 256 时约 9 px，足够看清。
        // 这个上限若被调回 160，远处的模特就检测不到——用测试把它钉住。
        assertTrue(GlLutPreviewView.MAX_READBACK_EDGE >= 256)
    }
}
