package com.ophoto.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Ophoto v2 设计令牌 —— 与《Ophoto v2 交互原型（优化版）》的「设计系统」逐项对应。
 *
 * 三条硬约束（任何页面都不得突破）：
 *  1. 一屏一金：同一屏只允许一个金色实心元素；其余选中态只用金色描边 / 文字。
 *  2. 信息 ≤ 2 条：悬浮信息最多两条（AI 建议 + 系统状态），第三条收进「更多」。
 *  3. 触控 ≥ 44dp：所有可点区域不小于 44×44dp，图标按钮一律正圆、间距不小于 8dp。
 *
 * 暗色用于看图的取景器与图库；设置页是读文字的，用纸面底。字号、间距、金色与图标
 * 仍是同一套令牌。
 */
object OphotoV2Palette {
    /** 取景底色 */
    val Bg = Color(0xFF0C0C0D)
    val Surface = Color(0xFF141416)
    val Surface2 = Color(0xFF1A1A1D)

    /** 细线：rgba(255,255,255,.09) / 强调线 .2 */
    val Line = Color(0x17FFFFFF)
    val LineStrong = Color(0x33FFFFFF)

    /** 主文字 / 62% 次文字 / 40% 辅助 */
    val Ink = Color(0xFFF4F1E9)
    val Muted = Color(0x9EF4F1E9)
    val Faint = Color(0x66F4F1E9)

    /** 唯一主操作金 + 选中描边金 + 金色洗底 */
    val Gold = Color(0xFFF4CE84)
    val GoldDeep = Color(0xFFC9973F)
    val GoldSoft = Color(0x24F4CE84)

    /** 设置页纸面 */
    val Paper = Color(0xFFF2EFE7)
    val PaperCard = Color(0xFFFFFDF8)
    val PaperInk = Color(0xFF1A1408)
    val PaperMuted = Color(0x851A1408)
    val PaperFaint = Color(0x731A1408)
    val PaperLine = Color(0x121A1408)
    val PaperBorder = Color(0x141A1408)
    val PaperSwitchOff = Color(0x291A1408)
    val PaperGoldDeep = Color(0xFFA8762A)

    /** 状态 */
    val Ok = Color(0xFF7BC48A)
    val Danger = Color(0xFFE4634F)

    /** 悬浮胶囊：rgba(12,12,14,.66) + rgba(255,255,255,.12) 描边 */
    val Glass = Color(0xA80C0C0E)
    val GlassLine = Color(0x1FFFFFFF)
    val Sheet = Color(0xFF161618)
    val SheetScrim = Color(0x80000000)
}

/**
 * 字体阶梯（Display 44/52 · Title 28/36 · Headline 20/28 · Body 15/24 · Caption 12/18 · Mono 11/16）。
 * 中文走系统字族回退；参数读数一律等宽、等宽数字，避免实时数值跳动。
 */
object OphotoV2Type {
    val Display = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 44.sp,
        lineHeight = 52.sp,
        letterSpacing = (-0.02).em,
    )

    val Title = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.02).em,
    )

    val Headline = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.01).em,
    )

    val Body = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 24.sp,
    )

    val Caption = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
    )

    val Mono = TextStyle(
        fontFamily = ReadingFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.02.em,
        fontFeatureSettings = "tnum",
    )
}

/** 4 的倍数，一档到底。 */
object OphotoV2Space {
    val x1 = 4.dp
    val x2 = 8.dp
    val x3 = 12.dp
    val x4 = 16.dp
    val x5 = 24.dp
    val x6 = 32.dp
    val x7 = 48.dp
}

/** 胶囊全圆，控件 14，容器 20，缩略图 10，小标签 6；图标按钮永远正圆。 */
object OphotoV2Shape {
    val Tag = RoundedCornerShape(6.dp)
    val Thumb = RoundedCornerShape(10.dp)
    val Control = RoundedCornerShape(14.dp)
    val Container = RoundedCornerShape(20.dp)
    val Sheet = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    val SheetDark = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val Pill = RoundedCornerShape(percent = 50)
}

/** 触控底线：所有可点区域不得小于这个边长。 */
const val OphotoV2MinTouchDp = 44
