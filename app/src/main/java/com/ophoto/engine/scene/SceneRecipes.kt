package com.ophoto.engine.scene

import com.ophoto.engine.camera.ExposureConfig
import com.ophoto.engine.camera.MeteringMode
import com.ophoto.engine.camera.WhiteBalanceConfig
import com.ophoto.engine.camera.WhiteBalanceMode

/** 单个场景的调参配方。 */
internal data class SceneRecipe(
    val presetId: String?,
    val strength: Float,
    val exposure: ExposureConfig,
    val whiteBalance: WhiteBalanceConfig,
    val headline: String,
)

/** 场景配方表：每个场景对应一套滤镜 + 曝光 + 白平衡。 */
internal object SceneRecipes {

    private val AUTO_WB = WhiteBalanceConfig(mode = WhiteBalanceMode.AUTO)

    private fun tungstenWb() = WhiteBalanceConfig(mode = WhiteBalanceMode.MANUAL, manualKelvin = 3800)

    private fun foodWb() = WhiteBalanceConfig(mode = WhiteBalanceMode.MANUAL, manualKelvin = 5400)

    private fun sunsetWb() = WhiteBalanceConfig(mode = WhiteBalanceMode.MANUAL, manualKelvin = 6200)

    private fun snowWb() = WhiteBalanceConfig(mode = WhiteBalanceMode.MANUAL, manualKelvin = 5900)

    private val cloudyWb = WhiteBalanceConfig(mode = WhiteBalanceMode.CLOUDY)

    private val daylightWb = WhiteBalanceConfig(mode = WhiteBalanceMode.DAYLIGHT)

    fun forScene(scene: SmartScene): SceneRecipe = when (scene) {
        SmartScene.STANDARD -> SceneRecipe(
            presetId = "film_green_001",
            strength = 0.62f,
            exposure = ExposureConfig(evCompensation = 0f),
            whiteBalance = AUTO_WB,
            headline = "光线均匀 · 自然出片",
        )
        SmartScene.LOW_LIGHT -> SceneRecipe(
            presetId = "emulsion_scatter_film",
            strength = 0.72f,
            exposure = ExposureConfig(evCompensation = 0.3f),
            whiteBalance = AUTO_WB,
            headline = "光线偏暗 · 已提亮",
        )
        SmartScene.NIGHT -> SceneRecipe(
            // 夜景不加滤镜：夜景靠曝光，滤镜会进一步压暗暗部细节
            presetId = null,
            strength = 0f,
            exposure = ExposureConfig(evCompensation = -0.7f),
            whiteBalance = AUTO_WB,
            headline = "夜景 · 压曝光保灯光",
        )
        SmartScene.BACKLIGHT -> SceneRecipe(
            presetId = "white_mist_dream",
            strength = 0.55f,
            exposure = ExposureConfig(evCompensation = 0f, meteringMode = MeteringMode.SPOT),
            whiteBalance = AUTO_WB,
            headline = "逆光 · 收回亮部",
        )
        SmartScene.INDOOR_TUNGSTEN -> SceneRecipe(
            presetId = "bistro_gourmet",
            strength = 0.70f,
            exposure = ExposureConfig(evCompensation = 0.3f),
            whiteBalance = tungstenWb(),
            headline = "室内暖光 · 白平衡已校正",
        )
        SmartScene.OVERCAST -> SceneRecipe(
            presetId = "coastal_breeze_cyan",
            strength = 0.58f,
            exposure = ExposureConfig(evCompensation = 0.3f),
            whiteBalance = cloudyWb,
            headline = "阴天 · 增加通透",
        )
        SmartScene.PORTRAIT -> SceneRecipe(
            presetId = "velvet_skin_portrait",
            strength = 0.72f,
            exposure = ExposureConfig(evCompensation = 0.3f, meteringMode = MeteringMode.FACE_PRIORITY),
            whiteBalance = AUTO_WB,
            headline = "人像 · 肤色优先",
        )
        SmartScene.FOOD -> SceneRecipe(
            presetId = "bistro_gourmet",
            strength = 0.78f,
            exposure = ExposureConfig(evCompensation = 0.3f),
            whiteBalance = foodWb(),
            headline = "美食 · 暖调提鲜",
        )
        SmartScene.GREENERY -> SceneRecipe(
            presetId = "moss_rainforest",
            strength = 0.70f,
            exposure = ExposureConfig(evCompensation = -0.3f),
            whiteBalance = AUTO_WB,
            headline = "绿植 · 压嫩黄",
        )
        SmartScene.SUNSET -> SceneRecipe(
            presetId = "amber_golden_hour",
            strength = 0.80f,
            exposure = ExposureConfig(evCompensation = 0.3f),
            whiteBalance = sunsetWb(),
            headline = "日落 · 强化金边",
        )
        SmartScene.SNOW_HIGH_KEY -> SceneRecipe(
            presetId = "white_mist_dream",
            strength = 0.55f,
            exposure = ExposureConfig(evCompensation = 0.7f),
            whiteBalance = snowWb(),
            headline = "高调 · 提黑位",
        )
        SmartScene.BLUE_SKY -> SceneRecipe(
            presetId = "coastal_breeze_cyan",
            strength = 0.60f,
            exposure = ExposureConfig(evCompensation = 0f),
            whiteBalance = daylightWb,
            headline = "晴天 · 色彩饱满",
        )
    }
}
