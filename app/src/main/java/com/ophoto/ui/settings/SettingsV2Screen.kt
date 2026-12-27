package com.ophoto.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.ophoto.BuildConfig
import com.ophoto.OphotoContainer
import com.ophoto.data.local.CompositionGuideType
import com.ophoto.data.local.UserSettings
import com.ophoto.data.local.WatermarkMode
import com.ophoto.engine.composition.CompositionAssistMode
import com.ophoto.engine.pose.PoseModelTier
import com.ophoto.ui.theme.OphotoV2Icons
import com.ophoto.ui.theme.OphotoV2Palette
import com.ophoto.ui.theme.OphotoV2Shape
import com.ophoto.ui.theme.OphotoV2Type
import com.ophoto.ui.theme.V2CircleIconButton
import com.ophoto.ui.theme.V2PaperCard
import com.ophoto.ui.theme.V2PaperSegmented
import com.ophoto.ui.theme.V2PaperSwitch
import com.ophoto.ui.theme.V2ToastPill
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SettingsV2Sheet { QUALITY, WATERMARK, PRIVACY }

private val VIDEO_QUALITY_OPTIONS = listOf(
    "1080P 30fps" to "省空间，适合记录",
    "1080P 60fps" to "流畅，日常推荐",
    "4K 30fps" to "4K 超清画质",
    "4K 60fps" to "4K 高帧率（部分机型支持）",
)

/**
 * 设置 · v2 纸面。
 *
 * 拍摄 / 输出 / 取景 / 关于 四组，一行只回答一个问题；八个必选项与 v1 一一对应。
 * v1 的其余二十多项设置仍在「更多 → 高级设置」里，功能不丢。
 * 开关金色，分段深墨；整屏没有第二个金色按钮。
 */
