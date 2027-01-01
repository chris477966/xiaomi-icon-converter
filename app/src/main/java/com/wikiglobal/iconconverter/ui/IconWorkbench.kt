package com.wikiglobal.iconconverter.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wikiglobal.iconconverter.hyperos.IconPackStyle
import com.wikiglobal.iconconverter.hyperos.IconShape
import com.wikiglobal.iconconverter.hyperos.LawniconsProviderStatus
import com.wikiglobal.iconconverter.hyperos.MaterialColorMode
import com.wikiglobal.iconconverter.hyperos.MaterialSourceOverride
import com.wikiglobal.iconconverter.hyperos.MaterialStyle
import com.wikiglobal.iconconverter.hyperos.MonetGlyphSource
import com.wikiglobal.iconconverter.model.InstalledApp
import kotlinx.coroutines.launch

internal class WorkbenchSearch(query: String = "", visible: Boolean = false) {
    var query by mutableStateOf(query)
    var visible by mutableStateOf(visible)
}

private val SearchSaver = listSaver<WorkbenchSearch, Any>(
    save = { listOf(it.query, it.visible) },
    restore = { WorkbenchSearch(it[0] as String, it[1] as Boolean) },
)

@Composable
internal fun rememberWorkbenchSearch(): WorkbenchSearch =
    rememberSaveable(saver = SearchSaver) { WorkbenchSearch() }

