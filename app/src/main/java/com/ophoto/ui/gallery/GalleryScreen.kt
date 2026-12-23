package com.ophoto.ui.gallery

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ophoto.OphotoContainer
import com.ophoto.data.repository.BuiltInPresets
import com.ophoto.ui.theme.OphotoV2Icons
import com.ophoto.ui.theme.OphotoV2Palette
import com.ophoto.ui.theme.OphotoV2Shape
import com.ophoto.ui.theme.OphotoV2Type
import com.ophoto.ui.theme.V2CircleIconButton
import com.ophoto.ui.theme.V2ToastPill
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 图库 · v2
 *
 * 「先给结论，再给缩略图」：AI 精选只占两卡；日期分组 + 三列缩略图在首屏就能扫完；
 * 点缩略图直接进全屏详情（一句 AI 结论 + 四个动作）；「选择」→ 顶栏计数 + 底部动作条。
 * 危险操作永远用红，不用金。
 */
@Composable
fun GalleryScreen(
    container: OphotoContainer,
    onBack: () -> Unit,
    onEditPhoto: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val records by container.mediaRepository.captureRecordsFlow.collectAsState(initial = emptyList())
    val presets by container.filterRepository.allPresetsFlow.collectAsState(initial = BuiltInPresets.ALL)

    val filterNames = remember(presets) { presets.associate { it.id to it.name } }
    val photos = remember(records) {
        records
            .filter { it.filePath.isNotBlank() }
            .map { it.toGalleryPhoto() }
            .sortedByDescending { it.createdAt }
    }
    val photosById = remember(photos) { photos.associateBy { it.id } }
    val now = remember(records) { System.currentTimeMillis() }

    var tab by rememberSaveable { mutableStateOf(0) } // 0 照片 · 1 收藏
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var detailId by remember { mutableStateOf<Long?>(null) }
    var pendingDelete by remember { mutableStateOf<List<Long>?>(null) }
    var toastTick by remember { mutableStateOf(0) }
    var toastText by remember { mutableStateOf<String?>(null) }

    fun toast(message: String) {
        toastText = message
        toastTick++
    }
    LaunchedEffect(toastTick) {
        if (toastTick == 0) return@LaunchedEffect
        delay(1800)
        toastText = null
    }

    val tabPhotos = if (tab == 0) photos else photos.filter { it.isFavorite }
    val sections = remember(tabPhotos, now) { groupGalleryPhotos(tabPhotos, now) }
    val picks = remember(photos, filterNames) { GalleryPicks.pick(photos, filterNames) }
    val detailPhoto = detailId?.let { photosById[it] }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }

    fun toggleFavorite(photo: GalleryPhoto) {
        scope.launch {
            container.mediaRepository.setCaptureFavorite(photo.id, !photo.isFavorite)
            toast(if (!photo.isFavorite) "已收藏" else "已取消收藏")
        }
    }

    fun shareUris(uris: List<String>) {
        if (uris.isEmpty()) return
        val parsed = uris.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
        if (parsed.isEmpty()) return
        val intent = if (parsed.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = "image/*"
                putExtra(Intent.EXTRA_STREAM, parsed.first())
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(parsed))
            }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val launched = runCatching {
            context.startActivity(Intent.createChooser(intent, "分享照片"))
        }.isSuccess
        if (!launched) toast("没有可用的分享应用")
    }

    fun performDelete(ids: List<Long>) {
        if (ids.isEmpty()) return
        scope.launch {
            var removed = 0
            ids.forEach { id ->
                val photo = photosById[id] ?: return@forEach
                val fileDeleted = runCatching {
                    context.contentResolver.delete(Uri.parse(photo.uri), null, null)
                }.getOrDefault(0) > 0
                container.mediaRepository.deleteCapture(id)
                if (fileDeleted) removed++
            }
            pendingDelete = null
            detailId = null
            exitSelection()
            toast(if (removed == ids.size) "已删除 ${ids.size} 张照片" else "已从图库移除 ${ids.size} 条记录")
        }
    }

    BackHandler {
        when {
            pendingDelete != null -> pendingDelete = null
            detailId != null -> detailId = null
            selecting -> exitSelection()
            else -> onBack()
        }
    }

    Box(modifier = modifier.fillMaxSize().background(OphotoV2Palette.Bg)) {
        Column(Modifier.fillMaxSize()) {
            // ── 顶栏：返回 · 标题 + 计数 · 选择 ───────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 10.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                V2CircleIconButton(
                    icon = OphotoV2Icons.ChevronLeft,
                    contentDescription = "返回取景器",
                    onClick = {
                        if (selecting) exitSelection() else onBack()
                    },
                    size = 40.dp,
                )
                Spacer(Modifier.width(2.dp))
                Text(
                    text = "图库",
                    style = OphotoV2Type.Title,
                    color = OphotoV2Palette.Ink,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = if (selecting) gallerySelectionLabel(selectedIds.size) else "${photos.size} 张",
                    style = OphotoV2Type.Mono,
                    color = OphotoV2Palette.Ink.copy(alpha = 0.45f),
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
                GallerySelectPill(
                    selecting = selecting,
                    onClick = {
                        if (selecting) exitSelection() else selecting = true
                    },
                )
            }

            // ── 分类 tab：照片 / 收藏 ────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp),
            ) {
                GalleryTab("照片", tab == 0) { tab = 0; exitSelection() }
                Spacer(Modifier.width(6.dp))
                GalleryTab("收藏", tab == 1) { tab = 1; exitSelection() }
            }

            if (tabPhotos.isEmpty()) {
                GalleryEmptyState(
                    favorites = tab == 1,
                    onGoShoot = onBack,
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = if (selecting) 110.dp else 28.dp),
                ) {
                    if (tab == 0 && picks.isNotEmpty()) {
                        item(key = "ai-picks") {
                            GalleryAiPicks(
                                picks = picks,
                                filterNames = filterNames,
                                onOpen = { photo ->
                                    if (selecting) Unit else detailId = photo.id
                                },
                                onWhy = {
                                    val top = picks.firstOrNull()
                                    toast(
                                        if (top == null) "还没有可推荐的照片"
                                        else "AI 依据：${top.reason} · 推荐分 ${top.score}",
                                    )
                                },
                            )
                        }
                    }
                    sections.forEach { section ->
                        item(key = "head-${section.date}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Text(
                                    text = section.label,
                                    style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold),
                                    color = OphotoV2Palette.Ink,
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = "${section.photos.size} 张",
                                    style = OphotoV2Type.Mono.copy(fontSize = 10.sp),
                                    color = OphotoV2Palette.Faint,
                                )
                            }
                        }
                        items(
                            items = section.photos.chunked(3),
                            key = { row -> "row-${row.first().id}" },
                        ) { row ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 2.5.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                row.forEach { photo ->
                                    GalleryCell(
                                        photo = photo,
                                        selecting = selecting,
                                        selected = photo.id in selectedIds,
                                        onClick = {
                                            if (selecting) {
                                                selectedIds = if (photo.id in selectedIds) {
                                                    selectedIds - photo.id
                                                } else {
                                                    selectedIds + photo.id
                                                }
                                            } else {
                                                detailId = photo.id
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }

        // ── 多选动作条：收藏 / 分享 / 删除 ────────────────────────────────
        AnimatedVisibility(
            visible = selecting,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            GallerySelectionBar(
                enabled = selectedIds.isNotEmpty(),
                onFavorite = {
                    if (selectedIds.isEmpty()) return@GallerySelectionBar
                    scope.launch {
                        selectedIds.forEach { id ->
                            container.mediaRepository.setCaptureFavorite(id, true)
                        }
                        toast("已收藏 ${selectedIds.size} 项")
                        exitSelection()
                    }
                },
                onShare = {
                    if (selectedIds.isEmpty()) return@GallerySelectionBar
                    shareUris(selectedIds.mapNotNull { photosById[it]?.uri })
                },
                onDelete = {
                    if (selectedIds.isEmpty()) return@GallerySelectionBar
                    pendingDelete = selectedIds.toList()
                },
            )
        }

        // ── 详情：全屏图 + 一句 AI 结论 + 四个动作 ─────────────────────────
        AnimatedVisibility(
            visible = detailPhoto != null,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            detailPhoto?.let { photo ->
                GalleryDetail(
                    photo = photo,
                    index = tabPhotos.indexOfFirst { it.id == photo.id },
                    total = tabPhotos.size,
                    filterNames = filterNames,
                    now = now,
                    onBack = { detailId = null },
                    onToggleFavorite = { toggleFavorite(photo) },
                    onEdit = { onEditPhoto(photo.uri) },
                    onShare = { shareUris(listOf(photo.uri)) },
                    onDelete = { pendingDelete = listOf(photo.id) },
                    onMore = { toast("拍摄参数：${galleryMetaLine(photo, now)}") },
                )
            }
        }

        // ── 删除确认 sheet：危险操作永远用红不用金 ─────────────────────────
        pendingDelete?.let { ids ->
            GalleryDeleteSheet(
                count = ids.size,
                onCancel = { pendingDelete = null },
                onConfirm = { performDelete(ids) },
            )
        }

        V2ToastPill(text = toastText)
    }
}

// ─────────────────────────────── 顶部控件 ───────────────────────────────

@Composable
private fun GallerySelectPill(selecting: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(44.dp)
            .clip(OphotoV2Shape.Pill)
            .semantics { role = Role.Button }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (selecting) "取消" else "选择",
            style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold),
            color = if (selecting) OphotoV2Palette.PaperInk else OphotoV2Palette.Ink,
            modifier = Modifier
                .height(34.dp)
                .clip(OphotoV2Shape.Pill)
                .background(if (selecting) OphotoV2Palette.Gold else OphotoV2Palette.Ink.copy(alpha = 0.06f))
                .border(
                    1.dp,
                    if (selecting) OphotoV2Palette.Gold else OphotoV2Palette.Ink.copy(alpha = 0.16f),
                    OphotoV2Shape.Pill,
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun GalleryTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(44.dp)
            .clip(OphotoV2Shape.Pill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics {
                role = Role.Tab
                stateDescription = if (selected) "已选中" else "未选中"
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) OphotoV2Palette.Ink else OphotoV2Palette.Ink.copy(alpha = 0.55f),
            modifier = Modifier
                .height(32.dp)
                .clip(OphotoV2Shape.Pill)
                .background(if (selected) OphotoV2Palette.Ink.copy(alpha = 0.13f) else Color.Transparent)
                .border(
                    1.dp,
                    if (selected) OphotoV2Palette.Ink.copy(alpha = 0.2f) else OphotoV2Palette.Ink.copy(alpha = 0.12f),
                    OphotoV2Shape.Pill,
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

// ─────────────────────────────── AI 精选 ───────────────────────────────

@Composable
private fun GalleryAiPicks(
    picks: List<GalleryPick>,
    filterNames: Map<String, String>,
    onOpen: (GalleryPhoto) -> Unit,
    onWhy: () -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = OphotoV2Icons.Spark,
                contentDescription = null,
                tint = OphotoV2Palette.Gold,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "AI 精选",
                style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold),
                color = OphotoV2Palette.Gold,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "为什么被选中 ›",
                style = OphotoV2Type.Caption.copy(fontSize = 11.sp),
                color = OphotoV2Palette.Ink.copy(alpha = 0.45f),
                modifier = Modifier
                    .clip(OphotoV2Shape.Pill)
                    .clickable(onClick = onWhy)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            picks.forEach { pick ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF0B0B0C))
                        .border(1.dp, OphotoV2Palette.Ink.copy(alpha = 0.1f), RoundedCornerShape(16.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { onOpen(pick.photo) }
                        .semantics { contentDescription = "AI 精选：${galleryPhotoTitle(pick.photo, filterNames)}，推荐分 ${pick.score}" },
                ) {
                    Box(Modifier.fillMaxWidth().height(104.dp)) {
                        AsyncImage(
                            model = pick.photo.uri,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Text(
                            text = "AI · ${pick.score}",
                            style = OphotoV2Type.Mono.copy(fontSize = 9.sp, lineHeight = 12.sp),
                            color = OphotoV2Palette.Gold,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .padding(7.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(OphotoV2Palette.Glass)
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                    Column(Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 9.dp)) {
                        Text(
                            text = galleryPhotoTitle(pick.photo, filterNames),
                            style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold),
                            color = OphotoV2Palette.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = buildString {
                                if (pick.photo.focalLength > 0) append("${pick.photo.focalLength}mm · ")
                                append("推荐 ${pick.score}")
                            },
                            style = OphotoV2Type.Mono.copy(fontSize = 9.5.sp, lineHeight = 13.sp),
                            color = OphotoV2Palette.Ink.copy(alpha = 0.42f),
                            maxLines = 1,
                        )
                    }
                }
            }
            if (picks.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}

// ─────────────────────────────── 网格 ───────────────────────────────

@Composable
private fun GalleryCell(
    photo: GalleryPhoto,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(Color(0xFF0E0E0F))
            .border(1.dp, OphotoV2Palette.Ink.copy(alpha = 0.06f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics {
                role = Role.Button
                contentDescription = if (selected) "已选择照片" else "照片"
                stateDescription = if (selected) "已选中" else if (selecting) "未选中" else "未选中"
            },
    ) {
        AsyncImage(
            model = photo.uri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (photo.isFavorite) {
            Icon(
                imageVector = OphotoV2Icons.HeartFilled,
                contentDescription = "已收藏",
                tint = OphotoV2Palette.Gold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 5.dp, bottom = 4.dp)
                    .size(12.dp),
            )
        }
        if (selected) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)))
        }
        if (selecting) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(5.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (selected) OphotoV2Palette.Gold else OphotoV2Palette.Glass)
                    .border(1.6.dp, if (selected) OphotoV2Palette.Gold else Color.White.copy(alpha = 0.9f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        imageVector = OphotoV2Icons.Check,
                        contentDescription = null,
                        tint = OphotoV2Palette.PaperInk,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
        }
    }
}

// ─────────────────────────────── 空状态 ───────────────────────────────

@Composable
private fun GalleryEmptyState(
    favorites: Boolean,
    onGoShoot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.size(64.dp).clip(CircleShape).background(OphotoV2Palette.Surface2),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = OphotoV2Icons.Image,
                contentDescription = null,
                tint = OphotoV2Palette.Muted,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = if (favorites) "还没有收藏的照片" else "还没有照片",
            style = OphotoV2Type.Headline.copy(fontSize = 18.sp),
            color = OphotoV2Palette.Ink,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (favorites) "在照片详情里点一下喜欢，就会出现在这里。"
            else "拍下第一张，这里会替你排好日期与精选。",
            style = OphotoV2Type.Caption,
            color = OphotoV2Palette.Muted,
        )
        Spacer(Modifier.height(20.dp))
        Text(
            text = "去取景",
            style = OphotoV2Type.Caption.copy(fontWeight = FontWeight.SemiBold),
            color = OphotoV2Palette.PaperInk,
            modifier = Modifier
                .height(44.dp)
                .clip(OphotoV2Shape.Pill)
                .background(OphotoV2Palette.Gold)
                .clickable(onClick = onGoShoot)
                .padding(horizontal = 20.dp, vertical = 12.dp),
        )
    }
}

// ─────────────────────────────── 多选动作条 ───────────────────────────────

@Composable
private fun GallerySelectionBar(
    enabled: Boolean,
    onFavorite: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .navigationBarsPadding()
            .padding(start = 12.dp, end = 12.dp, bottom = 16.dp)
            .fillMaxWidth()
            .height(56.dp)
            .clip(OphotoV2Shape.Pill)
            .background(Color(0xDB121214))
            .border(1.dp, OphotoV2Palette.Ink.copy(alpha = 0.14f), OphotoV2Shape.Pill)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        GalleryAction("收藏", OphotoV2Icons.Heart, enabled, onFavorite)
        GalleryAction("分享", OphotoV2Icons.Share, enabled, onShare)
        GalleryAction("删除", OphotoV2Icons.Trash, enabled, onDelete, danger = true)
    }
}

@Composable
private fun GalleryAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    val tint = when {
        danger -> Color(0xFFF07A6A)
        enabled -> OphotoV2Palette.Ink
        else -> OphotoV2Palette.Faint
    }
    Column(
        modifier = Modifier
            .height(46.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(3.dp))
        Text(text = label, fontSize = 10.5.sp, lineHeight = 13.sp, color = tint, fontWeight = FontWeight.Medium)
    }
}

