package com.wikiglobal.iconconverter.autoadapt

import android.content.Context
import android.content.SharedPreferences
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wikiglobal.iconconverter.hyperos.ComponentThemeRoute
import com.wikiglobal.iconconverter.hyperos.FileThemeSessionStore
import com.wikiglobal.iconconverter.hyperos.HyperOsThemeArchiveIndex
import com.wikiglobal.iconconverter.hyperos.HyperOsThemeEntryResolver
import com.wikiglobal.iconconverter.hyperos.HyperOsThemeReplacementPlanner
import com.wikiglobal.iconconverter.hyperos.LauncherComponentIdentity
import com.wikiglobal.iconconverter.hyperos.RenderedThemeActivityIcon
import com.wikiglobal.iconconverter.iconpack.AppIconAssignmentStore
import com.wikiglobal.iconconverter.iconpack.IconAssignmentResolver
import com.wikiglobal.iconconverter.iconpack.IconPackProvider
import com.wikiglobal.iconconverter.matcher.IconMatcher
import com.wikiglobal.iconconverter.model.AppIconAssignment
import com.wikiglobal.iconconverter.model.IconAssignmentType
import com.wikiglobal.iconconverter.model.IconMatch
import com.wikiglobal.iconconverter.model.IconPack
import com.wikiglobal.iconconverter.model.InstalledApp
import com.wikiglobal.iconconverter.model.MatchStatus
import com.wikiglobal.iconconverter.parser.IconPackParser
import com.wikiglobal.iconconverter.repository.InstalledAppsRepository
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal fun IconPack.loadMatchedDrawable(match: IconMatch): android.graphics.drawable.Drawable? {
    val name = match.drawableName ?: return null
    return if (match.resourceIdentifier != 0)
        resourceLoader?.invoke(match.resourceIdentifier) ?: drawableLoader(name)
    else drawableLoader(name)
}

/** Loads a concrete catalog entry before it is persisted as a manual choice. */
internal fun IconPack.loadEntryDrawable(entry: com.wikiglobal.iconconverter.model.IconEntry): android.graphics.drawable.Drawable? =
    if (entry.resourceIdentifier != 0) resourceLoader?.invoke(entry.resourceIdentifier) ?: drawableLoader(entry.resourceName)
    else drawableLoader(entry.resourceName)

enum class AutoAdaptEventType {
    NEW_INSTALL,
    REPLACED,
}

enum class ActiveThemeMode {
    NONE,
    ICON_PACK,
    MATERIAL_YOU,
}

enum class AutoAdaptSourceStatus {
    NOT_CHECKED,
    ICON_PACK_MATCHED,
    RESOURCE_UNAVAILABLE,
    ICON_PACK_UNMATCHED,
    ICON_PACK_CONFLICT,
    MATERIAL_RENDER_CHECK_DEFERRED,
    NO_ACTIVE_MODE,
    SOURCE_UNAVAILABLE,
}

data class PendingPackageEvent(
    val packageName: String,
    val eventType: AutoAdaptEventType,
    val timestamp: Long,
)

data class AutoAdaptRoutePlan(
    val packageName: String,
    val launcherActivity: String,
    val targetActivity: String?,
    val packageEntry: String,
    val currentActivityEntry: String,
    val currentActivityEntryExisted: Boolean,
    val directMatchedEntries: List<String>,
    val targetFallbackMatchedEntries: List<String>,
    val legacyThemeAliasEntries: List<String>,
    val legacyAliasStatus: String,
    val sourceStatus: AutoAdaptSourceStatus,
    val wouldPatchEntries: List<String>,
)

data class AutoAdaptPackageResult(
    val packageName: String,
    val eventType: AutoAdaptEventType,
    val activeMode: ActiveThemeMode,
    val launcherComponentCount: Int,
    val sourceStatus: AutoAdaptSourceStatus,
    val matchedComponents: Int,
    val unmatchedComponents: Int,
    val conflictComponents: Int,
    val routes: List<AutoAdaptRoutePlan>,
    val wouldPatchEntryCount: Int,
    val blockReason: String,
)

