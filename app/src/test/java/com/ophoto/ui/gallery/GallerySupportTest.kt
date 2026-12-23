package com.ophoto.ui.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** v2 图库的纯逻辑回归：日期分组、AI 精选、计数、中心裁切。 */
class GallerySupportTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    private fun at(date: LocalDate, time: LocalTime = LocalTime.NOON): Long =
        date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    private fun photo(
        id: Long,
        createdAt: Long,
        fav: Boolean = false,
        filter: String? = null,
        focal: Int = 24,
        iso: Int = 400,
        ev: Float = 0f,
    ) = GalleryPhoto(
        id = id,
        uri = "content://photo/$id",
        createdAt = createdAt,
        captureMode = "拍照",
        iso = iso,
        shutter = "1/250s",
        ev = ev,
        wb = 5500,
        focalLength = focal,
        filterId = filter,
        filterStrength = 0.85f,
        isFavorite = fav,
    )

    @Test
    fun `day kind uses local calendar day, not 24 hour buckets`() {
        val now = at(LocalDate.of(2026, 12, 21), LocalTime.of(0, 5))
        val lateYesterday = at(LocalDate.of(2026, 12, 20), LocalTime.of(23, 55))
        val today = at(LocalDate.of(2026, 12, 21), LocalTime.of(0, 1))
        assertEquals(GalleryDayKind.TODAY, galleryDayKind(today, now, zone))
        assertEquals(GalleryDayKind.YESTERDAY, galleryDayKind(lateYesterday, now, zone))
        assertEquals(GalleryDayKind.EARLIER, galleryDayKind(at(LocalDate.of(2026, 12, 19)), now, zone))
    }

    @Test
    fun `date labels match the prototype wording`() {
        val now = at(LocalDate.of(2026, 12, 21), LocalTime.of(16, 2))
        assertEquals("今天 · 12月21日", galleryDateLabel(at(LocalDate.of(2026, 12, 21)), now, zone))
        assertEquals("昨天 · 12月20日", galleryDateLabel(at(LocalDate.of(2026, 12, 20)), now, zone))
        assertEquals("12月18日", galleryDateLabel(at(LocalDate.of(2026, 12, 18)), now, zone))
        assertEquals("2025年12月18日", galleryDateLabel(at(LocalDate.of(2025, 12, 18)), now, zone))
    }

    @Test
    fun `grouping is descending by day and newest first inside a group`() {
        val now = at(LocalDate.of(2026, 12, 21), LocalTime.of(16, 2))
        val photos = listOf(
            photo(1, at(LocalDate.of(2026, 12, 20), LocalTime.of(10, 0))),
            photo(2, at(LocalDate.of(2026, 12, 21), LocalTime.of(9, 0))),
            photo(3, at(LocalDate.of(2026, 12, 21), LocalTime.of(15, 0))),
            photo(4, at(LocalDate.of(2026, 12, 18), LocalTime.of(8, 0))),
            photo(5, at(LocalDate.of(2026, 12, 20), LocalTime.of(22, 0))),
        )
        val sections = groupGalleryPhotos(photos, now, zone)
        assertEquals(listOf("今天 · 12月21日", "昨天 · 12月20日", "12月18日"), sections.map { it.label })
        assertEquals(listOf(3L, 2L), sections[0].photos.map { it.id })
        assertEquals(listOf(5L, 1L), sections[1].photos.map { it.id })
        assertEquals(listOf(4L), sections[2].photos.map { it.id })
    }

    @Test
    fun `meta line and detail counter never invent missing data`() {
        val now = at(LocalDate.of(2026, 12, 21), LocalTime.of(16, 2))
        val p = photo(1, at(LocalDate.of(2026, 12, 21), LocalTime.of(16, 2)), focal = 48, iso = 100)
        assertEquals("今天 16:02 · 48mm · 1/250s · ISO 100", galleryMetaLine(p, now, zone))
        val noData = photo(2, at(LocalDate.of(2026, 12, 21), LocalTime.of(10, 0)), focal = 0, iso = 0).copy(shutter = "-")
        assertEquals("今天 10:00", galleryMetaLine(noData, now, zone))
        assertEquals("1 / 9", galleryDetailCounter(0, 9))
        assertEquals("9 / 9", galleryDetailCounter(99, 9))
        assertEquals("0 / 0", galleryDetailCounter(0, 0))
    }

    @Test
    fun `favorite and intentional parameters score higher and limit is two`() {
        val now = at(LocalDate.of(2026, 12, 21))
        val plain = photo(1, now, focal = 24, iso = 3200)
        val favorite = photo(2, now, fav = true, filter = "f1", focal = 72, iso = 100, ev = 0.7f)
        val picks = GalleryPicks.pick(listOf(plain, favorite), mapOf("f1" to "逆光胶片"))
        assertEquals(2, picks.size)
        assertEquals(favorite.id, picks.first().photo.id)
        assertTrue(picks.first().score > picks.last().score)
        assertTrue(picks.first().reason.contains("已收藏"))
        assertTrue(picks.first().reason.contains("逆光胶片"))
        assertTrue(picks.first().score <= 99)
    }

    @Test
    fun `picks asks for no more than requested and explains itself`() {
        val now = at(LocalDate.of(2026, 12, 21))
        val picks = GalleryPicks.pick((1..10).map { photo(it.toLong(), now - it * 1000) }, limit = 2)
        assertEquals(2, picks.size)
        assertTrue(picks.all { it.reason.isNotBlank() })
        assertTrue(picks[0].score >= picks[1].score)
        assertTrue(GalleryPicks.pick(emptyList()).isEmpty())
    }

    @Test
    fun `title prefers the filter name and falls back to capture mode`() {
        val now = at(LocalDate.of(2026, 12, 21))
        val withFilter = photo(1, now, filter = "f1")
        val noFilter = photo(2, now)
        assertEquals("逆光胶片", galleryPhotoTitle(withFilter, mapOf("f1" to "逆光胶片")))
        assertEquals("拍照照片", galleryPhotoTitle(noFilter))
        assertNotEquals("不存在的滤镜", galleryPhotoTitle(noFilter, mapOf("f1" to "逆光胶片")))
    }

    @Test
    fun `center crop keeps the requested aspect and is symmetric`() {
        val wide = centerCropRect(4000, 3000, 1f)
        assertEquals(3000, wide.width)
        assertEquals(3000, wide.height)
        assertEquals(500, wide.x)

        val ultraWide = centerCropRect(4000, 3000, 16f / 9f)
        assertEquals(4000, ultraWide.width)
        assertEquals(2250, ultraWide.height)
        assertEquals(375, ultraWide.y)

        val same = centerCropRect(4000, 3000, 4f / 3f)
        assertEquals(CropRect(0, 0, 4000, 3000), same)

        val bad = centerCropRect(0, 3000, 1f)
        assertEquals(0, bad.width)
    }
}
