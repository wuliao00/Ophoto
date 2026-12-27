package com.ophoto.ui.camera

import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Exposure
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ophoto.OphotoContainer
import com.ophoto.core.permission.CameraPermissionHelper
import com.ophoto.core.storage.ExportImageFormat
import com.ophoto.core.storage.MediaStoreSaver
import com.ophoto.data.local.CompositionGuideType
import com.ophoto.data.local.UserSettings
import com.ophoto.data.local.ViewfinderBrightnessMode
import com.ophoto.data.local.VolumeKeyAction
import com.ophoto.data.local.entity.CaptureRecordEntity
import com.ophoto.data.repository.BuiltInPresets
import com.ophoto.engine.camera.CameraCaptureMode
import com.ophoto.engine.camera.CaptureConfig
import com.ophoto.engine.camera.ExposureConfig
import com.ophoto.engine.camera.FlashSetting
import com.ophoto.engine.camera.FocusConfig
import com.ophoto.engine.camera.MeteringMode
import com.ophoto.engine.camera.VideoConfig
import com.ophoto.engine.camera.ViewfinderAspectRatio
import com.ophoto.engine.camera.WhiteBalanceConfig
import com.ophoto.engine.camera.WhiteBalanceMode
import com.ophoto.engine.camera.formatZoomLabel
import com.ophoto.engine.filter.FilterPreset
import com.ophoto.engine.metadata.MetadataEngine
import com.ophoto.ui.theme.AlertCrimson
import com.ophoto.ui.theme.BrassGold
import com.ophoto.ui.theme.ControlPillBg
import com.ophoto.ui.theme.GlowBrass
import com.ophoto.ui.theme.GlowOrange
import com.ophoto.ui.theme.HairlineBorder
import com.ophoto.ui.theme.InstrumentDeck
import com.ophoto.ui.theme.MaterialHairline
import com.ophoto.ui.theme.MaterialRegular
import com.ophoto.ui.theme.MaterialThick
import com.ophoto.ui.theme.MaterialThin
import com.ophoto.ui.theme.OphotoShape
import com.ophoto.ui.theme.OphotoV2Icons
import com.ophoto.ui.theme.OphotoV2Palette
import com.ophoto.ui.theme.OphotoV2Shape
import com.ophoto.ui.theme.OphotoV2Type
import com.ophoto.ui.theme.V2ToastPill
import com.ophoto.ui.gallery.centerCropRect
import com.ophoto.ui.theme.pressScale
import com.ophoto.ui.theme.OphotoCard
import com.ophoto.ui.theme.OphotoChip
import com.ophoto.ui.theme.ObsidianBg
import com.ophoto.ui.theme.OpticalEmerald
import com.ophoto.ui.theme.ShutterOrange
import com.ophoto.ui.theme.TextMuted
import com.ophoto.ui.theme.TextPrimary
import com.ophoto.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.ophoto.data.repository.DemoPhotos
import com.ophoto.ui.theme.BrassGoldSoft
import com.ophoto.ui.theme.OphotoBrassButton
import com.ophoto.ui.theme.OphotoOutlinedButton
import com.ophoto.ui.theme.TextOnAccent
import com.ophoto.data.local.SmartCaptureMode
import com.ophoto.engine.scene.SceneClassifier
import com.ophoto.engine.scene.SceneSignal
import com.ophoto.engine.scene.SceneSignalExtractor
import com.ophoto.engine.scene.SceneStabilizer
import com.ophoto.engine.scene.SmartScene
import com.ophoto.engine.pose.PoseGuide
import com.ophoto.engine.pose.PoseId
import com.ophoto.core.sound.UiSoundPlayer
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.Layers
import com.ophoto.engine.composition.CompositionAssist
import com.ophoto.engine.composition.CompositionAssistMode
import com.ophoto.engine.focal.FocalAdvisor
import com.ophoto.engine.pose.PoseEstimator
import com.ophoto.engine.pose.PoseEstimatorFactory
import com.ophoto.data.local.PoseEngine
import com.ophoto.engine.pose.PoseSmoother
import com.ophoto.engine.scene.SubjectSummary

private enum class ProDialTab(val label: String) {
    EV("EV"),
    ISO("ISO"),
    SHUTTER("快门 S"),
    WB("色温 WB"),
    FOCUS("对焦 MF"),
    METERING("测光"),
}

private val ISO_STOPS = listOf(50, 100, 200, 400, 800, 1600, 3200, 6400, 12800)
private const val POSE_REFRESH_TARGET_MS = 200L
private const val POSE_REFRESH_MIN_DELAY_MS = 30L
private val SHUTTER_STOPS = listOf(
    1.0 / 8000.0,
    1.0 / 4000.0,
    1.0 / 2000.0,
    1.0 / 1000.0,
    1.0 / 500.0,
    1.0 / 250.0,
    1.0 / 125.0,
    1.0 / 60.0,
    1.0 / 30.0,
    1.0 / 15.0,
    0.25,
    1.0,
    4.0,
    15.0,
    30.0,
)

/** 预设的变焦档位（等效主摄/超广/中焦/长焦）。 */
private val ZOOM_PRESETS = listOf(0.6f, 1.0f, 2.0f, 3.0f, 5.0f)

/** 相机页的三种界面密度（Deference：让内容决定控件的去留）。 */
private enum class ChromeDensity { FULL, COMPACT, HIDDEN }