data class AutoAdaptDryRunResult(val timestamp: Long, val packages: List<AutoAdaptPackageResult>)

interface AutoAdaptWorkScheduler {
    fun enqueue()

    fun cancel()
}

interface AutoAdaptSettings {
    fun enabled(): Boolean

    fun generation(): Long = 0L
}

interface PendingPackageEvents {
    fun record(packageName: String, eventType: AutoAdaptEventType): PendingPackageEvent

    fun snapshot(): List<PendingPackageEvent>

    fun clearProcessed(snapshot: List<PendingPackageEvent>)

    fun clear()
}

class WorkManagerAutoAdaptScheduler(private val context: Context) : AutoAdaptWorkScheduler {
    override fun enqueue() {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                AUTO_ADAPT_DRY_RUN,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<AutoAdaptDryRunWorker>()
                    .setInitialDelay(7, TimeUnit.SECONDS)
                    .build(),
            )
    }

    override fun cancel() {
        WorkManager.getInstance(context).cancelUniqueWork(AUTO_ADAPT_DRY_RUN)
    }
}

const val AUTO_ADAPT_DRY_RUN = "auto-adapt-dry-run"

class AutoAdaptSettingsStore(context: Context) : AutoAdaptSettings {
    private val prefs = context.getSharedPreferences("auto-adapt-settings", Context.MODE_PRIVATE)

    override fun enabled() = prefs.getBoolean("enabled", false)

    override fun generation() = prefs.getLong("generation", 0L)

    fun setEnabled(enabled: Boolean) =
        synchronized(queueLock) {
            prefs
                .edit()
                .putLong("generation", generation() + 1)
                .putBoolean("enabled", enabled)
                .apply()
        }
}

class ActiveThemeModeStore(context: Context) {
    private val prefs = context.getSharedPreferences("active-theme-mode", Context.MODE_PRIVATE)

    fun get() =
        runCatching { ActiveThemeMode.valueOf(prefs.getString("mode", null)!!) }
            .getOrDefault(ActiveThemeMode.NONE)

    fun revision() = prefs.getLong("revision", 0L)

    private fun replace(mode: ActiveThemeMode, sources: Map<String, String>) =
        synchronized(queueLock) {
            val edit =
                prefs
                    .edit()
                    .clear()
                    .putLong("revision", revision() + 1)
                    .putString("mode", mode.name)
            sources.forEach { (key, value) -> edit.putString(key, value) }
            edit.apply()
        }

    fun set(mode: ActiveThemeMode) = replace(mode, emptyMap())

    // Bind the audit to the exact selection passed to foreground apply. Never copy APKs.
    fun capture(id: String, matches: List<IconMatch>, provider: IconPackProvider) = buildMap {
        put("active", id)
        put("sha:$id", provider.catalogSignature(id).orEmpty())
        for (match in matches) {
            if (match.assignmentType != IconAssignmentType.MANUAL) continue
            val source = match.sourceIconPackId ?: continue
            put("sha:$source", provider.catalogSignature(source).orEmpty())
            put(
                "manual:${match.app.packageName}",
                "$source|${match.drawableName}|${match.resourceIdentifier}",
            )
        }
    }

    fun saveApplied(sources: Map<String, String>) = replace(ActiveThemeMode.ICON_PACK, sources)

    fun agreesWith(
        active: String,
        pkg: String,
        manual: AppIconAssignment?,
        provider: IconPackProvider,
    ): Boolean {
        val values = prefs.all
        val selection =
            manual?.let { "${it.iconPackId}|${it.resourceName}|${it.resourceIdentifier}" }
        return values["active"] == active &&
            values["manual:$pkg"] == selection &&
            listOfNotNull(active, manual?.iconPackId).all { id ->
                val sha = provider.catalogSignature(id)
                !sha.isNullOrBlank() && sha == values["sha:$id"]
            }
    }
}

internal val queueLock = Any()

class PendingPackageStore(context: Context) : PendingPackageEvents {
    private val prefs = context.getSharedPreferences("auto-adapt-pending", Context.MODE_PRIVATE)

