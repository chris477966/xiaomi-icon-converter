package com.wikiglobal.iconconverter.ui

import com.wikiglobal.iconconverter.model.IconAssignmentType
import com.wikiglobal.iconconverter.model.IconMatch
import com.wikiglobal.iconconverter.hyperos.MaterialSourceOverride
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
    // User-facing purpose label; Root check/confirmation still happens before any privileged write.
    return if (state.rootAvailable) WorkbenchAction(WorkbenchActionKind.APPLY, "应用到桌面", unavailable)
    else WorkbenchAction(WorkbenchActionKind.CHECK_ROOT, "应用到桌面", unavailable)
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

internal fun List<IconMatch>.filterWorkbenchApps(query: String): List<IconMatch> =
    filterWorkbenchApps(query, unmatchedOnly = false) { true }

/** DS-03: one aggregate count per mode = components without a converted icon (KEEP is a manual choice, not a miss). */
internal fun packUnmatchedCount(matches: List<IconMatch>, targetKeys: Set<String>): Int =
    matches.count { componentPreviewKey(it.app.packageName, it.app.launcherActivity) !in targetKeys }

internal fun materialUnmatchedCount(
    matches: List<IconMatch>,
    generatedKeys: Set<String>,
    overrides: Map<String, MaterialSourceOverride>,
): Int = matches.count { match ->
    val key = componentPreviewKey(match.app.packageName, match.app.launcherActivity)
    key !in generatedKeys && overrides[key] != MaterialSourceOverride.KEEP
}

internal fun materialUnmatchedReason(generated: Boolean, override: MaterialSourceOverride, available: Boolean): String = when {
    override == MaterialSourceOverride.KEEP -> "手动选择原图"
    override != MaterialSourceOverride.AUTO -> "手动来源"
    generated -> "已生成"
    !available -> "资源不可用"
    else -> "未匹配"
}

/** Keyword search and the unified "未匹配 N" filter combine without changing the aggregate totals. */
internal fun List<IconMatch>.filterWorkbenchApps(
    query: String,
    unmatchedOnly: Boolean,
    isUnmatched: (IconMatch) -> Boolean,
): List<IconMatch> {
    val term = query.trim()
    if (term.isEmpty() && !unmatchedOnly) return this
    return filter { match ->
        val app = match.app
        val matchesQuery = term.isEmpty() || app.label.contains(term, ignoreCase = true) || app.packageName.contains(term, ignoreCase = true)
        matchesQuery && (!unmatchedOnly || isUnmatched(match))
    }
}