private val PaneWidth = 248.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IconWorkbench(
    state: ConverterUiState,
    gridState: LazyGridState,
    search: WorkbenchSearch,
    importPack: () -> Unit,
    manage: () -> Unit,
    openCatalogSettings: () -> Unit,
    openPicker: (InstalledApp) -> Unit,
    setOverride: (String, MaterialSourceOverride) -> Unit,
    setMaterialStyle: (MaterialStyle) -> Unit,
    setIconPackStyle: (IconPackStyle) -> Unit,
    modifier: Modifier = Modifier,
    twoPane: Boolean = false,
) {
    val packMode = state.themeMode == ThemeMode.ICON_PACK
    val monet = state.monet
    val style = monet.style
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var unmatchedOnly by rememberSaveable { mutableStateOf(false) }
    val targetKeys = state.iconPreviews.target.keys
    val isUnmatched: (com.wikiglobal.iconconverter.model.IconMatch) -> Boolean = { match ->
        val key = componentPreviewKey(match.app.packageName, match.app.launcherActivity)
        if (packMode) key !in targetKeys
        else key !in monet.generated && monet.overrides[key] != MaterialSourceOverride.KEEP
    }
    val unmatchedCount = if (packMode) packUnmatchedCount(state.matches, targetKeys)
    else materialUnmatchedCount(state.matches, monet.generated.keys, monet.overrides)
    val result = remember(state.matches, search.query, unmatchedOnly, targetKeys, monet.generated, monet.overrides) {
        state.matches.filterWorkbenchApps(search.query, unmatchedOnly, isUnmatched)
    }
    val canPickPackIcon = state.iconPack?.entries?.isNotEmpty() == true
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var shapeSheet by rememberSaveable { mutableStateOf(false) }
    var colorSheet by rememberSaveable { mutableStateOf(false) }
    var seedDialog by rememberSaveable { mutableStateOf(false) }
    var confirmFollow by rememberSaveable { mutableStateOf(false) }
    val previewCache = remember(monet.generationId) { MaterialPreviewBitmapCache() }

    val sourceBlock: @Composable () -> Unit = {
        if (packMode) {
            PackSource(state, state.matchedCount, manage, importPack, openCatalogSettings)
        } else {
            MaterialSource(monet, state.matches.size)
        }
    }
    val loadingBlock: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape))
            SecondaryText("正在读取应用和预览…")
        }
    }
    val toolsBlock: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("桌面预览", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            if (state.matches.isNotEmpty()) IconButton(
                onClick = {
                    if (search.visible) {
                        focus.clearFocus()
                        search.query = ""
                    }
                    search.visible = !search.visible
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    if (search.visible) Icons.Default.Close else Icons.Default.Search,
                    if (search.visible) "关闭应用搜索" else "搜索应用",
                )
            }
        }
        if (search.visible && state.matches.isNotEmpty()) {
            SearchField(query = search.query, onChange = { search.query = it }, label = "搜索应用")
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            WorkbenchChip(
                label = "未匹配 $unmatchedCount",
                selected = unmatchedOnly,
                enabled = state.matches.isNotEmpty() && (unmatchedCount > 0 || unmatchedOnly),
            ) { unmatchedOnly = !unmatchedOnly }
            if (!packMode) WorkbenchChip("配色设置", enabled = !state.loading, onClick = { colorSheet = true })
            WorkbenchChip(
                label = "形状：${shapeLabel(if (packMode) state.iconPackStyle.shape else style.shape)}",
                enabled = !state.loading,
                onClick = { shapeSheet = true },
            )
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val fontScale = LocalDensity.current.fontScale
        val gridWidthDp = (if (twoPane) maxWidth - PaneWidth - 1.dp else maxWidth).value.toInt()
        val columns = workbenchColumns(gridWidthDp, fontScale)
        val showHeader = !twoPane

        val gridContent: LazyGridScope.() -> Unit = {
            if (showHeader) {
                item(key = "source", span = { GridItemSpan(maxLineSpan) }) { sourceBlock() }
                if (state.loading) item(key = "loading", span = { GridItemSpan(maxLineSpan) }) { loadingBlock() }
                if (state.matches.isNotEmpty() || !state.loading) {
                    item(key = "preview_header", span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            toolsBlock()
                        }
                    }
                }
            }
            if (!state.loading && result.isEmpty()) {
                item(key = "empty_preview", span = { GridItemSpan(maxLineSpan) }) {
                    when {
                        unmatchedOnly && state.matches.isNotEmpty() -> WorkbenchNotice("没有未匹配的组件", "当前所有组件都已获得转换图标。") {
                            TextButton(onClick = { unmatchedOnly = false }) { Text("查看全部") }
                        }
                        search.query.isNotBlank() && state.matches.isNotEmpty() -> WorkbenchNotice("找不到匹配的应用", "试试应用名或包名。") {
                            TextButton(onClick = {
                                search.query = ""
                                focus.clearFocus()
                                scope.launch { gridState.scrollToItem(0) }
                            }) { Text("清除搜索") }
                        }
                        else -> WorkbenchNotice("没有可预览的应用", "当前没有读取到桌面应用。")
                    }
                }
            }
            items(
                items = result,
                key = { "app:" + componentPreviewKey(it.app.packageName, it.app.launcherActivity) },
                contentType = { "preview-app" },
            ) { match ->
                val component = componentPreviewKey(match.app.packageName, match.app.launcherActivity)
                val original = state.iconPreviews.original[component]
                if (packMode) {
                    val target = state.iconPreviews.target[component]
                    val status = packPreviewStatus(match, target != null)
                    WorkbenchPreviewTile(
                        label = match.app.label,
                        bitmap = target ?: original,
                        status = if (unmatchedOnly) status.label else null,
                        accented = unmatchedOnly && status.accented,
                        announcedStatus = status.label,
                        enabled = canPickPackIcon && !state.loading,
                        onClick = { focus.clearFocus(); openPicker(match.app) },
                    )
                } else {
                    val generated = monet.generated[component]
                    val bitmap = rememberMaterialBitmap(monet, component, previewCache)
                    val override = monet.overrides[component] ?: MaterialSourceOverride.AUTO
                    val announced = materialUnmatchedReason(generated != null, override, monet.available)
                    val showStatus = unmatchedOnly && isUnmatched(match)
                    WorkbenchPreviewTile(
                        label = match.app.label,
                        bitmap = if (generated == null) original else bitmap,
                        status = if (showStatus) announced else null,
                        accented = showStatus && override != MaterialSourceOverride.AUTO,
                        announcedStatus = announced,
                        enabled = !state.loading,
                        onClick = { focus.clearFocus(); selectedKey = component },
                    )
                }
            }
        }

        if (twoPane) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(PaneWidth).fillMaxHeight().verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    sourceBlock()
                    if (state.loading) loadingBlock()
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    toolsBlock()
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    state = gridState,
                    contentPadding = PaddingValues(start = 12.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    content = gridContent,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = gridContent,
            )
        }
    }

    if (shapeSheet) {
        SharedShapeSheet(
            selected = if (packMode) state.iconPackStyle.shape else style.shape,
            onSelect = {
                if (packMode) setIconPackStyle(state.iconPackStyle.copy(shape = it))
                else setMaterialStyle(style.copy(shape = it))
                shapeSheet = false
            },
            onDismiss = { shapeSheet = false },
            palette = if (packMode) null else monet.palette,
            dark = monet.dark,
        )
    }
    if (!packMode && colorSheet) {
        MaterialColorSheet(
            style = style,
            onSelect = { setMaterialStyle(it); colorSheet = false },
            onDismiss = { colorSheet = false },
            openSeed = { colorSheet = false; seedDialog = true },
            onFollow = { enabled ->
                if (enabled) { colorSheet = false; confirmFollow = true }
                else setMaterialStyle(style.copy(followWallpaperMonet = false))
            },
        )
    }
    if (!packMode) selectedKey?.let { component ->
        state.matches.firstOrNull { componentPreviewKey(it.app.packageName, it.app.launcherActivity) == component }?.let { match ->
            MaterialOverrideSheet(
                label = match.app.label,
                packageName = match.app.packageName,
                original = state.iconPreviews.original[component],
                target = rememberMaterialBitmap(monet, component, previewCache),
                source = monet.sources[component],
                availability = monet.availability[component] ?: MaterialSourceAvailability(),
                selected = monet.overrides[component] ?: MaterialSourceOverride.AUTO,
                onDismiss = { selectedKey = null },
                onSelect = { override -> setOverride(component, override); selectedKey = null },
            )
        }
    }
    if (seedDialog) SeedColorDialog(
        style.customSeedColor,
        { setMaterialStyle(style.copy(customSeedColor = it)); seedDialog = false },
        { seedDialog = false },
    )
    if (confirmFollow) AlertDialog(
        onDismissRequest = { confirmFollow = false },
        title = { Text("启用壁纸变化后自动应用？") },
        text = { Text("应用运行期间会自动检测壁纸配色变化并更新图标；如果应用进程已被系统关闭，将在下次打开应用时同步最新系统配色。自动更新需要已授权的 Root 权限，不会修改系统分区或动态图标。") },
        confirmButton = {
            TextButton({
                setMaterialStyle(style.copy(followWallpaperMonet = true))
                confirmFollow = false
            }) { Text("确认") }
        },
        dismissButton = { TextButton({ confirmFollow = false }) { Text("取消") } },
    )
}

