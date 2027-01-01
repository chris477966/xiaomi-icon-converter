package com.wikiglobal.iconconverter.hyperos

import java.io.File

/** System writes are exposed only by this narrow interface and are invoked exclusively from an explicit Apply/Restore action. */
data class ThemeFileMetadata(val sha256: String, val size: Long, val uid: Int, val gid: Int, val mode: String, val selinuxContext: String, val identity: String? = null)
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
    val targetMayHaveChanged: Boolean = false,
    val publishedIdentity: String? = null
)

interface ThemeRootExecutor {
    fun iconMode(): IconMode = IconMode.UNSUPPORTED
    fun changeIconMode(custom: Boolean, expectedSha: String): Boolean = false
    fun readModeForRecovery(): IconMode = iconMode()
    fun changeVerifiedMode(custom: Boolean, expected: ThemeFileMetadata): Boolean =
        changeIconMode(custom, expected.sha256)
    fun publishVerified(localArchive: File, original: ThemeFileMetadata, expected: ThemeFileMetadata?,
        beforePublish: (ThemeFileMetadata) -> Unit): RootOperation = error("未实现两阶段提交")
    fun replaceVerified(localArchive: File, original: ThemeFileMetadata, expected: ThemeFileMetadata): RootOperation =
        replaceOwned(localArchive, original, expected.sha256)
    fun removeVerified(expected: ThemeFileMetadata): Boolean = removeOverlay(expected.sha256)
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
class SuThemeRootExecutor internal constructor(private val simulate: ((String) -> RootOperation)?) : ThemeRootExecutor {
    constructor() : this(null)

    override fun readModeForRecovery() = IconMode.parse(run(
        "if [ \"$(am get-current-user)\" = 0 ]; then settings get global is_default_icon; else echo unsupported; fi"
    ))
    override fun changeVerifiedMode(custom: Boolean, expected: ThemeFileMetadata): Boolean {
        if (!valid(expected)) return false
        return IconMode.parse(run(K90IconMode.change(custom, expected.sha256, expected.identity))) ==
            (if (custom) IconMode.CUSTOM else IconMode.STOCK)
    }
    override fun iconMode() = IconMode.parse(run(K90IconMode.read))
    override fun changeIconMode(custom: Boolean, expectedSha: String): Boolean =
        IconMode.parse(run(K90IconMode.change(custom, expectedSha))) == (if (custom) IconMode.CUSTOM else IconMode.STOCK)
    override fun isRootAvailable(): Boolean = run("id").success
    override fun inspect(path: String): ThemeFileMetadata? {
        val f = q(path)
        val result = run("""
            [ -f $f ] && [ ! -L $f ] || exit 1
            before=$(stat -c '%d:%i %s %u %g %a' $f) || exit 1
            sha256sum $f && ls -Zd $f || exit 1
            [ ! -L $f ] && [ "$(stat -c '%d:%i %s %u %g %a' $f)" = "${'$'}before" ] || exit 1
            echo "${'$'}before"
        """.trimIndent())
        if (!result.success) return null
        val lines = result.message.lines()
        if (lines.size != 3) return null
        val stat = lines[2].split(' ')
        if (stat.size != 5) return null
        return ThemeFileMetadata(lines[0].substringBefore(' '), stat[1].toLongOrNull() ?: return null,
            stat[2].toIntOrNull() ?: return null, stat[3].toIntOrNull() ?: return null, stat[4],
            lines[1].substringBefore(' '), stat[0]).takeIf(::valid)
    }

    private fun valid(m: ThemeFileMetadata): Boolean =
        m.identity?.matches(identityPattern) == true && validMetadata(m)

    private fun validMetadata(m: ThemeFileMetadata): Boolean =
        m.sha256.matches(Regex("[0-9a-f]{64}")) &&
            m.size >= 0 && m.uid >= 0 && m.gid >= 0 && m.mode.matches(Regex("[0-7]{3,4}")) &&
            m.selinuxContext.startsWith("u:object_r:")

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

    /** Revalidate the inode last, after the potentially slow hash and label reads. */
    private fun matches(path: String, m: ThemeFileMetadata, identity: String = q(requireNotNull(m.identity))) = """
        [ -f $path ] && [ ! -L $path ] &&
        [ "$(stat -c '%d:%i' $path)" = $identity ] &&
        [ "$(sha256sum $path | awk '{print ${'$'}1}')" = ${q(m.sha256)} ] &&
        [ "$(ls -Zd $path | awk '{print ${'$'}1}')" = ${q(m.selinuxContext)} ] &&
        [ ! -L $path ] &&
        [ "$(stat -c '%d:%i %s %u %g %a' $path)" = $identity' ${m.size} ${m.uid} ${m.gid} ${m.mode}' ]
    """.trimIndent()

    override fun removeVerified(expected: ThemeFileMetadata): Boolean {
        if (!valid(expected)) return false
        return run("""
            ${matches(ACTIVE_ICONS, expected)} || exit 1
            unlink $ACTIVE_ICONS
        """.trimIndent()).success && overlayAbsent()
    }

    // Real writes always require a durable, caller-provided prepare step.
    override fun atomicInstall(localArchive: File, target: String, original: ThemeFileMetadata) =
        RootOperation(false, "需要两阶段提交", RootOperationFailure.MV_FAIL)