    fun observePending(refresh: () -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    override fun snapshot(): List<PendingPackageEvent> =
        prefs.all
            .mapNotNull { (pkg, value) ->
                (value as? String)
                    ?.split('|')
                    ?.takeIf { it.size == 2 }
                    ?.let { parts ->
                        runCatching {
                                PendingPackageEvent(
                                    pkg,
                                    AutoAdaptEventType.valueOf(parts[0]),
                                    parts[1].toLong(),
                                )
                            }
                            .getOrNull()
                    }
            }
            .sortedBy { it.packageName }

    override fun record(packageName: String, eventType: AutoAdaptEventType): PendingPackageEvent =
        synchronized(queueLock) {
            val old = snapshot().firstOrNull { it.packageName == packageName }
            val type =
                if (
                    eventType == AutoAdaptEventType.REPLACED ||
                        old?.eventType == AutoAdaptEventType.REPLACED
                )
                    AutoAdaptEventType.REPLACED
                else AutoAdaptEventType.NEW_INSTALL
            val next =
                PendingPackageEvent(
                    packageName,
                    type,
                    maxOf(System.currentTimeMillis(), (old?.timestamp ?: 0) + 1),
                )
            prefs.edit().putString(packageName, "${next.eventType.name}|${next.timestamp}").commit()
            return next
        }

    override fun clearProcessed(snapshot: List<PendingPackageEvent>) {
        synchronized(queueLock) {
            val current = this.snapshot().associateBy { it.packageName }
            val edit = prefs.edit()
            snapshot.forEach { event ->
                if (current[event.packageName]?.timestamp == event.timestamp)
                    edit.remove(event.packageName)
            }
            edit.commit()
        }
    }

    override fun clear() {
        synchronized(queueLock) { prefs.edit().clear().commit() }
    }
}

data class AutoAdaptSummary(
    val timestamp: Long = 0,
    val packageCount: Int = 0,
    val matchedCount: Int = 0,
    val blockedCount: Int = 0,
)

interface AutoAdaptResultSink {
    fun save(result: AutoAdaptDryRunResult, enabled: Boolean)
}

class AutoAdaptDryRunStore(context: Context) : AutoAdaptResultSink {
    private val prefs = context.getSharedPreferences("auto-adapt-result", Context.MODE_PRIVATE)

    override fun save(result: AutoAdaptDryRunResult, enabled: Boolean) {
        check(
            prefs
                .edit()
                .putString("report", AutoAdaptReport.format(result, enabled))
                .putLong("time", result.timestamp)
                .putInt("packages", result.packages.size)
                .putInt("matched", result.packages.sumOf { it.matchedComponents })
                .putInt("blocked", result.packages.count { it.blockReason != "NONE" })
                .commit()
        )
    }

    fun report() = prefs.getString("report", null)

    fun summary() =
        AutoAdaptSummary(
            prefs.getLong("time", 0),
            prefs.getInt("packages", 0),
            prefs.getInt("matched", 0),
            prefs.getInt("blocked", 0),
        )

    fun observeSummary(refresh: () -> Unit): () -> Unit {
        val listener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == "time") refresh()
            }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        return { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
}

class PackageEventHandler(
    private val ownPackageName: String,
    private val settings: AutoAdaptSettings,
    private val pending: PendingPackageEvents,
    private val scheduler: AutoAdaptWorkScheduler,
) {
    fun handle(
        action: String?,
        packageName: String?,
        replacing: Boolean,
        generation: Long = settings.generation(),
    ) {
        synchronized(queueLock) {
            if (
                generation != settings.generation() ||
                    !settings.enabled() ||
                    packageName.isNullOrBlank() ||
                    packageName == ownPackageName
            )
                return
            val type =
                when (action) {
                    android.content.Intent.ACTION_PACKAGE_ADDED ->
                        if (replacing) AutoAdaptEventType.REPLACED
                        else AutoAdaptEventType.NEW_INSTALL
                    android.content.Intent.ACTION_PACKAGE_REPLACED -> AutoAdaptEventType.REPLACED
                    else -> return
                }
            pending.record(packageName, type)
            scheduler.enqueue()
        }
    }
}

class AutoAdaptDisableController(
    private val pending: PendingPackageEvents,
    private val scheduler: AutoAdaptWorkScheduler,
) {
    fun disable() {
        scheduler.cancel()
        pending.clear()
    }
}

sealed class IconPackReadResult {
    data class Available(
        val pack: IconPack,
        val packs: Map<String, IconPack> = mapOf(pack.id to pack),
        val assignments: Map<String, AppIconAssignment> = emptyMap(),
    ) : IconPackReadResult()

