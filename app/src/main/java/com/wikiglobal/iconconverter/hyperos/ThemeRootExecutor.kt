package com.wikiglobal.iconconverter.hyperos

import java.io.File

/** System writes are exposed only by this narrow interface and are invoked exclusively from an explicit Apply/Restore action. */
data class ThemeFileMetadata(val sha256: String, val size: Long, val uid: Int, val gid: Int, val mode: String, val selinuxContext: String)
data class ThemeMetadataDiff(
    val shaMatch: Boolean,
    val uidMatch: Boolean,
    val gidMatch: Boolean,
    val modeMatch: Boolean,
    val contextMatch: Boolean,
    val expected: ThemeFileMetadata,
    val actual: ThemeFileMetadata?
) {
    val allMatch: Boolean get() = shaMatch && uidMatch && gidMatch && modeMatch && contextMatch
}

/** Pure comparison seam: install and rollback retain all five metadata requirements. */
object ThemeMetadataVerifier {
    fun compare(expectedSha: String, expectedMetadata: ThemeFileMetadata, actual: ThemeFileMetadata?): ThemeMetadataDiff = ThemeMetadataDiff(
        shaMatch = actual?.sha256 == expectedSha,
        uidMatch = actual?.uid == expectedMetadata.uid,
        gidMatch = actual?.gid == expectedMetadata.gid,
        modeMatch = actual?.mode == expectedMetadata.mode,
        contextMatch = actual?.selinuxContext == expectedMetadata.selinuxContext,
        expected = expectedMetadata,
        actual = actual
    )

    fun diagnostic(diff: ThemeMetadataDiff): String = if (diff.actual == null) {
        "sha=false\nuid=false\ngid=false\nmode=false\ncontext=false\nactual=null"
    } else {
        "sha=${diff.shaMatch}\nuid=${diff.uidMatch}\ngid=${diff.gidMatch}\nmode=${diff.modeMatch}\n" +
            "context=${diff.contextMatch}\nexpectedContext=${diff.expected.selinuxContext}\nactualContext=${diff.actual.selinuxContext}"
    }
}

enum class RootOperationFailure { COPY_FAIL, STAGED_SHA_FAIL, MV_FAIL, CHOWN_FAIL, CHMOD_FAIL, RESTORECON_FAIL, CHCON_FAIL, POST_INSTALL_METADATA_MISMATCH }
enum class RootOperationWarning { RESTORECON_NONZERO_BUT_CONTEXT_VALID }
data class RootOperation(
    val success: Boolean,
    val message: String = "",
    val failure: RootOperationFailure? = null,
    val warnings: List<RootOperationWarning> = emptyList(),
    /** True only when a failed operation may already have replaced the target. */
    val targetMayHaveChanged: Boolean = false
)

interface ThemeRootExecutor {
    fun isRootAvailable(): Boolean
    fun inspect(path: String): ThemeFileMetadata?
    fun copySystemFileTo(source: String, destination: File): RootOperation
    fun atomicInstall(localArchive: File, target: String, original: ThemeFileMetadata): RootOperation
    // Null inspection alone may be a permission failure. Never infer absence from it.
    fun overlayAbsent(): Boolean = false
    fun defaultOverlayMetadata(): ThemeFileMetadata? = null
    fun createOverlay(localArchive: File, metadata: ThemeFileMetadata): RootOperation =
        RootOperation(false, "Default overlay unsupported")
    fun removeOverlay(expectedSha: String): Boolean = false
    fun replaceOwned(localArchive: File, original: ThemeFileMetadata, expectedSha: String): RootOperation {
        if (inspect(SuThemeRootExecutor.ACTIVE_ICONS)?.sha256 != expectedSha) return RootOperation(false, "主题已变化", RootOperationFailure.MV_FAIL)
        return atomicInstall(localArchive, SuThemeRootExecutor.ACTIVE_ICONS, original)
    }
    fun refreshIconCache(): RootOperation
    fun restartLauncher(): RootOperation
}

