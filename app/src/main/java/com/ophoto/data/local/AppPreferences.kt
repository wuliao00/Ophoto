package com.ophoto.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.ophoto.engine.composition.CompositionAssistMode
import com.ophoto.engine.pose.PoseModelTier

private val Context.ophotoDataStore: DataStore<Preferences> by preferencesDataStore(name = "ophoto_settings")

enum class CompositionGuideType(val label: String) {
    RULE_OF_THIRDS("九宫格"),
    GOLDEN_SPIRAL("黄金螺旋"),
    DIAGONAL("对角线"),
    CENTER_CROSS("中心十字"),
    CINEMA_SAFE("电影安全框"),
    NONE("关闭网格"),
}

enum class VolumeKeyAction(val label: String) {
    SHUTTER("拍照/录像快门"),
    ZOOM("光学变焦推拉"),
    EXPOSURE("EV 曝光微调"),
}

enum class VideoLutMode(val label: String) {
    MONITOR_ONLY("仅监看 LUT（录原片省电）"),
    LOW_POWER_PREVIEW("低功耗实时滤镜（推荐）"),
    FULL_QUALITY("全精度 GPU 渲染"),
}

enum class FloatingHudStyle(val label: String) {
    STANDARD_CARD("标准大师参数卡"),
    COMPACT_PILL("紧凑顶部胶囊"),
    MINI_ORB("迷你悬浮球"),
}

/** 取景亮度方案：ColorOS 家族实测夜间/室内更易偏暗，需要可选的补偿档位。 */
enum class ViewfinderBrightnessMode(
    val label: String,
    /** 预览 EV 增量（只影响取景，成片按用户 EV 曝光）。 */
    val evOffset: Float,
    /** 自适应提亮倍率：0 表示尊重原片、不自动抬亮。 */
    val autoLiftScale: Float,
    val hint: String,
) {
    NATURAL("自然原片 0EV", 0f, 0f, "完全原片，适合夜景与高反差场景"),
    BALANCED("均衡提亮 +0.7EV", 0.7f, 1.0f, "默认，室内与阴天更通透"),
    BRIGHT("明亮取景 +1.3EV", 1.3f, 1.15f, "暗光环境构图更清晰"),
    STUDIO("棚拍高调 +2.0EV", 2.0f, 1.3f, "棚拍/白底商品高调观感"),
    PROCESSED("手机式观感", 0f, 1.0f, "接近系统相机观感，自动抬亮暗部"),
}

/**
 * 首页双模式。
 *
 * - [LAZY]  懒人模式：识别场景后自动套滤镜，按下快门即出片，不需要懂参数；
 * - [PRO]   专业模式：场景只用来「给建议」，自动调曝光/白平衡，滤镜由用户自己定。
 */
enum class SmartCaptureMode(val label: String, val hint: String) {
    LAZY("懒人", "自动滤镜 · 一键出片"),
    PRO("专业", "自动调参 · 手动定色"),
}

/** v2 拍摄水印：右下角一行小字，关闭时完全不动成片。 */
enum class WatermarkMode(val label: String, val hint: String) {
    OFF("关闭", "不加任何标记"),
    MODEL("机型签名", "右下角 OPHOTO · 焦段"),
    CUSTOM("自定义文字", "一行小字，最长 20 字"),
}

