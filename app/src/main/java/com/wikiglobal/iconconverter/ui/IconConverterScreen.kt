package com.wikiglobal.iconconverter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wikiglobal.iconconverter.hyperos.IconPackStyle
import com.wikiglobal.iconconverter.hyperos.MaterialSourceOverride
import com.wikiglobal.iconconverter.hyperos.MaterialStyle
import com.wikiglobal.iconconverter.model.IconEntry
import com.wikiglobal.iconconverter.model.InstalledApp

internal val WorkbenchControlShape
    @Composable get() = RoundedCornerShape(if (monetUI) 24.dp else 14.dp)

internal val WorkbenchSheetShape
    @Composable get() = RoundedCornerShape(topStart = if (monetUI) 28.dp else 20.dp, topEnd = if (monetUI) 28.dp else 20.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
@Suppress("UNUSED_PARAMETER") // Retain the existing screen contract; apply uses the mode-aware callback.
fun IconConverterScreen(
    state: ConverterUiState,
    onSelect: () -> Unit,
    onOpenPicker: (InstalledApp) -> Unit,
    onClosePicker: () -> Unit,
    onPickerPack: (String) -> Unit,
    onSearchIcons: (String) -> Unit,
    onChooseIcon: (IconEntry) -> Unit,
    onRestoreAutomatic: (String) -> Unit,
    onSetActivePack: (String) -> Unit,
    onDeletePack: (String) -> Unit,
    onRebuildCatalog: () -> Unit,
    onGenerate: () -> Unit,
    onCheckHyperOs: () -> Unit,
    onExportReport: () -> Unit,
    onAutoAdaptEnabled: (Boolean) -> Unit,
    onExportAutoAdaptReport: () -> Unit,
    onToolsVisible: () -> Unit,
    onExportRouteReport: () -> Unit,
    onExportMaterialReport: () -> Unit,
    onCheckRoot: () -> Unit,
    onApplyTheme: () -> Unit,
    onRestoreTheme: () -> Unit,
    onRefreshCache: () -> Unit,
    onForceRestart: () -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onMonetPreview: () -> Unit,
    onApplyMonet: () -> Unit,
    onMaterialOverride: (String, MaterialSourceOverride) -> Unit,
    onMaterialStyle: (MaterialStyle) -> Unit,
    onIconPackStyle: (IconPackStyle) -> Unit,
    onConfirmRebase: () -> Unit,
    onDismissRebase: () -> Unit,
) {
    var tools by rememberSaveable { mutableStateOf(false) }
    var managePacks by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current
    val gridPack = rememberLazyGridState()
    val gridMaterial = rememberLazyGridState()
    val packSearch = rememberWorkbenchSearch()
    val materialSearch = rememberWorkbenchSearch()
    val mode = state.themeMode
    val busy = state.themeOperationRunning || state.rebaseConfirmationRequired
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val action = workbenchAction(state)

    LaunchedEffect(tools) { if (tools) onToolsVisible() }
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it) } }
    LaunchedEffect(state.diagnosticMessage) { state.diagnosticMessage?.let { snackbar.showSnackbar(it) } }
    BackHandler(enabled = tools && !busy) { tools = false }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                WorkspaceHeader(tools, { tools = false }, { focusManager.clearFocus(); tools = true })
                if (!tools) {
                    ModeSelector(mode, enabled = !busy && !state.loading) { next ->
                        if (next != mode) {
                            focusManager.clearFocus()
                            onThemeMode(next)
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (!tools && !imeVisible && action != null) {
                WorkbenchActionBar(action) {
                    when (action.kind) {
                        WorkbenchActionKind.GENERATE -> onMonetPreview()
                        WorkbenchActionKind.CHECK_ROOT -> onCheckRoot()
                        WorkbenchActionKind.APPLY -> onApplyTheme()
                    }
                }
            }
        },
    ) { padding ->
        val content = Modifier.padding(padding).consumeWindowInsets(padding).fillMaxSize()
        if (tools) {
            SystemToolsScreen(
                modifier = content,
                state = state,
                check = onCheckRoot,
                restore = onRestoreTheme,
                refresh = onRefreshCache,
                restart = onForceRestart,
                diagnose = onCheckHyperOs,
                export = onExportReport,
                exportRoutes = onExportRouteReport,
                exportMaterial = onExportMaterialReport,
                setAutoAdapt = onAutoAdaptEnabled,
                exportAutoAdapt = onExportAutoAdaptReport,
                rebuildCatalog = onRebuildCatalog,
            )
        } else {
            key(mode) {
                IconWorkbench(
                    modifier = content,
                    state = state,
                    gridState = if (mode == ThemeMode.ICON_PACK) gridPack else gridMaterial,
                    search = if (mode == ThemeMode.ICON_PACK) packSearch else materialSearch,
                    importPack = onSelect,
                    manage = { managePacks = true },
                    openCatalogSettings = { managePacks = false; tools = true },
                    openPicker = onOpenPicker,
                    setOverride = onMaterialOverride,
                    setMaterialStyle = onMaterialStyle,
                    setIconPackStyle = onIconPackStyle,
                )
            }
        }
    }

    if (!tools && managePacks) {
        IconPackManagementSheet(
            state = state,
            setActive = { onSetActivePack(it); managePacks = false },
            importPack = { managePacks = false; onSelect() },
            openCatalogSettings = { managePacks = false; tools = true },
            delete = onDeletePack,
            dismiss = { managePacks = false },
        )
    }
    if (!tools) state.iconPickerApp?.let { app ->
        IconPickerSheet(
            state, app, onPickerPack, onSearchIcons, onChooseIcon,
            restore = { onRestoreAutomatic(app.packageName); onClosePicker() },
            dismiss = onClosePicker,
        )
    }
    if (state.themeOperationRunning) ProcessingDialog()
    if (state.rebaseConfirmationRequired) {
        AlertDialog(
            onDismissRequest = onDismissRebase,
            title = { Text("检测到图标主题已更换") },
            text = { Text("当前图标主题可能已通过系统主题商店或其他工具更换。继续后，本应用会把当前主题作为新的基础主题，并只在其上替换所选图标。以后“恢复主题”将恢复到当前这套主题。") },
            confirmButton = { TextButton(onConfirmRebase) { Text("以当前主题为基础并应用") } },
            dismissButton = { TextButton(onDismissRebase) { Text("取消") } },
        )
    }
}

