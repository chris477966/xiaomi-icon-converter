package com.wikiglobal.iconconverter.ui

import com.wikiglobal.iconconverter.model.IconAssignmentType
import com.wikiglobal.iconconverter.model.IconMatch
import com.wikiglobal.iconconverter.model.MatchStatus

internal enum class WorkbenchActionKind { GENERATE, CHECK_ROOT, APPLY }

internal data class WorkbenchAction(
    val kind: WorkbenchActionKind,
    val label: String,
    val unavailableReason: String? = null,
)

internal fun workbenchAction(state: ConverterUiState): WorkbenchAction? {
    val isPack = state.themeMode == ThemeMode.ICON_PACK
    if (isPack && state.iconPack == null) return null
    val busy = when {
        state.themeOperationRunning -> "正在处理主题"
        state.rebaseConfirmationRequired -> "请先确认当前主题"
        state.loading -> "正在加载预览"
        else -> null
    }
    if (!isPack && state.monet.generated.isEmpty()) {
        return WorkbenchAction(
            WorkbenchActionKind.GENERATE, "生成预览",
            busy ?: if (state.matches.isEmpty()) "没有可预览的应用" else null,
        )
    }
    // Keep the established apply gate. UI-only blocking prevents interaction while state is loaded
    // or a confirmation/operation is in progress, but never admits previously disallowed input.
    val unavailable = busy ?: when {
        isPack && state.iconPack?.diagnostics?.resourceIndexFailed == true -> "图标资源索引失败"
        isPack && state.iconPack?.entries.isNullOrEmpty() -> "当前图标包没有可用资源"
        isPack && state.matchedCount == 0 -> "没有可应用的匹配图标"
        else -> null
    }
    return if (state.rootAvailable) WorkbenchAction(WorkbenchActionKind.APPLY, "应用并重启桌面", unavailable)
    else WorkbenchAction(WorkbenchActionKind.CHECK_ROOT, "检查 Root 并继续", unavailable)
}

internal enum class PackPreviewStatus(val label: String, val accented: Boolean = false) {
    MANUAL("手动选择", true),
    AUTOMATIC("自动匹配"),
    MISSING_SOURCE("资源不可用"),
    CONFLICT("匹配冲突"),
    ORIGINAL("未匹配"),
}

internal fun packPreviewStatus(match: IconMatch, targetAvailable: Boolean): PackPreviewStatus = when {
    match.status == MatchStatus.CONFLICT -> PackPreviewStatus.CONFLICT
    match.assignmentType == IconAssignmentType.MANUAL && targetAvailable -> PackPreviewStatus.MANUAL
    match.assignmentType == IconAssignmentType.MANUAL -> PackPreviewStatus.MISSING_SOURCE
    targetAvailable -> PackPreviewStatus.AUTOMATIC
    match.drawableName != null -> PackPreviewStatus.MISSING_SOURCE
    else -> PackPreviewStatus.ORIGINAL
}

/** Quiet Workbench grid policy: 4 columns at regular width, 3 on narrow screens, fewer at large fonts. */
internal fun workbenchColumns(widthDp: Int, fontScale: Float): Int = when {
    fontScale >= 1.5f -> if (widthDp >= 360) 3 else 2
    widthDp >= 360 -> 4
    else -> 3
}

internal fun List<IconMatch>.filterWorkbenchApps(query: String): List<IconMatch> {
    val term = query.trim()
    if (term.isEmpty()) return this
    return filter { match ->
        val app = match.app
        app.label.contains(term, ignoreCase = true) || app.packageName.contains(term, ignoreCase = true)
    }
}
