package com.ophoto.engine.scene

import com.ophoto.engine.camera.MeteringMode
import com.ophoto.engine.camera.WhiteBalanceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneClassifierTest {

    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    @Test fun flatMidGreyFrameFallsBackToStandard() {
        val pixels = IntArray(64 * 64) { rgb(118, 118, 118) }
        val signal = SceneSignalExtractor.fromPixels(pixels, 64, 64)
        assertEquals(SmartScene.STANDARD, SceneClassifier.classify(signal))
        assertFalse(SceneClassifier.decide(signal).isConfident)
    }

    @Test fun veryDarkFrameWithBrightLampsIsNight() {
        val w = 40
        val h = 40
        val pixels = IntArray(w * h) { rgb(6, 6, 10) }
        for (y in 5 until 12) for (x in 8 until 14) pixels[y * w + x] = rgb(255, 240, 200)
        val signal = SceneSignalExtractor.fromPixels(pixels, w, h, highlightClipPercent = 8f)
        assertEquals(SmartScene.NIGHT, SceneClassifier.classify(signal))
        // 夜景不加滤镜，只靠曝光
        assertNull(SceneClassifier.decide(signal).presetId)
        assertTrue(SceneClassifier.decide(signal).exposure.evCompensation < 0f)
    }

    @Test fun dimNeutralFrameIsLowLight() {
        val pixels = IntArray(50 * 50) { rgb(48, 48, 50) }
        val signal = SceneSignalExtractor.fromPixels(pixels, 50, 50)
        assertEquals(SmartScene.LOW_LIGHT, SceneClassifier.classify(signal))
        assertTrue(SceneClassifier.decide(signal).exposure.evCompensation > 0f)
    }

    @Test fun warmSaturatedFrameIsTungstenAndCorrectsWhiteBalance() {
        val pixels = IntArray(40 * 40) { rgb(200, 120, 40) }
        val signal = SceneSignalExtractor.fromPixels(pixels, 40, 40)
        val decision = SceneClassifier.decide(signal)
        assertEquals(SmartScene.INDOOR_TUNGSTEN, decision.scene)
        assertEquals(WhiteBalanceMode.MANUAL, decision.whiteBalance.mode)
        assertTrue(decision.whiteBalance.manualKelvin < 4500)
    }

    @Test fun greenDominantFrameIsGreenery() {
        val pixels = IntArray(40 * 40) { rgb(40, 140, 50) }
        val signal = SceneSignalExtractor.fromPixels(pixels, 40, 40)
        assertEquals(SmartScene.GREENERY, SceneClassifier.classify(signal))
        assertEquals("moss_rainforest", SceneClassifier.decide(signal).presetId)
    }

    @Test fun blueTopHalfIsClearSky() {
        val w = 40
        val h = 60
        val pixels = IntArray(w * h) { i -> if (i < w * 20) rgb(70, 130, 235) else rgb(110, 100, 90) }
        val signal = SceneSignalExtractor.fromPixels(pixels, w, h)
        assertTrue(signal.skyBlueScore > 0.9f)
        assertEquals(SmartScene.BLUE_SKY, SceneClassifier.classify(signal))
    }

    @Test fun highKeyFrameIsSnowAndBoostsExposure() {
        val pixels = IntArray(40 * 40) { rgb(235, 236, 240) }
        val signal = SceneSignalExtractor.fromPixels(pixels, 40, 40)
        assertEquals(SmartScene.SNOW_HIGH_KEY, SceneClassifier.classify(signal))
        assertTrue(SceneClassifier.decide(signal).exposure.evCompensation >= 0.7f)
    }

    @Test fun portraitUsesFacePriorityMetering() {
        val signal = SceneSignal(skinToneRatio = 0.2f, mean = 0.5f)
        val decision = SceneClassifier.decide(signal)
        assertEquals(SmartScene.PORTRAIT, decision.scene)
        assertEquals(MeteringMode.FACE_PRIORITY, decision.exposure.meteringMode)
        assertEquals("velvet_skin_portrait", decision.presetId)
    }

    @Test fun exposureIsClampedToDeviceRange() {
        // 显式指定场景，只验证夹紧行为本身，不依赖分类结果
        val decision = SceneClassifier.decide(SceneSignal(), SmartScene.SNOW_HIGH_KEY, maxEv = 0.2f)
        assertEquals(0.2f, decision.exposure.evCompensation, 0.001f)
        val negative = SceneClassifier.decide(SceneSignal(), SmartScene.NIGHT, maxEv = 0.5f)
        assertEquals(-0.5f, negative.exposure.evCompensation, 0.001f)
    }

    @Test fun everySceneHasARecipeAndHeadline() {
        SmartScene.entries.forEach { scene ->
            val recipe = SceneRecipes.forScene(scene)
            assertNotNull(recipe.headline)
            assertTrue(recipe.strength in 0f..1f)
            assertTrue(recipe.exposure.evCompensation in -2f..2f)
        }
    }

    @Test fun extractorRejectsEmptyInput() {
        assertEquals(SceneSignal(), SceneSignalExtractor.fromPixels(IntArray(0), 0, 0))
    }
}