@Composable
fun CameraScreen(
    container: OphotoContainer,
    onOpenGallery: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAssistant: () -> Unit,
    onOpenFilters: () -> Unit,
    modifier: Modifier = Modifier,
    onChromeInteraction: () -> Unit = {},
    onChromeIdle: () -> Unit = {},
    /** 底部全局标签栏高度：让快门与工具行浮在标签栏之上而不是被遮住。 */
    bottomInset: Dp = 0.dp,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val host = container.viewfinderHost
    val session = container.cameraSession
    val recordingState by container.cameraEngine.recordingState.collectAsState()

    val settings by container.preferences.settingsFlow.collectAsState(initial = UserSettings())
    var locationPermissionRequested by remember { mutableStateOf(false) }
    val presets by container.filterRepository.allPresetsFlow.collectAsState(initial = BuiltInPresets.ALL)

    var hasCameraPerm by remember { mutableStateOf(CameraPermissionHelper.hasCameraPermission(context)) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { grantedMap ->
        if (grantedMap.containsKey(android.Manifest.permission.CAMERA)) {
            hasCameraPerm = grantedMap[android.Manifest.permission.CAMERA] == true
        }
        if (grantedMap.containsKey(android.Manifest.permission.ACCESS_COARSE_LOCATION) && grantedMap.values.none { it }) {
            scope.launch { container.preferences.update { it.copy(saveGpsLocation = false) } }
        }
    }
    LaunchedEffect(settings.saveGpsLocation) {
        if (settings.saveGpsLocation && !locationPermissionRequested && androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            locationPermissionRequested = true
            permLauncher.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION))
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) {
            permLauncher.launch(CameraPermissionHelper.requiredCameraPermissions(includeAudio = false).toTypedArray())
        }
    }

    var captureMode by remember { mutableStateOf(session.captureMode) }
    var flashSetting by remember { mutableStateOf(session.flashSetting) }
    var timerSeconds by remember { mutableIntStateOf(session.timerSeconds) }
    var countdownRemaining by remember { mutableIntStateOf(0) }
    var burstCount by remember { mutableIntStateOf(session.burstCount) }
    var bracketMode by remember { mutableStateOf(session.bracketMode) }
    var sheet by remember { mutableStateOf<CameraSheet?>(null) }
    var aspectRatio by remember { mutableStateOf(ViewfinderAspectRatio.RATIO_4_3) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var v2ToastText by remember { mutableStateOf<String?>(null) }
    var v2ToastTick by remember { mutableIntStateOf(0) }
    var recordElapsedSeconds by remember { mutableIntStateOf(0) }
    var aiFocalActive by remember { mutableStateOf(false) }

    var userExposure by remember { mutableStateOf(session.userExposure) }
    var focusConfig by remember { mutableStateOf(session.focusConfig) }
    var wbConfig by remember { mutableStateOf(session.wbConfig) }
    var activeCameraId by remember {
        mutableStateOf(session.activeCameraId ?: container.hardwareProfile.lenses.firstOrNull { !it.isFrontFacing }?.cameraId ?: "0")
    }
    var zoomRatio by remember { mutableFloatStateOf(session.zoomRatio) }
    var isRecordingVideo = recordingState.isRecording
    var activeFieldBanner by remember { mutableStateOf<String?>(session.activeFieldBanner) }
    var isCapturingPhoto by remember { mutableStateOf(false) }

    var selectedPresetId by remember { mutableStateOf<String?>(session.selectedPresetId) }
    var filterStrength by remember { mutableFloatStateOf(session.filterStrength) }

    // ── 懒人 / 专业 双模式 ──────────────────────────────────────────────
    val smartMode = settings.smartCaptureMode
    fun selectSmartMode(next: SmartCaptureMode) {
        if (next == smartMode) return
        container.uiSoundPlayer.play(
            if (next == SmartCaptureMode.LAZY) UiSoundPlayer.Cue.MODE_LAZY else UiSoundPlayer.Cue.MODE_PRO,
        )
        scope.launch { container.preferences.update { it.copy(smartCaptureMode = next) } }
    }
    LaunchedEffect(settings.uiSoundEnabled) {
        container.uiSoundPlayer.enabled = settings.uiSoundEnabled
    }
    // 用户在专业模式下手选的滤镜 / 曝光，切到懒人时暂存，切回时原样恢复
    var proSavedPresetId by remember { mutableStateOf<String?>(null) }
    var proSavedStrength by remember { mutableFloatStateOf(0.85f) }
    var lastAppliedMode by remember { mutableStateOf<SmartCaptureMode?>(null) }
    LaunchedEffect(settings.defaultFilterStrength) {
        if (selectedPresetId == null && session.selectedPresetId == null) filterStrength = settings.defaultFilterStrength
    }
    LaunchedEffect(settings.mirrorFrontCamera) {
        (container.cameraEngine as? com.ophoto.engine.camera.CameraX2Engine)?.mirrorFrontCamera = settings.mirrorFrontCamera
    }
    LaunchedEffect(settings.enableRawWhenSupported, settings.videoResolutionTag, settings.videoStabilization) {
        (container.cameraEngine as? com.ophoto.engine.camera.CameraX2Engine)?.let { engine ->
            engine.rawOutputRequested = settings.enableRawWhenSupported
            engine.videoResolutionTag = settings.videoResolutionTag
            engine.videoStabilization = settings.videoStabilization
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            session.captureMode = captureMode
            session.flashSetting = flashSetting
            session.timerSeconds = timerSeconds
            session.burstCount = burstCount
            session.bracketMode = bracketMode
            session.selectedPresetId = selectedPresetId
            session.filterStrength = filterStrength
            session.userExposure = userExposure
            session.focusConfig = focusConfig
            session.wbConfig = wbConfig
            session.activeCameraId = activeCameraId
            session.zoomRatio = zoomRatio
            session.activeFieldBanner = activeFieldBanner
        }
    }

    var brightnessMode by remember { mutableStateOf(settings.viewfinderBrightness) }
    var displayLift by remember { mutableFloatStateOf(0f) }
    var manualBoost by remember { mutableFloatStateOf(0f) }
    var autoLiftEnabled by remember { mutableStateOf(true) }
    var manualBoostTouched by remember { mutableStateOf(false) }
    // 沉浸控制：交互 → FULL；静止 4s → COMPACT；长按照片 → HIDDEN
    var chromeDensity by remember { mutableStateOf(ChromeDensity.FULL) }
    fun wake() {
        chromeDensity = ChromeDensity.FULL
        onChromeInteraction()
    }

    LaunchedEffect(settings.autoHideChrome, chromeDensity, sheet, isRecordingVideo) {
        if (!settings.autoHideChrome || sheet != null || isRecordingVideo) return@LaunchedEffect
        if (chromeDensity == ChromeDensity.FULL) {
            delay(4200)
            chromeDensity = ChromeDensity.COMPACT
            onChromeIdle()
        }
    }

    // 再次进入相机页时，把被其他页面隐去的控制条唤回
    LaunchedEffect(Unit) { onChromeInteraction() }

    val activePreset: FilterPreset? = remember(presets, selectedPresetId) {
        presets.firstOrNull { it.id == selectedPresetId }
    }
    var activeLut by remember(activePreset?.id, activePreset?.lutPath) {
        mutableStateOf<com.ophoto.engine.filter.CubeLut3D?>(null)
    }
    LaunchedEffect(activePreset?.id, activePreset?.lutPath) {
        activeLut = activePreset?.let { preset ->
            withContext(Dispatchers.Default) {
                val engine = com.ophoto.engine.filter.FilterEngineImpl()
                engine.loadFilter(preset)
                engine.currentLut() ?: BuiltInPresets.buildCubeLutForPreset(preset, 17)
            }
        }
    }
    val previewView = remember(context, host) {
        host.ensurePreviewView {
            PreviewView(context).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
                setBackgroundColor(android.graphics.Color.BLACK)
            }
        }
    }
    val useGpuPreview = settings.realtimeFilterPreview && activePreset?.let {
        val p = it.params
        p.vibrance == 0 && p.highlights == 0 && p.shadows == 0 && p.whites == 0 && p.blacks == 0 &&
            p.softGlow == 0 && p.softFilterId.isBlank() && p.halation == 0 && p.filmAcutance == 0 &&
            p.sharpness == 0 && p.masterFamily == com.ophoto.engine.filter.MasterColorFamily.STANDARD
    } == true
    var gpuInitFailed by remember { mutableStateOf(false) }
    LaunchedEffect(useGpuPreview) { gpuInitFailed = false }
    val glPreview = remember(useGpuPreview, gpuInitFailed) {
        if (useGpuPreview && !gpuInitFailed) runCatching { com.ophoto.engine.render.GlLutPreviewView(context) }.getOrNull() else null
    }
    var gpuSurfaceProvider by remember { mutableStateOf<androidx.camera.core.Preview.SurfaceProvider?>(null) }
    DisposableEffect(glPreview) {
        runCatching { glPreview?.setSurfaceProviderListener { gpuSurfaceProvider = it } }
            .onFailure { gpuInitFailed = true }
        onDispose { gpuSurfaceProvider = null }
    }
    LaunchedEffect(glPreview, activePreset?.params, filterStrength, activeLut, settings.showZebraStripes) {
        glPreview?.updateRenderState(
            activePreset?.params ?: com.ophoto.engine.filter.FilterParams(),
            filterStrength,
            activeLut,
            com.ophoto.engine.render.FocusPeakingColor.OFF,
            0.5f,
            settings.showZebraStripes,
        )
    }
    var previewStreaming by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var retryCount by remember { mutableIntStateOf(0) }
    var previewResolution by remember { mutableStateOf("") }

    val sampler = remember { PreviewSampler() }
    var frameLuma by remember { mutableStateOf<FrameLuma?>(null) }
    var liveHistogram by remember { mutableStateOf<com.ophoto.engine.filter.HistogramData?>(null) }
    var capturedFrame by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

    val previewExposure = remember(userExposure, brightnessMode) {
        userExposure.copy(evCompensation = (brightnessMode.evOffset + userExposure.evCompensation).coerceIn(-3f, 3f))
    }

    DisposableEffect(previewView, lifecycleOwner) {
        val observer = androidx.lifecycle.Observer<PreviewView.StreamState> { state ->
            previewStreaming = state == PreviewView.StreamState.STREAMING
            host.setStreaming(previewStreaming)
            if (previewStreaming) {
                previewError = null
                host.sessionReady = true
            }
        }
        previewView.previewStreamState.observe(lifecycleOwner, observer)
        onDispose { previewView.previewStreamState.removeObserver(observer) }
    }

    LaunchedEffect(hasCameraPerm, activeCameraId, retryCount, gpuSurfaceProvider, glPreview, settings.enableRawWhenSupported, settings.videoResolutionTag, settings.videoStabilization) {
        if (!hasCameraPerm || (glPreview != null && gpuSurfaceProvider == null)) return@LaunchedEffect
        previewStreaming = false
        previewError = null
        try {
            container.cameraEngine.bindSession(lifecycleOwner, gpuSurfaceProvider ?: previewView.surfaceProvider, activeCameraId)
            container.cameraEngine.setExposure(previewExposure)
            container.cameraEngine.setZoomRatio(zoomRatio)
            container.cameraEngine.setWhiteBalance(wbConfig)
            val engine = container.cameraEngine as? com.ophoto.engine.camera.CameraX2Engine
            previewResolution = engine?.previewFormat?.display.orEmpty()
            if (glPreview != null) {
                previewStreaming = true
                host.setStreaming(true)
                previewError = null
            }
            delay(9000)
            if (glPreview == null && !host.streaming.value) {
                previewError = "相机未输出画面，请点重试；若系统相机也黑屏，请检查镜头是否被遮挡"
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            previewError = e.message?.takeIf { it.isNotBlank() } ?: "无法启动相机，请检查权限或关闭其他相机应用"
            com.ophoto.core.log.SafeLogger.error("CameraScreen", "bind failed", e)
        }
    }

    LaunchedEffect(previewExposure) {
        if (hasCameraPerm) container.cameraEngine.setExposure(previewExposure)
    }

    LaunchedEffect(hasCameraPerm, previewStreaming, settings.showHistogram, settings.showZebraStripes, glPreview) {
        while (hasCameraPerm && previewStreaming && glPreview == null) {
            delay(650)
            val frame = withContext(Dispatchers.Default) { runCatching { previewView.bitmap }.getOrNull() }
            if (frame != null) {
                frameLuma = withContext(Dispatchers.Default) { sampler.sample(frame) }
                if (settings.showHistogram) {
                    liveHistogram = withContext(Dispatchers.Default) { sampler.histogram(frame) }
                }
                capturedFrame = if (settings.showZebraStripes) frame else null
            }
        }
    }

    LaunchedEffect(frameLuma, brightnessMode, manualBoost, manualBoostTouched, autoLiftEnabled) {
        val autoLift = if (autoLiftEnabled && !manualBoostTouched) {
            PreviewSampler.requiredLift(frameLuma) * brightnessMode.autoLiftScale
        } else {
            0f
        }
        val target = if (manualBoostTouched) manualBoost else (autoLift + manualBoost).coerceIn(0f, 0.40f)
        displayLift = displayLift * 0.4f + target.coerceIn(0f, 0.45f) * 0.6f
    }

    // ── 端侧视觉（v1.12.0）：姿态模型主体摘要 + 最近场景信号 + 参考画幅 ──────
    // 必须声明在场景扫描循环之前：循环里的本地函数按引用捕获先行声明的变量。
    var poseEstimate by remember { mutableStateOf<SubjectSummary?>(null) }
    var lastSceneSignal by remember { mutableStateOf<SceneSignal?>(null) }
    var poseEstimator by remember { mutableStateOf<PoseEstimator?>(null) }
    val poseSmoother = remember { PoseSmoother() }
    var referenceAspect by remember { mutableStateOf(ReferenceAspect.PHOTO) }
    DisposableEffect(Unit) {
        onDispose { runCatching { poseEstimator?.close() } }
    }

    // ── 自动导演：约 1.5 秒看一眼画面，场景稳定后才动作 ────────────────────
    val sceneStabilizer = remember { SceneStabilizer(stableFrames = 3) }
    var lastAutoScene by remember { mutableStateOf<SmartScene?>(null) }
    // 导演让路：用户亲手拧过参数或手选过滤镜后，自动调参不再覆盖，直到切换模式
    var proAutoExposureYielded by remember { mutableStateOf(false) }
    var lazyAutoFilterYielded by remember { mutableStateOf(false) }

    /**
     * 取一帧缩小像素用于场景识别：GPU 预览走 GL 回读，普通预览读 PreviewView。
     *
     * [androidx.camera.view.PreviewView.getBitmap] 内部第一步就是 checkMainThread()，
     * 只能在主线程调用，否则抛 IllegalStateException。本函数运行在 Dispatchers.Default，
     * 所以取 bitmap 这一步必须切回主线程，压成小像素后再把结果带回后台。
     * 任何失败都只返回 null（本轮跳过），绝不让场景识别把整个应用带崩。
     */
    val glView = glPreview
    suspend fun grabSceneFrame(): Triple<IntArray, Int, Int>? {
        try {
            val gl = glView
            if (gl == null) {
                return withContext(Dispatchers.Main) {
                    runCatching { previewView.bitmap }.getOrNull()
                }?.let { sampler.pixelsForScene(it, 96) }
            }
            return withTimeoutOrNull(2500L) {
                suspendCancellableCoroutine { cont ->
                    gl.requestFramePixels(96) { px, w, h ->
                        if (cont.isActive) cont.resume(Triple(px, w, h))
                    }
                    cont.invokeOnCancellation { gl.cancelFramePixels() }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            com.ophoto.core.log.SafeLogger.warn("CameraScreen", "scene frame unavailable: ${e.javaClass.simpleName}")
            return null
        }
    }

    /**
     * 取一帧位图给端侧姿态模型：GL 回读（默认上限 160；RTMPose 放宽到 640）或普通预览主线程取图。
     * 长边缩到 ≤ [maxEdge]。任何失败返回 null。
     */
    suspend fun grabPoseBitmap(maxEdge: Int = 320, maxEdgeCap: Int = 160): android.graphics.Bitmap? {
        try {
            val gl = glView
            if (gl == null) {
                val raw = withContext(Dispatchers.Main) {
                    runCatching { previewView.bitmap }.getOrNull()
                } ?: return null
                val longEdge = maxOf(raw.width, raw.height)
                if (longEdge <= maxEdge) return raw
                val s = maxEdge.toFloat() / longEdge
                return android.graphics.Bitmap.createScaledBitmap(
                    raw,
                    (raw.width * s).toInt().coerceAtLeast(1),
                    (raw.height * s).toInt().coerceAtLeast(1),
                    true,
                )
            }
            val px = withTimeoutOrNull(2500L) {
                suspendCancellableCoroutine<Triple<IntArray, Int, Int>> { cont ->
                    gl.requestFramePixels(maxEdge, maxEdgeCap) { pxArr, w, h ->
                        if (cont.isActive) cont.resume(Triple(pxArr, w, h))
                    }
                    cont.invokeOnCancellation { gl.cancelFramePixels() }
                }
            } ?: return null
            return runCatching {
                android.graphics.Bitmap.createBitmap(px.first, px.second, px.third, android.graphics.Bitmap.Config.ARGB_8888)
            }.getOrNull()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
    }

    // 帧采集串行锁：场景（96px，1.5s）与姿态（640/320px，目标 5Hz）两个循环共用 GL 回读槽位。
    val frameCaptureMutex = remember { Mutex() }

    // 自动导演（场景识别 / 懒人滤镜 / 专业曝光）：1.5 秒一轮，与姿态刷新节奏解耦。
    LaunchedEffect(smartMode, hasCameraPerm, previewStreaming, isRecordingVideo, sheet) {
        if (!hasCameraPerm || !previewStreaming || isRecordingVideo) return@LaunchedEffect
        while (true) {
            delay(1500)
            // 场景识别是锦上添花：任何一步出问题都只跳过本轮，绝不让首页闪退。
            try {
                val decision = withContext(Dispatchers.Default) {
                    val frame = frameCaptureMutex.withLock { grabSceneFrame() } ?: return@withContext null
                    val signal = SceneSignalExtractor.fromPixels(frame.first, frame.second, frame.third)
                    lastSceneSignal = signal
                    val scene = sceneStabilizer.submit(SceneClassifier.classify(signal))
                    SceneClassifier.decide(signal, scene, 2f)
                } ?: continue
                val scene = decision.scene
                if (scene == lastAutoScene) continue
                lastAutoScene = scene
                when (smartMode) {
                    SmartCaptureMode.LAZY -> {
                        if (lazyAutoFilterYielded) continue
                        selectedPresetId = decision.presetId
                        filterStrength = decision.strength
                        activeFieldBanner = decision.headline
                    }
                    SmartCaptureMode.PRO -> {
                        if (proAutoExposureYielded || !decision.isConfident) continue
                        // 只接管 EV 与测光，保留用户当前的 AE 锁定与手动模式
                        userExposure = userExposure.copy(
                            evCompensation = decision.exposure.evCompensation,
                            meteringMode = decision.exposure.meteringMode,
                        )
                        wbConfig = decision.whiteBalance.copy(awbLocked = wbConfig.awbLocked)
                        container.cameraEngine.setWhiteBalance(wbConfig)
                        activeFieldBanner = decision.headline
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.ophoto.core.log.SafeLogger.warn(
                    "CameraScreen",
                    "auto director skipped a round: ${e.javaClass.simpleName}",
                )
            }
        }
    }

    // 端侧姿态模型：目标 5Hz（200ms）。RTMPose-m（ncnn CPU）单帧约 0.1–0.6s，有主体时自然受推理耗时限制；
    // MediaPipe Heavy 可按 5Hz 刷新；模型未就绪 / 无主体都静默跳过，上层退回纯场景信号。
    LaunchedEffect(
        sheet, hasCameraPerm, previewStreaming, isRecordingVideo,
        settings.poseEngine, settings.aiFocalAdvisorEnabled, settings.compositionAssistMode,
    ) {
        if (!hasCameraPerm || !previewStreaming || isRecordingVideo) return@LaunchedEffect
        if (!(settings.aiFocalAdvisorEnabled || settings.compositionAssistMode == CompositionAssistMode.SMART)) {
            poseEstimate = null
            poseSmoother.reset()
            return@LaunchedEffect
        }
        val wantedEngine = settings.poseEngine
        poseEstimator?.let { existing ->
            if (existing.engine != wantedEngine) {
                runCatching { existing.close() }
                poseEstimator = null
                poseEstimate = null
                poseSmoother.reset()
            }
        }
        if (poseEstimator == null) {
            poseEstimator = withContext(Dispatchers.Default) {
                runCatching { PoseEstimatorFactory.create(context, wantedEngine) }.getOrNull()
            }
        }
        while (true) {
            val roundStart = android.os.SystemClock.elapsedRealtime()
            try {
                val subject = withContext(Dispatchers.Default) {
                    runCatching {
                        val est = poseEstimator ?: return@runCatching null
                        if (!est.isReady) return@runCatching null
                        if (wantedEngine == PoseEngine.RTMPOSE_M) {
                            // YOLOX-tiny 输入 416：384 长边会漏掉 street 的远人，640 才稳定；GL 回读上限也放到 640
                            val bmp = frameCaptureMutex.withLock { grabPoseBitmap(maxEdge = 640, maxEdgeCap = 640) }
                                ?: return@runCatching null
                            est.estimate(bmp)
                        } else {
                            val bmp = frameCaptureMutex.withLock { grabPoseBitmap(maxEdge = 320, maxEdgeCap = 160) }
                                ?: return@runCatching null
                            val scaled = if (bmp.width > 320) {
                                android.graphics.Bitmap.createScaledBitmap(
                                    bmp, 320,
                                    (320f * bmp.height / bmp.width).toInt().coerceAtLeast(1), true,
                                )
                            } else bmp
                            est.estimate(scaled)
                        }
                    }.getOrNull()
                }
                if (subject == null) {
                    poseSmoother.reset()
                    poseEstimate = null
                } else {
                    // 1€ 滤波：压住静止时的关键点抖动，移动时自动放开
                    poseEstimate = poseSmoother.filter(subject, android.os.SystemClock.elapsedRealtime() / 1000f)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.ophoto.core.log.SafeLogger.warn(
                    "CameraScreen",
                    "pose loop skipped a round: ${e.javaClass.simpleName}",
                )
            }
            val elapsed = android.os.SystemClock.elapsedRealtime() - roundStart
            delay((POSE_REFRESH_TARGET_MS - elapsed).coerceAtLeast(POSE_REFRESH_MIN_DELAY_MS))
        }
    }

    // 模式切换：进入懒人时暂存用户在专业模式下的滤镜选择，回到专业时原样恢复
    LaunchedEffect(smartMode) {
        val previous = lastAppliedMode
        lastAppliedMode = smartMode
        if (previous == null) return@LaunchedEffect
        sceneStabilizer.reset()
        lastAutoScene = null
        poseSmoother.reset()
        proAutoExposureYielded = false
        lazyAutoFilterYielded = false
        when (smartMode) {
            SmartCaptureMode.LAZY -> {
                proSavedPresetId = selectedPresetId
                proSavedStrength = filterStrength
            }
            SmartCaptureMode.PRO -> {
                selectedPresetId = proSavedPresetId
                filterStrength = proSavedStrength
            }
        }
    }

    // ── 姿势蒙版：懒人模式下辅助模特摆动作、摄影师构图 ─────────────────────
    val isFrontCamera = container.hardwareProfile.lenses
        .firstOrNull { it.cameraId == activeCameraId }?.isFrontFacing == true
    var poseVisible by remember { mutableStateOf(false) }
    var poseId by remember { mutableStateOf(PoseId.STAND_FRONT) }
    var poseMirrored by remember { mutableStateOf(false) }
    val poseTemplate = remember(poseId, poseMirrored) { PoseGuide.template(poseId, poseMirrored) }
    // 用户手动关过之后，同一次识别周期内不再自动弹回（Deference：尊重用户的选择）
    var poseDismissedByUser by remember { mutableStateOf(false) }
    // 自动浮现：只在懒人模式、场景稳定成人像、且用户没关过时触发一次
    var poseAutoShownForScene by remember { mutableStateOf<SmartScene?>(null) }
    LaunchedEffect(smartMode, lastAutoScene, settings.poseGuideEnabled, settings.poseGuideAutoShow) {
        if (smartMode != SmartCaptureMode.LAZY || !settings.poseGuideEnabled) {
            poseVisible = false
            poseDismissedByUser = false
            return@LaunchedEffect
        }
        val scene = lastAutoScene ?: return@LaunchedEffect
        if (scene != SmartScene.PORTRAIT) return@LaunchedEffect
        if (!settings.poseGuideAutoShow || poseDismissedByUser) return@LaunchedEffect
        if (poseAutoShownForScene == scene) return@LaunchedEffect
        poseAutoShownForScene = scene
        poseId = PoseGuide.suggestForScene(scene).firstOrNull() ?: PoseId.STAND_FRONT
        poseVisible = true
    }
    // 切到专业模式或录像时收起蒙版
    LaunchedEffect(smartMode, isRecordingVideo) {
        if (smartMode != SmartCaptureMode.LAZY || isRecordingVideo) poseVisible = false
    }

    LaunchedEffect(container) {
        while (true) {
            container.consumeFieldSetupCommand()?.let { cmd ->
                selectedPresetId = cmd.presetId
                userExposure = userExposure.copy(manualMode = false, evCompensation = cmd.evOffset)
                wbConfig = WhiteBalanceConfig(mode = WhiteBalanceMode.MANUAL, manualKelvin = cmd.kelvin)
                zoomRatio = when {
                    cmd.focalMmHint <= 18 -> 0.6f
                    cmd.focalMmHint in 35..58 -> 2.0f
                    cmd.focalMmHint >= 59 -> 3.0f
                    else -> 1.0f
                }
                container.cameraEngine.setZoomRatio(zoomRatio)
                container.preferences.update { it.copy(compositionGuide = cmd.compositionGuide) }
                activeFieldBanner = cmd.tipBanner
            }
            delay(120)
        }
    }

    var lastCapturedThumb by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

    val rollDegrees = rememberDeviceRollDegrees(enabled = settings.showLeveler)
    val animatedRoll by animateFloatAsState(
        targetValue = rollDegrees,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "rollSmooth",
    )
    var shutterFlash by remember { mutableStateOf(false) }
    val flashAlpha by animateFloatAsState(
        targetValue = if (shutterFlash) 0.9f else 0f,
        animationSpec = tween(if (shutterFlash) 70 else 380),
        label = "flash",
    )
    val shutterScale by animateFloatAsState(
        targetValue = if (shutterFlash) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "shutterScale",
    )

    fun setZoom(z: Float) {
        zoomRatio = z
        container.cameraEngine.setZoomRatio(z)
        wake()
    }

    fun rescueExposure() {
        scope.launch {
            container.cameraEngine.resetExposureBaseline()
            userExposure = ExposureConfig()
            wbConfig = WhiteBalanceConfig()
            focusConfig = FocusConfig()
            manualBoost = 0f
            brightnessMode = ViewfinderBrightnessMode.BRIGHT
            container.cameraEngine.setWhiteBalance(wbConfig)
            container.cameraEngine.setFocus(focusConfig)
            delay(350)
            retryCount++
            Toast.makeText(context, "已恢复自动 AE / AWB 并提亮取景", Toast.LENGTH_SHORT).show()
        }
    }

    fun triggerCapture() {
        wake()
        if (isCapturingPhoto || (captureMode != CameraCaptureMode.VIDEO && isRecordingVideo)) return
        isCapturingPhoto = true
        scope.launch {
          try {
            if (!isRecordingVideo && !hasCameraPerm) {
                permLauncher.launch(CameraPermissionHelper.requiredCameraPermissions(includeAudio = false).toTypedArray())
                return@launch
            }
            if (!isRecordingVideo && !previewStreaming) {
                Toast.makeText(context, "相机尚未就绪，请等待或点「重试」", Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (captureMode == CameraCaptureMode.VIDEO) {
                if (isRecordingVideo) {
                    val videoRes = container.cameraEngine.stopVideoRecord()
                    host.recordingVideo = false
                    Toast.makeText(
                        context,
                        videoRes.errorMessage ?: "视频已保存 (${videoRes.durationMillis / 1000}s)",
                        Toast.LENGTH_SHORT,
                    ).show()
                } else {
                    if (!CameraPermissionHelper.hasAudioPermission(context)) {
                        permLauncher.launch(arrayOf(android.Manifest.permission.RECORD_AUDIO))
                        Toast.makeText(context, "请允许麦克风后再次点击开始录像", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    try {
                        container.cameraEngine.startVideoRecord(
                            VideoConfig(
                                qualityTag = settings.videoResolutionTag,
                                enableAudio = CameraPermissionHelper.hasAudioPermission(context),
                                stabilization = settings.videoStabilization,
                            ),
                        )
                        host.recordingVideo = true
                    } catch (e: Exception) {
                        Toast.makeText(context, e.message ?: "无法开始录像", Toast.LENGTH_SHORT).show()
                    }
                }
                return@launch
            }

            if (timerSeconds > 0) {
                for (sec in timerSeconds downTo 1) {
                    countdownRemaining = sec
                    delay(1000L)
                }
                countdownRemaining = 0
            }

            val config = CaptureConfig(
                mode = captureMode,
                flashMode = flashSetting,
                aspectRatio = aspectRatio,
                enableRaw = settings.enableRawWhenSupported,
                exposure = userExposure,
                focus = focusConfig,
                whiteBalance = wbConfig,
                filterId = selectedPresetId,
                filterStrength = filterStrength,
                timerSeconds = timerSeconds,
                burstCount = burstCount,
                bracketStops = bracketMode,
                previewExposure = previewExposure,
            )

            val photoResult = container.cameraEngine.takePhoto(config)
            if (photoResult.errorMessage != null && photoResult.frames.isNotEmpty()) {
                Toast.makeText(context, photoResult.errorMessage, Toast.LENGTH_SHORT).show()
            }
            if (photoResult.frames.isEmpty()) {
                Toast.makeText(context, photoResult.errorMessage ?: "拍摄失败，请重试", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val eqFocal = (24f * zoomRatio).roundToInt()
            val location = if (settings.saveGpsLocation) container.captureLocationProvider.currentLocationIfAllowed() else null
            if (settings.saveGpsLocation && location == null) {
                Toast.makeText(context, "未取得定位，已按隐私策略移除照片位置", Toast.LENGTH_SHORT).show()
            }
            var savedCount = 0
            var savedRawCount = 0
            var lastSavedUri: String? = null
            val captured = photoResult.frames
            for (frame in captured) {
                val finalBitmap = withContext(Dispatchers.Default) {
                    val preset = activePreset
                    if (preset != null) {
                        container.filterEngine.loadFilterWithExplicitLut(preset, activeLut)
                        container.filterEngine.setStrength(filterStrength)
                        container.filterEngine.applyToImage(frame.bitmap)
                    } else {
                        frame.bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    }
                }
                val fileBase = MediaStoreSaver.formatFileName(
                    template = settings.fileNameTemplate,
                    modeTag = captureMode.name,
                    filterName = activePreset?.name,
                ) + if (captured.size > 1) "_${frame.captureIndex + 1}_EV${frame.evCompensation}" else ""
                val framedBitmap = if (aspectRatio != ViewfinderAspectRatio.RATIO_4_3) {
                    val cropRect = centerCropRect(finalBitmap.width, finalBitmap.height, aspectRatio.ratioValue)
                    if (cropRect.width == finalBitmap.width && cropRect.height == finalBitmap.height) {
                        finalBitmap
                    } else {
                        android.graphics.Bitmap.createBitmap(finalBitmap, cropRect.x, cropRect.y, cropRect.width, cropRect.height)
                    }
                } else {
                    finalBitmap
                }
                val watermarkedBitmap = WatermarkPainter.draw(
                    framedBitmap,
                    WatermarkPainter.textFor(settings.watermarkMode, settings.watermarkText, eqFocal),
                )
                val savedUri = MediaStoreSaver.saveBitmapToGallery(
                    context = context,
                    bitmap = watermarkedBitmap,
                    fileBaseName = fileBase,
                    format = ExportImageFormat.JPEG,
                    exifMetadata = com.ophoto.engine.metadata.CaptureExifMetadata(
                        model = settings.customDeviceExifModel.ifBlank { android.os.Build.MODEL.orEmpty() },
                        iso = userExposure.iso,
                        exposureTimeSec = userExposure.shutterSeconds,
                        focalLength35mm = eqFocal,
                        kelvin = wbConfig.manualKelvin,
                        filterName = activePreset?.name,
                        filterStrength = filterStrength,
                        latitude = location?.latitude,
                        longitude = location?.longitude,
                    ),
                    stripLocation = !settings.saveGpsLocation || location == null,
                )
                val rawUri = frame.rawDngPath?.let { path ->
                    MediaStoreSaver.saveDngToDownloads(context, java.io.File(path))
                }
                if (rawUri != null) savedRawCount++
                if (savedUri == null) {
                    frame.rawDngPath?.let { path ->
                        if (rawUri == null) runCatching { java.io.File(path).delete() }
                    }
                }
                if (savedUri != null) {
                    savedCount++
                    lastSavedUri = savedUri.toString()
                    container.mediaRepository.recordCapture(
                        CaptureRecordEntity(
                            filePath = lastSavedUri!!,
                            rawPath = rawUri?.toString(),
                            thumbnailPath = lastSavedUri!!,
                            captureMode = captureMode.label,
                            cameraId = activeCameraId,
                            iso = userExposure.iso,
                            shutter = MetadataEngine.formatShutterSpeed(userExposure.shutterSeconds),
                            ev = frame.evCompensation,
                            wb = wbConfig.manualKelvin,
                            focalLength = eqFocal,
                            gpsEnabled = location != null,
                            filterId = selectedPresetId,
                            filterStrength = filterStrength,
                            createdAt = System.currentTimeMillis(),
                        ),
                    )
                }
                if (watermarkedBitmap !== framedBitmap && watermarkedBitmap !== frame.bitmap && !watermarkedBitmap.isRecycled) watermarkedBitmap.recycle()
                if (framedBitmap !== frame.bitmap && !framedBitmap.isRecycled) framedBitmap.recycle()
                if (finalBitmap !== framedBitmap && finalBitmap !== frame.bitmap && !finalBitmap.isRecycled) finalBitmap.recycle()
                if (!frame.bitmap.isRecycled) frame.bitmap.recycle()
            }
            if (savedCount == 0) {
                Toast.makeText(context, "照片保存失败，请检查存储权限和空间", Toast.LENGTH_LONG).show()
                return@launch
            }
            lastSavedUri?.let { uri ->
                lastCapturedThumb = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
                            val bytes = input.readBytes()
                            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = 16 }
                            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                        }
                    }.getOrNull()
                }
                container.openMediaInEditor(uri)
            }
            shutterFlash = true
            delay(80)
            shutterFlash = false
            Toast.makeText(context, "已保存 $savedCount/${captured.size} 张${activePreset?.name?.let { " · $it" } ?: ""}${if (settings.enableRawWhenSupported) "，DNG $savedRawCount/${captured.size}" else ""}", Toast.LENGTH_SHORT).show()
          } finally {
            isCapturingPhoto = false
            countdownRemaining = 0
          }
        }
    }

    androidx.activity.compose.BackHandler(enabled = sheet != null) { sheet = null }

    LaunchedEffect(container, settings.volumeKeyAction) {
        container.hardwareKeyEvents.collect { keyCode ->
            when (settings.volumeKeyAction) {
                VolumeKeyAction.SHUTTER -> triggerCapture()
                VolumeKeyAction.ZOOM -> {
                    val delta = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) 0.5f else -0.5f
                    setZoom((zoomRatio + delta).coerceIn(0.6f, 6.0f))
                }
                VolumeKeyAction.EXPOSURE -> {
                    val delta = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) 0.3f else -0.3f
                    userExposure = userExposure.copy(
                        evCompensation = (userExposure.evCompensation + delta).coerceIn(-2f, 2f),
                    )
                    wake()
                }
            }
        }
    }

    val effectiveEv = previewExposure.evCompensation
    val isDarkFrame = frameLuma?.isBlack == true && settings.autoBrightnessRescue
    val isDimFrame = frameLuma?.isDim == true
    val showHud = chromeDensity != ChromeDensity.HIDDEN

    fun v2Toast(message: String) {
        v2ToastText = message
        v2ToastTick++
    }
    LaunchedEffect(v2ToastTick) {
        if (v2ToastTick > 0) {
            delay(1700)
            v2ToastText = null
        }
    }
    LaunchedEffect(isRecordingVideo, recordingState.startedAtMillis) {
        while (isRecordingVideo) {
            recordElapsedSeconds = ((System.currentTimeMillis() - recordingState.startedAtMillis) / 1000L).toInt().coerceAtLeast(0)
            delay(1000)
        }
        if (!isRecordingVideo) recordElapsedSeconds = 0
    }
    val compositionPlan = remember(settings.compositionAssistMode, settings.compositionGuide, lastAutoScene, poseEstimate) {
        CompositionAssist.plan(
            mode = settings.compositionAssistMode,
            scene = lastAutoScene,
            subject = poseEstimate,
            preferredGuide = settings.compositionGuide,
        )
    }

    // ── 全屏取景画布（内容即界面） ────────────────────────────────────────────
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(settings.touchToCapture, settings.keepAeOnTap, settings.longPressCleanView) {
                    detectTapGestures(
                        onTap = { offset ->
                            val (nx, ny) = normalizedTap(offset.x, offset.y, size.width, size.height)
                            val nextFocus = focusConfig.copy(
                                manualFocus = false,
                                normalizedTapX = nx,
                                normalizedTapY = ny,
                            )
                            focusConfig = nextFocus
                            container.cameraEngine.setFocus(nextFocus)
                            if (!settings.keepAeOnTap) container.cameraEngine.setExposure(previewExposure)
                            wake()
                            if (settings.touchToCapture) triggerCapture()
                        },
                        onLongPress = {
                            if (settings.longPressCleanView) {
                                chromeDensity = if (chromeDensity == ChromeDensity.HIDDEN) ChromeDensity.FULL else ChromeDensity.HIDDEN
                                onChromeIdle()
                            }
                        },
                    )
                },
        ) {
            if (hasCameraPerm) {
                if (glPreview != null) {
                    AndroidView(factory = { glPreview }, modifier = Modifier.fillMaxSize())
                } else {
                    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                }

                // 观感提亮（只作用于屏幕，不影响成片）
                ViewfinderLiftOverlay(lift = displayLift, modifier = Modifier.fillMaxSize())
                ViewfinderBloomOverlay(
                    strength = if (frameLuma?.isBlack == true) 0.14f else 0f,
                    modifier = Modifier.fillMaxSize(),
                )

                if (settings.showZebraStripes && capturedFrame != null) {
                    ZebraOverlay(bitmap = capturedFrame, modifier = Modifier.fillMaxSize(), threshold = 0.94f)
                }

                if (!previewStreaming) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(OphotoShape.Card)
                            .background(MaterialRegular)
                            .padding(horizontal = 22.dp, vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            previewError ?: "正在启动相机…",
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OphotoBrassButton(onClick = { retryCount++ }, text = "重试")
                            if (frameLuma?.isBlack == true) {
                                OphotoOutlinedButton(onClick = { rescueExposure() }) {
                                    Text("修复曝光", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            } else {
                CameraPermissionGate(onRequest = {
                    permLauncher.launch(
                        CameraPermissionHelper.requiredCameraPermissions(includeAudio = false).toTypedArray(),
                    )
                })
            }

            // 监看叠层：只在 FULL 密度下显示，避免遮挡构图
            if (showHud) {
                val compPlan = compositionPlan
                CompositionOverlayCanvas(
                    guideType = compPlan.guides.firstOrNull() ?: CompositionGuideType.NONE,
                    showLeveler = settings.showLeveler,
                    rollDegrees = animatedRoll,
                    focusTapNormalized = focusConfig.normalizedTapX?.let { x ->
                        focusConfig.normalizedTapY?.let { y -> x to y }
                    },
                    extraGuides = compPlan.guides.drop(1),
                    suggestedPoint = compPlan.suggestedPoint,
                    subjectPoint = poseEstimate?.let { s ->
                        if (lastAutoScene == SmartScene.PORTRAIT) s.headX to s.headY else s.centerX to s.centerY
                    },
                )
            }

            // 姿势蒙版：细线剪影浮在画面之上；纯构图模式（长按）与录像时隐藏
            if (showHud && previewStreaming && settings.poseGuideEnabled) {
                PoseMaskOverlay(pose = poseTemplate, visible = poseVisible)
            }

            // 参考图叠层：按画幅把参考照片叠进取景中央对位（姿势蒙版下层，不抢主体）
            if (showHud && settings.referenceOverlayEnabled) {
                ReferenceImageOverlay(
                    photoId = settings.referencePhotoId,
                    userUri = settings.referenceUserUri,
                    aspect = referenceAspect,
                    opacity = settings.referenceOpacity,
                    mirrored = settings.referenceMirrored,
                )
            }

            if (flashAlpha > 0.01f) {
                Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flashAlpha * 0.9f)))
            }

            if (countdownRemaining > 0) {
                Text(
                    text = countdownRemaining.toString(),
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                        .padding(horizontal = 28.dp, vertical = 16.dp),
                )
            }
        }

        // 顶部压暗渐变：让 EV / 模式在亮画面上依然可读（原型 .vf-scrim-top）
        if (showHud) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(Brush.verticalGradient(listOf(Color(0xA6000000), Color.Transparent))),
            )
        }

        // ── 顶部：EV + 模式一条状态行（v2）────────────────────────────────
        if (chromeDensity == ChromeDensity.FULL) {
            CameraV2TopBar(
                evLabel = if (kotlin.math.abs(effectiveEv) < 0.05f) "0.0" else "%+.1f".format(effectiveEv),
                evAdjusted = kotlin.math.abs(userExposure.evCompensation) > 0.05f,
                modeLabel = captureMode.label,
                onEvClick = {
                    // 轻点循环 EV：0 → +0.7 → +1.3 → -0.7 → -1.3 → 0
                    val steps = listOf(0f, 0.7f, 1.3f, -0.7f, -1.3f)
                    val idx = steps.indexOfFirst { kotlin.math.abs(it - userExposure.evCompensation) < 0.2f }
                    val next = steps[if (idx < 0) 1 else (idx + 1) % steps.size]
                    userExposure = userExposure.copy(manualMode = false, aeLocked = false, evCompensation = next)
                    v2Toast("曝光补偿 " + if (next == 0f) "0.0" else "%+.1f".format(next))
                    wake()
                },
                onModeClick = { sheet = CameraSheet.MODES; wake() },
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
            )

            CameraV2SideKeys(
                flashOn = flashSetting != FlashSetting.OFF,
                flashDescription = "闪光灯，当前${flashSetting.label}，点击切换",
                gridOn = settings.compositionAssistMode != CompositionAssistMode.OFF,
                timerSeconds = timerSeconds,
                aspect = aspectRatio,
                levelOn = settings.showLeveler,
                onFlash = {
                    val all = FlashSetting.entries
                    flashSetting = all[(all.indexOf(flashSetting) + 1) % all.size]
                    v2Toast(if (flashSetting == FlashSetting.OFF) "闪光灯：关" else "闪光灯：${flashSetting.label}")
                    wake()
                },
                onGrid = {
                    val nextMode = if (settings.compositionAssistMode == CompositionAssistMode.OFF) CompositionAssistMode.SMART else CompositionAssistMode.OFF
                    scope.launch { container.preferences.update { it.copy(compositionAssistMode = nextMode) } }
                    v2Toast(if (nextMode == CompositionAssistMode.OFF) "构图网格：关" else "构图网格：开")
                    wake()
                },
                onTimer = {
                    timerSeconds = when (timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }
                    v2Toast(if (timerSeconds == 0) "定时：关" else "定时：${timerSeconds} 秒")
                    wake()
                },
                onFrame = {
                    val order = listOf(
                        ViewfinderAspectRatio.RATIO_4_3,
                        ViewfinderAspectRatio.RATIO_16_9,
                        ViewfinderAspectRatio.RATIO_1_1,
                        ViewfinderAspectRatio.RATIO_3_2,
                    )
                    aspectRatio = order[(order.indexOf(aspectRatio) + 1).mod(order.size)]
                    v2Toast("画幅：${aspectRatio.label} · 按下快门时居中裁切")
                    wake()
                },
                onLevel = {
                    val next = !settings.showLeveler
                    scope.launch { container.preferences.update { it.copy(showLeveler = next) } }
                    v2Toast(if (next) "水平仪：开" else "水平仪：关")
                    wake()
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .offset(y = (-24).dp),
            )
        }

        if (chromeDensity == ChromeDensity.FULL) {
            activeFieldBanner?.let { tip ->
                Text(
                    text = "✦ $tip",
                    style = OphotoV2Type.Caption.copy(fontSize = 11.sp),
                    color = OphotoV2Palette.Ok,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 56.dp)
                        .clip(OphotoV2Shape.Pill)
                        .background(Color(0xCC0A1A12))
                        .clickable { activeFieldBanner = null }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        // ── 暗场诊断（Deference：只在异常时出现） ──────────────────────────────
        androidx.compose.animation.AnimatedVisibility(
            visible = (isDarkFrame || isDimFrame) && previewStreaming && showHud,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .padding(top = 64.dp)
                    .clip(OphotoShape.Chip)
                    .background(Color(0xE0241207))
                    .border(0.7.dp, AlertCrimson.copy(alpha = 0.5f), OphotoShape.Chip)
                    .clickable { rescueExposure() }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Exposure, null, tint = BrassGold, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isDarkFrame) "画面过暗 · 点此修复" else "偏暗 · 点此提亮",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                )
            }
        }

        // ── REC 指示：红点 + 已录时长 ────────────────────────────────────────
        if (isRecordingVideo) {
            val mm = recordElapsedSeconds / 60
            val ss = recordElapsedSeconds % 60
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 56.dp)
                    .clip(OphotoV2Shape.Pill)
                    .background(OphotoV2Palette.Glass)
                    .border(1.dp, OphotoV2Palette.GlassLine, OphotoV2Shape.Pill)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(OphotoV2Palette.Danger))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "REC %02d:%02d".format(mm, ss),
                    style = OphotoV2Type.Mono,
                    color = Color.White,
                )
            }
        }

        // ── 底部：AI 一句 · 参数一行 · 焦段条 · 快门行 · 工具行 ─────────────
        if (showHud) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xB3000000), Color(0xF2000000)),
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(top = 12.dp, bottom = bottomInset + 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val currentAdvice = remember(lastAutoScene, poseEstimate, lastSceneSignal, zoomRatio) {
                    FocalAdvisor.advise(
                        scene = lastAutoScene ?: SmartScene.STANDARD,
                        signal = lastSceneSignal,
                        subject = poseEstimate,
                        availableZooms = ZOOM_PRESETS,
                        currentZoom = zoomRatio,
                    )
                }
                val compositionScore = if (
                    settings.compositionAssistMode == CompositionAssistMode.SMART &&
                    compositionPlan.suggestedPoint != null
                ) {
                    (compositionPlan.placementScore * 100f).roundToInt()
                } else {
                    null
                }
                LaunchedEffect(currentAdvice.recommendedMm, zoomRatio, settings.aiFocalAdvisorEnabled) {
                    if (aiFocalActive && (!settings.aiFocalAdvisorEnabled || currentAdvice.confidence < 0.60f || !currentAdvice.isCloseTo(zoomRatio))) {
                        aiFocalActive = false
                    }
                }
                CameraV2AiLine(
                    advice = currentAdvice,
                    adviceEnabled = settings.aiFocalAdvisorEnabled,
                    compositionScore = compositionScore,
                    onApply = {
                        setZoom(currentAdvice.recommendedZoom)
                        aiFocalActive = true
                        v2Toast("已采用 AI 建议 · ${currentAdvice.recommendedMm}mm")
                    },
                    modifier = Modifier.padding(bottom = 2.dp),
                )

                Text(
                    text = buildString {
                        append(formatZoomLabel(zoomRatio))
                        append(" · ")
                        append(FocalAdvisor.zoomToMm(zoomRatio))
                        append("mm")
                        if (previewResolution.isNotBlank()) {
                            append(" · ")
                            append(previewResolution.substringBefore(" · "))
                        }
                    },
                    style = OphotoV2Type.Mono.copy(fontSize = 10.5.sp),
                    color = OphotoV2Palette.Ink.copy(alpha = 0.68f),
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 4.dp),
                )

                CameraV2FocalBar(
                    currentZoom = zoomRatio,
                    advice = currentAdvice,
                    adviceEnabled = settings.aiFocalAdvisorEnabled,
                    zoomPresets = ZOOM_PRESETS,
                    aiActive = aiFocalActive,
                    onSelectZoom = {
                        aiFocalActive = false
                        setZoom(it)
                    },
                    onAiClick = {
                        if (!settings.aiFocalAdvisorEnabled) {
                            scope.launch { container.preferences.update { it.copy(aiFocalAdvisorEnabled = true) } }
                            v2Toast("AI 焦段已开启")
                        } else if (currentAdvice.confidence >= 0.60f) {
                            setZoom(currentAdvice.recommendedZoom)
                            aiFocalActive = true
                            v2Toast("已采用 AI 建议 · ${currentAdvice.recommendedMm}mm")
                        } else {
                            v2Toast("AI 还在观察画面，暂无高把握建议")
                        }
                        wake()
                    },
                )

                Spacer(Modifier.height(10.dp))

                // 姿势引导控制条：蒙版打开且工具栏展开时出现，随工具栏一起隐去
                androidx.compose.animation.AnimatedVisibility(
                    visible = poseVisible && chromeDensity == ChromeDensity.FULL,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(140)),
                ) {
                    PoseGuideBar(
                        pose = poseTemplate,
                        mirrored = poseMirrored,
                        onPrevious = {
                            poseId = PoseGuide.previous(poseId)
                            container.uiSoundPlayer.play(UiSoundPlayer.Cue.POSE_SWITCH)
                            wake()
                        },
                        onNext = {
                            poseId = PoseGuide.next(poseId)
                            container.uiSoundPlayer.play(UiSoundPlayer.Cue.POSE_SWITCH)
                            wake()
                        },
                        onMirror = {
                            poseMirrored = !poseMirrored
                            container.uiSoundPlayer.play(UiSoundPlayer.Cue.POSE_SWITCH)
                            wake()
                        },
                        onClose = {
                            poseVisible = false
                            poseDismissedByUser = true
                            wake()
                        },
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }

                // 主控行：图库缩略图 · 快门 · 翻转镜头
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 左：图库缩略图（46dp）
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .pressScale()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenGallery() }
                            .semantics {
                                contentDescription = "打开图库"
                                role = androidx.compose.ui.semantics.Role.Button
                            },
                    ) {
                        val thumb = lastCapturedThumb
                        if (thumb != null) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
                            )
                        } else {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(OphotoV2Palette.Glass)
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    OphotoV2Icons.Image,
                                    contentDescription = null,
                                    tint = OphotoV2Palette.Ink,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    // 中：快门（76dp，唯一实心白焦点；录像转红方块）
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .scale(shutterScale)
                            .clip(CircleShape)
                            .border(3.dp, if (isRecordingVideo) OphotoV2Palette.Danger else Color.White, CircleShape)
                            .padding(5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(if (isRecordingVideo) RoundedCornerShape(7.dp) else CircleShape)
                                .background(
                                    when {
                                        isRecordingVideo -> OphotoV2Palette.Danger
                                        isCapturingPhoto -> Color(0xFFBFC0BA)
                                        else -> Color.White
                                    },
                                )
                                .semantics {
                                    contentDescription = if (isRecordingVideo) "停止录像" else if (captureMode == CameraCaptureMode.VIDEO) "开始录像" else "拍照"
                                    role = androidx.compose.ui.semantics.Role.Button
                                    if (isRecordingVideo) stateDescription = "正在录像"
                                }
                                .clickable(enabled = !isCapturingPhoto) { triggerCapture() },
                        )
                    }

                    // 右：翻转镜头（46dp 圆）
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(OphotoV2Palette.Glass)
                            .border(1.dp, OphotoV2Palette.GlassLine, CircleShape)
                            .pressScale()
                            .clickable {
                                val lenses = container.hardwareProfile.lenses
                                activeCameraId = if (lenses.size >= 2) {
                                    val curIdx = lenses.indexOfFirst { it.cameraId == activeCameraId }
                                    lenses[(curIdx + 1) % lenses.size].cameraId
                                } else {
                                    if (activeCameraId == "0") "1" else "0"
                                }
                                v2Toast(if (activeCameraId == "0") "后置镜头" else "前置镜头")
                                wake()
                            }
                            .semantics {
                                contentDescription = "翻转镜头"
                                role = androidx.compose.ui.semantics.Role.Button
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            OphotoV2Icons.Flip,
                            contentDescription = null,
                            tint = OphotoV2Palette.Ink,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

                if (chromeDensity == ChromeDensity.COMPACT) {
                    Text(
                        text = "轻触画面唤回控件",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .clickable { wake() },
                    )
                }

                Spacer(Modifier.height(12.dp))

                androidx.compose.animation.AnimatedVisibility(
                    visible = chromeDensity == ChromeDensity.FULL,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(140)),
                ) {
                    CameraV2ToolRow(
                        filterActive = activePreset != null,
                        brightnessActive = brightnessMode != ViewfinderBrightnessMode.NATURAL,
                        timerSeconds = timerSeconds,
                        compositionActive = settings.compositionAssistMode != CompositionAssistMode.OFF,
                        moreExpanded = moreMenuOpen,
                        onFilter = { sheet = CameraSheet.FILTERS; wake() },
                        onBrightness = { sheet = CameraSheet.BRIGHTNESS; wake() },
                        onTimer = {
                            timerSeconds = when (timerSeconds) { 0 -> 3; 3 -> 10; else -> 0 }
                            v2Toast(if (timerSeconds == 0) "定时：关" else "定时：${timerSeconds} 秒")
                            wake()
                        },
                        onComposition = { sheet = CameraSheet.COMPOSITION; wake() },
                        onMoreExpandedChange = { moreMenuOpen = it },
                    ) {
                        CameraV2MenuItem(
                            label = "参考图叠层",
                            trailing = if (settings.referenceOverlayEnabled) "开" else "关",
                        ) {
                            moreMenuOpen = false
                            scope.launch {
                                container.preferences.update { it.copy(referenceOverlayEnabled = !it.referenceOverlayEnabled) }
                            }
                            v2Toast(if (!settings.referenceOverlayEnabled) "参考图已开启" else "参考图已关闭")
                        }
                        CameraV2MenuItem(
                            label = "姿势蒙版",
                            trailing = if (poseVisible) "开" else "关",
                        ) {
                            moreMenuOpen = false
                            if (poseVisible) {
                                poseVisible = false
                                poseDismissedByUser = true
                            } else {
                                val scene = lastAutoScene
                                poseId = if (scene != null && PoseGuide.isPoseFriendly(scene)) {
                                    PoseGuide.suggestForScene(scene).first()
                                } else {
                                    PoseId.STAND_FRONT
                                }
                                poseVisible = true
                                poseDismissedByUser = false
                                container.uiSoundPlayer.play(UiSoundPlayer.Cue.POSE_SWITCH)
                            }
                            wake()
                        }
                        CameraV2MenuItem(label = "专业参数", arrow = true) {
                            moreMenuOpen = false
                            sheet = CameraSheet.PRO
                        }
                        CameraV2MenuItem(label = "连拍 / 包围", arrow = true) {
                            moreMenuOpen = false
                            sheet = CameraSheet.MORE
                        }
                        CameraV2MenuDivider()
                        CameraV2MenuItem(label = "调色库", arrow = true) {
                            moreMenuOpen = false
                            onOpenFilters()
                        }
                        CameraV2MenuItem(label = "现场助手", arrow = true) {
                            moreMenuOpen = false
                            onOpenAssistant()
                        }
                        CameraV2MenuItem(label = "设置", arrow = true) {
                            moreMenuOpen = false
                            onOpenSettings()
                        }
                    }
                }
            }
        }

        V2ToastPill(text = v2ToastText, bottomPad = bottomInset + 140.dp)

        // ── 底部抽屉（Depth：从底部延伸出来的材质面板） ─────────────────────────
        CameraSheetHost(
            sheet = sheet,
            onDismiss = { sheet = null },
            content = { current ->
                when (current) {
                    CameraSheet.FILTERS -> FiltersSheetContent(
                        presets = presets,
                        selectedPresetId = selectedPresetId,
                        strength = filterStrength,
                        onSelect = {
                            selectedPresetId = it
                            lazyAutoFilterYielded = true
                        },
                        onStrength = { filterStrength = it },
                    )
                    CameraSheet.BRIGHTNESS -> BrightnessSheetContent(
                        brightnessMode = brightnessMode,
                        onBrightnessMode = {
                            brightnessMode = it
                            scope.launch { container.preferences.update { s -> s.copy(viewfinderBrightness = it) } }
                        },
                        manualBoost = manualBoost,
                        onManualBoost = {
                            manualBoost = it
                            manualBoostTouched = it > 0.001f
                        },
                        autoLift = autoLiftEnabled,
                        onToggleAutoLift = { autoLiftEnabled = it },
                        frameLuma = frameLuma,
                        onRescue = { rescueExposure() },
                    )
                    CameraSheet.MORE -> MoreSheetContent(
                        captureMode = captureMode,
                        onCaptureMode = { captureMode = it },
                        bracketMode = bracketMode,
                        onBracket = { bracketMode = !bracketMode },
                        burstCount = burstCount,
                        onBurst = { burstCount = if (it) 5 else 1 },
                        onProDial = { sheet = CameraSheet.PRO },
                        exposure = userExposure,
                        focus = focusConfig,
                        wb = wbConfig,
                        onExposure = {
                            userExposure = it
                            container.cameraEngine.setExposure(it)
                            proAutoExposureYielded = true
                        },
                        onFocus = {
                            focusConfig = it
                            container.cameraEngine.setFocus(it)
                        },
                        onWb = {
                            wbConfig = it
                            container.cameraEngine.setWhiteBalance(it)
                            proAutoExposureYielded = true
                        },
                    )
                    CameraSheet.PRO -> ProSheetContent(
                        exposure = userExposure,
                        focus = focusConfig,
                        wb = wbConfig,
                        onExposure = {
                            userExposure = it
                            container.cameraEngine.setExposure(it)
                            proAutoExposureYielded = true
                        },
                        onFocus = {
                            focusConfig = it
                            container.cameraEngine.setFocus(it)
                        },
                        onWb = {
                            wbConfig = it
                            container.cameraEngine.setWhiteBalance(it)
                            proAutoExposureYielded = true
                        },
                    )
                    CameraSheet.REFERENCE -> ReferenceSheetContent(
                        enabled = settings.referenceOverlayEnabled,
                        selectedId = settings.referencePhotoId,
                        userUri = settings.referenceUserUri,
                        aspect = referenceAspect,
                        opacity = settings.referenceOpacity,
                        mirrored = settings.referenceMirrored,
                        onEnabledChange = { v -> scope.launch { container.preferences.update { it.copy(referenceOverlayEnabled = v) } } },
                        onSelect = { id -> scope.launch { container.preferences.update { it.copy(referencePhotoId = id) } } },
                        onUserUri = { uri -> scope.launch { container.preferences.update { it.copy(referenceUserUri = uri) } } },
                        onAspectChange = { referenceAspect = it },
                        onOpacityChange = { v -> scope.launch { container.preferences.update { it.copy(referenceOpacity = v) } } },
                        onMirroredChange = { v -> scope.launch { container.preferences.update { it.copy(referenceMirrored = v) } } },
                        onApplySuggestedFocal = { mm -> setZoom(FocalAdvisor.snapToDevice(mm, ZOOM_PRESETS)) },
                    )
                    CameraSheet.MODES -> CameraV2ModeSheetContent(
                        captureMode = captureMode,
                        onSelectMode = { mode ->
                            captureMode = mode
                            sheet = null
                            wake()
                            v2Toast("已切换到 ${mode.label} 模式")
                        },
                        smartMode = smartMode,
                        onSelectSmartMode = { next ->
                            selectSmartMode(next)
                            v2Toast(if (next == SmartCaptureMode.LAZY) "懒人模式：自动出片" else "专业模式：参数优先")
                        },
                    )
                    CameraSheet.COMPOSITION -> CompositionSheetContent(
                        assistMode = settings.compositionAssistMode,
                        guideType = settings.compositionGuide,
                        plan = compositionPlan,
                        sceneLabel = lastAutoScene?.label,
                        onModeChange = { m -> scope.launch { container.preferences.update { it.copy(compositionAssistMode = m) } } },
                        onGuideChange = { g ->
                            scope.launch {
                                container.preferences.update {
                                    it.copy(compositionGuide = g, compositionAssistMode = CompositionAssistMode.SINGLE)
                                }
                            }
                        },
                    )
                    null -> Unit
                }
            },
        )
    }
}

