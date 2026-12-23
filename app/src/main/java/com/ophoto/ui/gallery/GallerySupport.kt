package com.ophoto.ui.gallery

import com.ophoto.data.local.entity.CaptureRecordEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** 图库页用的只读快照；UI 不直接读 Room 实体，方便 JVM 单测。 */
data class GalleryPhoto(
    val id: Long,
    val uri: String,
    val createdAt: Long,
    val captureMode: String,
    val iso: Int,
    val shutter: String,
    val ev: Float,
    val wb: Int,
    val focalLength: Int,
    val filterId: String?,
    val filterStrength: Float,
    val isFavorite: Boolean,
) {
    val hasFilter: Boolean get() = !filterId.isNullOrBlank()
}

fun CaptureRecordEntity.toGalleryPhoto(): GalleryPhoto = GalleryPhoto(
    id = id,
    uri = filePath,
    createdAt = createdAt,
    captureMode = captureMode,
    iso = iso,
    shutter = shutter,
    ev = ev,
    wb = wb,
    focalLength = focalLength,
    filterId = filterId,
    filterStrength = filterStrength,
    isFavorite = isFavorite,
)

/** 日期分组：今天 / 昨天 / 更早（更早按自然日再分）。 */
enum class GalleryDayKind { TODAY, YESTERDAY, EARLIER }

data class GalleryDateSection(
    val date: LocalDate,
    val label: String,
    val photos: List<GalleryPhoto>,
)

fun galleryDayKind(createdAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): GalleryDayKind {
    val day = Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when (day) {
        today -> GalleryDayKind.TODAY
        today.minusDays(1) -> GalleryDayKind.YESTERDAY
        else -> GalleryDayKind.EARLIER
    }
}

/** 「今天 · 12月21日」「昨天 · 12月20日」「12月18日」；跨年补年份。 */
fun galleryDateLabel(createdAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val monthDay = "${date.monthValue}月${date.dayOfMonth}日"
    return when (galleryDayKind(createdAt, now, zone)) {
        GalleryDayKind.TODAY -> "今天 · $monthDay"
        GalleryDayKind.YESTERDAY -> "昨天 · $monthDay"
        GalleryDayKind.EARLIER -> if (date.year == today.year) monthDay else "${date.year}年$monthDay"
    }
}