@Composable
private fun PackSource(
    state: ConverterUiState,
    matchedCount: Int,
    manage: () -> Unit,
    importPack: () -> Unit,
    openCatalogSettings: () -> Unit,
) {
    val pack = state.iconPack
    val hasPacks = state.iconPacks.isNotEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (pack != null || hasPacks) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        pack?.displayName ?: "尚未选择图标包",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (pack != null && !pack.diagnostics.resourceIndexFailed) {
                        SecondaryText("已匹配 $matchedCount / ${state.launcherActivityCount} 个桌面组件")
                    }
                }
                TextButton(onClick = manage, enabled = !state.loading, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("管理图标包")
                }
            }
        }
        when {
            state.loading -> Unit
            state.catalogDamaged -> WorkbenchNotice("图标包目录需要检查", "在设置中确认后可从本地 APK 重建，保留原文件和手动映射。", error = true) {
                TextButton(openCatalogSettings) { Text("前往设置") }
            }
            pack?.diagnostics?.resourceIndexFailed == true ->
                WorkbenchNotice("图标资源索引失败", "已读取映射，但没有加载到图标资源。可在管理中更换图标包。", error = true) {
                    SecondaryText(pack.diagnostics.summary)
                }
            pack != null && pack.entries.isEmpty() ->
                SecondaryText("这个图标包没有可用资源；可在管理中选择其他包。")
            pack != null && matchedCount == 0 ->
                SecondaryText("未匹配到图标；可点按应用来手动选择资源。")
            pack != null -> Unit
            hasPacks -> SecondaryText("已导入的图标包仍保留；在管理中选择一个以预览匹配。")
            state.packIssues.isNotEmpty() -> WorkbenchNotice("没有可用的图标包", "有历史文件未能读取，可在设置查看文件状态。", error = true) {
                TextButton(openCatalogSettings) { Text("查看文件状态") }
                TextButton(importPack) { Text("导入图标包") }
            }
            else -> WorkbenchNotice("从一个图标包开始", "选择 APK 文件，预览当前应用的图标匹配。") {
                TextButton(importPack) { Text("导入图标包") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaterialSource(monet: MonetUiState, total: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    materialColorModeLabel(monet.style.colorMode),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val status = if (monet.available) {
                    "已生成 ${monet.generated.size} / $total 个桌面组件 · ${if (monet.dark) "深色" else "浅色"}"
                } else "尚未生成 · 下方显示应用原图"
                SecondaryText(status)
            }
        }
        monet.palette?.colors(monet.dark)?.let { (background, foreground) ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PaletteSwatch(background, "底色")
                PaletteSwatch(foreground, "图形色")
            }
        }
        if (monet.style.colorMode != MaterialColorMode.CUSTOM && monet.style.followWallpaperMonet) {
            SecondaryText("壁纸配色自动同步已启用")
        }
        monet.paletteResolution?.fallbackNotice?.let { SecondaryText(it) }
        if (monet.lawniconsProvider.status != LawniconsProviderStatus.READY &&
            monet.sourceCount(MonetGlyphSource.UNAVAILABLE_LEGACY) > 0
        ) SecondaryText("部分图标无法使用扩展单色资源")
    }
}

