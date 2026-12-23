package com.ophoto.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * Ophoto v2 图标系统 —— 24 网格 / 1.75 描边 / 圆头圆角。
 *
 * 与 v2 交互原型逐枚对齐（闪光、网格、定时、画幅、水平仪、翻转、AI 星芒……）。
 * 线性单色：选中只换 tint，不铺底色块。`Icon(imageVector, tint = ...)` 会给
 * 描边与填充一起上色，因此图标本身只用黑色画路径。
 */
object OphotoV2Icons {
    val Bolt = lineIcon("Bolt", "M13 2 4 14h6l-1 8 9-12h-6l1-8z")
    val BoltOff = lineIcon("BoltOff", "M13 2 4 14h6l-1 8 9-12h-6l1-8z", "M3 3l18 18")
    val Grid = lineIcon("Grid", "M5.5 3.5H18.5A2 2 0 0 1 20.5 5.5V18.5A2 2 0 0 1 18.5 20.5H5.5A2 2 0 0 1 3.5 18.5V5.5A2 2 0 0 1 5.5 3.5Z", "M3.5 9.2h17M3.5 14.8h17M9.2 3.5v17M14.8 3.5v17")
    val Timer = lineIcon("Timer", "M4 13.5A8 8 0 1 0 20 13.5A8 8 0 1 0 4 13.5Z", "M12 9.5v4.2l3 1.8M9 2h6")
    val Frame = lineIcon("Frame", "M6 5.5H18A2.5 2.5 0 0 1 20.5 8V16A2.5 2.5 0 0 1 18 18.5H6A2.5 2.5 0 0 1 3.5 16V8A2.5 2.5 0 0 1 6 5.5Z", "M8 9.5v5M16 9.5v5")
    val Level = lineIcon("Level", "M2.5 12h6.6M14.9 12h6.6", "M9.4 12A2.6 2.6 0 1 0 14.6 12A2.6 2.6 0 1 0 9.4 12Z")
    val Flip = lineIcon("Flip", "M20 12a8 8 0 1 1-2.6-5.9", "M17.5 2.8v4.4h-4.4", "M8.8 12A3.2 3.2 0 1 0 15.2 12A3.2 3.2 0 1 0 8.8 12Z")
    val Image = lineIcon("Image", "M6 4.5H18A2.5 2.5 0 0 1 20.5 7V17A2.5 2.5 0 0 1 18 19.5H6A2.5 2.5 0 0 1 3.5 17V7A2.5 2.5 0 0 1 6 4.5Z", "M7.2 9.6A1.6 1.6 0 1 0 10.4 9.6A1.6 1.6 0 1 0 7.2 9.6Z", "M4.5 17.5 9.5 13l3.4 3 3-2.4 3.6 3.4")
    val Sliders = lineIcon("Sliders", "M5 4v6M5 14v6M12 4v10M12 18v2M19 4v2M19 10v10", "M3 12A2 2 0 1 0 7 12A2 2 0 1 0 3 12Z", "M10 16A2 2 0 1 0 14 16A2 2 0 1 0 10 16Z", "M17 8A2 2 0 1 0 21 8A2 2 0 1 0 17 8Z")
    val Sun = lineIcon("Sun", "M7.8 12A4.2 4.2 0 1 0 16.2 12A4.2 4.2 0 1 0 7.8 12Z", "M12 2.2v2.6M12 19.2v2.6M2.2 12h2.6M19.2 12h2.6M5.2 5.2l1.8 1.8M17 17l1.8 1.8M18.8 5.2 17 7M7 17l-1.8 1.8")
    val Crop = lineIcon("Crop", "M6.5 2.5v15h15", "M2.5 6.5h15v15")
    val Dots = lineIcon("Dots", "M3.5 12A1.5 1.5 0 1 0 6.5 12A1.5 1.5 0 1 0 3.5 12Z", "M10.5 12A1.5 1.5 0 1 0 13.5 12A1.5 1.5 0 1 0 10.5 12Z", "M17.5 12A1.5 1.5 0 1 0 20.5 12A1.5 1.5 0 1 0 17.5 12Z")
    val Spark = lineIcon("Spark", "M12 2.5 13.8 9.2 20.5 11l-6.7 1.8L12 19.5l-1.8-6.7L3.5 11l6.7-1.8z")
    val Chevron = lineIcon("Chevron", "M6 9l6 6 6-6")
    val Arrow = lineIcon("Arrow", "M4 12h15M13 6l6 6-6 6")
    val Signal = lineIcon("Signal", "M3 17.5v3M7.5 14.5v6M12 11.5v9M16.5 7.5v13")
    val Wifi = lineIcon("Wifi", "M2.5 8.5a14 14 0 0 1 19 0M5.5 12a10 10 0 0 1 13 0M8.5 15.5a5.6 5.6 0 0 1 7 0", "M10.8 19A1.2 1.2 0 1 0 13.2 19A1.2 1.2 0 1 0 10.8 19Z")
    val Battery = icon("Battery", stroke("M5 7H16A3 3 0 0 1 19 10V14A3 3 0 0 1 16 17H5A3 3 0 0 1 2 14V10A3 3 0 0 1 5 7Z"), stroke("M21.5 10.5v3"), fill("M4.5 9.5h8v5h-8z"))
    val ChevronLeft = lineIcon("ChevronLeft", "M14.5 5.5 8 12l6.5 6.5")
    val Heart = lineIcon("Heart", "M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z")
    val Share = lineIcon("Share", "M15.4 5.5A2.6 2.6 0 1 0 20.6 5.5A2.6 2.6 0 1 0 15.4 5.5Z", "M3.4 12A2.6 2.6 0 1 0 8.6 12A2.6 2.6 0 1 0 3.4 12Z", "M15.4 18.5A2.6 2.6 0 1 0 20.6 18.5A2.6 2.6 0 1 0 15.4 18.5Z", "M8.3 13.3l7.4 4.2M15.7 6.5l-7.4 4.2")
    val Trash = lineIcon("Trash", "M3.5 6.5h17M8.5 6.5V4h7v2.5M5.5 6.5l1 14h11l1-14M10 11v6M14 11v6")
    val Edit = lineIcon("Edit", "M4 20h4.2L19 9.2a2.3 2.3 0 0 0-3.2-3.2L5 16.8V20z", "M14.2 7.8l3.2 3.2")
    val Check = lineIcon("Check", "M5 12.5l4.6 4.6L19 6.8")
    val Info = icon("Info", stroke("M3.5 12A8.5 8.5 0 1 0 20.5 12A8.5 8.5 0 1 0 3.5 12Z"), stroke("M12 11v5.4"), fill("M11.1 8A0.9 0.9 0 1 0 12.9 8A0.9 0.9 0 1 0 11.1 8Z"))
    val Shield = lineIcon("Shield", "M12 3.2l7 3v6.2c0 4.1-3.1 6.8-7 8.4-3.9-1.6-7-4.3-7-8.4V6.2z", "M9 11.8l2.2 2.2 4-4")
    val Pose = lineIcon("Pose", "M9.6 5.2A2.4 2.4 0 1 0 14.4 5.2A2.4 2.4 0 1 0 9.6 5.2Z", "M12 8.6v5.4M7.2 11.2l4.8 2.8 4.8-2.8M9.2 20l2.8-5.4L14.8 20")
    val Stab = lineIcon("Stab", "M6.5 7H17.5A3 3 0 0 1 20.5 10V15.5A3 3 0 0 1 17.5 18.5H6.5A3 3 0 0 1 3.5 15.5V10A3 3 0 0 1 6.5 7Z", "M8.8 12.7A3.2 3.2 0 1 0 15.2 12.7A3.2 3.2 0 1 0 8.8 12.7Z", "M1 10.2v5.2M23 10.2v5.2")
    val Aperture = lineIcon("Aperture", "M3.5 12A8.5 8.5 0 1 0 20.5 12A8.5 8.5 0 1 0 3.5 12Z", "M12 3.5v8.5M12 12l7.4 4.3M12 12 4.6 16.3")
    val Mark = lineIcon("Mark", "M8 3.5H16A4.5 4.5 0 0 1 20.5 8V16A4.5 4.5 0 0 1 16 20.5H8A4.5 4.5 0 0 1 3.5 16V8A4.5 4.5 0 0 1 8 3.5Z", "M7 13.5h10M7 16.5h6M8.6 7.5v3M12.4 7.5v3M16.2 7.5v3")
    /** 收藏已选中时使用（实心）。 */
    val HeartFilled = fillIcon("HeartFilled", "M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z")
}

private fun stroke(d: String): Pair<String, Boolean> = d to false
private fun fill(d: String): Pair<String, Boolean> = d to true

private fun lineIcon(name: String, vararg paths: String): ImageVector =
    icon(name, *paths.map { stroke(it) }.toTypedArray())

private fun fillIcon(name: String, path: String): ImageVector =
    icon(name, fill(path))

private fun icon(name: String, vararg paths: Pair<String, Boolean>): ImageVector {
    val builder = ImageVector.Builder(
        name = "OphotoV2$name",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )
    paths.forEach { (d, filled) ->
        val nodes = PathParser().parsePathString(d).toNodes()
        if (filled) {
            builder.addPath(nodes, fill = SolidColor(Color.Black))
        } else {
            builder.addPath(
                pathData = nodes,
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }
    return builder.build()
}



