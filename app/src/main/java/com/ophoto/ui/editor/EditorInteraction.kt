package com.ophoto.ui.editor

import com.ophoto.engine.image.CurvePoint
import com.ophoto.engine.image.PhotoEditRecipe
import com.ophoto.engine.metadata.CaptureExifMetadata
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 每张待导出图片都保留自己的拍摄信息，只叠加当前编辑配方。 */
internal fun metadataForRecipe(
    source: CaptureExifMetadata,
    recipe: PhotoEditRecipe,
): CaptureExifMetadata = source.copy(
    filterName = recipe.preset?.name,
    filterStrength = recipe.presetStrength,
)

/**
 * 移动曲线控制点，同时保证横坐标有序。两端点只能纵向移动，避免曲线失去完整定义域。
 */
internal fun moveCurvePoint(
    points: List<CurvePoint>,
    index: Int,
    requestedX: Float,
    requestedY: Float,
): List<CurvePoint> {
    if (index !in points.indices) return points
    val minX = if (index == 0) 0f else (points[index - 1].x + 0.01f).coerceAtMost(1f)
    val maxX = if (index == points.lastIndex) 1f else (points[index + 1].x - 0.01f).coerceAtLeast(0f)
    val nextX = when (index) {
        0 -> 0f
        points.lastIndex -> 1f
        else -> requestedX.coerceIn(minOf(minX, maxX), maxOf(minX, maxX))
    }
    return points.mapIndexed { i, point ->
        if (i == index) CurvePoint(nextX, requestedY.coerceIn(0f, 1f)) else point
    }
}

/** 在扩大后的触控半径内查找最近控制点；坐标以整个曲线组件为基准。 */
internal fun findCurvePointIndex(
    points: List<CurvePoint>,
    touchX: Float,
    touchY: Float,
    width: Float,
    height: Float,
    paddingPx: Float,
    hitRadiusPx: Float,
): Int {
    val drawWidth = (width - paddingPx * 2f).coerceAtLeast(1f)
    val drawHeight = (height - paddingPx * 2f).coerceAtLeast(1f)
    var nearest = -1
    var nearestDistance = Float.POSITIVE_INFINITY
    points.forEachIndexed { index, point ->
        val distance = hypot(
            touchX - (paddingPx + point.x * drawWidth),
            touchY - (paddingPx + (1f - point.y) * drawHeight),
        )
        if (distance <= hitRadiusPx && distance < nearestDistance) {
            nearest = index
            nearestDistance = distance
        }
    }
    return nearest
}

/** 系统剪贴板中的完整、可读配方；不依赖当前滤镜列表或活动图片。 */
internal fun buildRecipeClipboardText(recipe: PhotoEditRecipe): String {
    fun curve(points: List<CurvePoint>) = points.joinToString(" ") {
        "(${(it.x * 100).roundToInt()}%,${(it.y * 100).roundToInt()}%)"
    }
    fun percent(value: Float) = "${(value * 100).roundToInt()}%"
    val hsl = recipe.hslAdjustments.entries.joinToString("\n") { (band, shift) ->
        "HSL.${band.name}: 色相=${shift.hue}, 饱和=${shift.saturation}, 明度=${shift.luminance}"
    }.ifBlank { "HSL: 无调整" }
    return buildString {
        appendLine("Ophoto 当前配方")
        appendLine("预设: ${recipe.preset?.name ?: "原片"} (${recipe.preset?.id ?: "none"})")
        appendLine("预设强度: ${percent(recipe.presetStrength)}")
        appendLine("构图: ${recipe.cropPreset.name}, 旋转=${recipe.rotationQuarterTurns * 90}°, 校正=${recipe.straightenDegrees}°, 镜像=${recipe.mirrorHorizontal}")
        appendLine("综合曲线: ${curve(recipe.masterCurve)}")
        appendLine("红曲线: ${curve(recipe.redCurve)}")
        appendLine("绿曲线: ${curve(recipe.greenCurve)}")
        appendLine("蓝曲线: ${curve(recipe.blueCurve)}")
        appendLine(hsl)
        appendLine("局部光效: ${recipe.localMaskType.name}, EV=${recipe.localMaskEv}, 色温=${recipe.localMaskWarmth}")
        appendLine("画框: ${recipe.frameStyle.name}, 签名=${recipe.customWatermarkText}")
        appendLine("柔光: ${recipe.opticalSoftFilterId.ifBlank { "无" }}, 强度=${percent(recipe.opticalSoftAmount)}")
        appendLine("光晕: ${percent(recipe.halationStrength)}, 乳剂锐度=${percent(recipe.filmAcutanceStrength)}, GR对比=${recipe.grContrastAmount}")
        appendLine("大师色彩: ${recipe.masterColorFamily.name}, 色彩=${percent(recipe.masterColorWeight)}, 影调=${percent(recipe.masterToneWeight)}")
        recipe.preset?.params?.let { p ->
            append("预设参数: EV=${p.exposureEv}, 对比=${p.contrast}, 饱和=${p.saturation}, 自然饱和=${p.vibrance}, 色温=${p.temperature}, 色调=${p.tint}, 高光=${p.highlights}, 阴影=${p.shadows}, 白色=${p.whites}, 黑色=${p.blacks}, 颗粒=${p.grainStrength}/${p.grainSize}, 暗角=${p.vignette}, 褪色=${p.fade}, 锐度=${p.sharpness}")
        }
    }
}