@Composable
internal fun WorkspaceHeader(settings: Boolean, onBack: () -> Unit, onSettings: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (settings) 4.dp else 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (settings) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回工作台") }
        Text(
            if (settings) "设置" else "HyperIcon",
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (!settings) IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "设置") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeSelector(mode: ThemeMode, enabled: Boolean, onMode: (ThemeMode) -> Unit) {
    // The Material3 row only equalizes widths. Fix the row height to the tallest label and let both
    // segments fill it, so a wrapped label at large font scales cannot leave the tabs uneven.
    SingleChoiceSegmentedButtonRow(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 16.dp, vertical = 3.dp)
    ) {
        ThemeMode.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = mode == option,
                onClick = { onMode(option) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size, WorkbenchControlShape),
                modifier = Modifier.fillMaxHeight().heightIn(min = 48.dp),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    activeBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    inactiveContainerColor = MaterialTheme.colorScheme.surface,
                    inactiveBorderColor = MaterialTheme.colorScheme.outlineVariant,
                ),
            ) {
                Text(if (option == ThemeMode.ICON_PACK) "图标包" else "Material You", textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun WorkbenchActionBar(action: WorkbenchAction, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                action.unavailableReason?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = onClick,
                    enabled = action.unavailableReason == null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = WorkbenchControlShape,
                ) {
                    Text(action.label, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun ProcessingDialog() {
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)) {
        Surface(shape = MaterialTheme.shapes.medium) {
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                Text("正在处理主题…", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