@Composable
fun SettingsScreen(
    container: OphotoContainer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val settings by container.preferences.settingsFlow.collectAsState(initial = UserSettings())
    var advanced by rememberSaveable { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<SettingsV2Sheet?>(null) }
    var toastTick by remember { mutableIntStateOf(0) }
    var toastText by remember { mutableStateOf<String?>(null) }

    if (advanced) {
        SettingsAdvancedScreen(
            container = container,
            onBack = { advanced = false },
            modifier = modifier,
        )
        return
    }

    fun toast(message: String) {
        toastText = message
        toastTick++
    }
    LaunchedEffect(toastTick) {
        if (toastTick > 0) {
            delay(1700)
            toastText = null
        }
    }
    fun update(block: (UserSettings) -> UserSettings) {
        scope.launch { container.preferences.update(block) }
    }

    BackHandler {
        if (sheet != null) sheet = null else onBack()
    }

    Box(modifier.fillMaxSize().background(OphotoV2Palette.Paper)) {
        Column(Modifier.fillMaxSize()) {
            // ── 顶栏：返回 · 设置 · 版本 ──────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 10.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                V2CircleIconButton(
                    icon = OphotoV2Icons.ChevronLeft,
                    contentDescription = "返回取景器",
                    onClick = onBack,
                    dark = true,
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = "设置",
                    style = OphotoV2Type.Title,
                    color = OphotoV2Palette.PaperInk,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "v${BuildConfig.VERSION_NAME}",
                    style = OphotoV2Type.Mono,
                    color = OphotoV2Palette.PaperFaint,
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 30.dp),
            ) {
                PaperGroupLabel("拍摄")
                V2PaperCard {
                    Column {
                        PaperRow(
                            icon = OphotoV2Icons.Spark,
                            title = "AI 构图建议",
                            subtitle = "识别人物与场景，给出焦段与透视建议",
                            iconGold = true,
                            trailing = {
                                V2PaperSwitch(
                                    checked = settings.aiFocalAdvisorEnabled,
                                    onCheckedChange = { value ->
                                        update { it.copy(aiFocalAdvisorEnabled = value) }
                                        toast(if (value) "AI 构图建议：开" else "AI 构图建议：关")
                                    },
                                    contentDescription = "AI 构图建议",
                                )
                            },
                        )
                        PaperRowDivider()
                        PaperRow(
                            icon = OphotoV2Icons.Pose,
                            title = "姿态辅助",
                            subtitle = "懒人模式识别人像后浮现，可随时在取景器「更多」关闭",
                            trailing = {
                                V2PaperSwitch(
                                    checked = settings.poseGuideEnabled,
                                    onCheckedChange = { value ->
                                        update { it.copy(poseGuideEnabled = value) }
                                        toast(if (value) "姿态辅助：开" else "姿态辅助：关")
                                    },
                                    contentDescription = "姿态辅助",
                                )
                            },
                        )
                        PaperRowDivider()
                        PaperRow(
                            icon = OphotoV2Icons.Pose,
                            title = "姿态模型",
                            subtitle = "Heavy 缺文件自动回退 Lite · ${settings.poseModelTier.hint}",
                            trailing = {
                                V2PaperSegmented(
                                    options = PoseModelTier.entries.map { it.label.substringBefore(" · ") },
                                    selectedIndex = settings.poseModelTier.ordinal,
                                    onSelect = { index ->
                                        val tier = PoseModelTier.entries[index]
                                        update { it.copy(poseModelTier = tier) }
                                        toast("姿态模型：${tier.label}")
                                    },
                                    contentDescription = "姿态模型档位",
                                )
                            },
                        )
                        PaperRowDivider()
                        PaperRow(
                            icon = OphotoV2Icons.Pose,
                            title = "姿态平滑",
                            subtitle = "OneEuro 时序滤波，关掉抖动更大",
                            trailing = {
                                V2PaperSwitch(
                                    checked = settings.poseSmoothingEnabled,
                                    onCheckedChange = { value ->
                                        update { it.copy(poseSmoothingEnabled = value) }
                                        toast(if (value) "姿态平滑：开" else "姿态平滑：关")
                                    },
                                    contentDescription = "姿态平滑",
                                )
                            },
                        )
                        PaperRowDivider()
                        PaperRow(
                            icon = OphotoV2Icons.Stab,
                            title = "防抖",
                            subtitle = "录像时启用电子防抖",
                            trailing = {
                                V2PaperSegmented(
                                    options = listOf("关", "标准"),
                                    selectedIndex = if (settings.videoStabilization) 1 else 0,
                                    onSelect = { index ->
                                        val value = index == 1
                                        update { it.copy(videoStabilization = value) }
                                        toast(if (value) "防抖：标准" else "防抖：关")
                                    },
                                    contentDescription = "防抖强度",
                                )
                            },
                        )
                    }
                }

                PaperGroupLabel("输出")
                V2PaperCard {
                    Column {
                        PaperRow(
                            icon = OphotoV2Icons.Aperture,
                            title = "画质",
                            subtitle = "照片格式与像素",
                            onClick = { sheet = SettingsV2Sheet.QUALITY },
                            value = "JPEG${if (settings.enableRawWhenSupported) "+RAW" else ""} · ${settings.videoResolutionTag}",
                            showChevron = true,
                        )
                        PaperRowDivider()
                        PaperRow(
                            icon = OphotoV2Icons.Mark,
                            title = "水印",
                            subtitle = "右下角的一行小字",
                            onClick = { sheet = SettingsV2Sheet.WATERMARK },
                            value = if (settings.watermarkMode == WatermarkMode.OFF) "关闭" else settings.watermarkMode.label,
                            showChevron = true,
                        )
                    }
                }

                PaperGroupLabel("取景")
                V2PaperCard {
                    Column {
                        PaperRow(
                            icon = OphotoV2Icons.Grid,
                            title = "网格线",
                            subtitle = "智能构图按场景自动选线并提示主体落点",
                            onClick = {
                                val next = when (settings.compositionAssistMode) {
                                    CompositionAssistMode.SMART -> CompositionAssistMode.OFF
                                    CompositionAssistMode.OFF -> CompositionAssistMode.SINGLE
                                    else -> CompositionAssistMode.SMART
                                }
                                update {
                                    it.copy(
                                        compositionAssistMode = next,
                                        compositionGuide = if (next == CompositionAssistMode.SINGLE && it.compositionGuide == CompositionGuideType.NONE) {
                                            CompositionGuideType.RULE_OF_THIRDS
                                        } else {
                                            it.compositionGuide
                                        },
                                    )
                                }
                                toast("网格线：${gridModeLabel(next)}")
                            },
                            value = gridModeLabel(settings.compositionAssistMode),
                            showChevron = true,
                        )
                        PaperRowDivider()
                        PaperRow(
                            icon = OphotoV2Icons.Level,
                            title = "水平仪",
                            subtitle = "手持慢门时显示一条细线",
                            trailing = {
                                V2PaperSwitch(
                                    checked = settings.showLeveler,
                                    onCheckedChange = { value ->
                                        update { it.copy(showLeveler = value) }
                                        toast(if (value) "水平仪：开" else "水平仪：关")
                                    },
                                    contentDescription = "水平仪",
                                )
                            },
                        )
                    }
                }

                PaperGroupLabel("关于")
                V2PaperCard {
                    Column {
                        PaperRow(
                            icon = OphotoV2Icons.Info,
                            title = "版本 v${BuildConfig.VERSION_NAME}",
                            subtitle = "已是最新版本 · 本地离线运行",
                            onClick = { toast("已是最新版本 · Ophoto v${BuildConfig.VERSION_NAME}") },
                            showChevron = true,
                        )
                        PaperRowDivider()
                        PaperRow(
                            icon = OphotoV2Icons.Shield,
                            title = "隐私与许可",
                            subtitle = "AI 全部在本机运行，不上传照片",
                            onClick = { sheet = SettingsV2Sheet.PRIVACY },
                            showChevron = true,
                        )
                    }
                }

                PaperGroupLabel("更多")
                V2PaperCard {
                    Column {
                        PaperRow(
                            icon = OphotoV2Icons.Sliders,
                            title = "高级设置",
                            subtitle = "画质自然化 · 快捷启动 · 存储命名 · 调试",
                            onClick = { advanced = true },
                            showChevron = true,
                        )
                    }
                }

                Text(
                    text = "Ophoto v2 · 设置项与 v1 一一对应",
                    style = OphotoV2Type.Mono.copy(fontSize = 10.sp),
                    color = OphotoV2Palette.PaperFaint,
                    modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
                )
            }
        }

        V2ToastPill(text = toastText, bottomPad = 24.dp)

        sheet?.let { current ->
            SettingsV2SheetHost(onDismiss = { sheet = null }) {
                when (current) {
                    SettingsV2Sheet.QUALITY -> QualitySheetContent(settings, ::update, ::toast)
                    SettingsV2Sheet.WATERMARK -> WatermarkSheetContent(settings, ::update, ::toast)
                    SettingsV2Sheet.PRIVACY -> PrivacySheetContent(onClose = { sheet = null })
                }
            }
        }
    }
}

