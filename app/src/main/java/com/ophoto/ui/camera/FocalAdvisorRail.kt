package com.ophoto.ui.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ophoto.engine.focal.FocalAdvisor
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
 * AI 焦段条 · 取景器底部主操作行（v1.12.0）
 *
 * 替代旧版静态变焦胶囊：顶部一行是端侧模型给出的焦段建议（可一键应用），
 * 下面一排是等效焦距档位（14–135mm 阶梯中设备够得到的那些），
 * AI 推荐档带金底与星芒角标，当前档位白底，和旧变焦钮的静态排布拉开区别。
 */
@Composable
fun FocalAdvisorRail(
    advice: com.ophoto.engine.focal.FocalAdvice?,
    currentZoom: Float,
    enabled: Boolean,
    zoomPresets: List<Float>,
    onApplyZoom: (Float) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (enabled && advice != null) {
            val alreadyThere = advice.isCloseTo(currentZoom)
            Row(
                modifier = Modifier
                    .clip(OphotoShape.Chip)
                    .background(
                        Brush.horizontalGradient(
                            listOf(BrassGold.copy(alpha = 0.92f), Color(0xFFD9A84E)),
                        ),
                    )
                    .pressScale()
                    .clickable { onApplyZoom(advice.recommendedZoom) }
                    .semantics { contentDescription = "AI 推荐焦段 ${advice.headline}，点击应用" }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = TextOnAccent, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    text = if (alreadyThere) "AI 焦段 ${advice.headline} · 正中" else "AI 焦段 ${advice.headline} · 点此应用",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = TextOnAccent,
                    maxLines = 1,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "${advice.confidencePercent}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextOnAccent.copy(alpha = 0.75f),
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = advice.reason,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 28.dp),
            )
            Spacer(Modifier.height(9.dp))
        } else if (!enabled) {
            Text(
                text = "AI 焦段已关闭 · 点此开启",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier
                    .clip(OphotoShape.Chip)
                    .background(Color(0x33000000))
                    .clickable { onToggleEnabled(true) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Spacer(Modifier.height(8.dp))
        }

        // 焦距档位行：等效 mm 标注，AI 推荐档金底
        Row(
            modifier = Modifier
                .clip(OphotoShape.Chip)
                .background(Color(0x80000000))
                .border(0.7.dp, MaterialHairline, OphotoShape.Chip)
                .padding(horizontal = 4.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            zoomPresets.forEach { z ->
                val mm = FocalAdvisor.zoomToMm(z)
                val isCurrent = kotlin.math.abs(currentZoom - z) < 0.12f
                val isRecommended = enabled && advice != null &&
                    kotlin.math.abs(advice.recommendedZoom - z) < 0.06f
                Box(contentAlignment = Alignment.TopEnd) {
                    Text(
                        text = "${mm}mm",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isCurrent || isRecommended) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isRecommended && !isCurrent -> TextOnAccent
                            isCurrent -> TextOnAccent
                            else -> Color.White.copy(alpha = 0.8f)
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                when {
                                    isRecommended -> BrassGold
                                    isCurrent -> Color.White
                                    else -> Color.Transparent
                                },
                            )
                            .semantics { contentDescription = "${mm}毫米焦段" }
                            .clickable { onApplyZoom(z) }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                    )
                    if (isRecommended) {
                        Box(
                            modifier = Modifier
                                .padding(top = 1.dp, end = 1.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .border(1.dp, BrassGold, CircleShape),
                        )
                    }
                }
            }
            if (enabled) {
                Spacer(Modifier.width(2.dp))
                Text(
                    text = "AI",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = BrassGold,
                    modifier = Modifier
                        .clip(OphotoShape.Chip)
                        .background(BrassGoldSoft)
                        .clickable { onToggleEnabled(false) }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        }

        // 透视特性小字（仅在有浓缩建议时常驻一行，避免取景区被文字淹没时只显示特性不显示理由）
        if (enabled && advice != null && advice.compressionNote.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = advice.compressionNote,
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 32.dp),
            )
        }
    }
}