    override fun replaceOwned(localArchive: File, original: ThemeFileMetadata, expectedSha: String) =
        RootOperation(false, "需要两阶段提交", RootOperationFailure.MV_FAIL)

    override fun publishVerified(localArchive: File, original: ThemeFileMetadata, expected: ThemeFileMetadata?,
        beforePublish: (ThemeFileMetadata) -> Unit): RootOperation {
        if (expected != null && !valid(expected)) return RootOperation(false, "无法确认活动归档身份", RootOperationFailure.MV_FAIL)
        val prepared = original.copy(sha256 = HyperOs3ThemePatcher.sha256(localArchive), size = localArchive.length())
        if (!validMetadata(prepared)) return RootOperation(false, "无法确认原始归档元数据", RootOperationFailure.COPY_FAIL)
        // A private directory on the same filesystem prevents reuse of an interrupted hard link.
        val directory = "/data/system/theme/.xic-${java.util.UUID.randomUUID()}"
        val staged = "$directory/icons"
        val context = q(prepared.selinuxContext)
        val inode = "\"${'$'}inode\""
        val publish = if (expected == null) {
            "[ ! -e $ACTIVE_ICONS ] && [ ! -L $ACTIVE_ICONS ] && ln $staged $ACTIVE_ICONS"
        } else {
            // Android shell provides no compare-and-swap rename. Keep this gap minimal.
            "${matches(ACTIVE_ICONS, expected)} && mv $staged $ACTIVE_ICONS"
        }
        val stage = run("""
            umask 077
            mkdir $directory || { echo ROOT_FAILURE:COPY_FAIL; exit 1; }
            trap 'rm -f $staged; rmdir $directory' EXIT
            cat ${q(localArchive.absolutePath)} > $staged || { echo ROOT_FAILURE:COPY_FAIL; exit 1; }
            inode=$(stat -c '%d:%i' $staged) || { echo ROOT_FAILURE:COPY_FAIL; exit 1; }
            chown ${prepared.uid}:${prepared.gid} $staged || { echo ROOT_FAILURE:CHOWN_FAIL; exit 1; }
            chmod ${prepared.mode} $staged || { echo ROOT_FAILURE:CHMOD_FAIL; exit 1; }
            restorecon $staged
            restorecon_status=${'$'}?
            if [ "$(ls -Zd $staged | awk '{print ${'$'}1}')" != $context ]; then
              chcon $context $staged || { echo ROOT_FAILURE:CHCON_FAIL; exit 1; }
            fi
            ${matches(staged, prepared, inode)} || { echo ROOT_FAILURE:STAGED_SHA_FAIL; exit 1; }
            if [ "${'$'}restorecon_status" -ne 0 ]; then echo ROOT_WARNING:RESTORECON_NONZERO_BUT_CONTEXT_VALID; fi
            echo "PREPARED:${'$'}inode"
            trap - EXIT
        """.trimIndent())
        if (!stage.success) return stage
        try {
            val identity = marker(stage.message, "PREPARED:")
                ?: return RootOperation(false, "无法确认暂存文件身份", RootOperationFailure.STAGED_SHA_FAIL)
            val verified = prepared.copy(identity = identity)
            // Nothing touches the active file until the owner has durably journalled this inode.
            beforePublish(verified)
            val result = run("""
                ${matches(staged, verified)} || { echo ROOT_FAILURE:STAGED_SHA_FAIL; exit 1; }
                $publish || { echo ROOT_FAILURE:MV_FAIL; exit 1; }
                echo "PUBLISHED:$identity"
                sync
                ${matches(ACTIVE_ICONS, verified)} || { echo ROOT_FAILURE:POST_INSTALL_METADATA_MISMATCH; exit 1; }
            """.trimIndent())
            val published = marker(result.message, "PUBLISHED:")?.takeIf { it == identity }
            val success = result.success && published != null
            return result.copy(success = success,
                warnings = stage.warnings + result.warnings,
                targetMayHaveChanged = !success && result.failure !in setOf(
                    RootOperationFailure.STAGED_SHA_FAIL, RootOperationFailure.MV_FAIL),
                publishedIdentity = published)
        } finally {
            run("rm -f $staged; rmdir $directory")
        }
    }

    private fun marker(output: String, prefix: String): String? =
        output.lineSequence().filter { it.startsWith(prefix) }.singleOrNull()
            ?.removePrefix(prefix)?.takeIf { it.matches(identityPattern) }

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
        simulate?.let { return it(command) }
        val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        val text = process.inputStream.bufferedReader().readText().trim()
        val success = process.waitFor() == 0
        val failure = if (success) null else RootOperationFailure.entries.firstOrNull { text.lineSequence().any { line -> line.trim() == "ROOT_FAILURE:$it" } } ?: fallback
        val warnings = RootOperationWarning.entries.filter { warning -> text.lineSequence().any { line -> line.trim() == "ROOT_WARNING:$warning" } }
        RootOperation(success, text, failure, warnings)
    }.getOrElse { RootOperation(false, it.message ?: "root command failed", fallback) }
    private fun q(value: String) = "'" + value.replace("'", "'\\''") + "'"
    companion object {
        private val identityPattern = Regex("[0-9]+:[0-9]+")
        const val ACTIVE_ICONS = "/data/system/theme/icons"
        const val DEFAULT_ICONS = "/system/media/theme/default/icons"
    }
}
