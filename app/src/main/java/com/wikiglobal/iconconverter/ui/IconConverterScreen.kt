package com.wikiglobal.iconconverter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wikiglobal.iconconverter.R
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
    onDismissRootPrompt: () -> Unit,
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
    val showActionBar = !tools && !imeVisible && action != null

    LaunchedEffect(tools) { if (tools) onToolsVisible() }
    LaunchedEffect(state.message) { state.message?.let { snackbar.showSnackbar(it) } }
    LaunchedEffect(state.diagnosticMessage) { state.diagnosticMessage?.let { snackbar.showSnackbar(it) } }
    BackHandler(enabled = tools && !busy) { tools = false }

    // Insets are owned once per region: the top bar consumes status/cutout, the action bar consumes
    // the bottom system bar, and the scaffold itself adds no extra window insets.
    Scaffold(
        modifier = Modifier.fillMaxSize().imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            ) {
                WorkspaceHeader(tools, { tools = false }, { focusManager.clearFocus(); tools = true })
                if (!tools) {
                    ModeTabs(mode, enabled = !busy && !state.loading) { next ->
                        if (next != mode) {
                            focusManager.clearFocus()
                            onThemeMode(next)
                        }
                    }
                }
            }
        },
        snackbarHost = {
            // Horizontal safe area always applies; without a bottom bar the snackbar would otherwise
            // also sit under the system navigation area.
            val snackbarSides = if (showActionBar) WindowInsetsSides.Horizontal
            else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
            SnackbarHost(snackbar, modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(snackbarSides)))
        },
        bottomBar = {
            if (showActionBar && action != null) {
                WorkbenchActionBar(action) {
                    when (action.kind) {
                        WorkbenchActionKind.GENERATE -> onMonetPreview()
                        WorkbenchActionKind.CHECK_ROOT, WorkbenchActionKind.APPLY -> onApplyTheme()
                    }
                }
            }
        },
    ) { padding ->
        val contentInsets = WindowInsets.safeDrawing.only(
            if (showActionBar) WindowInsetsSides.Horizontal
            else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
        )
        val content = Modifier.padding(padding).consumeWindowInsets(padding)
            .windowInsetsPadding(contentInsets)
            .fillMaxSize()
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
            BoxWithConstraints(content) {
                val twoPane = maxWidth >= 600.dp && LocalDensity.current.fontScale < 1.5f
                key(mode) {
                    IconWorkbench(
                        modifier = Modifier.fillMaxSize(),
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
                        twoPane = twoPane,
                    )
                }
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
    if (state.rootPromptVisible) {
        AlertDialog(
            onDismissRequest = onDismissRootPrompt,
            title = { Text("需要 Root 权限") },
            text = { Text("应用图标主题需要 Root 权限。请在 KernelSU / Magisk 中授权本应用后重试。") },
            confirmButton = { TextButton(onDismissRootPrompt) { Text("知道了") } },
        )
    }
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
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = if (settings) 4.dp else 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (settings) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回工作台") }
        if (!settings) Icon(
            painterResource(R.drawable.ic_launcher),
            contentDescription = null,
            modifier = Modifier.padding(end = 8.dp).size(28.dp).clip(RoundedCornerShape(8.dp)),
            tint = Color.Unspecified,
        )
        Text(
            if (settings) "设置" else "HyperIcon",
            Modifier.weight(1f).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp, lineHeight = 26.sp),
            fontWeight = FontWeight.SemiBold,
        )
        if (!settings) IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Default.Settings, "设置")
        }
    }
}

@Composable
private fun ModeTabs(mode: ThemeMode, enabled: Boolean, onMode: (ThemeMode) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val monet = monetUI
    Row(
        Modifier.fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ThemeMode.entries.forEach { option ->
            val selected = mode == option
            val container by animateColorAsState(
                targetValue = if (selected && monet) colors.secondaryContainer else Color.Transparent,
                label = "modeTabContainer",
            )
            val content by animateColorAsState(
                targetValue = when {
                    !enabled -> colors.onSurface.copy(alpha = 0.38f)
                    selected && monet -> colors.onSecondaryContainer
                    selected -> colors.primary
                    else -> colors.onSurfaceVariant
                },
                label = "modeTabContent",
            )
            val indicator by animateFloatAsState(if (selected) 1f else 0f, label = "modeTabIndicator")
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                    .clip(WorkbenchControlShape)
                    .background(container)
                    .selectable(selected = selected, enabled = enabled, role = Role.Tab, onClick = { onMode(option) })
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(
                        if (option == ThemeMode.ICON_PACK) "图标包" else "Material You",
                        color = content,
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    if (!monet) {
                        Spacer(Modifier.height(3.dp))
                        Box(
                            Modifier.width(20.dp * indicator).height(3.dp)
                                .clip(CircleShape).background(colors.primary)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkbenchActionBar(action: WorkbenchAction, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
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
