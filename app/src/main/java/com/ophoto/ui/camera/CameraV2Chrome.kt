package com.ophoto.ui.camera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ophoto.data.local.SmartCaptureMode
import com.ophoto.engine.camera.CameraCaptureMode
import com.ophoto.engine.camera.ViewfinderAspectRatio
import com.ophoto.engine.focal.FocalAdvisor
import com.ophoto.engine.focal.FocalAdvice
import com.ophoto.ui.theme.OphotoV2Icons
import com.ophoto.ui.theme.OphotoV2Palette
import com.ophoto.ui.theme.OphotoV2Shape
import com.ophoto.ui.theme.OphotoV2Type
import com.ophoto.ui.theme.V2GlassChip
import com.ophoto.ui.theme.V2RoundKey
import com.ophoto.ui.theme.V2ToolItem
import kotlin.math.abs

/**
 * Ophoto v2 取景器镀铬层：
 *  顶部 1 条状态行（EV + 模式） · 右缘 5 枚快捷键 · 底部 AI 一句 · 焦段条 · 快门行 · 工具行。
 * 所有可点区域 ≥44dp；选中的快捷键只用金色描边 + 金色图标，不铺金色圆。
 */

/** 顶部：EV 胶囊 + 模式胶囊，只占一行。 */
@Composable
fun CameraV2TopBar(
    evLabel: String,
    evAdjusted: Boolean,
    modeLabel: String,
    onEvClick: () -> Unit,
    onModeClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        V2GlassChip(
            onClick = onEvClick,
            contentDescription = "曝光补偿，当前 $evLabel，点击切换",
        ) {
            Text(
                text = "EV",
                style = OphotoV2Type.Mono.copy(fontSize = 11.5.sp),
                color = OphotoV2Palette.Ink.copy(alpha = 0.72f),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = evLabel,
                style = OphotoV2Type.Mono.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = if (evAdjusted) OphotoV2Palette.Gold else OphotoV2Palette.Ink,
            )
        }
        V2GlassChip(
            onClick = onModeClick,
            contentDescription = "拍摄模式，当前 $modeLabel，点击切换",
        ) {
            Text(
                text = modeLabel,
                style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = OphotoV2Palette.Ink,
            )
            Spacer(Modifier.width(3.dp))
            Icon(
                imageVector = OphotoV2Icons.Chevron,
                contentDescription = null,
                tint = OphotoV2Palette.Ink.copy(alpha = 0.72f),
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** 右缘五枚 44dp 正圆快捷键：闪光 · 网格 · 定时 · 画幅 · 水平仪。 */
@Composable
fun CameraV2SideKeys(
    flashOn: Boolean,
    flashDescription: String,
    gridOn: Boolean,
    timerSeconds: Int,
    aspect: ViewfinderAspectRatio,
    levelOn: Boolean,
    onFlash: () -> Unit,
    onGrid: () -> Unit,
    onTimer: () -> Unit,
    onFrame: () -> Unit,
    onLevel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        V2RoundKey(
            icon = if (flashOn) OphotoV2Icons.Bolt else OphotoV2Icons.BoltOff,
            contentDescription = flashDescription,
            selected = flashOn,
            onClick = onFlash,
        )
        V2RoundKey(
            icon = OphotoV2Icons.Grid,
            contentDescription = "构图网格",
            selected = gridOn,
            onClick = onGrid,
        )
        V2RoundKey(
            icon = OphotoV2Icons.Timer,
            contentDescription = if (timerSeconds > 0) "定时拍摄，当前 ${timerSeconds} 秒" else "定时拍摄，当前关闭",
            selected = timerSeconds > 0,
            onClick = onTimer,
            badge = if (timerSeconds > 0) "${timerSeconds}s" else null,
        )
        V2RoundKey(
            icon = OphotoV2Icons.Frame,
            contentDescription = "画幅，当前 ${aspect.label}",
            selected = aspect != ViewfinderAspectRatio.RATIO_4_3,
            onClick = onFrame,
            badge = if (aspect != ViewfinderAspectRatio.RATIO_4_3) aspect.label else null,
        )
        V2RoundKey(
            icon = OphotoV2Icons.Level,
            contentDescription = "水平仪",
            selected = levelOn,
            onClick = onLevel,
        )
    }
}

private fun perspectiveShort(mm: Int): String = when {
    mm <= 16 -> "超广透视"
    mm <= 24 -> "自然透视"
    mm <= 35 -> "人眼视角"
    mm <= 50 -> "弱透视"
    mm <= 85 -> "背景压缩"
    else -> "强压缩"
}

/**
 * AI 建议默认一句话；置信度低于 60% 自动隐藏（不拿精框文案压画面）。
 * 文本来自 FocalAdvisor 的真实输出与构图计划，不编造结论。
 */
@Composable
fun CameraV2AiLine(
    advice: FocalAdvice?,
    adviceEnabled: Boolean,
    compositionScore: Int?,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!adviceEnabled || advice == null || advice.confidence < 0.60f) return
    val main = buildString {
        append("AI 焦段 ")
        append(advice.recommendedMm)
        append("mm · ")
        append(perspectiveShort(advice.recommendedMm))
        if (compositionScore != null) {
            append(" · 构图 ")
            append(compositionScore)
        }
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(OphotoV2Shape.Pill)
            .clickable(interactionSource = interaction, indication = null, onClick = onApply)
            .semantics {
                role = Role.Button
                contentDescription = "$main，置信度 ${advice.confidencePercent}%，点击应用"
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(33.dp)
                .clip(OphotoV2Shape.Pill)
                .background(OphotoV2Palette.GoldSoft)
                .border(1.dp, OphotoV2Palette.Gold.copy(alpha = 0.38f), OphotoV2Shape.Pill)
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = OphotoV2Icons.Spark,
                contentDescription = null,
                tint = OphotoV2Palette.Gold,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = main,
                style = OphotoV2Type.Caption.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                color = OphotoV2Palette.Gold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "${advice.confidencePercent}%",
                style = OphotoV2Type.Mono.copy(fontSize = 10.5.sp),
                color = OphotoV2Palette.Gold.copy(alpha = 0.86f),
            )
        }
    }
}

