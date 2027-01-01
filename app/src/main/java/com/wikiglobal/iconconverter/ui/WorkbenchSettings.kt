package com.wikiglobal.iconconverter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private enum class MaintenanceConfirmation { REBUILD, RESTORE, RESTART }

@Composable
internal fun SystemToolsScreen(
    modifier: Modifier,
    state: ConverterUiState,
    check: () -> Unit,
    restore: () -> Unit,
    refresh: () -> Unit,
    restart: () -> Unit,
    diagnose: () -> Unit,
    export: () -> Unit,
    exportRoutes: () -> Unit,
    exportMaterial: () -> Unit,
    setAutoAdapt: (Boolean) -> Unit,
    exportAutoAdapt: () -> Unit,
    rebuildCatalog: () -> Unit,
) {
    var confirm by rememberSaveable { mutableStateOf<MaintenanceConfirmation?>(null) }
    val canUseRootActions = state.rootAvailable && !state.themeOperationRunning
    val canRebuild = !state.loading && !state.themeOperationRunning
    val lastApply = state.lastApplySummary?.let { summary ->
        summary.patchVerified && summary.archiveInstallVerified &&
            summary.unroutedComponents == 0 && summary.entryConflicts == 0 &&
            summary.launcherRefreshStatus == LauncherRefreshStatus.SUCCESS
    }

    LazyColumn(
        modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        if (state.catalogDamaged) item(key = "catalog_warning") {
            Column {
                WorkbenchNotice(
                    "图标包目录需要检查",
                    "可从本地 APK 重建缺失或异常的目录，原文件和手动映射会保留。",
                    error = true,
                ) {
                    TextButton({ confirm = MaintenanceConfirmation.REBUILD }, enabled = canRebuild) { Text("重建图标包目录") }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
        item(key = "appearance") {
            SettingsGroup("界面外观") { AppearanceControls() }
        }
        item(key = "automatic") {
            SettingsGroup("自动适配") {
                ListItem(
                    headlineContent = { Text("新应用分析 · 试运行") },
                    supportingContent = { Text("仅分析安装和更新事件，不修改系统主题。") },
                    trailingContent = { Switch(state.autoAdaptEnabled, setAutoAdapt, modifier = Modifier.semantics {
                        contentDescription = "自动适配试运行"
                    }) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
                if (state.autoAdaptEnabled) {
                    SettingsDivider()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        SecondaryText(if (state.pendingCount > 0) "已检测到 ${state.pendingCount} 个待分析事件" else "暂无待分析事件")
                        SecondaryText("系统可能限制事件送达，回到前台时会补查。")
                    }
                }
                SettingsDivider()
                with(state.autoAdaptSummary) {
                    val report = if (timestamp > 0) "已分析 $packageCount 个应用 · 匹配 $matchedCount 个组件 · 阻止 $blockedCount 个应用；未应用到桌面。"
                        else "尚无分析报告"
                    SettingsAction("导出自动适配报告", report, timestamp > 0, exportAutoAdapt)
                }
            }
        }
        item(key = "maintenance") {
            SettingsGroup("主题维护") {
                SettingsAction(
                    "检查 Root",
                    if (state.rootAvailable) "Root 已授权" else "尚未确认 Root 权限",
                    !state.themeOperationRunning,
                    check,
                )
                lastApply?.let {
                    SettingsDivider()
                    Text(
                        if (it) "最近一次主题应用成功" else "最近一次应用存在异常",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (it) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    )
                }
                SettingsDivider()
                SettingsAction("恢复主题", "恢复应用前的主题并重启桌面", canUseRootActions) { confirm = MaintenanceConfirmation.RESTORE }
                SettingsDivider()
                SettingsAction("刷新图标缓存", "让桌面重新读取图标", canUseRootActions, refresh)
                SettingsDivider()
                SettingsAction("重启桌面", "重启系统桌面进程", canUseRootActions) { confirm = MaintenanceConfirmation.RESTART }
            }
        }
        item(key = "diagnostics") {
            SettingsGroup("诊断与导出") {
                SettingsAction(
                    "兼容性检查",
                    if (state.diagnosticRunning) "正在检查当前 HyperOS 主题环境…" else "检查当前 HyperOS 主题环境",
                    !state.diagnosticRunning,
                    diagnose,
                )
                SettingsDivider()
                SettingsAction("导出诊断报告", "保留环境和主题技术信息", state.diagnosticReport != null, export)
                SettingsDivider()
                SettingsAction("导出最近应用路由", "记录最近一次图标替换路径", state.lastApplyRoutes.isNotEmpty(), exportRoutes)
                SettingsDivider()
                SettingsAction("导出 Material You 来源报告", "记录各应用使用的单色图标来源", state.monet.diagnostics.isNotEmpty(), exportMaterial)
            }
        }
        if (state.packIssues.isNotEmpty()) item(key = "pack_issues") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("图标包文件状态", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                state.packIssues.forEach { SecondaryText(it) }
            }
        }
    }

    val confirmation = confirm ?: return
    val close = { confirm = null }
    when (confirmation) {
        MaintenanceConfirmation.REBUILD -> SettingsConfirmation(
            "重建图标包目录？",
            "如有原目录会先备份，再扫描应用内的 APK。同包名优先使用最新有效文件。若没有有效文件，将建立空目录供重新导入。原文件、手动映射和当前选择都会保留。",
            "备份并重建", canRebuild, close, rebuildCatalog,
        )
        MaintenanceConfirmation.RESTORE -> SettingsConfirmation(
            "恢复主题？", "恢复应用前的图标主题。需要时系统桌面会重新启动。",
            "恢复主题", canUseRootActions, close, restore,
        )
        MaintenanceConfirmation.RESTART -> SettingsConfirmation(
            "重启桌面？", "将重启系统桌面进程，桌面可能会暂时离开当前画面。",
            "重启桌面", canUseRootActions, close, restart,
        )
    }
}

@Composable
private fun SettingsConfirmation(
    title: String,
    detail: String,
    actionLabel: String,
    enabled: Boolean,
    close: () -> Unit,
    action: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = { Text(detail) },
        confirmButton = { TextButton({ close(); action() }, enabled = enabled) { Text(actionLabel) } },
        dismissButton = { TextButton(close) { Text("取消") } },
    )
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            Modifier.padding(start = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = WorkbenchControlShape,
            color = if (monetUI) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface,
        ) {
            Column(content = content)
        }
    }
}

@Composable
internal fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun SettingsAction(title: String, detail: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ListItem(
        headlineContent = {
            Text(title, color = if (enabled) colors.onSurface else colors.onSurfaceVariant)
        },
        supportingContent = { SecondaryText(detail) },
        modifier = Modifier.heightIn(min = 48.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        trailingContent = if (enabled) {
            { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant) }
        } else null,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
