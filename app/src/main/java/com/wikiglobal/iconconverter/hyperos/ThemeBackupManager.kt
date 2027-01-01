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
    val pendingSha: String? = null,
    val restoring: Boolean = false,
    val transactionId: String? = null,
    val stockModeChange: StockModeChange? = null,
    val installedIdentity: String? = null,
    val pendingIdentity: String? = null,
    val legacy: Boolean = false,
    val pendingSize: Long? = null,
    val restoreIdentity: String? = null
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
        val values = raw.lines().mapNotNull { line -> line.substringBefore('=').takeIf { '=' in line }?.let { it to line.substringAfter('=') } }.toMap()
        check(values.size == raw.lineSequence().count { it.isNotEmpty() })
        val schema = values["schema"]
        check(schema == null || (schema == "1" && raw.startsWith("checksum=")))
        check(values["version"] == null)
        if (schema != null) {
            check(values.getValue("stockOriginal") == if (values.getValue("stockModeChange").isBlank()) "" else "0")
            values.getValue("restoring").toBooleanStrict()
        }
        val backup = File(values.getValue("backup")); val original = ThemeFileMetadata(values.getValue("sha"), values.getValue("size").toLong(), values.getValue("uid").toInt(), values.getValue("gid").toInt(), values.getValue("mode"), values.getValue("context"), values["originalIdentity"]?.ifBlank { null })
        ThemeSession(backup, original, values["installed"].orEmpty().ifBlank { null }, values["palette"].orEmpty().ifBlank { null }, values["hyperOsVersion"] ?: "UNKNOWN", values["launcherVersion"] ?: "UNKNOWN", values.getValue("originallyAbsent").toBooleanStrict(),
            values["pendingSha"]?.ifBlank { null }, values["restoring"] == "true", values["transactionId"]?.ifBlank { null },
            values["stockModeChange"]?.takeIf { it.isNotEmpty() }?.let(StockModeChange::valueOf),
            values["installedIdentity"]?.ifBlank { null }, values["pendingIdentity"]?.ifBlank { null }, schema == null || values["legacy"]?.toBooleanStrict() == true,
            values["pendingSize"]?.ifBlank { null }?.toLong(), values["restoreIdentity"]?.ifBlank { null })
    }.getOrNull()
    override fun save(session: ThemeSession) {
        file.parentFile?.mkdirs()
        val body = with(session) {
            listOf(
                "schema=1",
                "legacy=$legacy",
                "pendingSize=${pendingSize ?: ""}",
                "restoreIdentity=${restoreIdentity.orEmpty()}",
                "originalIdentity=${original.identity.orEmpty()}",
                "installedIdentity=${installedIdentity.orEmpty()}",
                "pendingIdentity=${pendingIdentity.orEmpty()}",
                "stockOriginal=${if (stockModeChange != null) "0" else ""}",
                "stockModeChange=${stockModeChange?.name.orEmpty()}",
                "transactionId=${transactionId.orEmpty()}",
                "pendingSha=${pendingSha.orEmpty()}",
                "restoring=$restoring",
                "originallyAbsent=$originallyAbsent",
                "backup=${backup.absolutePath}",
                "sha=${original.sha256}",
                "size=${original.size}",
                "uid=${original.uid}",
                "gid=${original.gid}",
                "mode=${original.mode}",
                "context=${original.selinuxContext}",
                "installed=${lastInstalledSha256.orEmpty()}",
                "palette=${paletteHash.orEmpty()}",
                "hyperOsVersion=$hyperOsVersion",
                "launcherVersion=$launcherVersion"
            ).joinToString("\n", postfix = "\n")
        }
        val tmp = File.createTempFile("txn", ".tmp", file.parentFile)
        try {
            tmp.outputStream().use {
                it.write(("checksum=" + HyperOs3ThemePatcher.sha256(body.toByteArray()) + "\n" + body).toByteArray())
                it.fd.sync()
            }
            java.nio.file.Files.move(tmp.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            java.nio.channels.FileChannel.open(file.absoluteFile.parentFile!!.toPath(), java.nio.file.StandardOpenOption.READ).use { it.force(true) }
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
        if (session.unverified()) return guidance(session)
        return if (session.transactionId != null || session.stockModeChange in listOf(StockModeChange.APPLYING, StockModeChange.RESTORING)) "上次主题操作中断，请手动恢复主题。若已外部换主题，请保留当前主题。" else null
    }

    private fun ThemeSession.unverified() = legacy ||
        (lastInstalledSha256 != null && installedIdentity == null) ||
        (!originallyAbsent && original.identity == null)

    private fun guidance(session: ThemeSession) = "旧版图标身份未验证，已保留备份。可保持现状，或到主题壁纸 → 混搭 → 图标恢复" +
        (if (session.originallyAbsent) "系统默认" else "原第三方图标") + "后返回点击恢复主题核验"

    private fun ThemeSession.owns(current: ThemeFileMetadata): Boolean {
        if (unverified() || current.identity == null) return false
        return (current.sha256 == lastInstalledSha256 && current.identity == installedIdentity) ||
            (current.sha256 == pendingSha && current.identity == pendingIdentity && (pendingSize == null || current.size == pendingSize))
    }

    // The root executor keeps the staged inode private until the journal survives a read-back.
    private fun publish(file: File, expected: ThemeFileMetadata?, txn: ThemeSession): RootOperation {
        val digest = if (txn.restoring) txn.original.sha256 else requireNotNull(txn.pendingSha)
        var staged: ThemeFileMetadata? = null
        val result = root.publishVerified(file, txn.original, expected) { candidate ->
            check(staged == null && candidate.identity?.matches(Regex("[0-9]+:[0-9]+")) == true &&
                candidate.identity != expected?.identity && candidate.size == file.length() &&
                ThemeMetadataVerifier.compare(digest, txn.original, candidate).allMatch)
            val ready = if (txn.restoring) txn.copy(restoreIdentity = candidate.identity)
                else txn.copy(pendingIdentity = candidate.identity, pendingSize = candidate.size)
            store.save(ready)
            check(store.load() == ready) { "无法核验待提交记录，未发布主题" }
            staged = candidate
        }
        if (result.success || result.publishedIdentity != null) {
            check(staged != null && result.publishedIdentity == staged?.identity) { "发布身份异常，已保留恢复记录" }
        }
        return result
    }

    fun ownershipState(): ThemeOwnershipState {
        if (store.damaged()) return ThemeOwnershipState.ExternalChanged
        val session = store.load() ?: return ThemeOwnershipState.Unmanaged
        if (session.unverified() || session.transactionId != null) return ThemeOwnershipState.ExternalChanged
        val current = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        if (session.originallyAbsent) return when {
            current == null && session.lastInstalledSha256 == null && root.overlayAbsent() -> ThemeOwnershipState.ManagedOriginal
            current != null && session.owns(current) -> ThemeOwnershipState.ManagedInstalled
            else -> ThemeOwnershipState.ExternalChanged
        }
        if (current == null) return ThemeOwnershipState.ExternalChanged
        return when {
            session.owns(current) -> ThemeOwnershipState.ManagedInstalled
            current.sha256 == session.original.sha256 && current.identity == session.original.identity &&
                ThemeMetadataVerifier.compare(session.original.sha256, session.original, current).allMatch -> ThemeOwnershipState.ManagedOriginal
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
        runCatching {
            check(store.load()?.stockModeChange == null) { "请先恢复已管理的系统图标状态，原始备份已保留" }
            createBaseline(hyperOsVersion, launcherVersion)
        }

    /** Explicit UI apply only. Background recoloring must never acquire a global setting. */
    fun applyAndRestart(patched: File, iconPack: String, mode: String, paletteHash: String?): Pair<ThemeSession, Boolean> {
        val before = store.load() ?: ensureOriginalBackup("UNKNOWN", "UNKNOWN").getOrThrow()
        val acquire = before.originallyAbsent && before.stockModeChange == null && root.iconMode() == IconMode.STOCK
        val result = install(patched, iconPack, mode, paletteHash, foreground = true)
        var installed = result.getOrThrow()
        if (acquire) {
            val pending = installed.copy(stockModeChange = StockModeChange.APPLYING,
                hyperOsVersion = "OS4.0", launcherVersion = "RELEASE-8.01.02.9259-261013-11161138-R")
            try {
                store.save(pending)
                check(root.changeVerifiedMode(true, installed.original.copy(sha256 = requireNotNull(installed.lastInstalledSha256), identity = installed.installedIdentity))) { "系统图标状态写入未通过校验" }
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

    /**
     * Foreground recovery for the verified K90 icon-state handoff: the system Theme app can reset
     * is_default_icon to 0 while our verified overlay is still the active archive. Re-assert the
     * custom state only when that archive is still the one this session installed.
     */
    fun reassertCustomMode(): Boolean = runCatching {
        val session = store.load() ?: return@runCatching false
        if (session.stockModeChange != StockModeChange.ACTIVE) return@runCatching false
        if (root.iconMode() == IconMode.CUSTOM) return@runCatching true
        val active = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS) ?: return@runCatching false
        val installedSha = session.lastInstalledSha256 ?: return@runCatching false
        val owned = active.sha256 == installedSha &&
            (session.installedIdentity == null || active.identity == session.installedIdentity)
        if (!owned || root.iconMode() != IconMode.STOCK) return@runCatching false
        store.save(session.copy(stockModeChange = StockModeChange.APPLYING))
        val healed = root.changeVerifiedMode(true, session.original.copy(sha256 = installedSha, identity = session.installedIdentity)) &&
            root.iconMode() == IconMode.CUSTOM
        store.save(session)
        healed
    }.getOrDefault(false)

    private fun releaseStockMode(session: ThemeSession, file: ThemeFileMetadata) {
        val phase = session.stockModeChange ?: return
        val current = root.iconMode()
        if (phase != StockModeChange.ACTIVE && current == IconMode.STOCK) return
        check(current == IconMode.STOCK || current == IconMode.CUSTOM) { "系统图标状态已变化或无法读取，已停止恢复" }
        store.save(session.copy(stockModeChange = StockModeChange.RESTORING))
        // If the system already reports the stock state (flag reset outside the tool), there is nothing
        // to write back; the caller still removes the owned overlay.
        if (current == IconMode.CUSTOM) {
            check(root.changeVerifiedMode(false, file) && root.iconMode() == IconMode.STOCK) { "无法确认原图标状态已恢复" }
        }
    }

    fun install(patched: File, iconPack: String, mode: String, paletteHash: String?, hyperOsVersion: String = "UNKNOWN", launcherVersion: String = "UNKNOWN", foreground: Boolean = false): Result<ThemeSession> = runCatching {
        val session = store.load() ?: ensureOriginalBackup(hyperOsVersion, launcherVersion).getOrThrow()
        check(!session.unverified()) { guidance(session) }
        if (session.stockModeChange != null) {
            check(session.stockModeChange == StockModeChange.ACTIVE) {
                "系统图标状态已变化或操作未完成，请检查后恢复主题"
            }
            if (root.iconMode() != IconMode.CUSTOM) {
                // The system flag can be reset outside the tool (for example by the system theme app)
                // while our verified overlay is still the active archive. Only re-assert the custom
                // state when that archive is still the one this session installed.
                val active = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
                val installedSha = session.lastInstalledSha256
                val owned = active != null && installedSha != null && active.sha256 == installedSha &&
                    (session.installedIdentity == null || active.identity == session.installedIdentity)
                check(owned && root.iconMode() == IconMode.STOCK) {
                    "系统图标状态已变化或操作未完成，请检查后恢复主题"
                }
                store.save(session.copy(stockModeChange = StockModeChange.APPLYING))
                val healed = root.changeVerifiedMode(true, session.original.copy(sha256 = installedSha!!, identity = session.installedIdentity)) &&
                    root.iconMode() == IconMode.CUSTOM
                if (!healed) {
                    store.save(session)
                    error("系统图标状态已变化或操作未完成，请检查后恢复主题")
                }
                store.save(session)
            }
        }
        check(ownershipState() !is ThemeOwnershipState.ExternalChanged) {
            "当前系统主题已在本工具之外发生变化。为避免覆盖新主题，已停止应用。"
        }
        check(HyperOs3ThemePatcher.sha256(session.backup) == session.original.sha256) { "主题备份已损坏" }
        check(HyperOs3ThemePatcher.validatePatchedArchive(patched, emptySet())) { "Patched archive is invalid" }
        val patchedSha = HyperOs3ThemePatcher.sha256(patched)
        val prior = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        val creating = session.originallyAbsent && session.lastInstalledSha256 == null
        if (!creating) check(prior != null && (session.owns(prior) ||
            (session.lastInstalledSha256 == null && prior.sha256 == session.original.sha256 &&
                prior.identity == session.original.identity))) { "原主题已变化，未写入" }
        val pending = session.copy(pendingSha = patchedSha, pendingIdentity = null, pendingSize = null,
            transactionId = java.util.UUID.randomUUID().toString())
        store.save(pending)
        val result = publish(patched, if (creating) null else requireNotNull(prior), pending)
        // A competing writer may publish byte-identical data before our guarded move.
        // A known pre-publication failure must revoke the pending digest even then.
        if (!result.success && !result.targetMayHaveChanged && result.failure in setOf(
                RootOperationFailure.COPY_FAIL, RootOperationFailure.STAGED_SHA_FAIL, RootOperationFailure.MV_FAIL,
                RootOperationFailure.CHOWN_FAIL, RootOperationFailure.CHMOD_FAIL, RootOperationFailure.CHCON_FAIL
            )) {
            store.save(session)
            error("未写入主题，请检查当前图标是否已更换：${result.failure}")
        }
        // The system's inspected postcondition is authoritative. A recoverable root
        // warning (notably restorecon's exit code) cannot override five exact matches.
        val installed = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        val published = requireNotNull(store.load())
        check(result.publishedIdentity != null && published.transactionId == pending.transactionId &&
            published.pendingIdentity == result.publishedIdentity && installed?.identity == result.publishedIdentity &&
            installed.size == published.pendingSize) { "提交后图标文件归属变化，拒绝覆盖或回滚，请检查主题" }
        val diff = ThemeMetadataVerifier.compare(patchedSha, session.original, installed)
        if (diff.allMatch && (result.success || result.targetMayHaveChanged || !session.originallyAbsent)) {
            val committed = session.copy(lastInstalledSha256 = patchedSha, paletteHash = paletteHash, installedIdentity = installed.identity)
            try {
                store.save(committed)
            } catch (failure: Exception) {
                invalidateApplied()
                throw IllegalStateException("图标已写入，记录保存失败，请在设置中恢复主题", failure)
            }
            return@runCatching committed
        }
        if (!foreground && session.stockModeChange != null && (result.success || result.targetMayHaveChanged)) {
            invalidateApplied()
            throw ThemeRollbackException(RollbackOutcome.UNKNOWN, "后台更新校验失败，请在设置中检查并恢复主题")
        }
        if (installed.sha256 == patchedSha && (result.success || result.targetMayHaveChanged)) rollbackAfterInstallFailure(published, diff.copy(expected = diff.expected.copy(sha256 = patchedSha)), result.failure)
        invalidateApplied()
        error("无法确认写入结果，请先检查系统主题，原始备份已保留")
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
        val written = requireNotNull(diff.actual)
        val recovery = session.copy(restoring = true)
        store.save(recovery)
        if (session.originallyAbsent) {
            if (session.stockModeChange != null) {
                check(root.inspect(SuThemeRootExecutor.ACTIVE_ICONS) == written)
                val failed = session.copy(lastInstalledSha256 = diff.expected.sha256, restoring = true, transactionId = java.util.UUID.randomUUID().toString())
                store.save(failed)
                releaseStockMode(failed, written)
            }
            check(root.removeVerified(written)) { "无法确认默认主题已恢复" }
            store.clear()
            throw ThemeRollbackException(RollbackOutcome.RESTORED, "ROLLBACK_SUCCEEDED: 已恢复系统默认图标")
        }
        val rollback = publish(session.backup, written, recovery)
        val restored = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        val restoredDiff = ThemeMetadataVerifier.compare(session.original.sha256, session.original, restored)
        if (!restoredDiff.allMatch || rollback.publishedIdentity == null || restored?.identity != rollback.publishedIdentity) {
            throw ThemeRollbackException(RollbackOutcome.UNKNOWN, "ROLLBACK_FAILED:\nrootFailure=${rollback.failure ?: rootFailure}\n${ThemeMetadataVerifier.diagnostic(restoredDiff)}")
        }
        val installDetail = rootFailure?.let { "installRootFailure=$it\n" }.orEmpty()
        val status = if (rollback.success) "ROLLBACK_SUCCEEDED" else "ROLLBACK_SUCCEEDED_WITH_OPERATION_WARNING"
        val rollbackDetail = if (rollback.success) "" else "rootFailure=${rollback.failure}\n"
        store.save(session.copy(original = requireNotNull(restored), lastInstalledSha256 = null, paletteHash = null, installedIdentity = null, transactionId = null, pendingSha = null, pendingIdentity = null, pendingSize = null, restoreIdentity = null, restoring = false))
        throw ThemeRollbackException(RollbackOutcome.RESTORED, "$status:\n$installDetail$rollbackDetail${ThemeMetadataVerifier.diagnostic(diff)}")
    }
    enum class RestoreResult { VERIFIED_ONLY, CHANGED }

    fun restore(): Result<RestoreResult> = runCatching {
        val session = store.load() ?: error(recoveryNotice() ?: "没有可恢复的主题备份")
        check(session.backup.length() == session.original.size &&
            HyperOs3ThemePatcher.sha256(session.backup) == session.original.sha256) { "主题备份已损坏，已保留恢复记录" }
        val observed = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        val mode = if (session.stockModeChange != null) root.iconMode() else null
        val unsupported = mode == IconMode.UNSUPPORTED
        val original = when {
            session.originallyAbsent -> observed == null && root.overlayAbsent() &&
                (mode == null || mode == IconMode.STOCK || (unsupported && root.readModeForRecovery() == IconMode.STOCK))
            session.stockModeChange != null || observed == null -> false
            else -> observed.size == session.original.size &&
                ThemeMetadataVerifier.compare(session.original.sha256, session.original, observed).allMatch &&
                (session.unverified() || (session.transactionId != null && observed.identity != null &&
                    (observed.identity == session.original.identity ||
                        (session.restoring && observed.identity == session.restoreIdentity))))
        }
        // Explicit confirmation of the original state never grants ownership of a legacy inode.
        if (original && (session.transactionId != null || session.unverified() || mode != null)) {
            File(session.backup.parentFile, "verified-restore.txt").appendText("${Instant.now()} ${session.original.sha256} verified-only\n")
            store.clear()
            return@runCatching RestoreResult.VERIFIED_ONLY
        }
        check(!session.unverified()) { guidance(session) }
        check(!unsupported && observed != null) {
            "无法确认当前主题。请到主题壁纸 → 混搭 → 图标恢复原图标，再返回点击恢复主题核验。备份已保留"
        }
        val current = observed
        check(session.owns(current)) {
            "系统图标主题已在本工具之外发生变化。为避免覆盖当前主题，自动恢复已停止。"
        }
        val recovery = session.copy(restoring = true, restoreIdentity = null,
            transactionId = java.util.UUID.randomUUID().toString())
        store.save(recovery)
        if (session.originallyAbsent) {
            releaseStockMode(recovery, current)
            check(root.removeVerified(current)) { "主题已变化，未移除图标覆盖" }
            store.clear()
            return@runCatching RestoreResult.CHANGED
        }
        val result = publish(session.backup, current, recovery)
        val restored = root.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
        check(result.publishedIdentity != null && restored?.identity == result.publishedIdentity && ThemeMetadataVerifier.compare(session.original.sha256, session.original, restored).allMatch) { "Restore verification failed" }
        store.clear()
        RestoreResult.CHANGED
    }
}
