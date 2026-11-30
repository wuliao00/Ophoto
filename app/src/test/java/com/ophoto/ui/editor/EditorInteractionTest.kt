package com.ophoto.ui.editor

import com.ophoto.data.repository.BuiltInPresets
import com.ophoto.engine.image.CurvePoint
import com.ophoto.engine.image.PhotoEditRecipe
import com.ophoto.engine.metadata.CaptureExifMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorInteractionTest {

    @Test
    fun `batch metadata belongs to each image and only receives recipe fields`() {
        val recipe = PhotoEditRecipe(
            preset = BuiltInPresets.ALL.first(),
            presetStrength = 0.63f,
        )
        val first = CaptureExifMetadata(make = "First", model = "One", iso = 100, latitude = 31.2)
        val second = CaptureExifMetadata(make = "Second", model = "Two", iso = 1600, longitude = 121.5)

        val firstExport = metadataForRecipe(first, recipe)
        val secondExport = metadataForRecipe(second, recipe)

        assertEquals("One", firstExport.model)
        assertEquals(100, firstExport.iso)
        assertEquals(31.2, firstExport.latitude!!, 0.0001)
        assertEquals("Two", secondExport.model)
        assertEquals(1600, secondExport.iso)
        assertEquals(121.5, secondExport.longitude!!, 0.0001)
        assertEquals(recipe.preset?.name, firstExport.filterName)
        assertEquals(recipe.preset?.name, secondExport.filterName)
        assertEquals(0.63f, firstExport.filterStrength, 0.0001f)
        assertEquals(0.63f, secondExport.filterStrength, 0.0001f)
    }

    @Test
    fun `curve drag clamps y and preserves ordered x coordinates`() {
        val points = PhotoEditRecipe.defaultLinearCurve()
        val moved = moveCurvePoint(points, index = 2, requestedX = 0.95f, requestedY = 1.4f)

        assertEquals(0.74f, moved[2].x, 0.0001f)
        assertEquals(1f, moved[2].y, 0.0001f)
        assertTrue(moved.zipWithNext().all { (a, b) -> a.x < b.x })
        assertEquals(points, PhotoEditRecipe.defaultLinearCurve())
    }

    @Test
    fun `curve endpoints keep their x coordinates`() {
        val points = PhotoEditRecipe.defaultLinearCurve()
        val first = moveCurvePoint(points, 0, 0.8f, 0.2f)
        val last = moveCurvePoint(points, points.lastIndex, 0.1f, 0.8f)

        assertEquals(CurvePoint(0f, 0.2f), first.first())
        assertEquals(CurvePoint(1f, 0.8f), last.last())
    }

    @Test
    fun `curve hit target includes padding and chooses nearest point`() {
        val points = listOf(CurvePoint(0.25f, 0.25f), CurvePoint(0.75f, 0.75f))
        val index = findCurvePointIndex(
            points = points,
            touchX = 55f,
            touchY = 76f,
            width = 210f,
            height = 110f,
            paddingPx = 10f,
            hitRadiusPx = 8f,
        )
        assertEquals(0, index)
    }

    @Test
    fun `copied recipe contains current adjustments rather than only preset name`() {
        val recipe = PhotoEditRecipe(
            preset = BuiltInPresets.ALL.first(),
            presetStrength = 0.71f,
            masterCurve = listOf(CurvePoint(0f, 0.1f), CurvePoint(1f, 0.9f)),
            customWatermarkText = "Studio signature",
        )
        val text = buildRecipeClipboardText(recipe)

        assertTrue(text.contains("预设强度: 71%"))
        assertTrue(text.contains("综合曲线: (0%,10%) (100%,90%)"))
        assertTrue(text.contains("Studio signature"))
        assertTrue(text.contains("预设参数:"))
    }
}