data class UserSettings(
    val shutterSound: Boolean = true,
    val compositionGuide: CompositionGuideType = CompositionGuideType.RULE_OF_THIRDS,
    val showLeveler: Boolean = true,
    val touchToCapture: Boolean = false,
    val showHistogram: Boolean = true,
    val showZebraStripes: Boolean = false,
    val showParameterHud: Boolean = true,
    val saveGpsLocation: Boolean = false, // Privacy-by-default per Doc §15
    val mirrorFrontCamera: Boolean = true,
    val volumeKeyAction: VolumeKeyAction = VolumeKeyAction.SHUTTER,
    val videoStabilization: Boolean = true,
    val fileNameTemplate: String = "OPHOTO_{yyyyMMdd}_{HHmmss}",
    val enableRawWhenSupported: Boolean = false,
    val videoResolutionTag: String = "1080P 60fps",
    val videoLutMode: VideoLutMode = VideoLutMode.LOW_POWER_PREVIEW,
    val defaultFilterStrength: Float = 0.85f,
    val realtimeFilterPreview: Boolean = true,
    val floatingHudStyle: FloatingHudStyle = FloatingHudStyle.STANDARD_CARD,
    val floatingHudOpacity: Float = 0.86f,
    val selectedCityId: String = "hk",
    /** 取景亮度方案，默认均衡提亮，兼顾黑场与高光溢出。 */
    val viewfinderBrightness: ViewfinderBrightnessMode = ViewfinderBrightnessMode.BALANCED,
    /** 取景暗场自诊断：画面偏暗时提示并可一键修复。 */
    val autoBrightnessRescue: Boolean = true,
    /** 半按/触控时是否保持 AE 锁定，避免点测光把画面压暗。 */
    val keepAeOnTap: Boolean = false,
    /** Deference：取景时 4 秒无操作自动淡出工具栏，专注构图。 */
    val autoHideChrome: Boolean = true,
    /** 长按取景画面隐藏全部叠层（纯构图模式）。 */
    val longPressCleanView: Boolean = true,

    // ── 借鉴 OmniCam-Muse 体验扩展 ────────────────────────
    // 画质自然化：关闭 AI 细节过度锐化 / 关闭 LCE 局部对比度 / 进一步柔化
    val disableAiOversharp: Boolean = false,
    val disableLceEnhance: Boolean = false,
    val naturalSoftRendering: Boolean = false,
    /** 放宽 25MP 自动切换条件（照度、ISO、温度与运动门禁放宽，大幅提高 25MP 直出触发率） */
    val unlock25mpDirect: Boolean = true,
    /** 哈苏超清 200MP 全像素直出（解除人脸识别门禁，无大脸也走真 200M 全像素读出） */
    val unlock200mpWithoutFace: Boolean = true,

    // 拍摄习惯与模式记忆
    val shutterSoundInSilent: Boolean = true,
    val shutterSoundVolume: Float = 0.8f,          // 0.0 .. 1.0
    val rememberModeSettings: Boolean = true,      // 各拍摄模式独立记忆闪光灯、实况与滤镜
    val quickLaunchTarget: String = "MASTER",      // 快速启动目标模式: MASTER, GR, VINTAGE, PRO, STREET
    val customDeviceExifModel: String = "",        // 机型伪装 (留空使用真实物理机型)

    // 视频增强
    val videoKeepFilter4k60: Boolean = true,       // 4K60 录制保留实时滤镜
    val videoInSensorZoomIsz: Boolean = true,      // 传感器内变焦 ISZ (2x / 6x 裁切保留画质)

    // 相册交互
    val quickFilterBarGesture: Boolean = true,     // 大师卡片上滑/长按唤起快捷滤镜条

    // ── 首页双模式 ──────────────────────────────────────
    /** 首页模式：默认懒人，打开就能拍出好看的片子。 */
    val smartCaptureMode: SmartCaptureMode = SmartCaptureMode.LAZY,
    /** 模式切换提示音（独立于快门声）。 */
    val uiSoundEnabled: Boolean = true,
    /** 懒人模式：取景画面上叠姿势蒙版，辅助模特摆动作与摄影师构图。 */
    val poseGuideEnabled: Boolean = true,
    /** 识别到人像场景时自动浮出姿势蒙版；关闭后只从工具行手动打开。 */
    val poseGuideAutoShow: Boolean = true,
    /** 端侧姿态模型档位：Heavy（缺文件自动回退 Full → Lite）/ Full / Lite。 */
    val poseModelTier: PoseModelTier = PoseModelTier.HEAVY,
    /** 姿态信号 OneEuro 时序平滑：关闭后直接用逐轮原始值（抖动更大）。 */
    val poseSmoothingEnabled: Boolean = true,

    // ── 构图辅助 / AI 焦段 / 参考图（v1.12.0）──────────────────
    /** 构图辅助模式：关闭 / 单网格 / 全网格 / 智能构图（按场景+主体自动选线）。 */
    val compositionAssistMode: CompositionAssistMode = CompositionAssistMode.SMART,
    /** AI 焦段顾问总开关：按场景+主体距离推荐等效焦距。 */
    val aiFocalAdvisorEnabled: Boolean = true,
    /** 参考图叠层：把参考照片以可调透明度叠在取景画面上对位模仿。 */
    val referenceOverlayEnabled: Boolean = false,
    /** 参考图来源 id（内置图库 id 或 "user" 表示自选照片）。 */
    val referencePhotoId: String = "",
    /** 自选参考图 content URI（OpenDocument 持久授权）。 */
    val referenceUserUri: String = "",
    /** 参考图不透明度 0.1–0.9。 */
    val referenceOpacity: Float = 0.45f,
    /** 参考图是否水平镜像（自拍/反光板场景对位用）。 */
    val referenceMirrored: Boolean = false,

    // ── v2 输出水印 ─────────────────────────────────────────────
    /** 成片右下角水印：关闭 / 机型签名 / 自定义文字。 */
    val watermarkMode: WatermarkMode = WatermarkMode.OFF,
    val watermarkText: String = "",
)

