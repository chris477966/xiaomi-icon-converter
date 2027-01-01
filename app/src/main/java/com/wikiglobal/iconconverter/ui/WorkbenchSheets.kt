package com.wikiglobal.iconconverter.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wikiglobal.iconconverter.hyperos.IconShape
import com.wikiglobal.iconconverter.hyperos.MaterialColorMode
import com.wikiglobal.iconconverter.hyperos.MaterialIconShapeRenderer
import com.wikiglobal.iconconverter.hyperos.MaterialSourceOverride
import com.wikiglobal.iconconverter.hyperos.MaterialStyle
import com.wikiglobal.iconconverter.hyperos.MonetGlyphSource
import com.wikiglobal.iconconverter.hyperos.MonetPalette
import com.wikiglobal.iconconverter.model.IconAssignmentType
import com.wikiglobal.iconconverter.model.IconEntry
import com.wikiglobal.iconconverter.model.IconPack
import com.wikiglobal.iconconverter.model.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val sheetPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkbenchSheet(dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = WorkbenchSheetShape,
        content = content,
    )
}

@Composable
private fun sheetContentModifier() =
    Modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
        .heightIn(max = (LocalConfiguration.current.screenHeightDp * .82f).dp)

@Composable
private fun SheetTitle(title: String) {
    Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
}

@Composable
internal fun IconPackManagementSheet(
    state: ConverterUiState,
    setActive: (String) -> Unit,
    importPack: () -> Unit,
    openCatalogSettings: () -> Unit,
    delete: (String) -> Unit,
    dismiss: () -> Unit,
) {
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val canDelete = !state.catalogDamaged && !state.loading
    WorkbenchSheet(dismiss) {
        LazyColumn(sheetContentModifier().selectableGroup(), contentPadding = sheetPadding) {
            item(key = "manage_title") {
                Column {
                    SheetTitle("图标包管理")
                    SecondaryText("已导入 ${state.iconPacks.size} 个图标包")
                    TextButton(importPack, enabled = !state.loading) { Text("导入图标包") }
                    when {
                        state.loading -> SecondaryText("加载期间无法删除图标包。")
                        state.catalogDamaged -> {
                            SecondaryText("目录异常，暂不能删除图标包。")
                            TextButton(openCatalogSettings) { Text("检查图标包目录") }
                        }
                    }
                }
            }
            if (state.iconPacks.isEmpty() && !state.loading) item { SecondaryText("没有可供选择的图标包。") }
            items(state.iconPacks, key = { "pack:" + it.id }) { pack ->
                val active = state.activeIconPackId == pack.id
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 56.dp)
                            .selectable(active, enabled = !state.loading, role = Role.RadioButton, onClick = { setActive(pack.id) })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RadioButton(active, onClick = null, enabled = !state.loading)
                        Column(Modifier.weight(1f)) {
                            Text(pack.displayName, style = MaterialTheme.typography.titleMedium)
                            SecondaryText(
                                when {
                                    pack.diagnostics.resourceIndexFailed -> if (active) "当前使用 · 资源索引失败" else "资源索引失败"
                                    active -> "当前使用 · ${pack.entries.size} 个图标"
                                    else -> "${pack.entries.size} 个图标"
                                }
                            )
                        }
                    }
                    TextButton(
                        onClick = { deleteId = pack.id },
                        enabled = canDelete,
                        modifier = Modifier.semantics { contentDescription = "删除 ${pack.displayName}" },
                    ) { Text("删除") }
                }
            }
        }
    }
    state.iconPacks.firstOrNull { it.id == deleteId }?.let { pack ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("删除图标包？") },
            text = { Text("将删除「${pack.displayName}」及使用该包的手动图标选择。") },
            confirmButton = {
                TextButton(onClick = { deleteId = null; delete(pack.id) }, enabled = canDelete) { Text("删除") }
            },
            dismissButton = { TextButton({ deleteId = null }) { Text("取消") } },
        )
    }
}

