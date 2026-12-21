package com.ophoto.ui.camera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ophoto.ui.theme.BrassGold
import com.ophoto.ui.theme.MaterialHairline
import com.ophoto.ui.theme.OphotoShape
import com.ophoto.ui.theme.TextMuted
import com.ophoto.ui.theme.TextOnAccent
import com.ophoto.ui.theme.TextPrimary
import com.ophoto.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 参考图叠层 · Reference Overlay（v1.12.0）
 *
 * 把一张参考照片按选定的画幅（如 3:2）以可调透明度叠在取景画面上，
 * 用金色虚线框标出参考画幅边界——摄影师对着框搬主体、摆姿势、等光线，
 * 直到取景里的画面与参考图重合为止（类似「对位胶片」）。
 *
 * 素材来源有二：
 * - 内置图库：构建期由 `tools/AssetGenerator.java` 从母版照片生成
 *   `reference/<slug>_<画幅>.jpg` 高清多画幅版本（缺失时回落到母版原图）；
 * - 用户自选照片：系统相册导入，URI 持久授权后跨重启可用，端侧解码、零上传。
 */

/** 参考画幅（生成器变体后缀与之对应）。 */
enum class ReferenceAspect(val label: String, val suffix: String, val ratio: Float) {
    CINEMA("2.39:1 电影", "_239", 2.39f),
    WIDE("16:9", "_169", 16f / 9f),
    PHOTO("3:2 照片", "_3x2", 3f / 2f),
    CLASSIC("4:3", "_43", 4f / 3f),
    SQUARE("1:1 方幅", "_1x1", 1f),
    PORTRAIT("4:5 人像", "_45", 4f / 5f),
}

/** 内置参考图条目。 */
data class ReferencePhoto(
    val id: String,
    val slug: String,
    val title: String,
    val category: String,
    /** 母版原图（生成图缺失时的回落路径）。 */
    val sourceAsset: String,
    /** 这张参考图对应的推荐等效焦段（mm）。 */
    val suggestedMm: Int,
    /** 构图要点一句话。 */
    val hint: String,
)

/** 内置参考图库（与构建期生成器共享 slug 命名）。 */
object ReferenceCatalog {
    const val USER_PHOTO_ID = "user"