private enum class CameraSheet { FILTERS, BRIGHTNESS, MORE, PRO, REFERENCE, COMPOSITION, MODES }

/* ── 小组件 ─────────────────────────────────────────────────────────────── */

@Composable
private fun HudCapsule(
    onClick: () -> Unit,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(OphotoShape.Chip)
            .background(if (highlighted) BrassGold else Color(0x66000000))
            .pressScale()
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun ToolPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .pressScale()
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) BrassGoldSoft else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) BrassGold else Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(19.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) BrassGold else Color.White.copy(alpha = 0.7f),
            maxLines = 1,
        )
    }
}

/** 顶部读数：把「有没有画面 / 分辨率 / 亮度 / 焦段」压成一行，替代原来的多枚 HUD 芯片。 */
private fun buildHealthLine(
    streaming: Boolean,
    resolution: String,
    frameLuma: FrameLuma?,
    zoomLabel: String,
): String {
    if (!streaming) return "正在连接相机…"
    val parts = mutableListOf<String>()
    parts += zoomLabel
    frameLuma?.let { parts += "亮度 ${it.meanPercent}%" }
    if (resolution.isNotBlank()) parts += resolution.substringBefore(" · ")
    return parts.joinToString("  ·  ")
}

@Composable
private fun LumaMeterRow(luma: FrameLuma, effectiveEv: Float) {
    Row(
        modifier = Modifier
            .clip(OphotoShape.Chip)
            .background(Color(0x66000000))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(modifier = Modifier.width(42.dp).height(4.dp)) {
            drawRoundRect(
                color = Color(0x33FFFFFF),
                size = size,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            )
            drawRoundRect(
                color = when {
                    luma.isBlack -> AlertCrimson
                    luma.isDim -> ShutterOrange
                    else -> OpticalEmerald
                },
                size = androidx.compose.ui.geometry.Size(size.width * luma.mean.coerceIn(0.02f, 1f), size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
            )
        }
        Text(
            text = "${luma.meanPercent}%  ${"%+.1f".format(effectiveEv)}EV",
            style = com.ophoto.ui.theme.ReadingStyle,
            color = Color.White.copy(alpha = 0.85f),
        )
    }
}

@Composable
private fun ZoomPillRow(zoomRatio: Float, onZoom: (Float) -> Unit) {
    Row(
        modifier = Modifier
            .clip(OphotoShape.Chip)
            .background(Color(0x4D000000))
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ZOOM_PRESETS.forEach { z ->
            val active = kotlin.math.abs(zoomRatio - z) < 0.12f
            Text(
                text = formatZoomLabel(z),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = if (active) TextOnAccent else Color.White.copy(alpha = 0.8f),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (active) BrassGold else Color.Transparent)
                    .clickable { onZoom(z) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun CameraPermissionGate(onRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(ObsidianBg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(ControlPillBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PhotoCamera, null, tint = TextMuted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("需要相机权限", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            "授权后才会显示实时取景",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Spacer(Modifier.height(20.dp))
        OphotoBrassButton(onClick = onRequest, text = "允许访问相机")
    }
}

/**
 * 底部抽屉宿主 · Depth
 *
 * 面板从底部「延伸」而出（带圆顶与抬起阴影），背景只做轻微压暗而不黑屏，
 * 让你在调参数时仍然看到画面变化。关闭 = 向下拖 / 点空白 / 点收起条。
 */
@Composable
private fun CameraSheetHost(
    sheet: CameraSheet?,
    onDismiss: () -> Unit,
    content: @Composable (CameraSheet?) -> Unit,
) {
    androidx.compose.animation.AnimatedVisibility(
        visible = sheet != null,
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(140)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x66000000))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = sheet != null,
                enter = slideInVertically(
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                ) { it } + fadeIn(tween(120)),
                exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(OphotoShape.Sheet)
                        .background(MaterialThick)
                        .border(0.7.dp, MaterialHairline, OphotoShape.Sheet)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        )
                        .navigationBarsPadding()
                        .padding(bottom = 8.dp),
                ) {
                    // 拖拽指示条（物理隐喻：可以推下去）
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .width(34.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color(0x33FFFFFF)),
                        )
                    }
                    content(sheet)
                }
            }
        }
    }
}