class AppPreferences(private val context: Context) {

    private object Keys {
        val SHUTTER_SOUND = booleanPreferencesKey("shutter_sound")
        val COMPOSITION_GUIDE = stringPreferencesKey("composition_guide")
        val SHOW_LEVELER = booleanPreferencesKey("show_leveler")
        val TOUCH_CAPTURE = booleanPreferencesKey("touch_capture")
        val SHOW_HISTOGRAM = booleanPreferencesKey("show_histogram")
        val SHOW_ZEBRA = booleanPreferencesKey("show_zebra")
        val SHOW_HUD = booleanPreferencesKey("show_hud")
        val SAVE_GPS = booleanPreferencesKey("save_gps")
        val MIRROR_FRONT = booleanPreferencesKey("mirror_front")
        val VOLUME_ACTION = stringPreferencesKey("volume_action")
        val VIDEO_STAB = booleanPreferencesKey("video_stabilization")
        val FILE_TEMPLATE = stringPreferencesKey("file_name_template")
        val ENABLE_RAW = booleanPreferencesKey("enable_raw")
        val VIDEO_RES = stringPreferencesKey("video_res")
        val VIDEO_LUT_MODE = stringPreferencesKey("video_lut_mode")
        val DEFAULT_STRENGTH = floatPreferencesKey("default_filter_strength")
        val REALTIME_PREVIEW = booleanPreferencesKey("realtime_filter_preview")
        val FLOATING_STYLE = stringPreferencesKey("floating_hud_style")
        val FLOATING_OPACITY = floatPreferencesKey("floating_hud_opacity")
        val SELECTED_CITY = stringPreferencesKey("selected_city")
        val OVERLAY_ACTIVE_PRESET_ID = stringPreferencesKey("overlay_active_preset_id")
        val VIEWFINDER_BRIGHTNESS = stringPreferencesKey("viewfinder_brightness")
        val AUTO_BRIGHTNESS_RESCUE = booleanPreferencesKey("auto_brightness_rescue")
        val KEEP_AE_ON_TAP = booleanPreferencesKey("keep_ae_on_tap")
        val AUTO_HIDE_CHROME = booleanPreferencesKey("auto_hide_chrome")
        val LONG_PRESS_CLEAN_VIEW = booleanPreferencesKey("long_press_clean_view")

        val DISABLE_AI_OVERSHARP = booleanPreferencesKey("disable_ai_oversharp")
        val DISABLE_LCE_ENHANCE = booleanPreferencesKey("disable_lce_enhance")
        val NATURAL_SOFT_RENDERING = booleanPreferencesKey("natural_soft_rendering")
        val UNLOCK_25MP_DIRECT = booleanPreferencesKey("unlock_25mp_direct")
        val UNLOCK_200MP_WITHOUT_FACE = booleanPreferencesKey("unlock_200mp_without_face")
        val SHUTTER_SOUND_IN_SILENT = booleanPreferencesKey("shutter_sound_in_silent")
        val SHUTTER_SOUND_VOLUME = floatPreferencesKey("shutter_sound_volume")
        val REMEMBER_MODE_SETTINGS = booleanPreferencesKey("remember_mode_settings")
        val QUICK_LAUNCH_TARGET = stringPreferencesKey("quick_launch_target")
        val CUSTOM_DEVICE_EXIF_MODEL = stringPreferencesKey("custom_device_exif_model")
        val VIDEO_KEEP_FILTER_4K60 = booleanPreferencesKey("video_keep_filter_4k60")
        val VIDEO_ISZ = booleanPreferencesKey("video_in_sensor_zoom_isz")
        val QUICK_FILTER_BAR_GESTURE = booleanPreferencesKey("quick_filter_bar_gesture")