private fun gridModeLabel(mode: CompositionAssistMode): String = when (mode) {
    CompositionAssistMode.OFF -> "关闭"
    CompositionAssistMode.SINGLE -> "常开"
    CompositionAssistMode.MULTI -> "全网格"
    CompositionAssistMode.SMART -> "智能"
}

@Composable
private fun PaperGroupLabel(text: String) {
    Text(
        text = text,
        style = OphotoV2Type.Mono.copy(fontSize = 10.5.sp, letterSpacing = 0.14.em),
        color = OphotoV2Palette.PaperFaint,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun PaperIconBox(icon: ImageVector, gold: Boolean) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (gold) Color(0x29C9973F) else Color(0x0E1A1408)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (gold) OphotoV2Palette.PaperGoldDeep else OphotoV2Palette.PaperInk,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun PaperRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    iconGold: Boolean = false,
    onClick: (() -> Unit)? = null,
    value: String? = null,
    showChevron: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(interactionSource = interaction, indication = null, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .defaultMinSize(minHeight = 64.dp)
            .padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaperIconBox(icon, iconGold)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = OphotoV2Type.Caption.copy(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                color = OphotoV2Palette.PaperInk,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = subtitle,
                    style = OphotoV2Type.Caption.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                    color = OphotoV2Palette.PaperMuted,
                )
            }
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = value,
                style = OphotoV2Type.Mono.copy(fontSize = 11.sp),
                color = OphotoV2Palette.PaperMuted,
                maxLines = 1,
            )
        }
        if (showChevron) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = OphotoV2Icons.Chevron,
                contentDescription = null,
                tint = OphotoV2Palette.PaperInk.copy(alpha = 0.32f),
                modifier = Modifier.size(16.dp).rotate(-90f),
            )
        }
        trailing?.invoke()
    }
}