/** Real root executor. It never runs on creation: callers must invoke it after a user action. */
class SuThemeRootExecutor : ThemeRootExecutor {
    override fun isRootAvailable(): Boolean = run("id").success
    override fun inspect(path: String): ThemeFileMetadata? {
        val result = run("sha256sum ${q(path)}; stat -c '%s %u %g %a' ${q(path)}; ls -Zd ${q(path)}")
        if (!result.success) return null
        val lines = result.message.lines().filter { it.isNotBlank() }; if (lines.size < 3) return null
        val hash = lines[0].substringBefore(' ').trim(); val stat = lines[1].trim().split(Regex("\\s+")); val context = lines[2].trim().substringBefore(' ')
        return stat.takeIf { it.size >= 4 }?.let { ThemeFileMetadata(hash, it[0].toLong(), it[1].toInt(), it[2].toInt(), it[3], context) }
    }
    override fun copySystemFileTo(source: String, destination: File): RootOperation = run("cat ${q(source)} > ${q(destination.absolutePath)}", RootOperationFailure.COPY_FAIL)
    override fun overlayAbsent() = run(
        "cd /data/system/theme && ls -A . >/dev/null && [ ! -e icons ] && [ ! -L icons ]"
    ).success

    override fun defaultOverlayMetadata(): ThemeFileMetadata? {
        val source = inspect(DEFAULT_ICONS) ?: return null
        val parent = run("stat -c '%u %g' /data/system/theme && ls -Zd /data/system/theme")
        if (!parent.success) return null
        val parts = parent.message.trim().split(Regex("\\s+"))
        val uid = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val gid = parts.getOrNull(1)?.toIntOrNull() ?: return null
        val label = parts.getOrNull(2) ?: return null
        if (!label.startsWith("u:object_r:theme_data_file:")) return null
        return source.copy(uid = uid, gid = gid, mode = "644", selinuxContext = label)
    }

    override fun removeOverlay(expectedSha: String): Boolean {
        require(expectedSha.matches(Regex("[0-9a-f]{64}")))
        // Remove only this app's unchanged overlay. Never modify the system default.
        return run("""
            cd /data/system/theme || exit 1
            [ -f icons ] && [ ! -L icons ] || exit 1
            actual=${'$'}(sha256sum icons | awk '{print ${'$'}1}')
            [ "${'$'}actual" = "$expectedSha" ] || exit 1
            unlink icons
        """.trimIndent()).success && overlayAbsent()
    }

    override fun createOverlay(localArchive: File, metadata: ThemeFileMetadata) =
        installArchive(localArchive, ACTIVE_ICONS, metadata, true)

    override fun atomicInstall(localArchive: File, target: String, original: ThemeFileMetadata) =
        installArchive(localArchive, target, original, false)

    override fun replaceOwned(localArchive: File, original: ThemeFileMetadata, expectedSha: String) =
        installArchive(localArchive, ACTIVE_ICONS, original, false, expectedSha)

