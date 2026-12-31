package com.wikiglobal.iconconverter.hyperos

import java.io.File
import java.time.Instant

// Non-null only when the original value was verified as 0. Old sessions own no setting.
enum class StockModeChange { APPLYING, ACTIVE, RESTORING }

data class ThemeSession(
    val backup: File,
    val original: ThemeFileMetadata,
    val lastInstalledSha256: String? = null,
    val paletteHash: String? = null,
    val hyperOsVersion: String = "UNKNOWN",
    val launcherVersion: String = "UNKNOWN",
    val originallyAbsent: Boolean = false,
    val stockModeChange: StockModeChange? = null
)
sealed class ThemeOwnershipState {
    data object Unmanaged : ThemeOwnershipState()
    data object ManagedOriginal : ThemeOwnershipState()
    data object ManagedInstalled : ThemeOwnershipState()
    data object ExternalChanged : ThemeOwnershipState()
}
interface ThemeSessionStore { fun load(): ThemeSession?; fun save(session: ThemeSession); fun clear() }
class FileThemeSessionStore(private val file: File) : ThemeSessionStore {
    override fun load(): ThemeSession? = runCatching {
        val values = file.readLines().mapNotNull { line -> line.substringBefore('=').takeIf { '=' in line }?.let { it to line.substringAfter('=') } }.toMap()
        val backup = File(values.getValue("backup")); val original = ThemeFileMetadata(values.getValue("sha"), values.getValue("size").toLong(), values.getValue("uid").toInt(), values.getValue("gid").toInt(), values.getValue("mode"), values.getValue("context"))
        ThemeSession(backup, original, values["installed"].orEmpty().ifBlank { null }, values["palette"].orEmpty().ifBlank { null }, values["hyperOsVersion"] ?: "UNKNOWN", values["launcherVersion"] ?: "UNKNOWN", values["originallyAbsent"] == "true",
            values["stockModeChange"]?.takeIf { it.isNotEmpty() }?.let(StockModeChange::valueOf))
    }.getOrNull()
    override fun save(session: ThemeSession) { file.parentFile?.mkdirs()
        val temp = File(file.absolutePath + ".tmp")
        temp.outputStream().use { output ->
            output.write("stockModeChange=${session.stockModeChange?.name.orEmpty()}\noriginallyAbsent=${session.originallyAbsent}\nbackup=${session.backup.absolutePath}\nsha=${session.original.sha256}\nsize=${session.original.size}\nuid=${session.original.uid}\ngid=${session.original.gid}\nmode=${session.original.mode}\ncontext=${session.original.selinuxContext}\ninstalled=${session.lastInstalledSha256.orEmpty()}\npalette=${session.paletteHash.orEmpty()}\nhyperOsVersion=${session.hyperOsVersion}\nlauncherVersion=${session.launcherVersion}\n".toByteArray())
            output.fd.sync()
        }
        java.nio.file.Files.move(temp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
    override fun clear() { if (file.exists()) file.delete() }
}

enum class RollbackOutcome { RESTORED, UNKNOWN }
class ThemeRollbackException(val outcome: RollbackOutcome, message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

class ThemeBackupManager(private val filesDir: File, private val root: ThemeRootExecutor, private val store: ThemeSessionStore,
    private val invalidateApplied: () -> Unit = {}
) {
    fun currentSession(): ThemeSession? = store.load()
    fun ownershipState(): ThemeOwnershipState {
        val session = store.load() ?: return ThemeOwnershipState.Unmanaged
        val current = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        if (session.originallyAbsent) return when {
            current == null && session.lastInstalledSha256 == null && root.overlayAbsent() -> ThemeOwnershipState.ManagedOriginal
            current != null && current.sha256 == session.lastInstalledSha256 -> ThemeOwnershipState.ManagedInstalled
            else -> ThemeOwnershipState.ExternalChanged
        }
        if (current == null) return ThemeOwnershipState.ExternalChanged
        return when (current.sha256) {
            session.original.sha256 -> ThemeOwnershipState.ManagedOriginal
            session.lastInstalledSha256 -> ThemeOwnershipState.ManagedInstalled
            else -> ThemeOwnershipState.ExternalChanged
        }
    }

    fun ensureOriginalBackup(hyperOsVersion: String, launcherVersion: String): Result<ThemeSession> = runCatching {
        store.load()?.let { return@runCatching it }
        createBaseline(hyperOsVersion, launcherVersion)
    }

    private fun createBaseline(hyperOsVersion: String, launcherVersion: String): ThemeSession {
        val active = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        val absent = active == null && root.overlayAbsent()
        val metadata = active ?: (if (absent) root.defaultOverlayMetadata() else null)
            ?: error("无法安全读取活动图标或系统默认图标，未更改主题")
        val source = if (absent) SuThemeRootExecutor.DEFAULT_ICONS else SuThemeRootExecutor.ACTIVE_ICONS
        val directory = File(filesDir, "backups/${Instant.now().toEpochMilli()}-${System.nanoTime()}").also { it.mkdirs() }; val backup = File(directory, "icons")
        check(root.copySystemFileTo(source, backup).success) { "Theme backup copy failed" }
        check(HyperOs3ThemePatcher.sha256(backup) == metadata.sha256) { "Backup SHA mismatch" }
        if (absent) {
            check(HyperOs3ThemePatcher.validatePatchedArchive(backup, emptySet())) { "系统默认图标归档无效" }
        }
        File(directory, "metadata.json").writeText("{\n  \"sha256\": \"${metadata.sha256}\",\n  \"size\": ${metadata.size},\n  \"uid\": ${metadata.uid},\n  \"gid\": ${metadata.gid},\n  \"mode\": \"${metadata.mode}\",\n  \"selinuxContext\": \"${metadata.selinuxContext}\",\n  \"timestamp\": \"${Instant.now()}\",\n  \"hyperOsVersion\": \"$hyperOsVersion\",\n  \"launcherVersion\": \"$launcherVersion\"\n}\n")
        return ThemeSession(backup, metadata, hyperOsVersion = hyperOsVersion,
            launcherVersion = launcherVersion, originallyAbsent = absent).also(store::save)
    }

    /** Explicit foreground-only baseline transfer. */
    fun rebaseToCurrentTheme(hyperOsVersion: String, launcherVersion: String): Result<ThemeSession> =
        runCatching { createBaseline(hyperOsVersion, launcherVersion) }

    /** Explicit UI apply only. Background recoloring must never acquire a global setting. */
    fun applyAndRestart(patched: File, iconPack: String, mode: String, paletteHash: String?): Pair<ThemeSession, Boolean> {
        val before = store.load() ?: ensureOriginalBackup("UNKNOWN", "UNKNOWN").getOrThrow()
        val acquire = before.originallyAbsent && before.stockModeChange == null && root.iconMode() == IconMode.STOCK
        val result = install(patched, iconPack, mode, paletteHash, foreground = true)
        var installed = result.getOrThrow()
        if (acquire) {
            val pending = installed.copy(stockModeChange = StockModeChange.APPLYING)
            try {
                store.save(pending)
                check(root.changeIconMode(true, requireNotNull(installed.lastInstalledSha256))) { "系统图标状态写入未通过校验" }
                installed = pending.copy(stockModeChange = StockModeChange.ACTIVE)
                store.save(installed)
            } catch (failure: Exception) {
                abortApply(failure)
            }
        }
        val restarted = ThemeApplyCompletion.restartAfterSuccess(root, result)
        if (installed.stockModeChange != null && (!restarted || root.iconMode() != IconMode.CUSTOM)) {
            abortApply(IllegalStateException("桌面重启或图标状态校验失败"))
        }
        return installed to restarted
    }

    private fun abortApply(failure: Exception): Nothing {
        invalidateApplied()
        val rollback = restore()
        if (rollback.isFailure) throw ThemeRollbackException(RollbackOutcome.UNKNOWN,
            "${failure.message}，回退未确认：${rollback.exceptionOrNull()?.message}", failure)
        throw ThemeRollbackException(RollbackOutcome.RESTORED, "${failure.message}，已恢复原主题和图标状态", failure)
    }

    private fun releaseStockMode(session: ThemeSession, sha: String) {
        val phase = session.stockModeChange ?: return
        val current = root.iconMode()
        if (phase != StockModeChange.ACTIVE && current == IconMode.STOCK) return
        check(current == IconMode.CUSTOM) { "系统图标状态已变化或无法读取，已停止恢复" }
        store.save(session.copy(stockModeChange = StockModeChange.RESTORING))
        check(root.changeIconMode(false, sha) && root.iconMode() == IconMode.STOCK) { "无法确认原图标状态已恢复" }
    }

    fun install(patched: File, iconPack: String, mode: String, paletteHash: String?, hyperOsVersion: String = "UNKNOWN", launcherVersion: String = "UNKNOWN", foreground: Boolean = false): Result<ThemeSession> = runCatching {
        val session = store.load() ?: ensureOriginalBackup(hyperOsVersion, launcherVersion).getOrThrow()
        if (session.stockModeChange != null) {
            check(session.stockModeChange == StockModeChange.ACTIVE && root.iconMode() == IconMode.CUSTOM) {
                "系统图标状态已变化或操作未完成，请检查后恢复主题"
            }
        }
        check(ownershipState() !is ThemeOwnershipState.ExternalChanged) {
            "当前系统主题已在本工具之外发生变化。为避免覆盖新主题，已停止应用。"
        }
        check(HyperOs3ThemePatcher.sha256(session.backup) == session.original.sha256) { "主题备份已损坏" }
        check(HyperOs3ThemePatcher.validatePatchedArchive(patched, emptySet())) { "Patched archive is invalid" }
        val patchedSha = HyperOs3ThemePatcher.sha256(patched)
        val result = if (session.originallyAbsent && session.lastInstalledSha256 == null)
            root.createOverlay(patched, session.original)
        else root.atomicInstall(patched, SuThemeRootExecutor.ACTIVE_ICONS, session.original)
        // The system's inspected postcondition is authoritative. A recoverable root
        // warning (notably restorecon's exit code) cannot override five exact matches.
        val installed = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        val diff = ThemeMetadataVerifier.compare(patchedSha, session.original, installed)
        if (diff.allMatch && (result.success || result.targetMayHaveChanged || !session.originallyAbsent)) return@runCatching session.copy(lastInstalledSha256 = patchedSha, paletteHash = paletteHash).also(store::save)
        if (!foreground && session.stockModeChange != null && (result.success || result.targetMayHaveChanged)) {
            // Leave recovery to explicit foreground restore. Never write Settings from a worker.
            if (installed?.sha256 == patchedSha) store.save(session.copy(lastInstalledSha256 = patchedSha))
            invalidateApplied()
            throw ThemeRollbackException(RollbackOutcome.UNKNOWN, "后台更新校验失败，请在设置中检查并恢复主题")
        }
        if (result.success || result.targetMayHaveChanged) rollbackAfterInstallFailure(session, diff.copy(expected = diff.expected.copy(sha256 = patchedSha)), result.failure)
        error("${result.failure?.name ?: "ROOT_INSTALL_FAIL"}: ${result.message}")
    }

    /** Performs exactly one restore attempt; atomicInstall itself never recurses into rollback. */
    private fun rollbackAfterInstallFailure(session: ThemeSession, diff: ThemeMetadataDiff, rootFailure: RootOperationFailure? = null): Nothing {
        // The previous install is no longer trustworthy, even if rollback itself fails.
        invalidateApplied()
        try {
            rollbackOriginal(session, diff, rootFailure)
        } catch (failure: ThemeRollbackException) {
            throw failure
        } catch (failure: Exception) {
            throw ThemeRollbackException(RollbackOutcome.UNKNOWN, "ROLLBACK_FAILED: ${failure.message}", failure)
        }
    }

    private fun rollbackOriginal(session: ThemeSession, diff: ThemeMetadataDiff, rootFailure: RootOperationFailure?): Nothing {
        if (session.originallyAbsent) {
            if (session.stockModeChange != null) {
                check(root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)?.sha256 == diff.expected.sha256)
                val failed = session.copy(lastInstalledSha256 = diff.expected.sha256)
                store.save(failed)
                releaseStockMode(failed, diff.expected.sha256)
            }
            check(root.removeOverlay(diff.expected.sha256)) { "无法确认默认主题已恢复" }
            store.clear()
            throw ThemeRollbackException(RollbackOutcome.RESTORED, "ROLLBACK_SUCCEEDED: 已恢复系统默认图标")
        }
        val rollback = root.atomicInstall(session.backup, SuThemeRootExecutor.ACTIVE_ICONS, session.original)
        val restored = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        val restoredDiff = ThemeMetadataVerifier.compare(session.original.sha256, session.original, restored)
        if (!restoredDiff.allMatch) {
            throw ThemeRollbackException(RollbackOutcome.UNKNOWN, "ROLLBACK_FAILED:\nrootFailure=${rollback.failure ?: rootFailure}\n${ThemeMetadataVerifier.diagnostic(restoredDiff)}")
        }
        val installDetail = rootFailure?.let { "installRootFailure=$it\n" }.orEmpty()
        val status = if (rollback.success) "ROLLBACK_SUCCEEDED" else "ROLLBACK_SUCCEEDED_WITH_OPERATION_WARNING"
        val rollbackDetail = if (rollback.success) "" else "rootFailure=${rollback.failure}\n"
        store.save(session.copy(lastInstalledSha256 = null, paletteHash = null))
        throw ThemeRollbackException(RollbackOutcome.RESTORED, "$status:\n$installDetail$rollbackDetail${ThemeMetadataVerifier.diagnostic(diff)}")
    }
    fun restore(): Result<Unit> = runCatching {
        val session = store.load() ?: error("No managed backup")
        val current = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS) ?: error("Cannot inspect current theme")
        check(current.sha256 == session.lastInstalledSha256) { "系统图标主题已在本工具之外发生变化。为避免覆盖当前主题，自动恢复已停止。" }
        if (session.originallyAbsent) {
            releaseStockMode(session, current.sha256)
            check(root.removeOverlay(current.sha256)) { "主题已变化，未移除图标覆盖" }
            store.clear()
            return@runCatching
        }
        check(HyperOs3ThemePatcher.sha256(session.backup) == session.original.sha256) { "主题备份已损坏" }
        root.atomicInstall(session.backup, SuThemeRootExecutor.ACTIVE_ICONS, session.original)
        val restored = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        check(ThemeMetadataVerifier.compare(session.original.sha256, session.original, restored).allMatch) { "Restore verification failed" }
        store.clear()
    }
}