// ─────────────────────────────── 全屏详情 ───────────────────────────────

@Composable
private fun GalleryDetail(
    photo: GalleryPhoto,
    index: Int,
    total: Int,
    filterNames: Map<String, String>,
    now: Long,
    onBack: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onMore: () -> Unit,
) {
    val pick = remember(photo) { GalleryPick(photo, GalleryPicks.score(photo), GalleryPicks.reason(photo, filterNames)) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = photo.uri,
            contentDescription = galleryPhotoTitle(photo, filterNames),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // 顶部与底部的压暗渐变：保证白字在亮片上依然可读
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xB3000000), Color(0xEB000000)),
                    ),
                ),
        )

        // 顶部：返回 · 计数 · 收藏 · 更多
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            V2CircleIconButton(
                icon = OphotoV2Icons.ChevronLeft,
                contentDescription = "返回图库",
                onClick = onBack,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = galleryDetailCounter(index, total),
                style = OphotoV2Type.Mono.copy(fontSize = 12.sp),
                color = OphotoV2Palette.Ink.copy(alpha = 0.8f),
            )
            Spacer(Modifier.weight(1f))
            V2CircleIconButton(
                icon = if (photo.isFavorite) OphotoV2Icons.HeartFilled else OphotoV2Icons.Heart,
                contentDescription = if (photo.isFavorite) "取消收藏" else "收藏",
                onClick = onToggleFavorite,
                selected = photo.isFavorite,
            )
            Spacer(Modifier.width(8.dp))
            V2CircleIconButton(
                icon = OphotoV2Icons.Dots,
                contentDescription = "更多",
                onClick = onMore,
            )
        }

        // 底部：AI 结论 · 标题 · 参数 · 动作
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 26.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(OphotoV2Shape.Pill)
                    .background(Color(0x24F4CE84))
                    .border(1.dp, OphotoV2Palette.Gold.copy(alpha = 0.32f), OphotoV2Shape.Pill)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = OphotoV2Icons.Spark,
                    contentDescription = null,
                    tint = OphotoV2Palette.Gold,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "AI ${pick.score} · ${pick.reason}",
                    style = OphotoV2Type.Caption.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold),
                    color = OphotoV2Palette.Gold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = galleryPhotoTitle(photo, filterNames),
                style = OphotoV2Type.Headline.copy(fontSize = 22.sp, lineHeight = 28.sp),
                color = OphotoV2Palette.Ink,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = galleryMetaLine(photo, now),
                style = OphotoV2Type.Mono,
                color = OphotoV2Palette.Ink.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(OphotoV2Palette.Ink.copy(alpha = 0.1f)))
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DetailAction(
                    icon = if (photo.isFavorite) OphotoV2Icons.HeartFilled else OphotoV2Icons.Heart,
                    label = if (photo.isFavorite) "已收藏" else "收藏",
                    selected = photo.isFavorite,
                    onClick = onToggleFavorite,
                )
                DetailAction(icon = OphotoV2Icons.Edit, label = "编辑", onClick = onEdit)
                DetailAction(icon = OphotoV2Icons.Share, label = "分享", onClick = onShare)
                DetailAction(icon = OphotoV2Icons.Trash, label = "删除", onClick = onDelete, danger = true)
            }
        }
    }
}