@Composable
private fun FiltersSheetContent(
    presets: List<FilterPreset>,
    selectedPresetId: String?,
    strength: Float,
    onSelect: (String?) -> Unit,
    onStrength: (Float) -> Unit,
) {
    val context = LocalContext.current
    val thumbs = remember(presets.size) {
        runCatching { DemoPhotos.loadForPreview(context, 220) }.getOrNull()
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("色彩", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Spacer(Modifier.width(8.dp))
            Text(
                "点选即生效 · 快门直接出片",
                style = MaterialTheme.typography.labelSmall,
                color = TextMuted,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "原片",
                style = MaterialTheme.typography.labelMedium,
                color = if (selectedPresetId == null) BrassGold else TextMuted,
                modifier = Modifier
                    .clip(OphotoShape.Chip)
                    .clickable { onSelect(null) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(presets.size) { idx ->
                val preset = presets[idx]
                val selected = preset.id == selectedPresetId
                Column(
                    modifier = Modifier
                        .width(84.dp)
                        .pressScale()
                        .clickable { onSelect(preset.id) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF17181C))
                            .border(
                                width = if (selected) 2.dp else 0.7.dp,
                                color = if (selected) BrassGold else Color(0x1FFFFFFF),
                                shape = RoundedCornerShape(14.dp),
                            ),
                    ) {
                        if (thumbs != null) {
                            Image(
                                bitmap = thumbs.asImageBitmap(),
                                contentDescription = preset.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        // 用预设自身的色彩倾向做一层色彩提示，让每格看起来是「不同底片」
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            Color(android.graphics.Color.parseColor(preset.accentHex)).copy(alpha = 0.26f),
                                            Color.Transparent,
                                        ),
                                    ),
                                ),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        preset.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) BrassGold else TextSecondary,
                        maxLines = 1,
                    )
                }
            }
        }
        if (selectedPresetId != null) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("浓度", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                Slider(
                    value = strength,
                    onValueChange = onStrength,
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = BrassGold,
                        activeTrackColor = BrassGold,
                        inactiveTrackColor = Color(0x33FFFFFF),
                    ),
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Text(
                    "${(strength * 100).roundToInt()}%",
                    style = com.ophoto.ui.theme.ReadingStyle,
                    color = TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun BrightnessSheetContent(
    brightnessMode: ViewfinderBrightnessMode,
    onBrightnessMode: (ViewfinderBrightnessMode) -> Unit,
    manualBoost: Float,
    onManualBoost: (Float) -> Unit,
    autoLift: Boolean,
    onToggleAutoLift: (Boolean) -> Unit,
    frameLuma: FrameLuma?,
    onRescue: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("取景亮度", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Spacer(Modifier.weight(1f))
            frameLuma?.let {
                Text(
                    "实测 ${it.meanPercent}%",
                    style = com.ophoto.ui.theme.ReadingStyle,
                    color = if (it.isBlack) AlertCrimson else TextMuted,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewfinderBrightnessMode.entries.forEach { mode ->
                OphotoChip(
                    label = mode.label,
                    selected = mode == brightnessMode,
                    onClick = { onBrightnessMode(mode) },
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("额外提亮", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Slider(
                value = manualBoost,
                onValueChange = onManualBoost,
                valueRange = 0f..0.35f,
                colors = SliderDefaults.colors(
                    thumbColor = BrassGold,
                    activeTrackColor = BrassGold,
                    inactiveTrackColor = Color(0x33FFFFFF),
                ),
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            )
            Text(
                "${(manualBoost * 100).roundToInt()}%",
                style = com.ophoto.ui.theme.ReadingStyle,
                color = TextSecondary,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("自动提亮", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                Text(
                    "只提亮屏幕观感，不影响成片曝光",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
            Switch(
                checked = autoLift,
                onCheckedChange = onToggleAutoLift,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = TextOnAccent,
                    checkedTrackColor = BrassGold,
                ),
            )
        }
        if (frameLuma?.isBlack == true || frameLuma?.isDim == true) {
            Spacer(Modifier.height(6.dp))
            OphotoOutlinedButton(onClick = onRescue, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Exposure, null, tint = BrassGold, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("一键修复自动曝光", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun MoreSheetContent(
    captureMode: CameraCaptureMode,
    onCaptureMode: (CameraCaptureMode) -> Unit,
    bracketMode: Boolean,
    onBracket: () -> Unit,
    burstCount: Int,
    onBurst: (Boolean) -> Unit,
    onProDial: () -> Unit,
    exposure: ExposureConfig,
    focus: FocusConfig,
    wb: WhiteBalanceConfig,
    onExposure: (ExposureConfig) -> Unit,
    onFocus: (FocusConfig) -> Unit,
    onWb: (WhiteBalanceConfig) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("更多", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            Spacer(Modifier.weight(1f))
            Text(
                "专业调节",
                style = MaterialTheme.typography.labelMedium,
                color = BrassGold,
                modifier = Modifier
                    .clip(OphotoShape.Chip)
                    .background(BrassGoldSoft)
                    .clickable(onClick = onProDial)
                    .padding(horizontal = 11.dp, vertical = 5.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OphotoChip(
                label = if (bracketMode) "包围曝光 开" else "包围曝光",
                selected = bracketMode,
                onClick = onBracket,
            )
            OphotoChip(
                label = if (burstCount > 1) "连拍 ${burstCount}张" else "连拍",
                selected = burstCount > 1,
                onClick = { onBurst(burstCount == 1) },
            )
            OphotoChip(label = captureMode.label, selected = true, onClick = {})
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "包围曝光会连续拍 3 张（-2 / 0 / +2 EV），每帧独立保存，便于后期合成；长按画面可隐藏全部控件。",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(vertical = 6.dp),
        )
        // 直方图与网格在专业面板里集中
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OphotoChip(label = "锁定曝光", selected = exposure.aeLocked, onClick = {
                onExposure(exposure.copy(aeLocked = !exposure.aeLocked))
            })
            OphotoChip(label = "手动对焦", selected = focus.manualFocus, onClick = {
                onFocus(focus.copy(manualFocus = !focus.manualFocus))
            })
            OphotoChip(label = "手动白平衡", selected = wb.mode == WhiteBalanceMode.MANUAL, onClick = {
                onWb(wb.copy(mode = if (wb.mode == WhiteBalanceMode.MANUAL) WhiteBalanceMode.AUTO else WhiteBalanceMode.MANUAL))
            })
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ProSheetContent(
    exposure: ExposureConfig,
    focus: FocusConfig,
    wb: WhiteBalanceConfig,
    onExposure: (ExposureConfig) -> Unit,
    onFocus: (FocusConfig) -> Unit,
    onWb: (WhiteBalanceConfig) -> Unit,
) {
    var tab by remember { mutableStateOf(ProDialTab.EV) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ProDialTab.entries.forEach { t ->
                OphotoChip(label = t.label, selected = tab == t, onClick = { tab = t })
            }
        }
        Spacer(Modifier.height(12.dp))
        when (tab) {
            ProDialTab.EV -> ProSliderRow(
                label = "曝光补偿",
                value = exposure.evCompensation,
                range = -2f..2f,
                display = "%+.1f EV".format(exposure.evCompensation),
                onChange = { onExposure(exposure.copy(evCompensation = it, manualMode = false)) },
            )
            ProDialTab.ISO -> ProSliderRow(
                label = "感光度",
                value = exposure.iso.toFloat(),
                range = 50f..3200f,
                display = "ISO ${exposure.iso}",
                onChange = { onExposure(exposure.copy(iso = it.roundToInt(), manualMode = true)) },
            )
            ProDialTab.SHUTTER -> ProSliderRow(
                label = "快门速度",
                value = exposure.shutterSeconds.toFloat(),
                range = 1f / 4000f..0.5f,
                display = MetadataEngine.formatShutterSpeed(exposure.shutterSeconds),
                onChange = { onExposure(exposure.copy(shutterSeconds = it.toDouble(), manualMode = true)) },
            )
            ProDialTab.FOCUS -> ProSliderRow(
                label = "手动对焦",
                value = focus.focusDistanceDiopters,
                range = 0f..1f,
                display = if (focus.manualFocus) "%.2f".format(focus.focusDistanceDiopters) else "AF 自动",
                onChange = { onFocus(focus.copy(manualFocus = true, focusDistanceDiopters = it)) },
            )
            ProDialTab.METERING -> Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val modes = listOf(
                    MeteringMode.CENTER_WEIGHTED to "中央重点",
                    MeteringMode.MATRIX to "全局测光",
                    MeteringMode.SPOT to "点测光",
                    MeteringMode.FACE_PRIORITY to "人像优先",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    modes.forEach { (mode, label) ->
                        OphotoChip(
                            label = label,
                            selected = exposure.meteringMode == mode,
                            onClick = { onExposure(exposure.copy(meteringMode = mode)) },
                        )
                    }
                }
                Text(
                    "点测光只读取画面中心区域；人像优先会自动保护面部亮度。",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                )
            }
            ProDialTab.WB -> ProSliderRow(
                label = "色温",
                value = wb.manualKelvin.toFloat(),
                range = 2000f..8000f,
                display = "${wb.manualKelvin}K",
                onChange = { onWb(wb.copy(mode = WhiteBalanceMode.MANUAL, manualKelvin = it.roundToInt())) },
            )
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun ProSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(84.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Text(display, style = com.ophoto.ui.theme.ReadingLargeStyle, color = BrassGold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = BrassGold,
                activeTrackColor = BrassGold,
                inactiveTrackColor = Color(0x33FFFFFF),
            ),
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * 兼容组件：其它页面仍在使用的旧「HUD 芯片」。
 * 现统一渲染为药丸芯片（选中金底），保证全应用只有一种控制态语言。
 */
@Composable
fun TopHudChip(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    OphotoChip(label = label, selected = active, onClick = onClick)
}
