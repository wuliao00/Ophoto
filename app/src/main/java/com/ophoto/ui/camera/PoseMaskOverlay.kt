package com.ophoto.ui.camera

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.NavigateBefore
import androidx.compose.material.icons.rounded.NavigateNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ophoto.engine.pose.PoseGuide
import com.ophoto.engine.pose.PoseTemplate
import com.ophoto.ui.theme.BrassGold
import com.ophoto.ui.theme.OphotoShape
import com.ophoto.ui.theme.OpticalEmerald

/**
 * 姿势蒙版 · PoseMaskOverlay
 *
 * 在取景画面上叠一个半透明的姿势剪影，模特照着摆、摄影师照着框。
 *
 * 遵循四大设计原则：
 * - Clarity：只有线条和头部圆，没有多余装饰；头部（视觉落点）用唯一强调色标记。
 * - Deference：剪影是细线 + 很淡的填充，取景内容始终是主角；控件几秒后随工具栏隐去，
 *   只留剪影；长按画面进入纯构图模式时整层隐藏。
 * - Depth：线条下方铺一层更宽、更淡的光晕，让剪影「浮」在画面之上而不是贴在画面上；
 *   出现 / 切换时有淡入与轻微呼吸。
 * - 极简主义：一个姿势只保留最能被认出的几条线。
 */
@Composable
fun PoseMaskOverlay(
    pose: PoseTemplate,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(durationMillis = if (visible) 260 else 180),
        label = "poseMaskAlpha",
    )
    // 切换姿势时轻微呼吸，提示「换了一个人形」：每换一个 pose.id，从 1 回落到 0
    val breathe = androidx.compose.runtime.remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(pose.id) {
        breathe.snapTo(1f)
        breathe.animateTo(0f, tween(durationMillis = 220))
    }
    val breatheValue = breathe.value
    if (alpha <= 0.01f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        // 设计画框：3:4 竖构图，等比缩放并居中
        val boxH = minOf(h, w / PoseGuide.DESIGN_ASPECT)
        val boxW = boxH * PoseGuide.DESIGN_ASPECT
        val left = (w - boxW) / 2f
        val top = (h - boxH) / 2f

        fun px(x: Float) = left + x * boxW
        fun py(y: Float) = top + y * boxH

        val stroke = 2.2.dp.toPx()
        val glowStroke = 7.dp.toPx()
        val lineColor = Color.White.copy(alpha = 0.62f * alpha)
        val glowColor = BrassGold.copy(alpha = 0.16f * alpha)
        val fillColor = Color.White.copy(alpha = 0.05f * alpha)
        val headColor = BrassGold.copy(alpha = 0.80f * alpha)

        // 剪影整体呼吸：切换时轻微放大再回位（withTransform 自动 save / restore）
        val breatheScale = 1f + 0.015f * breatheValue
        withTransform({
            scale(breatheScale, breatheScale, pivot = Offset(w / 2f, h * 0.52f))
        }) {
            val path = Path()
            pose.strokes.forEach { stroke ->
                val pts = stroke.points
                if (pts.size < 2) return@forEach
                path.moveTo(px(pts[0].x), py(pts[0].y))
                for (i in 1 until pts.size) path.lineTo(px(pts[i].x), py(pts[i].y))
            }
            // Depth：先铺光晕，再画细线
            drawPath(path, glowColor, style = Stroke(width = glowStroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(path, lineColor, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(
                color = fillColor,
                radius = pose.headRadius * boxH,
                center = Offset(px(pose.headCenter.x), py(pose.headCenter.y)),
            )
            // 头部：视觉落点，用强调色
            drawCircle(
                color = headColor,
                radius = pose.headRadius * boxH,
                center = Offset(px(pose.headCenter.x), py(pose.headCenter.y)),
                style = Stroke(width = stroke),
            )
        }
    }
}

/**
 * 姿势引导控制条：切换 / 翻转 / 关闭，以及一句给模特的动作提示。
 * 放在快门上方，FULL 密度下出现；工具栏自动隐去时一并淡出，只留剪影。
 */
@Composable
fun PoseGuideBar(
    pose: PoseTemplate,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onMirror: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    mirrored: Boolean = false,
    matchHint: String? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 一句动作提示（Clarity：直接告诉模特怎么做）
        Row(
            modifier = Modifier
                .clip(OphotoShape.Chip)
                .background(Color(0xCC0B0D12)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${pose.id.label} · ${pose.modelHint}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        // 实时匹配提示：当前摆的姿势与模板的接近程度（端侧骨架比对，约 1.5s 刷新）
        if (!matchHint.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .clip(OphotoShape.Chip)
                    .background(BrassGold.copy(alpha = 0.16f)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = matchHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = BrassGold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                )
            }
        }
        Row(
            modifier = Modifier
                .clip(OphotoShape.Chip)
                .background(Color(0xB30B0D12))
                .border(0.8.dp, Color.White.copy(alpha = 0.10f), OphotoShape.Chip)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            PoseBarButton(
                icon = { Icon(Icons.Rounded.NavigateBefore, contentDescription = "上一个姿势", modifier = Modifier.size(20.dp)) },
                label = "上一个姿势",
                onClick = onPrevious,
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(Color.White.copy(alpha = 0.12f)),
            )
            PoseBarButton(
                icon = { Icon(Icons.Rounded.Flip, contentDescription = "左右翻转", modifier = Modifier.size(18.dp)) },
                label = if (mirrored) "已翻转" else "左右翻转",
                onClick = onMirror,
                highlighted = mirrored,
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(Color.White.copy(alpha = 0.12f)),
            )
            PoseBarButton(
                icon = { Icon(Icons.Rounded.NavigateNext, contentDescription = "下一个姿势", modifier = Modifier.size(20.dp)) },
                label = "下一个姿势",
                onClick = onNext,
            )
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(Color.White.copy(alpha = 0.12f)),
            )
            PoseBarButton(
                icon = { Icon(Icons.Rounded.Close, contentDescription = "关闭姿势蒙版", modifier = Modifier.size(18.dp)) },
                label = "关闭",
                onClick = onClose,
            )
        }
    }
}

@Composable
private fun PoseBarButton(
    icon: @Composable () -> Unit,
    label: String,
    onClick: () -> Unit,
    highlighted: Boolean = false,
) {
    val tint = if (highlighted) BrassGold else Color.White.copy(alpha = 0.88f)
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label }
            .background(if (highlighted) BrassGold.copy(alpha = 0.16f) else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides tint,
        ) {
            icon()
        }
    }
}
