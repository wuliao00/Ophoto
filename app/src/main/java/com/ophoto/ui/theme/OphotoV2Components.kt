package com.ophoto.ui.theme

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Ophoto v2 共用控件。全部遵守三条硬约束：触控 ≥44dp、选中不铺金色实心块
 * （唯一主操作除外）、一屏最多两条悬浮信息。
 */

/** 顶部胶囊：34dp 视觉高度 + 44dp 触控高度。 */
@Composable
fun V2GlassChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(OphotoV2Shape.Pill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics {
                role = Role.Button
                if (contentDescription != null) this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .scale(if (pressed) 0.97f else 1f)
                .clip(OphotoV2Shape.Pill)
                .background(OphotoV2Palette.Glass)
                .border(1.dp, OphotoV2Palette.GlassLine, OphotoV2Shape.Pill)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** 右缘 44dp 正圆快捷键：选中 = 金色描边 + 金色图标 + 14% 金洗底，绝不铺满金色圆。 */
@Composable
fun V2RoundKey(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .size(44.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
                stateDescription = if (selected) "开启" else "关闭"
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .scale(if (pressed) 0.94f else 1f)
                .clip(CircleShape)
                .background(if (selected) OphotoV2Palette.GoldSoft else OphotoV2Palette.Glass)
                .border(
                    width = 1.dp,
                    color = if (selected) OphotoV2Palette.Gold.copy(alpha = 0.55f) else OphotoV2Palette.GlassLine,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) OphotoV2Palette.Gold else Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
        if (!badge.isNullOrEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 0.dp, bottom = 0.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(OphotoV2Palette.Gold)
                    .padding(horizontal = 3.dp, vertical = 1.dp),
            ) {
                Text(
                    text = badge,
                    style = OphotoV2Type.Mono.copy(fontSize = 8.5.sp, lineHeight = 10.sp),
                    color = OphotoV2Palette.PaperInk,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/** 底部工具行单项：19dp 线性图标 + 9.5dp 标签，选中只换金色文字。 */
@Composable
fun V2ToolItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Column(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .scale(if (pressed) 0.96f else 1f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription ?: label
                stateDescription = if (active) "已选中" else "未选中"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) OphotoV2Palette.Gold else OphotoV2Palette.Ink.copy(alpha = 0.72f),
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            fontSize = 9.5.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (active) OphotoV2Palette.Gold else OphotoV2Palette.Ink.copy(alpha = 0.72f),
            maxLines = 1,
        )
    }
}

/** 设置页纸面开关：52×32 轨道，整行 44dp 触控。 */
@Composable
fun V2PaperSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val knobX by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "v2PaperSwitchKnob",
    )
    Box(
        modifier = modifier
            .height(44.dp)
            .width(52.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(OphotoV2Shape.Pill)
                .background(if (checked) OphotoV2Palette.Gold else OphotoV2Palette.PaperSwitchOff),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .padding(start = 3.dp)
                    .offset(x = knobX)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

/** 设置页分段控件：深墨选中，金色不参与（一屏一金）。 */
@Composable
fun V2PaperSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(OphotoV2Shape.Pill)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(OphotoV2Shape.Pill)
                .background(OphotoV2Palette.PaperLine.copy(alpha = 0.14f))
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clip(OphotoV2Shape.Pill)
                        .background(if (selected) OphotoV2Palette.PaperInk else Color.Transparent)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(index) }
                        .semantics {
                            role = Role.Tab
                            stateDescription = if (selected) "已选中" else "未选中"
                        }
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) OphotoV2Palette.Paper else OphotoV2Palette.PaperMuted,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 纸面卡片：20dp 圆角，1px 暖边，极轻投影感留给背景渐变。 */
@Composable
fun V2PaperCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(OphotoV2Shape.Container)
            .background(OphotoV2Palette.PaperCard)
            .border(1.dp, OphotoV2Palette.PaperBorder, OphotoV2Shape.Container),
    ) {
        content()
    }
}

/** 小圆按钮（图库详情 / 返回）：40dp 视觉圆 + 44dp 触控。 */
@Composable
fun V2CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    dark: Boolean = false,
    selected: Boolean = false,
    size: Dp = 40.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier = modifier
            .size(maxOf(size, 44.dp))
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .scale(if (pressed) 0.94f else 1f)
                .clip(CircleShape)
                .background(
                    when {
                        selected -> OphotoV2Palette.GoldSoft
                        dark -> Color(0x0D1A1408)
                        else -> Color(0x8C141416)
                    },
                )
                .border(
                    width = 1.dp,
                    color = when {
                        selected -> OphotoV2Palette.Gold.copy(alpha = 0.5f)
                        dark -> Color(0x1F1A1408)
                        else -> Color(0x29FFFFFF)
                    },
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = when {
                    selected -> OphotoV2Palette.Gold
                    dark -> OphotoV2Palette.PaperInk
                    else -> tint
                },
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/** 手机内 toast：底部居中、1.8s 自动消失（由调用方维护显示状态）。 */
@Composable
fun BoxScope.V2ToastPill(
    text: String?,
    modifier: Modifier = Modifier,
    bottomPad: Dp = 32.dp,
) {
    if (text.isNullOrEmpty()) return
    Box(
        modifier = modifier
            .align(Alignment.BottomCenter)
            .padding(start = 24.dp, end = 24.dp, top = 32.dp, bottom = bottomPad)
            .clip(OphotoV2Shape.Pill)
            .background(Color(0xF0141416))
            .border(1.dp, OphotoV2Palette.GlassLine, OphotoV2Shape.Pill)
            .padding(horizontal = 15.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            style = OphotoV2Type.Caption,
            fontSize = 11.5.sp,
            color = OphotoV2Palette.Ink,
            maxLines = 1,
        )
    }
}