@Composable
internal fun IconPickerSheet(
    state: ConverterUiState,
    app: InstalledApp,
    selectPack: (String) -> Unit,
    search: (String) -> Unit,
    choose: (IconEntry) -> Unit,
    restore: () -> Unit,
    dismiss: () -> Unit,
) {
    val component = componentPreviewKey(app.packageName, app.launcherActivity)
    val match = remember(state.matches, component) {
        state.matches.firstOrNull { componentPreviewKey(it.app.packageName, it.app.launcherActivity) == component }
    }
    val bitmap = state.iconPreviews.target[component]
    val pickerPack = state.iconPacks.firstOrNull { it.id == state.pickerIconPackId }
    val fontScale = LocalDensity.current.fontScale.coerceIn(1f, 1.65f)
    var packMenu by remember { mutableStateOf(false) }
    WorkbenchSheet(dismiss) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive((78f * fontScale).dp),
            modifier = sheetContentModifier(),
            contentPadding = sheetPadding,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "edit_header", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetTitle(app.label)
                    SecondaryText(app.packageName)
                    IconComparison(state.iconPreviews.original[component], bitmap)
                    if (match?.assignmentType == IconAssignmentType.MANUAL) {
                        TextButton(restore, enabled = !state.loading) { Text("恢复自动匹配") }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Box {
                        TextButton(
                            onClick = { packMenu = true },
                            enabled = state.iconPacks.size > 1,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("来源：${pickerPack?.displayName ?: "未选择"}")
                            if (state.iconPacks.size > 1) Icon(Icons.Default.ArrowDropDown, null)
                        }
                        DropdownMenu(expanded = packMenu, onDismissRequest = { packMenu = false }) {
                            state.iconPacks.forEach { pack ->
                                DropdownMenuItem(
                                    text = { Text(pack.displayName) },
                                    onClick = { selectPack(pack.id); packMenu = false },
                                )
                            }
                        }
                    }
                    SearchField(state.iconSearchQuery, search, "搜索图标资源")
                    state.pickerError?.let { WorkbenchNotice("未能选择该图标", it, error = true) }
                    if (state.iconSearchResults.isNotEmpty()) SecondaryText("点选资源即可更新预览")
                }
            }
            if (state.iconSearchResults.isEmpty()) {
                item(key = "edit_empty", span = { GridItemSpan(maxLineSpan) }) {
                    when {
                        pickerPack?.diagnostics?.resourceIndexFailed == true ->
                            WorkbenchNotice("图标资源索引失败", "请切换到其他图标来源。", error = true)
                        state.iconSearchQuery.isNotBlank() ->
                            WorkbenchNotice("没有找到图标", "可清除搜索，浏览此包的图标。") {
                                TextButton({ search("") }) { Text("清除搜索") }
                            }
                        else -> WorkbenchNotice("此来源没有可用图标", "请切换到其他图标包。")
                    }
                }
            }
            items(
                state.iconSearchResults,
                key = { "entry:${it.iconPackId}:${it.resourceType}/${it.resourceName}:${it.resourceIdentifier}" },
            ) { entry ->
                val samePack = match?.sourceIconPackId == null || match.sourceIconPackId == entry.iconPackId
                val selected = match != null && samePack && if (match.resourceIdentifier != 0) {
                    // With a resource id only the id decides, so same-name entries with another id are not ticked.
                    match.resourceIdentifier == entry.resourceIdentifier
                } else {
                    match.drawableName == entry.resourceName
                }
                IconEntryTile(entry, pickerPack, selected, choose)
            }
        }
    }
}

@Composable
private fun IconEntryTile(entry: IconEntry, pack: IconPack?, selected: Boolean, choose: (IconEntry) -> Unit) {
    val bitmap by produceState<Bitmap?>(null, entry, pack) {
        value = withContext(Dispatchers.IO) {
            pack?.let { source ->
                (source.resourceLoader?.invoke(entry.resourceIdentifier) ?: source.drawableLoader(entry.resourceName))
                    ?.let { PreviewBitmapPipeline.rasterizeIcon(it) }
            }
        }
    }
    WorkbenchPreviewTile(
        label = entry.resourceName,
        bitmap = bitmap,
        status = entry.mappedPackageNames.firstOrNull()?.substringAfterLast('.'),
        iconSize = 52.dp,
        selected = selected,
    ) { choose(entry) }
}