    val ALL: List<ReferencePhoto> = listOf(
        ReferencePhoto("portrait_sunlight", "portrait_sunlight", "发丝金边", "人像", "demo/portrait_sunlight.jpg", 85, "主体放右三分，逆光留发丝边"),
        ReferencePhoto("portrait_softglow", "portrait_softglow", "柔雾窗光", "人像", "demo/portrait_softglow.jpg", 85, "窗光在左，脸放左三分线"),
        ReferencePhoto("master_portrait_golden", "master_portrait_golden", "落日逆光特写", "人像", "reference_masters/master_portrait_golden.jpg", 85, "眼睛对齐上三分线，背景虚化成光"),
        ReferencePhoto("studio", "studio", "棚拍伦勃朗", "人像", "demo/studio.jpg", 85, "45° 主光，脸部三角高光在三分点"),
        ReferencePhoto("master_hk_night", "master_hk_night", "霓虹街市招牌", "夜景街头", "reference_masters/master_hk_night.jpg", 24, "招牌压上三分线，路面倒影占下半"),
        ReferencePhoto("night_neon_street", "night_neon_street", "雨夜霓虹", "夜景街头", "demo/night_neon_street.jpg", 35, "湿地反光做前景，灯牌在上三分"),
        ReferencePhoto("street", "street", "雨夜漫步", "夜景街头", "demo/street.jpg", 35, "人物走对角线，暗部留空间"),
        ReferencePhoto("daystreet", "daystreet", "街头逆光", "夜景街头", "demo/daystreet.jpg", 35, "剪影压在三分线，光比拉满"),
        ReferencePhoto("master_landscape_sunset", "master_landscape_sunset", "湖山日落", "风光", "reference_masters/master_landscape_sunset.jpg", 24, "地平线上三分，前景 shoreline 做引导线"),
        ReferencePhoto("landscape_amber_sunset", "landscape_amber_sunset", "落日琥珀坡", "风光", "demo/landscape_amber_sunset.jpg", 24, "坡面斜线切画面，太阳放交点"),
        ReferencePhoto("landscape", "landscape", "晨雾湖泊", "风光", "demo/landscape.jpg", 24, "倒影对称，地平线居中略偏上"),
        ReferencePhoto("master_forest_mist", "master_forest_mist", "雾林光束", "风光", "reference_masters/master_forest_mist.jpg", 35, "光束落在右三分线，树干做竖线节奏"),
        ReferencePhoto("forest_moss_mist", "forest_moss_mist", "森系微光", "风光", "demo/forest_moss_mist.jpg", 35, "前景苔石占下角，深处留雾"),
        ReferencePhoto("travel_coastal_cyan", "travel_coastal_cyan", "海风青蓝", "风光", "demo/travel_coastal_cyan.jpg", 24, "白墙大留白，主体缩到一角"),
        ReferencePhoto("architecture_spiral", "architecture_spiral", "螺旋旋梯", "建筑", "demo/architecture_spiral.jpg", 16, "俯拍贴满画面，螺旋中心即视觉中心"),
        ReferencePhoto("master_architecture_spiral", "master_architecture_spiral", "大理石旋梯", "建筑", "reference_masters/master_architecture_spiral.jpg", 16, "弧线填满画框，四角留少许墙面节奏"),
        ReferencePhoto("mono_street_slice", "mono_street_slice", "建筑斜切", "建筑", "demo/mono_street_slice.jpg", 35, "硬阴影斜切画面，对角构图"),
        ReferencePhoto("master_food_window", "master_food_window", "窗边甜点", "美食", "reference_masters/master_food_window.jpg", 50, "侧逆光，主体左三分，右留负空间"),
        ReferencePhoto("gourmet_artisan_bistro", "gourmet_artisan_bistro", "餐桌暖调", "美食", "demo/gourmet_artisan_bistro.jpg", 50, "焦糖高光点在上三分交点"),
        ReferencePhoto("film_retro_cafe", "film_retro_cafe", "复古咖啡馆", "美食", "demo/film_retro_cafe.jpg", 35, "木质横线条做底，杯子放三分点"),
        ReferencePhoto("action", "action", "奔跑瞬间", "动态", "demo/action.jpg", 70, "预留奔跑方向空间，人放反方向三分"),
    )

    fun byId(id: String): ReferencePhoto? = ALL.firstOrNull { it.id == id }

    /** 生成图文件名（构建期生成器产出：reference/<slug><suffix>.jpg）。 */
    fun generatedAsset(ref: ReferencePhoto, aspect: ReferenceAspect): String =
        "reference/${ref.slug}${aspect.suffix}.jpg"
}

/** 参考图加载器：生成图优先、母版回落；一律采样解码，绝不整图硬解。 */
object ReferencePhotoLoader {

    fun loadBuiltIn(
        context: android.content.Context,
        ref: ReferencePhoto,
        aspect: ReferenceAspect,
        maxEdge: Int = 1600,
    ): Bitmap? {
        decodeAsset(context, ReferenceCatalog.generatedAsset(ref, aspect), maxEdge)?.let { return it }
        // 生成图缺失（未跑生成器/旧包）：回落到母版原图（画幅外由叠层 Crop 补齐）
        return decodeAsset(context, ref.sourceAsset, maxEdge)
    }

    fun loadUser(context: android.content.Context, uriString: String, maxEdge: Int = 1600): Bitmap? {
        if (uriString.isBlank()) return null
        return runCatching {
            val uri = android.net.Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                })
            }
        }.getOrNull()
    }

    private fun decodeAsset(context: android.content.Context, path: String, maxEdge: Int): Bitmap? =
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxEdge) sample *= 2
            context.assets.open(path).use { stream ->
                BitmapFactory.decodeStream(stream, null, BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                })
            }
        }.getOrNull()
}