/** 焦段条：14 / 24 / 48 / 72 / 120 与 AI —— 当前档唯一金色实心（一屏一金）。 */
@Composable
fun CameraV2FocalBar(
    currentZoom: Float,
    advice: FocalAdvice?,
    adviceEnabled: Boolean,
    zoomPresets: List<Float>,
    onSelectZoom: (Float) -> Unit,
    onAiClick: () -> Unit,
    modifier: Modifier = Modifier,
    aiActive: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(44.dp)
            .clip(OphotoV2Shape.Pill)
            .background(OphotoV2Palette.Glass)
            .border(1.dp, OphotoV2Palette.GlassLine, OphotoV2Shape.Pill)
            .padding(horizontal = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        zoomPresets.forEach { zoom ->
            val mm = FocalAdvisor.zoomToMm(zoom)
            val selected = !aiActive && abs(currentZoom - zoom) < 0.12f
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(OphotoV2Shape.Pill)
                    .background(if (selected) OphotoV2Palette.Gold else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelectZoom(zoom) }
                    .semantics {
                        role = Role.Button
                        contentDescription = "${mm} 毫米焦段"
                        stateDescription = if (selected) "当前" else "未选中"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$mm",
                    style = OphotoV2Type.Caption.copy(
                        fontSize = 12.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    color = if (selected) OphotoV2Palette.PaperInk else OphotoV2Palette.Ink.copy(alpha = 0.72f),
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(OphotoV2Shape.Pill)
                .background(if (aiActive) OphotoV2Palette.Gold else Color.Transparent)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onAiClick,
                )
                .semantics {
                    role = Role.Button
                    contentDescription = "AI 焦段建议"
                    stateDescription = if (aiActive) "已采用" else "未采用"
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "AI",
                style = OphotoV2Type.Mono.copy(
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = if (aiActive) OphotoV2Palette.PaperInk else OphotoV2Palette.Gold,
            )
        }
    }
}

/** 底部五行工具条：滤镜 / 亮度 / 定时 / 构图 / 更多（更多为下拉面板）。 */
@Composable
fun CameraV2ToolRow(
    filterActive: Boolean,
    brightnessActive: Boolean,
    timerSeconds: Int,
    compositionActive: Boolean,
    moreExpanded: Boolean,
    onFilter: () -> Unit,
    onBrightness: () -> Unit,
    onTimer: () -> Unit,
    onComposition: () -> Unit,
    onMoreExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    moreContent: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(OphotoV2Palette.Glass)
                .border(1.dp, OphotoV2Palette.GlassLine, RoundedCornerShape(18.dp))
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            V2ToolItem(
                icon = OphotoV2Icons.Sliders,
                label = "滤镜",
                active = filterActive,
                onClick = onFilter,
                modifier = Modifier.weight(1f),
            )
            V2ToolItem(
                icon = OphotoV2Icons.Sun,
                label = "亮度",
                active = brightnessActive,
                onClick = onBrightness,
                modifier = Modifier.weight(1f),
            )
            V2ToolItem(
                icon = OphotoV2Icons.Timer,
                label = "定时",
                active = timerSeconds > 0,
                onClick = onTimer,
                modifier = Modifier.weight(1f),
                contentDescription = if (timerSeconds > 0) "定时 ${timerSeconds} 秒" else "定时",
            )
            V2ToolItem(
                icon = OphotoV2Icons.Crop,
                label = "构图",
                active = compositionActive,
                onClick = onComposition,
                modifier = Modifier.weight(1f),
            )
            Box(Modifier.weight(1f)) {
                V2ToolItem(
                    icon = OphotoV2Icons.Dots,
                    label = "更多",
                    active = moreExpanded,
                    onClick = { onMoreExpandedChange(!moreExpanded) },
                    modifier = Modifier.fillMaxWidth(),
                    contentDescription = "更多能力",
                )
                DropdownMenu(
                    expanded = moreExpanded,
                    onDismissRequest = { onMoreExpandedChange(false) },
                    modifier = Modifier.width(214.dp),
                    shape = RoundedCornerShape(16.dp),
                    containerColor = Color(0xF20A0A0C),
                    tonalElevation = 0.dp,
                    shadowElevation = 14.dp,
                    border = BorderStroke(1.dp, OphotoV2Palette.GlassLine),
                    content = moreContent,
                )
            }
        }
    }
}