    private fun installArchive(localArchive: File, target: String, original: ThemeFileMetadata, createOnly: Boolean, expectedCurrent: String = original.sha256): RootOperation {
        require(target == ACTIVE_ICONS) { "Only the active icons archive may be changed" }
        val staged = "/data/system/theme/.xiaomi_icon_converter_icons-${java.util.UUID.randomUUID()}.new"
        val expectedSha = HyperOs3ThemePatcher.sha256(localArchive)
        val context = q(original.selinuxContext)
        val targetPath = q(target)
        val publish = if (createOnly) {
            // A hard link fails if another theme appeared during staging.
            "ln $staged $targetPath && { unlink $staged || true; }"
        } else {
            require(expectedCurrent.matches(Regex("[a-f0-9]{64}")))
            "test -f $targetPath && test ! -L $targetPath && sha256sum $targetPath | grep -q '^$expectedCurrent ' && mv $staged $targetPath"
        }
        val command = """
            cat ${q(localArchive.absolutePath)} > $staged || { echo ROOT_FAILURE:COPY_FAIL; exit 1; }
            test "${'$'}(sha256sum $staged | awk '{print ${'$'}1}')" = "$expectedSha" || { echo ROOT_FAILURE:STAGED_SHA_FAIL; exit 1; }
            { $publish; } || { echo ROOT_FAILURE:MV_FAIL; exit 1; }
            chown ${original.uid}:${original.gid} $targetPath || { echo ROOT_FAILURE:CHOWN_FAIL; exit 1; }
            chmod ${original.mode} $targetPath || { echo ROOT_FAILURE:CHMOD_FAIL; exit 1; }
            restorecon $targetPath
            restorecon_status=${'$'}?
            actual_context=${'$'}(ls -Zd $targetPath | awk '{print ${'$'}1}')
            if [ "${'$'}actual_context" != $context ]; then
              chcon $context $targetPath || { echo ROOT_FAILURE:CHCON_FAIL; exit 1; }
              actual_context=${'$'}(ls -Zd $targetPath | awk '{print ${'$'}1}')
            fi
            test "${'$'}actual_context" = $context || { echo ROOT_FAILURE:POST_INSTALL_METADATA_MISMATCH; exit 1; }
            if [ "${'$'}restorecon_status" -ne 0 ]; then echo ROOT_WARNING:RESTORECON_NONZERO_BUT_CONTEXT_VALID; fi
            sync
        """.trimIndent()
        val result = run(command)
        if (!result.success) run("rm -f $staged")
        val mayHaveChanged = result.failure in setOf(
            RootOperationFailure.CHOWN_FAIL,
            RootOperationFailure.CHMOD_FAIL,
            RootOperationFailure.CHCON_FAIL,
            RootOperationFailure.POST_INSTALL_METADATA_MISMATCH
        )
        return result.copy(targetMayHaveChanged = mayHaveChanged)
    }
    /** User-triggered only. This never force-stops Launcher. */
    override fun refreshIconCache(): RootOperation = run("am broadcast -a miui.intent.action.THEME_CHANGED")
    /** Current user only. HyperOS usually rebinds Home immediately after force-stop. */
    override fun restartLauncher(): RootOperation = run(
        """
        home=${'$'}(cmd package resolve-activity --brief --user current -a android.intent.action.MAIN -c android.intent.category.HOME | tail -n 1)
        case "${'$'}home" in com.miui.home/*) ;; *) echo "当前默认桌面不是小米桌面"; exit 1 ;; esac
        before=${'$'}(pidof com.miui.home)
        am force-stop --user current com.miui.home || exit 1
        for i in 1 2 3 4 5 6 7 8 9 10; do
          sleep 0.2
          after=${'$'}(pidof com.miui.home)
          if [ -n "${'$'}after" ] && [ "${'$'}after" != "${'$'}before" ]; then exit 0; fi
          if [ "${'$'}i" = 4 ]; then
            am start --user current -a android.intent.action.MAIN -c android.intent.category.HOME -p com.miui.home
          fi
        done
        echo "未检测到新的桌面进程"
        exit 1
        """.trimIndent()
    )

    private fun run(command: String, fallback: RootOperationFailure? = null): RootOperation = runCatching {
        val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText().trim()
        val success = process.waitFor() == 0
        val failure = if (success) null else RootOperationFailure.entries.firstOrNull { text.lineSequence().any { line -> line.trim() == "ROOT_FAILURE:$it" } } ?: fallback
        val warnings = RootOperationWarning.entries.filter { warning -> text.lineSequence().any { line -> line.trim() == "ROOT_WARNING:$warning" } }
        RootOperation(success, text, failure, warnings)
    }.getOrElse { RootOperation(false, it.message ?: "root command failed", fallback) }
    private fun q(value: String) = "'" + value.replace("'", "'\\''") + "'"
    companion object {
        const val ACTIVE_ICONS = "/data/system/theme/icons"
        const val DEFAULT_ICONS = "/system/media/theme/default/icons"
    }
}