/** 降序按自然日分组，空列表返回空。 */
fun groupGalleryPhotos(
    photos: List<GalleryPhoto>,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<GalleryDateSection> = photos
    .groupBy { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate() }
    .entries
    .sortedByDescending { it.key }
    .map { (date, list) ->
        val sample = list.first()
        GalleryDateSection(
            date = date,
            label = galleryDateLabel(sample.createdAt, now, zone),
            photos = list.sortedByDescending { it.createdAt },
        )
    }

/** 「今天 16:02」/「昨天 18:12」/「12月18日 10:20」。 */
fun galleryDatePrefix(createdAt: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val time = Instant.ofEpochMilli(createdAt).atZone(zone).toLocalTime()
    val clock = "%02d:%02d".format(time.hour, time.minute)
    val date = Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return when (galleryDayKind(createdAt, now, zone)) {
        GalleryDayKind.TODAY -> "今天 $clock"
        GalleryDayKind.YESTERDAY -> "昨天 $clock"
        GalleryDayKind.EARLIER ->
            if (date.year == today.year) "${date.monthValue}月${date.dayOfMonth}日 $clock"
            else "${date.year}年${date.monthValue}月${date.dayOfMonth}日 $clock"
    }
}

/** 详情副标题：时间 · 焦段 · 快门 · ISO（只展示真实存在的字段）。 */
fun galleryMetaLine(photo: GalleryPhoto, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val parts = mutableListOf(galleryDatePrefix(photo.createdAt, now, zone))
    if (photo.focalLength > 0) parts += "${photo.focalLength}mm"
    if (photo.shutter.isNotBlank() && photo.shutter != "-") parts += photo.shutter
    if (photo.iso > 0) parts += "ISO ${photo.iso}"
    return parts.joinToString(" · ")
}

/** 详情标题：调色名优先，其次拍摄模式。 */
fun galleryPhotoTitle(photo: GalleryPhoto, filterNames: Map<String, String> = emptyMap()): String {
    val filterName = photo.filterId?.let { filterNames[it] }
    return when {
        !filterName.isNullOrBlank() -> filterName
        photo.captureMode.isNotBlank() && photo.captureMode != "-" -> "${photo.captureMode}照片"
        else -> "照片"
    }
}

/** AI 精选的推荐结论（沿用端侧启发式：只看这条记录里真实存在的拍摄参数）。 */
data class GalleryPick(
    val photo: GalleryPhoto,
    val score: Int,
    val reason: String,
)

/**
 * 图库首屏的「AI 精选」两卡：按可解释的端侧启发式打分，不伪造不存在的画面内容。
 * 收藏、用了调色、有意图的曝光补偿、中长焦、低 ISO 都会加分。
 */
object GalleryPicks {
    const val LIMIT = 2

    fun score(photo: GalleryPhoto): Int {
        var score = 62
        if (photo.isFavorite) score += 14
        if (photo.hasFilter) score += 6
        if (abs(photo.ev) >= 0.3f) score += 4
        if (photo.focalLength >= 48) score += 6
        if (photo.iso in 1..800) score += 5
        if (photo.focalLength in 24..120) score += 3
        return score.coerceAtMost(99)
    }

    fun reason(photo: GalleryPhoto, filterNames: Map<String, String> = emptyMap()): String {
        val parts = mutableListOf<String>()
        if (photo.isFavorite) parts += "已收藏"
        if (photo.hasFilter) {
            val name = photo.filterId?.let { filterNames[it] }
            parts += if (name.isNullOrBlank()) "已套用调色" else "「$name」调色"
        }
        if (photo.focalLength >= 48) parts += "${photo.focalLength}mm 中长焦"
        if (abs(photo.ev) >= 0.3f) parts += "曝光 ${"%+.1f".format(photo.ev)}EV"
        if (photo.iso in 1..800) parts += "ISO ${photo.iso} 干净"
        if (parts.isEmpty()) parts += "${photo.captureMode.ifBlank { "手动" }}直出"
        return parts.take(3).joinToString(" · ")
    }

    fun pick(
        photos: List<GalleryPhoto>,
        filterNames: Map<String, String> = emptyMap(),
        limit: Int = LIMIT,
    ): List<GalleryPick> = photos
        .sortedWith(
            compareByDescending<GalleryPhoto> { score(it) }
                .thenByDescending { it.createdAt },
        )
        .take(limit)
        .map { GalleryPick(it, score(it), reason(it, filterNames)) }
}

/** 多选动作条上的计数文案（「已选 0 项」也给出，按钮由界面决定是否可用）。 */
fun gallerySelectionLabel(selectedCount: Int): String = "已选 $selectedCount 项"

/** 详情页计数：「3 / 9」。 */
fun galleryDetailCounter(index: Int, total: Int): String =
    if (total <= 0) "0 / 0" else "${index.coerceIn(0, total - 1) + 1} / $total"

/** 给 1:1、16:9 等画幅用的中心裁切矩形（纯整数运算，返回左右上下像素）。 */
data class CropRect(val x: Int, val y: Int, val width: Int, val height: Int)

fun centerCropRect(sourceWidth: Int, sourceHeight: Int, aspect: Float): CropRect {
    if (sourceWidth <= 0 || sourceHeight <= 0 || aspect <= 0f) {
        return CropRect(0, 0, sourceWidth.coerceAtLeast(0), sourceHeight.coerceAtLeast(0))
    }
    val current = sourceWidth.toFloat() / sourceHeight.toFloat()
    return if (current > aspect) {
        // 太宽 → 裁两侧
        val w = (sourceHeight * aspect).roundToInt().coerceIn(1, sourceWidth)
        CropRect((sourceWidth - w) / 2, 0, w, sourceHeight)
    } else if (current < aspect) {
        // 太高 → 裁上下
        val h = (sourceWidth / aspect).roundToInt().coerceIn(1, sourceHeight)
        CropRect(0, (sourceHeight - h) / 2, sourceWidth, h)
    } else {
        CropRect(0, 0, sourceWidth, sourceHeight)
    }
}