@Composable
private fun PaperRowDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 64.dp)
            .height(1.dp)
            .background(OphotoV2Palette.PaperLine),
    )
}

/** 纸面底部选项面板：26dp 圆顶、抓握条、点遮罩关闭。 */
@Composable
private fun SettingsV2SheetHost(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x57181206))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(OphotoV2Shape.Sheet)
                .background(OphotoV2Palette.PaperCard)
                .border(1.dp, OphotoV2Palette.PaperBorder, OphotoV2Shape.Sheet)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 18.dp),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp, bottom = 12.dp)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(OphotoV2Palette.PaperSwitchOff),
                )
            }
            content()
        }
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String) {
    Text(
        text = title,
        style = OphotoV2Type.Headline.copy(fontSize = 17.sp, lineHeight = 22.sp),
        color = OphotoV2Palette.PaperInk,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 2.dp),
    )
    Spacer(Modifier.height(5.dp))
    Text(
        text = subtitle,
        style = OphotoV2Type.Caption.copy(fontSize = 11.5.sp),
        color = OphotoV2Palette.PaperMuted,
        modifier = Modifier.padding(start = 2.dp),
    )
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SheetSectionLabel(text: String) {
    Text(
        text = text,
        style = OphotoV2Type.Mono.copy(fontSize = 10.5.sp, letterSpacing = 0.12.em),
        color = OphotoV2Palette.PaperFaint,
        modifier = Modifier.padding(start = 10.dp, top = 10.dp, bottom = 4.dp),
    )
}

