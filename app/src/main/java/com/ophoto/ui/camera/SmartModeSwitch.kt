package com.ophoto.ui.camera

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ophoto.data.local.SmartCaptureMode
import com.ophoto.ui.theme.BrassGold
import com.ophoto.ui.theme.MaterialHairline
import com.ophoto.ui.theme.TextOnAccent
import com.ophoto.ui.theme.TextSecondary

/**
 * 懒人 / 专业 双模式开关
 *
 * 首页最显眼的一个控件，也是唯一需要用户做选择的控件：
 * - 懒人：识别场景 → 自动滤镜 → 按快门即出片；
 * - 专业：识别场景 → 自动调曝光/白平衡 → 色彩由你决定。
 *
 * 设计落点：
 * - Clarity：两个词、两枚图标，没有第三种状态；选中态金底黑字，对比明确；
 * - Deference：半透明材质浮在画面上，遮挡面积只有一个拇指大小；
 * - Depth：滑块带轻微弹性地从一侧滑到另一侧，浮在轨道之上并投下阴影，
 *   像一枚可以拨动的实体拨杆，无需说明书就能理解。
 */
@Composable
fun SmartModeSwitch(
    mode: SmartCaptureMode,
    onSelect: (SmartCaptureMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    SmartModeSwitchBody(mode, onSelect, modifier)
}

@Composable
private fun SmartModeSwitchBody(
    mode: SmartCaptureMode,
    onSelect: (SmartCaptureMode) -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(999.dp)
    BoxWithConstraints(
        modifier = modifier
            .width(212.dp)
            .height(44.dp)
            .clip(shape)
            .background(Color(0x8C0B0C0F), shape)
            .border(0.7.dp, MaterialHairline, shape)
            .padding(3.dp),
    ) {
        val thumbWidth = maxWidth / 2
        val thumbOffset by animateDpAsState(
            targetValue = if (mode == SmartCaptureMode.LAZY) 0.dp else thumbWidth,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
            label = "smartModeThumb",
        )
        SmartModeThumb(thumbWidth, thumbOffset)
        Row(modifier = Modifier.fillMaxSize()) {
            SmartCaptureMode.entries.forEach { target ->
                SmartModeOption(target, target == mode, onSelect, Modifier.weight(1f))
            }
        }
    }
}

/** 滑块：金色实体拨杆，带浮起阴影（Depth）。 */
@Composable
private fun SmartModeThumb(thumbWidth: androidx.compose.ui.unit.Dp, offset: androidx.compose.ui.unit.Dp) {
    val pill = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .offset(x = offset)
            .width(thumbWidth)
            .fillMaxHeight()
            .shadow(elevation = 6.dp, shape = pill, clip = false)
            .clip(pill)
            .background(BrassGold),
    )
}

/** 单个选项：整块可点，按下轻微缩小。 */
@Composable
private fun SmartModeOption(
    target: SmartCaptureMode,
    selected: Boolean,
    onSelect: (SmartCaptureMode) -> Unit,
    modifier: Modifier,
) {
    val interaction = remember(target) { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clickable(interactionSource = interaction, indication = null) {
                if (!selected) onSelect(target)
            }
            .semantics {
                role = Role.Tab
                this.selected = selected
                contentDescription = "${target.label}模式" + if (selected) "，已选中" else ""
            }
            .scale(if (pressed) 0.96f else 1f),
        contentAlignment = Alignment.Center,
    ) {
        ModeSwitchFace(target, selected)
    }
}

/** 选项内容：图标 + 文字，选中金底黑字。 */
@Composable
private fun ModeSwitchFace(target: SmartCaptureMode, selected: Boolean) {
    val icon: ImageVector = when (target) {
        SmartCaptureMode.LAZY -> Icons.Rounded.AutoAwesome
        SmartCaptureMode.PRO -> Icons.Rounded.Tune
    }
    val tint = if (selected) TextOnAccent else TextSecondary
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(
            text = target.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = tint,
            maxLines = 1,
        )
    }
}