@Composable
private fun IconComparison(original: Bitmap?, target: Bitmap?) {
    if (original != null || target != null) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (original != null) Column(
                Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RealIcon(original, null, 64.dp)
                SecondaryText("应用原图")
            }
            if (target != null) Column(
                Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RealIcon(target, null, 64.dp)
                SecondaryText("当前预览")
            }
        }
    }
}

@Composable
internal fun ShapeAction(shape: IconShape, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick, modifier = Modifier.heightIn(min = 48.dp), enabled = enabled) {
        Text("形状：${shapeLabel(shape)}")
        Icon(Icons.Default.ArrowDropDown, null)
    }
}

@Composable
internal fun SharedShapeSheet(
    selected: IconShape,
    onSelect: (IconShape) -> Unit,
    onDismiss: () -> Unit,
    palette: MonetPalette? = null,
    dark: Boolean = false,
) = WorkbenchSheet(onDismiss) {
    LazyColumn(sheetContentModifier().selectableGroup(), contentPadding = sheetPadding) {
        item { SheetTitle("图标形状") }
        items(IconShape.entries, key = { it.name }) { shape ->
            val previewColor = palette?.colors(dark)?.first ?: MaterialTheme.colorScheme.primaryContainer.toArgb()
            val bitmap by produceState<Bitmap?>(null, shape, previewColor) {
                value = withContext(Dispatchers.Default) { MaterialIconShapeRenderer.previewBitmap(shape, previewColor) }
            }
            SheetChoice(shapeLabel(shape), selected = shape == selected, icon = { RealIcon(bitmap, null, 44.dp) }) {
                onSelect(shape)
            }
        }
    }
}

@Composable
internal fun MaterialColorSheet(
    style: MaterialStyle,
    onSelect: (MaterialStyle) -> Unit,
    onDismiss: () -> Unit,
    openSeed: () -> Unit,
    onFollow: (Boolean) -> Unit,
) = WorkbenchSheet(onDismiss) {
    LazyColumn(sheetContentModifier(), contentPadding = sheetPadding) {
        item { SheetTitle("颜色来源") }
        item {
            Column(Modifier.selectableGroup()) {
                SheetChoice("壁纸自动", "使用当前桌面壁纸主色生成配色", style.colorMode == MaterialColorMode.WALLPAPER_AUTO) {
                    onSelect(style.copy(colorMode = MaterialColorMode.WALLPAPER_AUTO))
                }
                SheetChoice("系统配色", "使用 HyperOS / Android 当前系统配色", style.colorMode == MaterialColorMode.SYSTEM_MONET) {
                    onSelect(style.copy(colorMode = MaterialColorMode.SYSTEM_MONET))
                }
                SheetChoice("自定义", "手动选择一枚主题色", style.colorMode == MaterialColorMode.CUSTOM) {
                    onSelect(style.copy(colorMode = MaterialColorMode.CUSTOM, followWallpaperMonet = false))
                    openSeed()
                }
            }
        }
        item {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (style.colorMode == MaterialColorMode.CUSTOM) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        Modifier.size(24.dp), color = Color(style.customSeedColor), shape = CircleShape,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {}
                    TextButton(openSeed) { Text("修改自定义颜色") }
                }
            } else {
                ListItem(
                    headlineContent = { Text("跟随壁纸") },
                    supportingContent = { Text("壁纸配色变化时自动同步") },
                    trailingContent = { Switch(style.followWallpaperMonet, onFollow, modifier = Modifier.semantics {
                        contentDescription = "跟随壁纸"
                    }) },
                )
            }
        }
    }
}