        val SMART_CAPTURE_MODE = stringPreferencesKey("smart_capture_mode")
        val UI_SOUND_ENABLED = booleanPreferencesKey("ui_sound_enabled")
        val POSE_GUIDE_ENABLED = booleanPreferencesKey("pose_guide_enabled")
        val POSE_GUIDE_AUTO_SHOW = booleanPreferencesKey("pose_guide_auto_show")
        val POSE_MODEL_TIER = stringPreferencesKey("pose_model_tier")
        val POSE_SMOOTHING = booleanPreferencesKey("pose_smoothing_enabled")
        val COMPOSITION_ASSIST_MODE = stringPreferencesKey("composition_assist_mode")
        val AI_FOCAL_ADVISOR = booleanPreferencesKey("ai_focal_advisor_enabled")
        val REFERENCE_OVERLAY = booleanPreferencesKey("reference_overlay_enabled")
        val REFERENCE_PHOTO_ID = stringPreferencesKey("reference_photo_id")
        val REFERENCE_USER_URI = stringPreferencesKey("reference_user_uri")
        val REFERENCE_OPACITY = floatPreferencesKey("reference_opacity")
        val REFERENCE_MIRRORED = booleanPreferencesKey("reference_mirrored")
        val WATERMARK_MODE = stringPreferencesKey("watermark_mode")
        val WATERMARK_TEXT = stringPreferencesKey("watermark_text")
    }

