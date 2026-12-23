package com.ophoto.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ophoto.OphotoContainer
import com.ophoto.ui.assistant.AssistantScreen
import com.ophoto.ui.camera.CameraScreen
import com.ophoto.ui.editor.GalleryEditorScreen
import com.ophoto.ui.filter.FilterLibraryScreen
import com.ophoto.ui.gallery.GalleryScreen
import com.ophoto.ui.settings.SettingsScreen
import com.ophoto.ui.theme.OphotoV2Palette

/**
 * Ophoto v2 顶层导航。
 *
 * 取景器是唯一根页面：v1 常驻的五格底部标签栏在 v2 里收掉了（交互原型的
 * 「把 6 条浮层压成 2 层」、「V1 的 5 个 tab」）。其余页面都从取景器出发：
 *  - 快门左边的缩略图 → 图库
 *  - 「更多」→ 调色库 / 现场助手 / 设置 / 专业参数 / 参考图 / 姿势蒙版
 *  - 图库详情「编辑」→ 暗房
 * 每个子页面左上角都有返回（系统返回键同样生效），返回来处。
 */
enum class OphotoPage { CAMERA, GALLERY, SETTINGS, FILTERS, ASSISTANT, EDITOR }

@Composable
fun OphotoAppShell(
    container: OphotoContainer,
    isExpandedDualPane: Boolean,
    modifier: Modifier = Modifier,
) {
    var page by rememberSaveable { mutableStateOf(OphotoPage.CAMERA) }
    var editorReturnPage by rememberSaveable { mutableStateOf(OphotoPage.CAMERA) }

    // FILTERS / ASSISTANT 的页面本身没有返回键入口，这里统一兜底系统返回。
    BackHandler(enabled = page == OphotoPage.FILTERS || page == OphotoPage.ASSISTANT) {
        page = OphotoPage.CAMERA
    }

    Box(modifier.fillMaxSize().background(OphotoV2Palette.Bg)) {
        when (page) {
            OphotoPage.CAMERA -> CameraScreen(
                container = container,
                onOpenGallery = { page = OphotoPage.GALLERY },
                onOpenSettings = { page = OphotoPage.SETTINGS },
                onOpenAssistant = { page = OphotoPage.ASSISTANT },
                onOpenFilters = { page = OphotoPage.FILTERS },
                modifier = Modifier.fillMaxSize(),
            )

            OphotoPage.GALLERY -> GalleryScreen(
                container = container,
                onBack = { page = OphotoPage.CAMERA },
                onEditPhoto = { uri ->
                    container.openMediaInEditor(uri)
                    editorReturnPage = OphotoPage.GALLERY
                    page = OphotoPage.EDITOR
                },
                modifier = Modifier.fillMaxSize(),
            )

            OphotoPage.SETTINGS -> SettingsScreen(
                container = container,
                onBack = { page = OphotoPage.CAMERA },
                modifier = Modifier.fillMaxSize(),
            )

            OphotoPage.FILTERS -> FilterLibraryScreen(
                container = container,
                onApplyAndOpenCamera = { presetId ->
                    container.applyFieldCardToCamera(
                        com.ophoto.FieldToCameraSetupCommand(
                            presetId = presetId,
                            compositionGuide = com.ophoto.data.local.CompositionGuideType.RULE_OF_THIRDS,
                            evOffset = 0f,
                            kelvin = 5500,
                            focalMmHint = 24,
                            tipBanner = "已切换滤镜预设",
                        ),
                    )
                    page = OphotoPage.CAMERA
                },
                onBack = { page = OphotoPage.CAMERA },
                modifier = Modifier.fillMaxSize(),
            )

            OphotoPage.ASSISTANT -> AssistantScreen(
                container = container,
                isExpandedDualPane = isExpandedDualPane,
                onApplyToCamera = { page = OphotoPage.CAMERA },
                onBack = { page = OphotoPage.CAMERA },
                modifier = Modifier.fillMaxSize(),
            )

            OphotoPage.EDITOR -> GalleryEditorScreen(
                container = container,
                onBack = { page = editorReturnPage },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