@Composable
internal fun MaterialOverrideSheet(
    label: String,
    packageName: String,
    original: Bitmap?,
    target: Bitmap?,
    source: MonetGlyphSource?,
    availability: MaterialSourceAvailability,
    selected: MaterialSourceOverride,
    onDismiss: () -> Unit,
    onSelect: (MaterialSourceOverride) -> Unit,
) = WorkbenchSheet(onDismiss) {
    LazyColumn(sheetContentModifier().selectableGroup(), contentPadding = sheetPadding) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SheetTitle(label)
                SecondaryText(packageName)
                IconComparison(original, target)
                SecondaryText("当前来源：${materialSourceLabel(source)}")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        item { SheetChoice("自动", "恢复此应用的自动来源", selected == MaterialSourceOverride.AUTO) { onSelect(MaterialSourceOverride.AUTO) } }
        if (availability.native) item { SheetChoice("官方单色", selected = selected == MaterialSourceOverride.NATIVE) { onSelect(MaterialSourceOverride.NATIVE) } }
        if (availability.lawnicons) item { SheetChoice("Lawnicons", selected = selected == MaterialSourceOverride.LAWNICONS) { onSelect(MaterialSourceOverride.LAWNICONS) } }
        if (availability.aosp) item { SheetChoice("Android 自动单色", selected = selected == MaterialSourceOverride.AOSP_FORCE) { onSelect(MaterialSourceOverride.AOSP_FORCE) } }
        item { SheetChoice("手动选择原图", "保留应用原图，不使用生成图标", selected = selected == MaterialSourceOverride.KEEP) { onSelect(MaterialSourceOverride.KEEP) } }
    }
}

@Composable
private fun SheetChoice(
    title: String,
    detail: String? = null,
    selected: Boolean,
    icon: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = if (detail == null) null else { { Text(detail) } },
        modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick).heightIn(min = 48.dp),
        leadingContent = icon,
        trailingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

private fun materialSourceLabel(source: MonetGlyphSource?): String = when (source) {
    MonetGlyphSource.NATIVE_MONOCHROME -> "官方单色"
    MonetGlyphSource.LAWNICONS_EXACT,
    MonetGlyphSource.LAWNICONS_PACKAGE,
    MonetGlyphSource.LAWNICONS_ALIAS -> "Lawnicons"
    MonetGlyphSource.AOSP_FORCED_MONOCHROME -> "Android 自动单色"
    MonetGlyphSource.MANUAL_KEEP -> "手动选择原图"
    null -> "尚未生成"
    else -> "不可用"
}

internal fun materialColorModeLabel(mode: MaterialColorMode): String = when (mode) {
    MaterialColorMode.WALLPAPER_AUTO -> "壁纸自动"
    MaterialColorMode.SYSTEM_MONET -> "系统配色"
    MaterialColorMode.CUSTOM -> "自定义"
}

internal fun shapeLabel(shape: IconShape): String = when (shape) {
    IconShape.SYSTEM -> "系统"
    IconShape.HYPEROS -> "HyperOS"
    IconShape.CIRCLE -> "圆形"
    IconShape.SQUIRCLE -> "连续圆角"
    IconShape.ROUNDED_SQUARE -> "圆角方形"
    IconShape.SQUARE -> "方形"
    IconShape.TEARDROP -> "水滴"
}

@Composable
internal fun SeedColorDialog(seed: Int, onConfirm: (Int) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf("#%06X".format(seed and 0xFFFFFF)) }
    val parsed = value.removePrefix("#").toLongOrNull(16)?.takeIf { it in 0..0xFFFFFF }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义颜色") },
        text = {
            OutlinedTextField(value, { value = it }, label = { Text("#RRGGBB") }, singleLine = true, shape = WorkbenchControlShape)
        },
        confirmButton = { TextButton({ parsed?.let { onConfirm((0xFF000000L or it).toInt()) } }, enabled = parsed != null) { Text("应用") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
    )
}