@Composable
private fun SheetOptionRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(OphotoV2Shape.Control)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = OphotoV2Type.Caption.copy(fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                color = OphotoV2Palette.PaperInk,
            )
            Text(
                text = description,
                style = OphotoV2Type.Caption.copy(fontSize = 11.sp, lineHeight = 15.sp),
                color = OphotoV2Palette.PaperMuted,
            )
        }
        if (selected) {
            Icon(
                imageVector = OphotoV2Icons.Check,
                contentDescription = "已选中",
                tint = OphotoV2Palette.PaperGoldDeep,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun QualitySheetContent(
    settings: UserSettings,
    update: ((UserSettings) -> UserSettings) -> Unit,
    toast: (String) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("画质", "选择照片格式、像素与录像规格")
        SheetSectionLabel("录像规格")
        VIDEO_QUALITY_OPTIONS.forEach { (tag, description) ->
            SheetOptionRow(
                title = tag,
                description = description,
                selected = settings.videoResolutionTag == tag,
            ) {
                update { it.copy(videoResolutionTag = tag) }
                toast("录像规格：$tag")
            }
        }
        SheetSectionLabel("照片")
        QualitySwitchRow("保存 DNG RAW", "支持的镜头同时保存 DNG", settings.enableRawWhenSupported) { value ->
            update { it.copy(enableRawWhenSupported = value) }
        }
        QualitySwitchRow("25MP 超清优先", "放宽 25MP 自动切换门限", settings.unlock25mpDirect) { value ->
            update { it.copy(unlock25mpDirect = value) }
        }
        QualitySwitchRow("200MP 全像素", "无需人脸门禁，全像素读出", settings.unlock200mpWithoutFace) { value ->
            update { it.copy(unlock200mpWithoutFace = value) }
        }
        QualitySwitchRow("关闭 AI 过度锐化", "文字与毛发保留光学质感", settings.disableAiOversharp) { value ->
            update { it.copy(disableAiOversharp = value) }
        }
        QualitySwitchRow("关闭局部对比增强", "避免高反差硬黑边（LCE）", settings.disableLceEnhance) { value ->
            update { it.copy(disableLceEnhance = value) }
        }
        QualitySwitchRow("自然柔化", "模拟大底高光滚降", settings.naturalSoftRendering) { value ->
            update { it.copy(naturalSoftRendering = value) }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun QualitySwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = OphotoV2Type.Caption.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                color = OphotoV2Palette.PaperInk,
            )
            Text(
                text = description,
                style = OphotoV2Type.Caption.copy(fontSize = 11.sp, lineHeight = 15.sp),
                color = OphotoV2Palette.PaperMuted,
            )
        }
        V2PaperSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
    }
}

@Composable
private fun WatermarkSheetContent(
    settings: UserSettings,
    update: ((UserSettings) -> UserSettings) -> Unit,
    toast: (String) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("水印", "选择右下角的一行小字")
        WatermarkMode.entries.forEach { mode ->
            SheetOptionRow(
                title = mode.label,
                description = mode.hint,
                selected = settings.watermarkMode == mode,
            ) {
                update { it.copy(watermarkMode = mode) }
                toast("水印：${mode.label}")
            }
        }
        if (settings.watermarkMode == WatermarkMode.CUSTOM) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = settings.watermarkText,
                onValueChange = { text ->
                    if (text.length <= 20) update { it.copy(watermarkText = text) }
                },
                label = { Text("水印文字（最多 20 字）", style = OphotoV2Type.Caption) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = OphotoV2Shape.Control,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = OphotoV2Palette.PaperGoldDeep,
                    unfocusedBorderColor = OphotoV2Palette.PaperBorder,
                    focusedTextColor = OphotoV2Palette.PaperInk,
                    unfocusedTextColor = OphotoV2Palette.PaperInk,
                ),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "预览：${settings.watermarkText.ifBlank { "OPHOTO" }}",
                style = OphotoV2Type.Mono,
                color = OphotoV2Palette.PaperMuted,
                modifier = Modifier.padding(start = 6.dp, top = 4.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun PrivacySheetContent(onClose: () -> Unit) {
    Column {
        SheetTitle("隐私与许可", "照片与设置都留在本机")
        listOf(
            "AI 全部在本机运行，不上传照片。",
            "照片、编辑与设置只保存在本机；位置默认关闭，仅在你开启并授权后写入 EXIF。",
            "Ophoto 采用 MIT 许可证，内嵌字体与模型遵循各自的开源许可。",
            "不设账号，不做云同步，不嵌入第三方统计 SDK。",
        ).forEach { line ->
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .padding(top = 7.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(OphotoV2Palette.PaperGoldDeep),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = line,
                    style = OphotoV2Type.Caption.copy(fontSize = 12.5.sp, lineHeight = 20.sp),
                    color = OphotoV2Palette.PaperMuted,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(OphotoV2Shape.Pill)
                .background(OphotoV2Palette.PaperInk)
                .clickable(onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "知道了",
                style = OphotoV2Type.Body.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                color = OphotoV2Palette.Paper,
            )
        }
    }
}