/**
 * 取景叠层主体：按选定画幅在画面中央画出参考框，图片以该框为界填充。
 * 框外不画任何东西——你还可以同时用网格/水平仪校准。
 */
@Composable
fun ReferenceImageOverlay(
    photoId: String,
    userUri: String,
    aspect: ReferenceAspect,
    opacity: Float,
    mirrored: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = photoId,
        key2 = userUri,
        key3 = aspect,
    ) {
        value = withContext(Dispatchers.IO) {
            if (photoId == ReferenceCatalog.USER_PHOTO_ID) {
                ReferencePhotoLoader.loadUser(context, userUri)
            } else {
                ReferenceCatalog.byId(photoId)?.let { ReferencePhotoLoader.loadBuiltIn(context, it, aspect) }
            }
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // 画幅框：fit 进取景区并居中，留 6% 边距便于手持对位时看到边界
        val availW = maxWidth * 0.94f
        val availH = maxHeight * 0.94f
        var frameW = availW
        var frameH = frameW / aspect.ratio
        if (frameH > availH) {
            frameH = availH
            frameW = frameH * aspect.ratio
        }
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(width = frameW, height = frameH),
        ) {
            bitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "参考图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = opacity.coerceIn(0.05f, 0.95f)
                            scaleX = if (mirrored) -1f else 1f
                        },
                )
            }
            // 画幅边框：金色虚线 + 四角实心短线（虚线定画幅，角标定对位）
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val gold = BrassGold.copy(alpha = 0.85f)
                drawRoundRect(
                    color = gold.copy(alpha = 0.45f),
                    topLeft = Offset.Zero,
                    size = Size(w, h),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                )
                val cornerLen = 18.dp.toPx()
                val strokeW = 2.2.dp.toPx()
                val corners = listOf(
                    Offset(0f, 0f) to Offset(cornerLen, 0f),
                    Offset(0f, 0f) to Offset(0f, cornerLen),
                    Offset(w, 0f) to Offset(w - cornerLen, 0f),
                    Offset(w, 0f) to Offset(w, cornerLen),
                    Offset(0f, h) to Offset(cornerLen, h),
                    Offset(0f, h) to Offset(0f, h - cornerLen),
                    Offset(w, h) to Offset(w - cornerLen, h),
                    Offset(w, h) to Offset(w, h - cornerLen),
                )
                corners.forEach { (a, b) -> drawLine(gold, a, b, strokeW) }
            }
        }
    }
}

@Composable
private fun ReferenceFrameOnly(aspect: ReferenceAspect, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val availW = w * 0.94f; val availH = h * 0.94f
        var frameW = availW; var frameH = frameW / aspect.ratio
        if (frameH > availH) { frameH = availH; frameW = frameH * aspect.ratio }
        drawRoundRect(
            color = BrassGold.copy(alpha = 0.4f),
            topLeft = Offset((w - frameW) / 2f, (h - frameH) / 2f),
            size = Size(frameW, frameH),
            cornerRadius = CornerRadius(6.dp.toPx()),
            style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
        )
    }
}

/* ── 参考图选择面板 ────────────────────────────────────────────────────── */