@Composable
private fun PaletteSwatch(color: Int, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Surface(Modifier.size(16.dp), color = Color(color), shape = CircleShape, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {}
        SecondaryText(label)
    }
}

@Composable
private fun WorkbenchChip(label: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(22.dp),
        color = if (selected) colors.secondaryContainer else colors.surfaceVariant.copy(alpha = 0.6f),
        contentColor = when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            selected -> colors.onSecondaryContainer
            else -> colors.onSurfaceVariant
        },
        modifier = Modifier.heightIn(min = 48.dp).semantics { this.selected = selected },
    ) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun WorkbenchNotice(title: String, detail: String, error: Boolean = false, action: (@Composable ColumnScope.() -> Unit)? = null) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            title,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.titleMedium,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        SecondaryText(detail)
        if (action != null) action()
    }
}

@Composable
internal fun SecondaryText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit, label: String) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = WorkbenchControlShape,
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = if (query.isNotEmpty()) {
            { IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Close, "清除搜索内容") } }
        } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

@Composable
internal fun WorkbenchPreviewTile(
    label: String,
    bitmap: Bitmap?,
    status: String?,
    accented: Boolean = false,
    enabled: Boolean = true,
    iconSize: Dp = 64.dp,
    announcedStatus: String? = status,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 600f),
        label = "tilePress",
    )
    val outline = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, WorkbenchControlShape) else Modifier
    Box(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp)) {
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(WorkbenchControlShape)
                .then(outline)
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = "选择图标",
                    onClick = onClick,
                )
                .semantics(mergeDescendants = true) {
                    val state = announcedStatus
                    when {
                        selected && state != null -> contentDescription = "$label，$state，当前使用"
                        selected -> contentDescription = "$label，当前使用"
                        state != null -> contentDescription = "$label，$state"
                    }
                }
                .padding(vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            RealIcon(bitmap, null, iconSize)
            Text(
                label, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
            )
            status?.let {
                Text(
                    it, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 1,
                    color = if (accented) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (selected) Icon(
            Icons.Default.CheckCircle,
            contentDescription = null,
            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
internal fun RealIcon(bitmap: Bitmap?, description: String?, size: Dp) {
    if (bitmap == null) {
        // Reserve space during lazy decoding; a missing bitmap is not a "keep original" result.
        Spacer(Modifier.size(size))
    } else {
        val painter = remember(bitmap) { BitmapPainter(bitmap.asImageBitmap(), filterQuality = FilterQuality.High) }
        Image(painter, description, Modifier.size(size), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun rememberMaterialBitmap(monet: MonetUiState, component: String, cache: MaterialPreviewBitmapCache): Bitmap? {
    val png = monet.generated[component]
    val cacheKey = MaterialPreviewBitmapCache.Key(monet.generationId, component, monet.previewTargetSize)
    var decoded by remember(cacheKey, png, cache) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(cacheKey, png, cache) {
        decoded = png?.let { cache.preview(cacheKey, it) }
    }
    return decoded
}