    data object Changed : IconPackReadResult()

    data object Missing : IconPackReadResult()

    data object ShaMismatch : IconPackReadResult()

    data object Invalid : IconPackReadResult()
}

interface AutoAdaptReadOnlyDependencies {
    fun activeMode(): ActiveThemeMode

    fun baseline(): File?

    fun launcherApps(packageName: String): List<InstalledApp>

    fun selectedIconPack(packageName: String): IconPackReadResult
}

class AndroidAutoAdaptReadOnlyDependencies(private val context: Context) :
    AutoAdaptReadOnlyDependencies {
    override fun activeMode() = ActiveThemeModeStore(context).get()

    override fun baseline() =
        FileThemeSessionStore(File(context.filesDir, "theme-session.txt")).load()?.backup?.takeIf {
            it.isFile
        }

    override fun launcherApps(packageName: String) =
        InstalledAppsRepository(context).launcherAppsForPackage(packageName)

    // loadPersisted can rewrite catalog entries. Audit only verified files here.
    private val provider by lazy { IconPackProvider(context) }
    private val assignments by lazy { AppIconAssignmentStore(context) }
    private val verified = mutableMapOf<String, IconPack>()

    private fun digest(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    override fun selectedIconPack(packageName: String): IconPackReadResult {
        val active = provider.activeId() ?: return IconPackReadResult.Missing
        val manual =
            assignments.get(packageName)?.takeIf {
                it.sourceAvailable && it.assignmentType == IconAssignmentType.MANUAL
            }
        if (!ActiveThemeModeStore(context).agreesWith(active, packageName, manual, provider)) {
            return IconPackReadResult.Changed
        }
        for (id in setOfNotNull(active, manual?.iconPackId)) {
            if (id in verified) continue
            val file =
                provider.sourceFile(id)?.takeIf { it.isFile } ?: return IconPackReadResult.Missing
            val signature = provider.catalogSignature(id)
            try {
                if (digest(file) != signature) return IconPackReadResult.ShaMismatch
                val pack = IconPackParser(context).parseApk(file)
                if (pack.id != id || digest(file) != signature) return IconPackReadResult.Invalid
                verified[id] = pack
            } catch (_: Exception) {
                return IconPackReadResult.Invalid
            }
        }
        if (
            manual != null &&
                verified.getValue(manual.iconPackId).entries.none {
                    it.resourceName == manual.resourceName &&
                        (manual.resourceIdentifier == 0 ||
                            it.resourceIdentifier == manual.resourceIdentifier)
                }
        )
            return IconPackReadResult.Invalid
        return IconPackReadResult.Available(
            verified.getValue(active),
            verified,
            if (manual == null) emptyMap() else mapOf(packageName to manual),
        )
    }
}

/**
 * Strictly read-only dry-run engine. Its dependency interface deliberately has no Root or
 * theme-install operation.
 */
class AutoAdaptDryRunEngine(private val dependencies: AutoAdaptReadOnlyDependencies) {
    fun run(events: List<PendingPackageEvent>): AutoAdaptDryRunResult {
        val mode = dependencies.activeMode()
        val index =
            if (mode == ActiveThemeMode.NONE) null
            else
                try {
                    dependencies.baseline()?.let(HyperOsThemeArchiveIndex::from)
                } catch (_: java.io.IOException) {
                    null // A broken archive cannot be fixed by retrying the same batch forever.
                }
        return AutoAdaptDryRunResult(
            System.currentTimeMillis(),
            events.map { event ->
                try {
                    val source =
                        if (mode == ActiveThemeMode.ICON_PACK && index != null)
                            dependencies.selectedIconPack(event.packageName)
                        else null
                    plan(event, mode, index, source)
                } catch (e: RuntimeException) {
                    android.util.Log.w("AutoAdapt", "Package analysis failed", e)
                    blocked(
                        event,
                        mode,
                        emptyList(),
                        "COMPONENT_ANALYSIS_FAILED",
                        AutoAdaptSourceStatus.NOT_CHECKED,
                    )
                }
            },
        )
    }

    private fun plan(
        event: PendingPackageEvent,
        mode: ActiveThemeMode,
        index: HyperOsThemeArchiveIndex?,
        source: IconPackReadResult?,
    ): AutoAdaptPackageResult {
        val apps = dependencies.launcherApps(event.packageName)
        if (mode == ActiveThemeMode.NONE)
            return blocked(
                event,
                mode,
                apps,
                "NO_ACTIVE_APPLIED_MODE",
                AutoAdaptSourceStatus.NO_ACTIVE_MODE,
            )
        if (apps.isEmpty())
            return blocked(
                event,
                mode,
                apps,
                "NO_LAUNCHER_COMPONENT",
                AutoAdaptSourceStatus.NOT_CHECKED,
            )
        if (index == null)
            return blocked(
                event,
                mode,
                apps,
                "NO_MANAGED_THEME_BASELINE",
                AutoAdaptSourceStatus.NOT_CHECKED,
            )
        if (mode == ActiveThemeMode.ICON_PACK && source !is IconPackReadResult.Available) {
            val reason =
                when (source) {
                    IconPackReadResult.Changed -> "APPLIED_ICON_PACK_SELECTION_CHANGED"
                    IconPackReadResult.ShaMismatch -> "ICON_PACK_SOURCE_SHA_MISMATCH"
                    IconPackReadResult.Invalid -> "ICON_PACK_SOURCE_INVALID"
                    else -> "ICON_PACK_SOURCE_UNAVAILABLE"
                }
            return blocked(event, mode, apps, reason, AutoAdaptSourceStatus.SOURCE_UNAVAILABLE)
        }
        val matchByKey =
            if (source is IconPackReadResult.Available)
                IconMatcher.match(apps, source.pack.mappings, source.pack.calendars)
                    .map {
                        IconAssignmentResolver.resolve(
                            it.app,
                            source.pack,
                            source.packs,
                            source.assignments,
                            it,
                        )
                    }
                    .associateBy { it.app.packageName + "#" + it.app.launcherActivity }
            else emptyMap()
        val eligible = mutableListOf<RenderedThemeActivityIcon>()
        val routes =
            apps.map { app ->
                val match = matchByKey[app.packageName + "#" + app.launcherActivity]
                val status =
                    when {
                        mode == ActiveThemeMode.MATERIAL_YOU ->
                            AutoAdaptSourceStatus.MATERIAL_RENDER_CHECK_DEFERRED
                        match == null || match.status == MatchStatus.UNMATCHED ->
                            AutoAdaptSourceStatus.ICON_PACK_UNMATCHED
                        match.status == MatchStatus.CONFLICT ->
                            AutoAdaptSourceStatus.ICON_PACK_CONFLICT
                        else -> {
                            val available = source as IconPackReadResult.Available
                            val pack = available.packs[match.sourceIconPackId] ?: available.pack
                            val loaded =
                                try {
                                    pack.loadMatchedDrawable(match) != null
                                } catch (_: Exception) {
                                    false
                                }
                            if (!loaded) AutoAdaptSourceStatus.RESOURCE_UNAVAILABLE
                            else {
                                // The planner compares bytes for ownership only. Use resource
                                // identities
                                // conservatively: distinct sources may render the same pixels.
                                val identity =
                                    listOf(pack.id, match.drawableName, match.resourceIdentifier)
                                        .joinToString("\u0000")
                                eligible +=
                                    RenderedThemeActivityIcon(
                                        app.packageName,
                                        app.launcherActivity,
                                        app.activityAliases,
                                        app.targetActivity,
                                        identity.toByteArray(),
                                    )
                                AutoAdaptSourceStatus.ICON_PACK_MATCHED
                            }
                        }
                    }
                HyperOsThemeEntryResolver.resolve(
                        index,
                        LauncherComponentIdentity.from(
                            app.packageName,
                            app.launcherActivity,
                            app.targetActivity,
                            app.activityAliases,
                        ),
                    )
                    .toAutoPlan(status, status == AutoAdaptSourceStatus.ICON_PACK_MATCHED)
            }
        val conflict =
            eligible.size > 1 &&
                HyperOsThemeReplacementPlanner.plan(index, eligible).entryConflicts.isNotEmpty()
        val matched = eligible.size
        val unmatched =
            routes.count { it.sourceStatus == AutoAdaptSourceStatus.ICON_PACK_UNMATCHED }
        val conflicts = routes.count { it.sourceStatus == AutoAdaptSourceStatus.ICON_PACK_CONFLICT }
        val missing = routes.any { it.sourceStatus == AutoAdaptSourceStatus.RESOURCE_UNAVAILABLE }
        val aggregate =
            when {
                mode == ActiveThemeMode.MATERIAL_YOU ->
                    AutoAdaptSourceStatus.MATERIAL_RENDER_CHECK_DEFERRED
                conflict || conflicts > 0 -> AutoAdaptSourceStatus.ICON_PACK_CONFLICT
                matched > 0 -> AutoAdaptSourceStatus.ICON_PACK_MATCHED
                missing -> AutoAdaptSourceStatus.RESOURCE_UNAVAILABLE
                else -> AutoAdaptSourceStatus.ICON_PACK_UNMATCHED
            }
        val reason =
            when {
                conflict -> "POTENTIAL_ENTRY_CONFLICT"
                missing && matched == 0 -> "RESOURCE_UNAVAILABLE"
                else -> "NONE"
            }
        val planned =
            if (conflict) routes.map { it.copy(wouldPatchEntries = emptyList()) } else routes
        return AutoAdaptPackageResult(
            event.packageName,
            event.eventType,
            mode,
            apps.size,
            aggregate,
            matched,
            unmatched,
            conflicts,
            planned,
            planned.flatMap { it.wouldPatchEntries }.distinct().size,
            reason,
        )
    }

    private fun blocked(
        event: PendingPackageEvent,
        mode: ActiveThemeMode,
        apps: List<InstalledApp>,
        reason: String,
        status: AutoAdaptSourceStatus,
    ) =
        AutoAdaptPackageResult(
            event.packageName,
            event.eventType,
            mode,
            apps.size,
            status,
            0,
            0,
            0,
            emptyList(),
            0,
            reason,
        )

    private fun ComponentThemeRoute.toAutoPlan(status: AutoAdaptSourceStatus, eligible: Boolean) =
        AutoAdaptRoutePlan(
            packageName,
            launcherActivity,
            targetActivity,
            packageEntry,
            currentActivityEntry,
            currentActivityEntryExisted,
            directMatchedEntries,
            targetFallbackMatchedEntries,
            legacyThemeAliasEntries,
            legacyAliasStatus.name,
            status,
            if (eligible) finalReplacementEntries else emptyList(),
        )
}

class AutoAdaptWorkerDrain(
    private val pending: PendingPackageEvents,
    private val resultSink: AutoAdaptResultSink,
    private val enabled: () -> Boolean,
    private val runEngine: (List<PendingPackageEvent>) -> AutoAdaptDryRunResult,
    private val scheduler: AutoAdaptWorkScheduler,
    private val revision: () -> Long = { 0L },
) {
    fun drain(snapshot: List<PendingPackageEvent>): Boolean =
        runCatching {
                if (!enabled()) return true
                val started = revision()
                val result = runEngine(snapshot)
                synchronized(queueLock) {
                    // REPLACE can cancel a worker while its synchronous parser is still running.
                    // Discard obsolete results before they can overwrite a newer audit.
                    if (!enabled() || !pending.snapshot().containsAll(snapshot)) return true
                    if (revision() != started) {
                        scheduler.enqueue()
                        return true
                    }
                    resultSink.save(result, true)
                    pending.clearProcessed(snapshot)
                    if (pending.snapshot().isNotEmpty()) scheduler.enqueue()
                }
                true
            }
            .getOrDefault(false)
}

class AutoAdaptDryRunWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val pending = PendingPackageStore(applicationContext)
        val snapshot = pending.snapshot()
        if (!AutoAdaptSettingsStore(applicationContext).enabled() || snapshot.isEmpty())
            return Result.success()
        val engine = AutoAdaptDryRunEngine(AndroidAutoAdaptReadOnlyDependencies(applicationContext))
        val ok =
            AutoAdaptWorkerDrain(
                    pending,
                    AutoAdaptDryRunStore(applicationContext),
                    AutoAdaptSettingsStore(applicationContext)::enabled,
                    engine::run,
                    WorkManagerAutoAdaptScheduler(applicationContext),
                    ActiveThemeModeStore(applicationContext)::revision,
                )
                .drain(snapshot)
        return when {
            ok -> Result.success()
            runAttemptCount < 3 -> Result.retry()
            else -> Result.failure()
        }
    }
}