@Composable
fun ReferenceSheetContent(
    enabled: Boolean,
    selectedId: String,
    userUri: String,
    aspect: ReferenceAspect,
    opacity: Float,
    mirrored: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
    onUserUri: (String) -> Unit,
    onAspectChange: (ReferenceAspect) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onMirroredChange: (Boolean) -> Unit,
    onApplySuggestedFocal: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            onUserUri(uri.toString())
            onSelect(ReferenceCatalog.USER_PHOTO_ID)
            onEnabledChange(true)
        }
    }

    val selectedRef = ReferenceCatalog.byId(selectedId)
    Column(modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("参考图叠层", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(
                    "把参考照片按画幅叠在取景里，对着框搬主体",
                    style = MaterialTheme.typography.labelSmall, color = TextMuted,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onEnabledChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = TextOnAccent,
                    checkedTrackColor = BrassGold,
                ),
            )
        }

        Spacer(Modifier.height(12.dp))
        // 画幅选择
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            ReferenceAspect.entries.forEach { asp ->
                val active = asp == aspect
                Text(
                    text = asp.label.substringBefore(" "),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) TextOnAccent else TextSecondary,
                    modifier = Modifier
                        .clip(OphotoShape.Chip)
                        .background(if (active) BrassGold else androidx.compose.ui.graphics.Color(0xFF1C1D22))
                        .clickable { onAspectChange(asp) }
                        .padding(horizontal = 9.dp, vertical = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        // 内置图库（横滑）
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(ReferenceCatalog.ALL, key = { it.id }) { ref ->
                ReferenceThumbItem(
                    ref = ref,
                    aspect = aspect,
                    selected = selectedId == ref.id,
                    onClick = {
                        onSelect(ref.id)
                        onEnabledChange(true)
                    },
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        // 自选照片入口
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(androidx.compose.ui.graphics.Color(0xFF17181C))
                .border(0.7.dp, if (selectedId == ReferenceCatalog.USER_PHOTO_ID) BrassGold else MaterialHairline, RoundedCornerShape(14.dp))
                .clickable { picker.launch(arrayOf("image/*")) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "选择照片", tint = BrassGold, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("用我自己的照片作参考", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Text(
                    if (userUri.isBlank()) "从相册选一张，端侧解码不上传" else "已选择自选照片，点此更换",
                    style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (selectedId == ReferenceCatalog.USER_PHOTO_ID && userUri.isNotBlank()) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = BrassGold, modifier = Modifier.size(18.dp))
            }
        }

        Spacer(Modifier.height(12.dp))
        // 透明度 + 镜像
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("透明度", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Spacer(Modifier.width(10.dp))
            Slider(
                value = opacity,
                onValueChange = onOpacityChange,
                valueRange = 0.1f..0.9f,
                colors = SliderDefaults.colors(thumbColor = BrassGold, activeTrackColor = BrassGold),
                modifier = Modifier.weight(1f),
            )
            Text("${(opacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("水平镜像", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Text("自拍或透过反光板对位时打开", style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            Switch(
                checked = mirrored,
                onCheckedChange = onMirroredChange,
                colors = SwitchDefaults.colors(checkedThumbColor = TextOnAccent, checkedTrackColor = BrassGold),
            )
        }

        // 当前参考的构图提示 + 推荐焦段一键应用
        if (selectedRef != null) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(BrassGold.copy(alpha = 0.12f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(selectedRef.title, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    Text(selectedRef.hint, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Text(
                    "按 ${selectedRef.suggestedMm}mm 拍",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = TextOnAccent,
                    modifier = Modifier
                        .clip(OphotoShape.Chip)
                        .background(BrassGold)
                        .clickable { onApplySuggestedFocal(selectedRef.suggestedMm) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun ReferenceThumbItem(
    ref: ReferencePhoto,
    aspect: ReferenceAspect,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val thumb by produceState<Bitmap?>(initialValue = null, key1 = ref.id, key2 = aspect) {
        value = withContext(Dispatchers.IO) { ReferencePhotoLoader.loadBuiltIn(context, ref, aspect, maxEdge = 360) }
    }
    Column(modifier = Modifier.width(76.dp)) {
        Box(
            modifier = Modifier
                .size(width = 76.dp, height = 92.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(androidx.compose.ui.graphics.Color(0xFF17181C))
                .border(if (selected) 2.dp else 0.7.dp, if (selected) BrassGold else MaterialHairline, RoundedCornerShape(12.dp))
                .clickable(onClick = onClick),
        ) {
            thumb?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = ref.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp)
                        .size(18.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(BrassGold),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = TextOnAccent, modifier = Modifier.size(12.dp))
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            ref.title,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) BrassGold else TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(ref.category, style = MaterialTheme.typography.labelSmall, color = TextMuted, maxLines = 1)
    }
}