/** 「更多」面板条目：名称 + 右侧 mono 状态 / 箭头。 */
@Composable
fun CameraV2MenuItem(
    label: String,
    trailing: String? = null,
    arrow: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = OphotoV2Type.Caption.copy(fontSize = 12.5.sp),
            color = OphotoV2Palette.Ink,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = OphotoV2Type.Mono.copy(fontSize = 10.sp),
                color = OphotoV2Palette.Faint,
            )
        }
        if (arrow) {
            Spacer(Modifier.width(3.dp))
            Icon(
                imageVector = OphotoV2Icons.ChevronLeft,
                contentDescription = null,
                tint = OphotoV2Palette.Faint,
                modifier = Modifier.size(14.dp).rotate(180f),
            )
        }
    }
}

@Composable
fun CameraV2MenuDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .height(1.dp)
            .background(OphotoV2Palette.Line),
    )
}

/** 模式面板：拍摄模式（真实捕获模式）+ 懒人 / 专业（AI 自动调参）二选一。 */
@Composable
fun CameraV2ModeSheetContent(
    captureMode: CameraCaptureMode,
    onSelectMode: (CameraCaptureMode) -> Unit,
    smartMode: SmartCaptureMode,
    onSelectSmartMode: (SmartCaptureMode) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(
            text = "拍摄模式",
            style = OphotoV2Type.Headline.copy(fontSize = 17.sp),
            color = OphotoV2Palette.Ink,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 2.dp, top = 2.dp),
        )
        Spacer(Modifier.height(10.dp))
        val modes = CameraCaptureMode.entries
        modes.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { mode ->
                    val selected = mode == captureMode
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(OphotoV2Shape.Control)
                            .background(if (selected) OphotoV2Palette.GoldSoft else OphotoV2Palette.Surface2)
                            .border(
                                1.dp,
                                if (selected) OphotoV2Palette.Gold.copy(alpha = 0.55f) else OphotoV2Palette.Line,
                                OphotoV2Shape.Control,
                            )
                            .clickable { onSelectMode(mode) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = mode.label,
                            style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold),
                            color = if (selected) OphotoV2Palette.Gold else OphotoV2Palette.Ink,
                        )
                        Spacer(Modifier.weight(1f))
                        if (selected) {
                            Icon(
                                imageVector = OphotoV2Icons.Check,
                                contentDescription = null,
                                tint = OphotoV2Palette.Gold,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "AI 自动调参",
            style = OphotoV2Type.Mono.copy(fontSize = 10.5.sp),
            color = OphotoV2Palette.Faint,
            modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(OphotoV2Shape.Pill)
                .background(OphotoV2Palette.Surface2)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            listOf(
                SmartCaptureMode.LAZY to "懒人 · 自动出片",
                SmartCaptureMode.PRO to "专业 · 参数优先",
            ).forEach { (mode, label) ->
                val selected = smartMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(OphotoV2Shape.Pill)
                        .background(if (selected) OphotoV2Palette.Ink else Color.Transparent)
                        .clickable { onSelectSmartMode(mode) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
                        color = if (selected) OphotoV2Palette.PaperInk else OphotoV2Palette.Muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}