object AutoAdaptReport {
    fun format(result: AutoAdaptDryRunResult, enabled: Boolean) = buildString {
        appendLine("AUTO_ADAPT_DRY_RUN_REPORT")
        appendLine("AUTO_ADAPT_ENABLED=$enabled")
        appendLine("DRY_RUN_ONLY=true")
        appendLine("ROOT_PATH_AVAILABLE=false")
        appendLine("SYSTEM_THEME_MODIFIED=false")
        appendLine("PACKAGE_COUNT=${result.packages.size}")
        result.packages.forEach { p ->
            appendLine()
            appendLine("PACKAGE=${p.packageName}")
            appendLine("EVENT=${p.eventType}")
            appendLine("ACTIVE_MODE=${p.activeMode}")
            appendLine("LAUNCHER_COMPONENTS=${p.launcherComponentCount}")
            appendLine("SOURCE_STATUS=${p.sourceStatus}")
            appendLine("MATCHED_COMPONENTS=${p.matchedComponents}")
            appendLine("UNMATCHED_COMPONENTS=${p.unmatchedComponents}")
            appendLine("CONFLICT_COMPONENTS=${p.conflictComponents}")
            p.routes.forEach { r ->
                appendLine("LAUNCHER_ACTIVITY=${r.launcherActivity}")
                appendLine("TARGET_ACTIVITY=${r.targetActivity?:"NONE"}")
                appendLine("SOURCE_STATUS=${r.sourceStatus}")
                appendLine(
                    "SOURCE_ELIGIBILITY=${if(r.sourceStatus==AutoAdaptSourceStatus.MATERIAL_RENDER_CHECK_DEFERRED)"DEFERRED_PHASE_2" else r.sourceStatus}"
                )
                appendLine("PACKAGE_ENTRY=${r.packageEntry}")
                appendLine("CURRENT_ACTIVITY_ENTRY=${r.currentActivityEntry}")
                appendLine("CURRENT_ACTIVITY_ENTRY_EXISTED=${r.currentActivityEntryExisted}")
                appendLine("DIRECT_MATCHED_ENTRIES=${r.directMatchedEntries.joinToString(",")}")
                appendLine(
                    "TARGET_FALLBACK_MATCHED_ENTRIES=${r.targetFallbackMatchedEntries.joinToString(",")}"
                )
                appendLine(
                    "LEGACY_THEME_ALIAS_ENTRIES=${r.legacyThemeAliasEntries.joinToString(",")}"
                )
                appendLine("LEGACY_ALIAS_STATUS=${r.legacyAliasStatus}")
                appendLine("WOULD_PATCH_ENTRIES=${r.wouldPatchEntries.joinToString(",")}")
            }
            appendLine("WOULD_PATCH_ENTRY_COUNT=${p.wouldPatchEntryCount}")
            appendLine("BLOCK_REASON=${p.blockReason}")
        }
    }
}
