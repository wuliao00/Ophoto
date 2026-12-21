package com.ophoto.ui.camera

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ophoto.data.local.CompositionGuideType
import com.ophoto.engine.composition.CompositionAssistMode
import com.ophoto.engine.composition.CompositionPlan
import com.ophoto.ui.theme.BrassGold
import com.ophoto.ui.theme.BrassGoldSoft
import com.ophoto.ui.theme.MaterialHairline
import com.ophoto.ui.theme.OphotoShape
import com.ophoto.ui.theme.TextMuted
import com.ophoto.ui.theme.TextOnAccent
import com.ophoto.ui.theme.TextPrimary
import com.ophoto.ui.theme.TextSecondary
import com.ophoto.ui.theme.pressScale

/**
 * 智能构图面板 · 取景器底部抽屉（v1.12.0）
 *
 * 四种模式：关闭 / 单网格 / 全网格 / 智能构图。
 * 智能模式下，面板顶部直接亮出规划器结论（主体落点评分与一句话提示），
 * 下方网格预览随时可手动改选，改选即切回单网格。
 */
@Composable
fun CompositionSheetContent(
    assistMode: CompositionAssistMode,
    guideType: CompositionGuideType,
    plan: CompositionPlan,
    sceneLabel: String?,
    onModeChange: (CompositionAssistMode) -> Unit,
    onGuideChange: (CompositionGuideType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("构图辅助", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Spacer(Modifier.width(8.dp))
            sceneLabel?.let { label ->
                Text(
                    "当前场景 · $label",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        // 模式分段选择
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF17181C))
                .border(0.7.dp, MaterialHairline, RoundedCornerShape(16.dp))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            CompositionAssistMode.entries.forEach { mode ->
                val active = mode == assistMode
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (active) BrassGold else Color.Transparent)
                        .pressScale()
                        .clickable { onModeChange(mode) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (mode == CompositionAssistMode.SMART) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = if (active) TextOnAccent else BrassGold,
                                modifier = Modifier.size(13.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (active) TextOnAccent else TextSecondary,
                        )
                    }
                    Text(
                        mode.hint,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = MaterialTheme.typography.labelSmall.fontSize * 0.82f,
                        color = if (active) TextOnAccent.copy(alpha = 0.8f) else TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 智能模式结论卡
        if (assistMode == CompositionAssistMode.SMART && plan.hint.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(BrassGoldSoft)
                    .border(0.7.dp, BrassGold.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = BrassGold, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(plan.hint, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    if (plan.suggestedPoint != null) {
                        Text(
                            "落位评分 ${(plan.placementScore * 100).toInt()} 分 · 金圈为建议落点",
                            style = MaterialTheme.typography.labelSmall, color = TextSecondary,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text("网格预览 · 点选即手动切换", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(CompositionGuideType.entries.toList(), key = { it.name }) { guide ->
                val selected = guideType == guide && assistMode != CompositionAssistMode.OFF
                Column(
                    modifier = Modifier
                        .width(72.dp)
                        .pressScale()
                        .clickable { onGuideChange(guide) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 72.dp, height = 88.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF14161B))
                            .border(
                                width = if (selected) 2.dp else 0.7.dp,
                                color = if (selected) BrassGold else MaterialHairline,
                                shape = RoundedCornerShape(12.dp),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        GuidePreviewCanvas(guide = guide, selected = selected)
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        guide.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) BrassGold else TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

/** 网格小预览：和真实取景叠层同构的线条（简化版）。 */
@Composable
private fun GuidePreviewCanvas(guide: CompositionGuideType, selected: Boolean) {
    val line = if (selected) BrassGold.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.55f)
    Canvas(modifier = Modifier.size(width = 56.dp, height = 72.dp)) {
        val w = size.width
        val h = size.height
        val sw = 1.2.dp.toPx()
        when (guide) {
            CompositionGuideType.RULE_OF_THIRDS -> {
                for (i in 1..2) {
                    drawLine(line, Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), sw)
                    drawLine(line, Offset(0f, h * i / 3f), Offset(w, h * i / 3f), sw)
                }
                for (ix in 1..2) for (iy in 1..2) {
                    drawCircle(BrassGold, radius = 2.5.dp.toPx(), center = Offset(w * ix / 3f, h * iy / 3f))
                }
            }
            CompositionGuideType.GOLDEN_SPIRAL -> {
                drawCircle(line, radius = w * 0.34f, center = Offset(w * 0.62f, h * 0.38f), style = Stroke(sw))
                drawLine(line, Offset(w * 0.382f, 0f), Offset(w * 0.382f, h), sw)
                drawLine(line, Offset(0f, h * 0.618f), Offset(w, h * 0.618f), sw)
                drawCircle(BrassGold, radius = 2.5.dp.toPx(), center = Offset(w * 0.62f, h * 0.38f))
            }
            CompositionGuideType.DIAGONAL -> {
                drawLine(line, Offset(0f, 0f), Offset(w, h), sw)
                drawLine(line, Offset(w, 0f), Offset(0f, h), sw)
            }
            CompositionGuideType.CENTER_CROSS -> {
                drawLine(BrassGold, Offset(w * 0.3f, h * 0.5f), Offset(w * 0.7f, h * 0.5f), sw)
                drawLine(BrassGold, Offset(w * 0.5f, h * 0.32f), Offset(w * 0.5f, h * 0.68f), sw)
                drawCircle(line, radius = w * 0.26f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(sw))
            }
            CompositionGuideType.CINEMA_SAFE -> {
                drawRect(line, topLeft = Offset(w * 0.07f, h * 0.24f), size = androidx.compose.ui.geometry.Size(w * 0.86f, h * 0.52f), style = Stroke(sw))
                drawLine(line, Offset(0f, h * 0.24f), Offset(w, h * 0.24f), sw)
                drawLine(line, Offset(0f, h * 0.76f), Offset(w, h * 0.76f), sw)
            }
            CompositionGuideType.NONE -> {
                drawLine(line, Offset(w * 0.15f, h * 0.85f), Offset(w * 0.85f, h * 0.15f), sw)
            }
        }
    }
}