@Composable
private fun DetailAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    danger: Boolean = false,
) {
    val tint = when {
        danger -> Color(0xFFF07A6A)
        selected -> OphotoV2Palette.Gold
        else -> OphotoV2Palette.Ink
    }
    Column(
        modifier = Modifier
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(19.dp))
        Spacer(Modifier.height(3.dp))
        Text(text = label, fontSize = 10.5.sp, lineHeight = 13.sp, color = tint, fontWeight = FontWeight.Medium)
    }
}

// ─────────────────────────────── 删除确认 ───────────────────────────────

@Composable
private fun GalleryDeleteSheet(
    count: Int,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x80000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCancel,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(OphotoV2Shape.SheetDark)
                .background(OphotoV2Palette.Sheet)
                .border(1.dp, OphotoV2Palette.GlassLine, OphotoV2Shape.SheetDark)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 26.dp),
        ) {
            Text(
                text = if (count > 1) "删除这 $count 张照片？" else "删除这张照片？",
                style = OphotoV2Type.Headline.copy(fontSize = 16.sp, lineHeight = 22.sp),
                color = OphotoV2Palette.Ink,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "照片会从图库与设备存储中移除，无法撤销。",
                style = OphotoV2Type.Caption.copy(fontSize = 11.5.sp, lineHeight = 18.sp),
                color = OphotoV2Palette.Ink.copy(alpha = 0.5f),
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(OphotoV2Shape.Pill)
                        .border(1.dp, OphotoV2Palette.Ink.copy(alpha = 0.16f), OphotoV2Shape.Pill)
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "取消",
                        style = OphotoV2Type.Body.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                        color = OphotoV2Palette.Ink,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(OphotoV2Shape.Pill)
                        .background(OphotoV2Palette.Danger)
                        .clickable(onClick = onConfirm),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "删除",
                        style = OphotoV2Type.Body.copy(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
                        color = Color(0xFF1A0D0A),
                    )
                }
            }
        }
    }
}
