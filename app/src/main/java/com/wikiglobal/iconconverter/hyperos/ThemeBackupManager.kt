package com.wikiglobal.iconconverter.hyperos

import java.io.File
import java.time.Instant

data class ThemeSession(
    val backup: File,
    val original: ThemeFileMetadata,
    val lastInstalledSha256: String? = null,
    val paletteHash: String? = null,
    val hyperOsVersion: String = "UNKNOWN",
    val launcherVersion: String = "UNKNOWN",
    val originallyAbsent: Boolean = false,
    val pendingSha: String? = null,
    val restoring: Boolean = false,
    val transactionId: String? = null
)
sealed class ThemeOwnershipState {
    data object Unmanaged : ThemeOwnershipState()
    data object ManagedOriginal : ThemeOwnershipState()
    data object ManagedInstalled : ThemeOwnershipState()
    data object ExternalChanged : ThemeOwnershipState()
}
interface ThemeSessionStore {
    fun damaged(): Boolean = false
    fun load(): ThemeSession?
    fun save(session: ThemeSession)
    fun clear()
}
class FileThemeSessionStore(private val file: File) : ThemeSessionStore {
    override fun damaged() = !java.nio.file.Files.notExists(file.toPath()) && load() == null
    override fun load(): ThemeSession? = runCatching {
        val raw = file.readText()
        if (raw.startsWith("checksum=")) {
            val body = raw.substringAfter('\n')
            check(raw.substringBefore('\n') == "checksum=" + HyperOs3ThemePatcher.sha256(body.toByteArray()))
        } else check(!raw.contains("transactionId="))
        // A different candidate may own a system setting this branch cannot restore.
        check(raw.lineSequence().none { it.startsWith("stockModeChange=") && it.substringAfter('=').isNotBlank() })
        val values = raw.lines().mapNotNull { line -> line.substringBefore('=').takeIf { '=' in line }?.let { it to line.substringAfter('=') } }.toMap()
        val backup = File(values.getValue("backup")); val original = ThemeFileMetadata(values.getValue("sha"), values.getValue("size").toLong(), values.getValue("uid").toInt(), values.getValue("gid").toInt(), values.getValue("mode"), values.getValue("context"))
        ThemeSession(backup, original, values["installed"].orEmpty().ifBlank { null }, values["palette"].orEmpty().ifBlank { null }, values["hyperOsVersion"] ?: "UNKNOWN", values["launcherVersion"] ?: "UNKNOWN", values.getValue("originallyAbsent").toBooleanStrict(),
            values["pendingSha"]?.ifBlank { null }, values["restoring"] == "true", values["transactionId"]?.ifBlank { null })
    }.getOrNull()
    override fun save(session: ThemeSession) {
        file.parentFile?.mkdirs()
        val body = "transactionId=${session.transactionId.orEmpty()}\npendingSha=${session.pendingSha.orEmpty()}\nrestoring=${session.restoring}\noriginallyAbsent=${session.originallyAbsent}\nbackup=${session.backup.absolutePath}\nsha=${session.original.sha256}\nsize=${session.original.size}\nuid=${session.original.uid}\ngid=${session.original.gid}\nmode=${session.original.mode}\ncontext=${session.original.selinuxContext}\ninstalled=${session.lastInstalledSha256.orEmpty()}\npalette=${session.paletteHash.orEmpty()}\nhyperOsVersion=${session.hyperOsVersion}\nlauncherVersion=${session.launcherVersion}\n"
        val tmp = File.createTempFile("txn", ".tmp", file.parentFile)
        try {
            tmp.outputStream().use {
                it.write(("checksum=" + HyperOs3ThemePatcher.sha256(body.toByteArray()) + "\n" + body).toByteArray())
                it.fd.sync()
            }
            java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally { tmp.delete() }
    }
    override fun clear() { java.nio.file.Files.deleteIfExists(file.toPath()) }
}

enum class RollbackOutcome { RESTORED, UNKNOWN }
class ThemeRollbackException(val outcome: RollbackOutcome, message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

class ThemeBackupManager(private val filesDir: File, private val root: ThemeRootExecutor, private val store: ThemeSessionStore,
    private val invalidateApplied: () -> Unit = {}
) {
    fun currentSession(): ThemeSession? = store.load()
    fun recoveryNotice(): String? {
        if (store.damaged()) return "主题记录损坏或版本不兼容，已保留备份并停止写入"
        val session = store.load() ?: return null
        return if (session.transactionId != null) "上次主题操作中断，请手动恢复主题。若已外部换主题，请保留当前主题。" else null
    }

    fun ownershipState(): ThemeOwnershipState {
        if (store.damaged()) return ThemeOwnershipState.ExternalChanged
        val session = store.load() ?: return ThemeOwnershipState.Unmanaged
        if (session.transactionId != null) return ThemeOwnershipState.ExternalChanged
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
        check(recoveryNotice() == null) { recoveryNotice().orEmpty() }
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

    fun install(patched: File, iconPack: String, mode: String, paletteHash: String?, hyperOsVersion: String = "UNKNOWN", launcherVersion: String = "UNKNOWN"): Result<ThemeSession> = runCatching {
        val session = store.load() ?: ensureOriginalBackup(hyperOsVersion, launcherVersion).getOrThrow()
        check(ownershipState() !is ThemeOwnershipState.ExternalChanged) {
            "当前系统主题已在本工具之外发生变化。为避免覆盖新主题，已停止应用。"
        }
        check(HyperOs3ThemePatcher.sha256(session.backup) == session.original.sha256) { "主题备份已损坏" }
        check(HyperOs3ThemePatcher.validatePatchedArchive(patched, emptySet())) { "Patched archive is invalid" }
        val patchedSha = HyperOs3ThemePatcher.sha256(patched)
        val pending = session.copy(pendingSha = patchedSha, transactionId = java.util.UUID.randomUUID().toString())
        store.save(pending)
        val result = if (session.originallyAbsent && session.lastInstalledSha256 == null)
            root.createOverlay(patched, session.original)
        else root.replaceOwned(patched, session.original, session.lastInstalledSha256 ?: session.original.sha256)
        // A competing writer may publish byte-identical data before our guarded move.
        // A known pre-publication failure must revoke the pending digest even then.
        if (!result.success && !result.targetMayHaveChanged && result.failure in setOf(
                RootOperationFailure.COPY_FAIL, RootOperationFailure.STAGED_SHA_FAIL, RootOperationFailure.MV_FAIL
            )) {
            store.save(session)
            error("未写入主题，请检查当前图标是否已更换：${result.failure}")
        }
        // The system's inspected postcondition is authoritative. A recoverable root
        // warning (notably restorecon's exit code) cannot override five exact matches.
        val installed = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        val diff = ThemeMetadataVerifier.compare(patchedSha, session.original, installed)
        if (diff.allMatch && (result.success || result.targetMayHaveChanged || !session.originallyAbsent)) {
            val committed = session.copy(lastInstalledSha256 = patchedSha, paletteHash = paletteHash)
            try {
                store.save(committed)
            } catch (failure: Exception) {
                invalidateApplied()
                throw IllegalStateException("图标已写入，记录保存失败，请在设置中恢复主题", failure)
            }
            return@runCatching committed
        }
        if (installed?.sha256 == patchedSha && (result.success || result.targetMayHaveChanged)) rollbackAfterInstallFailure(session, diff.copy(expected = diff.expected.copy(sha256 = patchedSha)), result.failure)
        val unchanged = if (session.originallyAbsent && session.lastInstalledSha256 == null)
            root.overlayAbsent() else installed?.sha256 == (session.lastInstalledSha256 ?: session.original.sha256)
        if (unchanged) store.save(session)
        else {
            invalidateApplied()
            error("无法确认写入结果，请先检查系统主题，原始备份已保留")
        }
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
            check(root.removeOverlay(diff.expected.sha256)) { "无法确认默认主题已恢复" }
            store.clear()
            throw ThemeRollbackException(RollbackOutcome.RESTORED, "ROLLBACK_SUCCEEDED: 已恢复系统默认图标")
        }
        val rollback = root.replaceOwned(session.backup, session.original, diff.expected.sha256)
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
        val session = store.load() ?: error(recoveryNotice() ?: "没有可恢复的主题备份")
        val observed = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        if (session.transactionId != null) {
            val original = if (session.originallyAbsent) observed == null && root.overlayAbsent()
                else ThemeMetadataVerifier.compare(session.original.sha256, session.original, observed).allMatch
            if (original) {
                store.clear()
                return@runCatching
            }
        }
        val current = observed ?: error("无法核实当前主题，保留备份")
        check(current.sha256 == session.lastInstalledSha256 || current.sha256 == session.pendingSha) {
            "系统图标主题已在本工具之外发生变化。为避免覆盖当前主题，自动恢复已停止。"
        }
        check(HyperOs3ThemePatcher.sha256(session.backup) == session.original.sha256) { "主题备份已损坏" }
        store.save(session.copy(restoring = true, transactionId = java.util.UUID.randomUUID().toString()))
        if (session.originallyAbsent) {
            check(root.removeOverlay(current.sha256)) { "主题已变化，未移除图标覆盖" }
            store.clear()
            return@runCatching
        }
        root.replaceOwned(session.backup, session.original, current.sha256)
        val restored = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        check(ThemeMetadataVerifier.compare(session.original.sha256, session.original, restored).allMatch) { "Restore verification failed" }
        store.clear()
    }
}