    /** 唯一的「DataStore → UserSettings」映射，读写共用，避免两处手写漂移。 */
    private fun Preferences.toUserSettings(): UserSettings {
        fun enum(raw: String?, default: CompositionGuideType) =
            raw?.let { runCatching { CompositionGuideType.valueOf(it) }.getOrNull() } ?: default
        fun volume(raw: String?) =
            raw?.let { runCatching { VolumeKeyAction.valueOf(it) }.getOrNull() } ?: VolumeKeyAction.SHUTTER
        fun lut(raw: String?) =
            raw?.let { runCatching { VideoLutMode.valueOf(it) }.getOrNull() } ?: VideoLutMode.LOW_POWER_PREVIEW
        fun hud(raw: String?) =
            raw?.let { runCatching { FloatingHudStyle.valueOf(it) }.getOrNull() } ?: FloatingHudStyle.STANDARD_CARD
        fun bright(raw: String?) =
            raw?.let { runCatching { ViewfinderBrightnessMode.valueOf(it) }.getOrNull() } ?: ViewfinderBrightnessMode.BALANCED
        fun smart(raw: String?) =
            raw?.let { runCatching { SmartCaptureMode.valueOf(it) }.getOrNull() } ?: SmartCaptureMode.LAZY
        fun assist(raw: String?) =
            raw?.let { runCatching { CompositionAssistMode.valueOf(it) }.getOrNull() } ?: CompositionAssistMode.SMART
        fun watermark(raw: String?) =
            raw?.let { runCatching { WatermarkMode.valueOf(it) }.getOrNull() } ?: WatermarkMode.OFF
        return UserSettings(
            shutterSound = this[Keys.SHUTTER_SOUND] ?: true,
            compositionGuide = enum(this[Keys.COMPOSITION_GUIDE], CompositionGuideType.RULE_OF_THIRDS),
            showLeveler = this[Keys.SHOW_LEVELER] ?: true,
            touchToCapture = this[Keys.TOUCH_CAPTURE] ?: false,
            showHistogram = this[Keys.SHOW_HISTOGRAM] ?: true,
            showZebraStripes = this[Keys.SHOW_ZEBRA] ?: false,
            showParameterHud = this[Keys.SHOW_HUD] ?: true,
            saveGpsLocation = this[Keys.SAVE_GPS] ?: false,
            mirrorFrontCamera = this[Keys.MIRROR_FRONT] ?: true,
            volumeKeyAction = volume(this[Keys.VOLUME_ACTION]),
            videoStabilization = this[Keys.VIDEO_STAB] ?: true,
            fileNameTemplate = this[Keys.FILE_TEMPLATE] ?: "OPHOTO_{yyyyMMdd}_{HHmmss}",
            enableRawWhenSupported = this[Keys.ENABLE_RAW] ?: false,
            videoResolutionTag = this[Keys.VIDEO_RES] ?: "1080P 60fps",
            videoLutMode = lut(this[Keys.VIDEO_LUT_MODE]),
            defaultFilterStrength = this[Keys.DEFAULT_STRENGTH] ?: 0.85f,
            realtimeFilterPreview = this[Keys.REALTIME_PREVIEW] ?: true,
            floatingHudStyle = hud(this[Keys.FLOATING_STYLE]),
            floatingHudOpacity = this[Keys.FLOATING_OPACITY] ?: 0.86f,
            selectedCityId = this[Keys.SELECTED_CITY] ?: "hk",
            viewfinderBrightness = bright(this[Keys.VIEWFINDER_BRIGHTNESS]),
            autoBrightnessRescue = this[Keys.AUTO_BRIGHTNESS_RESCUE] ?: true,
            keepAeOnTap = this[Keys.KEEP_AE_ON_TAP] ?: false,
            autoHideChrome = this[Keys.AUTO_HIDE_CHROME] ?: true,
            longPressCleanView = this[Keys.LONG_PRESS_CLEAN_VIEW] ?: true,
            disableAiOversharp = this[Keys.DISABLE_AI_OVERSHARP] ?: false,
            disableLceEnhance = this[Keys.DISABLE_LCE_ENHANCE] ?: false,
            naturalSoftRendering = this[Keys.NATURAL_SOFT_RENDERING] ?: false,
            unlock25mpDirect = this[Keys.UNLOCK_25MP_DIRECT] ?: true,
            unlock200mpWithoutFace = this[Keys.UNLOCK_200MP_WITHOUT_FACE] ?: true,
            shutterSoundInSilent = this[Keys.SHUTTER_SOUND_IN_SILENT] ?: true,
            shutterSoundVolume = this[Keys.SHUTTER_SOUND_VOLUME] ?: 0.8f,
            rememberModeSettings = this[Keys.REMEMBER_MODE_SETTINGS] ?: true,
            quickLaunchTarget = this[Keys.QUICK_LAUNCH_TARGET] ?: "MASTER",
            customDeviceExifModel = this[Keys.CUSTOM_DEVICE_EXIF_MODEL] ?: "",
            videoKeepFilter4k60 = this[Keys.VIDEO_KEEP_FILTER_4K60] ?: true,
            videoInSensorZoomIsz = this[Keys.VIDEO_ISZ] ?: true,
            quickFilterBarGesture = this[Keys.QUICK_FILTER_BAR_GESTURE] ?: true,
            smartCaptureMode = smart(this[Keys.SMART_CAPTURE_MODE]),
            uiSoundEnabled = this[Keys.UI_SOUND_ENABLED] ?: true,
            poseGuideEnabled = this[Keys.POSE_GUIDE_ENABLED] ?: true,
            poseGuideAutoShow = this[Keys.POSE_GUIDE_AUTO_SHOW] ?: true,
            poseModelTier = PoseModelTier.fromName(this[Keys.POSE_MODEL_TIER]),
            poseSmoothingEnabled = this[Keys.POSE_SMOOTHING] ?: true,
            compositionAssistMode = assist(this[Keys.COMPOSITION_ASSIST_MODE]),
            aiFocalAdvisorEnabled = this[Keys.AI_FOCAL_ADVISOR] ?: true,
            referenceOverlayEnabled = this[Keys.REFERENCE_OVERLAY] ?: false,
            referencePhotoId = this[Keys.REFERENCE_PHOTO_ID] ?: "",
            referenceUserUri = this[Keys.REFERENCE_USER_URI] ?: "",
            referenceOpacity = (this[Keys.REFERENCE_OPACITY] ?: 0.45f).coerceIn(0.1f, 0.9f),
            referenceMirrored = this[Keys.REFERENCE_MIRRORED] ?: false,
            watermarkMode = watermark(this[Keys.WATERMARK_MODE]),
            watermarkText = this[Keys.WATERMARK_TEXT] ?: "",
        )
    }

    val settingsFlow: Flow<UserSettings> = context.ophotoDataStore.data.map { it.toUserSettings() }

    val overlayPresetIdFlow: Flow<String?> = context.ophotoDataStore.data.map {
        it[Keys.OVERLAY_ACTIVE_PRESET_ID]
    }

    suspend fun update(block: (UserSettings) -> UserSettings) {
        context.ophotoDataStore.edit { pref ->
            val next = block(pref.toUserSettings())
            pref[Keys.SHUTTER_SOUND] = next.shutterSound
            pref[Keys.COMPOSITION_GUIDE] = next.compositionGuide.name
            pref[Keys.SHOW_LEVELER] = next.showLeveler
            pref[Keys.TOUCH_CAPTURE] = next.touchToCapture
            pref[Keys.SHOW_HISTOGRAM] = next.showHistogram
            pref[Keys.SHOW_ZEBRA] = next.showZebraStripes
            pref[Keys.SHOW_HUD] = next.showParameterHud
            pref[Keys.SAVE_GPS] = next.saveGpsLocation
            pref[Keys.MIRROR_FRONT] = next.mirrorFrontCamera
            pref[Keys.VOLUME_ACTION] = next.volumeKeyAction.name
            pref[Keys.VIDEO_STAB] = next.videoStabilization
            pref[Keys.FILE_TEMPLATE] = next.fileNameTemplate
            pref[Keys.ENABLE_RAW] = next.enableRawWhenSupported
            pref[Keys.VIDEO_RES] = next.videoResolutionTag
            pref[Keys.VIDEO_LUT_MODE] = next.videoLutMode.name
            pref[Keys.DEFAULT_STRENGTH] = next.defaultFilterStrength
            pref[Keys.REALTIME_PREVIEW] = next.realtimeFilterPreview
            pref[Keys.FLOATING_STYLE] = next.floatingHudStyle.name
            pref[Keys.FLOATING_OPACITY] = next.floatingHudOpacity
            pref[Keys.SELECTED_CITY] = next.selectedCityId
            pref[Keys.VIEWFINDER_BRIGHTNESS] = next.viewfinderBrightness.name
            pref[Keys.AUTO_BRIGHTNESS_RESCUE] = next.autoBrightnessRescue
            pref[Keys.KEEP_AE_ON_TAP] = next.keepAeOnTap
            pref[Keys.AUTO_HIDE_CHROME] = next.autoHideChrome
            pref[Keys.LONG_PRESS_CLEAN_VIEW] = next.longPressCleanView
            pref[Keys.DISABLE_AI_OVERSHARP] = next.disableAiOversharp
            pref[Keys.DISABLE_LCE_ENHANCE] = next.disableLceEnhance
            pref[Keys.NATURAL_SOFT_RENDERING] = next.naturalSoftRendering
            pref[Keys.UNLOCK_25MP_DIRECT] = next.unlock25mpDirect
            pref[Keys.UNLOCK_200MP_WITHOUT_FACE] = next.unlock200mpWithoutFace
            pref[Keys.SHUTTER_SOUND_IN_SILENT] = next.shutterSoundInSilent
            pref[Keys.SHUTTER_SOUND_VOLUME] = next.shutterSoundVolume
            pref[Keys.REMEMBER_MODE_SETTINGS] = next.rememberModeSettings
            pref[Keys.QUICK_LAUNCH_TARGET] = next.quickLaunchTarget
            pref[Keys.CUSTOM_DEVICE_EXIF_MODEL] = next.customDeviceExifModel
            pref[Keys.VIDEO_KEEP_FILTER_4K60] = next.videoKeepFilter4k60
            pref[Keys.VIDEO_ISZ] = next.videoInSensorZoomIsz
            pref[Keys.QUICK_FILTER_BAR_GESTURE] = next.quickFilterBarGesture
            pref[Keys.SMART_CAPTURE_MODE] = next.smartCaptureMode.name
            pref[Keys.UI_SOUND_ENABLED] = next.uiSoundEnabled
            pref[Keys.POSE_GUIDE_ENABLED] = next.poseGuideEnabled
            pref[Keys.POSE_GUIDE_AUTO_SHOW] = next.poseGuideAutoShow
            pref[Keys.POSE_MODEL_TIER] = next.poseModelTier.name
            pref[Keys.POSE_SMOOTHING] = next.poseSmoothingEnabled
            pref[Keys.COMPOSITION_ASSIST_MODE] = next.compositionAssistMode.name
            pref[Keys.AI_FOCAL_ADVISOR] = next.aiFocalAdvisorEnabled
            pref[Keys.REFERENCE_OVERLAY] = next.referenceOverlayEnabled
            pref[Keys.REFERENCE_PHOTO_ID] = next.referencePhotoId
            pref[Keys.REFERENCE_USER_URI] = next.referenceUserUri
            pref[Keys.REFERENCE_OPACITY] = next.referenceOpacity.coerceIn(0.1f, 0.9f)
            pref[Keys.REFERENCE_MIRRORED] = next.referenceMirrored
            pref[Keys.WATERMARK_MODE] = next.watermarkMode.name
            pref[Keys.WATERMARK_TEXT] = next.watermarkText.take(20)
        }
    }

    suspend fun setOverlayPresetId(presetId: String) {
        context.ophotoDataStore.edit { pref ->
            pref[Keys.OVERLAY_ACTIVE_PRESET_ID] = presetId
        }
    }
}
