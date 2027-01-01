package com.wikiglobal.iconconverter.ui
import com.wikiglobal.iconconverter.hyperos.ThemeBackupManager

import android.app.Application
import android.net.Uri
import android.graphics.drawable.AdaptiveIconDrawable
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wikiglobal.iconconverter.compiler.XiaomiIconCompiler
import com.wikiglobal.iconconverter.hyperos.ThemeCompatibilityProbe
import com.wikiglobal.iconconverter.hyperos.ThemeCompatibilityReport
import com.wikiglobal.iconconverter.hyperos.HyperOs3IconReplacement
import com.wikiglobal.iconconverter.hyperos.HyperOs3ThemePatcher
import com.wikiglobal.iconconverter.hyperos.SuThemeRootExecutor
import com.wikiglobal.iconconverter.hyperos.ThemeOwnershipState
import com.wikiglobal.iconconverter.hyperos.HyperOsThemeProfile
import com.wikiglobal.iconconverter.hyperos.HyperOsThemeProfileDetector
import com.wikiglobal.iconconverter.hyperos.HyperOsThemeEntryResolver
import com.wikiglobal.iconconverter.hyperos.HyperOsThemeReplacementPlanner
import com.wikiglobal.iconconverter.hyperos.RenderedThemeActivityIcon
import com.wikiglobal.iconconverter.hyperos.ThemeApplicationPlan
import com.wikiglobal.iconconverter.hyperos.ThemeApplicationPlanVerifier
import com.wikiglobal.iconconverter.hyperos.ThemeApplyCompletion
import com.wikiglobal.iconconverter.hyperos.IconPackStyle
import com.wikiglobal.iconconverter.hyperos.IconPackStyleStore
import com.wikiglobal.iconconverter.hyperos.MonetGlyphRenderer
import com.wikiglobal.iconconverter.hyperos.MonetGlyphSource
import com.wikiglobal.iconconverter.hyperos.MonetPalette
import com.wikiglobal.iconconverter.hyperos.MonetPaletteReader
import com.wikiglobal.iconconverter.hyperos.MonochromeResolver
import com.wikiglobal.iconconverter.hyperos.RawAppIconResolver
import com.wikiglobal.iconconverter.hyperos.RawIconCandidate
import com.wikiglobal.iconconverter.hyperos.RawIconSource
import com.wikiglobal.iconconverter.hyperos.LawniconsThemedProvider
import com.wikiglobal.iconconverter.hyperos.LawniconsProviderState
import com.wikiglobal.iconconverter.hyperos.LawniconsProviderStatus
import com.wikiglobal.iconconverter.hyperos.MonetGlyphResult
import com.wikiglobal.iconconverter.hyperos.MaterialOverrideStore
import com.wikiglobal.iconconverter.hyperos.MaterialSourceOverride
import com.wikiglobal.iconconverter.hyperos.AospMonochromeGenerator
import com.wikiglobal.iconconverter.hyperos.MaterialCandidateDiscovery
import com.wikiglobal.iconconverter.hyperos.MaterialSourcePriority
import com.wikiglobal.iconconverter.hyperos.MaterialStyle
import com.wikiglobal.iconconverter.hyperos.MaterialStyleStore
import com.wikiglobal.iconconverter.hyperos.MaterialColorMode
import com.wikiglobal.iconconverter.hyperos.MaterialPaletteFactory
import com.wikiglobal.iconconverter.hyperos.MaterialStyledGlyphRenderer
import com.wikiglobal.iconconverter.hyperos.MaterialGlyphCache
import com.wikiglobal.iconconverter.hyperos.MaterialPaletteResolver
import com.wikiglobal.iconconverter.hyperos.MaterialPaletteResolution
import com.wikiglobal.iconconverter.hyperos.MaterialInstalledStateStore
import com.wikiglobal.iconconverter.hyperos.MaterialInstalledState
import com.wikiglobal.iconconverter.hyperos.AutoRecolorStatus
import com.wikiglobal.iconconverter.hyperos.MaterialPreviewRefreshPolicy
import com.wikiglobal.iconconverter.hyperos.SystemMonetChangeNotifier
import com.wikiglobal.iconconverter.iconpack.AppIconAssignmentStore
import com.wikiglobal.iconconverter.iconpack.IconAssignmentResolver
import com.wikiglobal.iconconverter.iconpack.IconPackIndex
import com.wikiglobal.iconconverter.iconpack.IconPackProvider
import com.wikiglobal.iconconverter.matcher.IconMatcher
import com.wikiglobal.iconconverter.model.AppIconAssignment
import com.wikiglobal.iconconverter.model.IconAssignmentType
import com.wikiglobal.iconconverter.model.IconEntry
import com.wikiglobal.iconconverter.model.IconMatch
import com.wikiglobal.iconconverter.model.IconPack
import com.wikiglobal.iconconverter.model.MatchStatus
import com.wikiglobal.iconconverter.model.XiaomiIconEntry
import com.wikiglobal.iconconverter.parser.IconPackParser
import com.wikiglobal.iconconverter.renderer.IconRenderer
import com.wikiglobal.iconconverter.renderer.AdaptiveIconPackRenderer
import com.wikiglobal.iconconverter.renderer.IconAlphaAnalyzer
import com.wikiglobal.iconconverter.renderer.IconVisualNormalizer
import com.wikiglobal.iconconverter.renderer.IconVisualProfile
import com.wikiglobal.iconconverter.hyperos.IconShape
import com.wikiglobal.iconconverter.repository.InstalledAppsRepository
import com.wikiglobal.iconconverter.autoadapt.ActiveThemeMode
import com.wikiglobal.iconconverter.autoadapt.ActiveThemeModeStore
import com.wikiglobal.iconconverter.autoadapt.loadEntryDrawable
import com.wikiglobal.iconconverter.autoadapt.AutoAdaptDryRunStore
import com.wikiglobal.iconconverter.autoadapt.AutoAdaptSettingsStore
import com.wikiglobal.iconconverter.autoadapt.AutoAdaptSummary
import com.wikiglobal.iconconverter.autoadapt.WorkManagerAutoAdaptScheduler
import com.wikiglobal.iconconverter.autoadapt.PendingPackageStore
import com.wikiglobal.iconconverter.autoadapt.AutoAdaptDisableController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import com.wikiglobal.iconconverter.hyperos.ThemeOperations
import com.wikiglobal.iconconverter.autoadapt.loadMatchedDrawable
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ThemeMode { ICON_PACK, MATERIAL_YOU }
data class MaterialSourceAvailability(val native: Boolean = false, val lawnicons: Boolean = false, val aosp: Boolean = false, val lawniconsProviderStatus: LawniconsProviderStatus = LawniconsProviderStatus.UNINITIALIZED) {
    fun supports(override: MaterialSourceOverride) = when (override) {
        MaterialSourceOverride.AUTO, MaterialSourceOverride.KEEP -> true
        MaterialSourceOverride.NATIVE -> native
        MaterialSourceOverride.LAWNICONS -> lawnicons
        MaterialSourceOverride.AOSP_FORCE -> aosp
    }
}
data class MaterialSourceDiagnostic(
    val packageName: String, val launcherActivity: String,
    val rawActivityType: String, val rawApplicationType: String,
    val nativeAvailable: Boolean, val nativeCandidateSource: String?,
    val lawniconsProviderStatus: LawniconsProviderStatus, val lawniconsMapped: Boolean, val lawniconsDrawableId: Int,
    val aospAdaptiveAvailable: Boolean, val aospCandidateSource: String?, val finalSource: MonetGlyphSource
)
data class MonetUiState(val generationId: Long = 0, val palette: MonetPalette? = null, val dark: Boolean = false, val sources: Map<String, MonetGlyphSource> = emptyMap(), val generated: Map<String, ByteArray> = emptyMap(), val availability: Map<String, MaterialSourceAvailability> = emptyMap(), val overrides: Map<String, MaterialSourceOverride> = emptyMap(), val diagnostics: Map<String, MaterialSourceDiagnostic> = emptyMap(), val lawniconsProvider: LawniconsProviderState = LawniconsProviderState(), val style: MaterialStyle = MaterialStyle(), val timestamp: Long = 0, val previewBitmaps: Map<String, android.graphics.Bitmap> = emptyMap(), val paletteResolution: MaterialPaletteResolution? = null, val previewTargetSize: Int = HyperOsThemeProfileDetector.FALLBACK_SIZE) {
    val available get() = palette != null
    fun sourceCount(source: MonetGlyphSource) = sources.values.count { it == source }
}
enum class LauncherRefreshStatus { SUCCESS, FAILED }
data class ThemeApplySummary(val mode: String, val generatedComponents: Int, val plannedComponents: Int, val existingActivityRouteComponents: Int, val packageOnlyComponents: Int, val existingActivityEntriesMatched: Int, val legacyAliasComponents: Int, val packageBaseEntries: Int, val activityAliasEntries: Int, val totalReplacements: Int, val unroutedComponents: Int, val entryConflicts: Int, val patchVerified: Boolean, val archiveInstallVerified: Boolean, val launcherRefreshStatus: LauncherRefreshStatus)
data class ThemeRouteDiagnostic(
    val packageName: String,
    val launcherActivity: String,
    val targetActivity: String?,
    val currentActivityEntry: String,
    val currentActivityEntryExisted: Boolean,
    val directMatchedEntries: List<String>,
    val targetFallbackMatchedEntries: List<String>,
    val legacyThemeAliasEntries: List<String>,
    val legacyAliasStatus: String,
    val finalReplacementEntries: List<String>
)
private data class AppliedThemeResult(val plan: ThemeApplicationPlan, val archiveSha: String, val refreshStatus: LauncherRefreshStatus)

data class ConverterUiState(
    val loading: Boolean = true,
    val iconPack: IconPack? = null,
    val iconPacks: List<IconPack> = emptyList(),
    val activeIconPackId: String? = null,
    val matches: List<IconMatch> = emptyList(),
    val iconPickerApp: com.wikiglobal.iconconverter.model.InstalledApp? = null,
    val pickerIconPackId: String? = null,
    val pickerError: String? = null,
    val iconSearchQuery: String = "",
    val iconSearchResults: List<IconEntry> = emptyList(),
    val iconPreviews: IconPackPreviewBitmaps = IconPackPreviewBitmaps(),
    val launcherActivityCount: Int = 0,
    val uniquePackageCount: Int = 0,
    val iconPackMappedMatchCount: Int = 0,
    val iconPackResolvedMatchCount: Int = 0,
    val diagnosticReport: ThemeCompatibilityReport? = null,
    val diagnosticRunning: Boolean = false,
    val diagnosticMessage: String? = null,
    val rootAvailable: Boolean = false,
    val rootPromptVisible: Boolean = false,
    val themeOperationRunning: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.ICON_PACK,
    val iconPackStyle: IconPackStyle = IconPackStyle(),
    val themeOwnership: ThemeOwnershipState = ThemeOwnershipState.Unmanaged,
    val themeProfile: HyperOsThemeProfile? = null,
    val themeBaseSha: String? = null,
    val rebaseConfirmationRequired: Boolean = false,
    val monet: MonetUiState = MonetUiState(),
    val lastApplySummary: ThemeApplySummary? = null,
    val autoAdaptEnabled: Boolean = false,
    val pendingCount: Int = 0,
    val packIssues: List<String> = emptyList(),
    val catalogDamaged: Boolean = false,
    val autoAdaptSummary: AutoAdaptSummary = AutoAdaptSummary(),
    val lastApplyRoutes: List<ThemeRouteDiagnostic> = emptyList(),
    val message: String? = null
) {
    /** Legacy/appfilter mapping matches; this does not prove that an IconEntry/resource exists. */
    val matchedCount get() = matches.count { it.status != MatchStatus.UNMATCHED && it.status != MatchStatus.CONFLICT }
    val unmatchedCount get() = matches.count { it.status == MatchStatus.UNMATCHED }
    val conflictCount get() = matches.count { it.status == MatchStatus.CONFLICT }
    val dynamicCalendarCount get() = matches.count { it.dynamicCalendar?.dayDrawables?.isNotEmpty() == true }
}

internal fun ConverterUiState.withMatchPreview(
    active: IconPack?, packs: List<IconPack>, resolved: List<IconMatch>, previews: IconPackPreviewBitmaps,
    mappedCount: Int, resolvedCount: Int
): ConverterUiState {
    val picker = packs.firstOrNull { it.id == pickerIconPackId } ?: active
    return copy(
        iconPack = active, iconPacks = packs, activeIconPackId = active?.id,
        pickerIconPackId = if (iconPickerApp == null) null else picker?.id,
        matches = resolved, iconPreviews = previews,
        launcherActivityCount = resolved.size, uniquePackageCount = resolved.map { it.app.packageName }.distinct().size,
        iconPackMappedMatchCount = mappedCount, iconPackResolvedMatchCount = resolvedCount,
        iconSearchResults = iconPickerApp?.let { IconPackIndex.search(picker?.entries.orEmpty(), iconSearchQuery, it) }.orEmpty()
    )
}

class IconConverterViewModel(application: Application) : AndroidViewModel(application) {
    private val iconPackProvider = IconPackProvider(application)
    private val assignmentStore = AppIconAssignmentStore(application)
    private val appsRepository = InstalledAppsRepository(application)
    private val rootExecutor = SuThemeRootExecutor()
    private val rawIconResolver = RawAppIconResolver(application)
    private val lawniconsProvider = LawniconsThemedProvider(application)
    private val overrideStore = MaterialOverrideStore(application)
    private val styleStore = MaterialStyleStore(application)
    private val iconPackStyleStore = IconPackStyleStore(application)
    private val paletteResolver = MaterialPaletteResolver(application)
    private val materialGlyphCache = linkedMapOf<String, MonetGlyphResult>()
    private val glyphDiskCache = MaterialGlyphCache(application)
    private val installedMaterialStore = MaterialInstalledStateStore(application)
    private val previewRefreshMutex = Mutex()
    private val backupManager = ThemeOperations.manager(application, rootExecutor)
    private val activeThemeModeStore = ActiveThemeModeStore(application)
    private val autoAdaptSettingsStore = AutoAdaptSettingsStore(application)
    private val autoAdaptDryRunStore = AutoAdaptDryRunStore(application)
    /** Guards the picker request epoch so only the newest, still-open picker interaction can save. */
    private val pickerRequests = PickerRequestGate()

    /** Test seam: production decodes on IO; tests can hold and release the decode step. */
    internal var decodePickerEntry: suspend (IconPack, IconEntry) -> android.graphics.drawable.Drawable? =
        { pack, entry -> withContext(Dispatchers.IO) { pack.loadEntryDrawable(entry) } }
    private val _uiState = MutableStateFlow(ConverterUiState())
    val uiState: StateFlow<ConverterUiState> = _uiState.asStateFlow()
    private val pendingEvents = PendingPackageStore(application)
    private val stopObservingPending = pendingEvents.observePending(::refreshAutoAdaptSummary)
    private val stopObservingAudit = autoAdaptDryRunStore.observeSummary(::refreshAutoAdaptSummary)

    override fun onCleared() {
        stopObservingPending()
        stopObservingAudit()
        super.onCleared()
    }

    init {
        reloadApps()
        _uiState.value = _uiState.value.copy(autoAdaptEnabled = autoAdaptSettingsStore.enabled(), pendingCount = pendingEvents.snapshot().size, autoAdaptSummary = autoAdaptDryRunStore.summary())
        viewModelScope.launch {
            SystemMonetChangeNotifier.changes.collect {
                refreshSystemMonetPreviewIfChanged()
            }
        }
    }

    /** Explicit only: app startup never asks for su authorization. */
    private suspend fun detectRoot(): Boolean {
        val result = withContext(Dispatchers.IO) {
            val available = rootExecutor.isRootAvailable()
            if (!available) Triple(false, ThemeOwnershipState.Unmanaged, null) else {
                val profileFile = java.io.File(getApplication<Application>().filesDir, "staging/profile-icons.zip").also { it.parentFile?.mkdirs() }
                val profileSource = if (rootExecutor.overlayAbsent()) SuThemeRootExecutor.DEFAULT_ICONS else SuThemeRootExecutor.ACTIVE_ICONS
                val profile = rootExecutor.copySystemFileTo(profileSource, profileFile).takeIf { it.success }?.let { HyperOsThemeProfileDetector.detect(profileFile) }
                Triple(true, backupManager.ownershipState(), profile)
            }
        }
        val current = _uiState.value
        // A failed refresh must not discard an already confirmed target profile and
        // silently return its canonical previews to the 250px fallback.
        val resolvedProfile = result.third ?: current.themeProfile
        val targetSize = resolvedProfile?.staticIconSize ?: HyperOsThemeProfileDetector.FALLBACK_SIZE
        val rerendered = withContext(Dispatchers.Default) { rerenderCachedMaterial(current.monet, targetSize) }
        _uiState.value = current.copy(rootAvailable = result.first, themeOwnership = result.second, themeProfile = resolvedProfile, themeBaseSha = backupManager.currentSession()?.original?.sha256, monet = rerendered, message = backupManager.recoveryNotice() ?: if (result.first) "Root 可用" else "Root 不可用")
        return result.first
    }

    fun checkRoot() = viewModelScope.launch { detectRoot() }

    /**
     * Single user action for "应用到桌面": root is detected automatically and a granted device applies
     * directly without a second tap. Only a device without root gets the explanatory dialog.
     */
    fun onApplyRequested() = viewModelScope.launch {
        val before = _uiState.value
        if (before.themeOperationRunning) return@launch
        if (!before.rootAvailable) {
            val available = detectRoot()
            val after = _uiState.value
            if (!available) {
                _uiState.update { it.copy(rootPromptVisible = true) }
                return@launch
            }
            // Stale-intent guard: the preview/mode must still be the same applicable one after detection.
            val action = workbenchAction(after)
            if (after.themeMode != before.themeMode || action?.kind != WorkbenchActionKind.APPLY || action.unavailableReason != null) return@launch
        }
        applyCurrentModeToSystem()
    }

    fun dismissRootPrompt() { _uiState.update { it.copy(rootPromptVisible = false) } }

    fun selectThemeMode(mode: ThemeMode) {
        _uiState.value = _uiState.value.copy(themeMode = mode)
        if (mode == ThemeMode.MATERIAL_YOU) refreshSystemMonetPreviewIfChanged()
    }

    private data class ResolvedMaterialComponent(
        val key: String,
        val glyph: MonetGlyphResult,
        val availability: MaterialSourceAvailability,
        val override: MaterialSourceOverride,
        val diagnostic: MaterialSourceDiagnostic
    )

    /** Previews canonical PNGs at the known baseline target size, with a transparent 250 fallback before Root inspection. */
    fun generateMonetPreview() = viewModelScope.launch {
        _uiState.value = _uiState.value.copy(loading = true, message = null)
        runCatching { withContext(Dispatchers.Default) {
            val style = styleStore.get()
            val resolution = paletteResolver.resolve(style) ?: error("当前系统/壁纸 Monet 调色板不可用")
            val palette = resolution.palette
            val dark = (getApplication<Application>().resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val targetSize = _uiState.value.themeProfile?.staticIconSize ?: HyperOsThemeProfileDetector.FALLBACK_SIZE
            val sources = linkedMapOf<String, MonetGlyphSource>()
            val pngs = linkedMapOf<String, ByteArray>()
            val availability = linkedMapOf<String, MaterialSourceAvailability>()
            val overrides = linkedMapOf<String, MaterialSourceOverride>()
            val diagnostics = linkedMapOf<String, MaterialSourceDiagnostic>()
            val providerState = lawniconsProvider.load()
            _uiState.value.matches.forEach { match ->
                val resolved = resolveMaterialComponent(match)
                sources[resolved.key] = resolved.glyph.source
                availability[resolved.key] = resolved.availability
                overrides[resolved.key] = resolved.override
                diagnostics[resolved.key] = resolved.diagnostic
                materialGlyphCache[resolved.key] = resolved.glyph
                glyphDiskCache.save(resolved.key, resolved.glyph)
                MaterialStyledGlyphRenderer.render(resolved.glyph, palette, dark, style.shape, targetSize, iconVisualProfile)?.let { pngs[resolved.key] = it }
            }
            MonetUiState(
                System.nanoTime(), palette, dark, sources, pngs, availability, overrides,
                diagnostics, providerState, style, System.currentTimeMillis(),
                emptyMap(),
                resolution,
                targetSize
            )
        } }.onSuccess { monet -> _uiState.value = _uiState.value.copy(loading = false, themeMode = ThemeMode.MATERIAL_YOU, monet = monet, message = "已生成 ${monet.generated.size} 个 Material You 预览") }
            .onFailure { error -> _uiState.value = _uiState.value.copy(loading = false, message = error.message ?: "Material You 预览失败") }
    }

    /** Saves a user choice and only replaces that component's source/PNG. Existing previews remain byte-identical. */
    fun setMaterialOverride(componentKey: String, override: MaterialSourceOverride) {
        overrideStore.set(componentKey, override)
        regenerateMonetComponent(componentKey)
    }

    fun regenerateMonetComponent(componentKey: String) = viewModelScope.launch {
        val snapshot = _uiState.value
        val monet = snapshot.monet.takeIf { it.available } ?: return@launch
        val match = snapshot.matches.firstOrNull { componentKey(it) == componentKey } ?: return@launch
        runCatching { withContext(Dispatchers.Default) {
            val providerState = lawniconsProvider.load()
            val resolved = resolveMaterialComponent(match)
            val sources = monet.sources.toMutableMap().apply { put(componentKey, resolved.glyph.source) }
            val availability = monet.availability.toMutableMap().apply { put(componentKey, resolved.availability) }
            val overrides = monet.overrides.toMutableMap().apply { put(componentKey, resolved.override) }
            val diagnostics = monet.diagnostics.toMutableMap().apply { put(componentKey, resolved.diagnostic) }
            val generated = monet.generated.toMutableMap().apply {
                materialGlyphCache[componentKey] = resolved.glyph
                glyphDiskCache.save(componentKey, resolved.glyph)
                MaterialStyledGlyphRenderer.render(resolved.glyph, monet.palette!!, monet.dark, monet.style.shape, monet.previewTargetSize, iconVisualProfile)?.let { put(componentKey, it) } ?: remove(componentKey)
            }
            monet.copy(generationId = System.nanoTime(), sources = sources, generated = generated, previewBitmaps = emptyMap(), availability = availability, overrides = overrides, diagnostics = diagnostics, lawniconsProvider = providerState, timestamp = System.currentTimeMillis())
        } }.onSuccess { updated ->
            _uiState.value = _uiState.value.copy(monet = updated, message = "已更新该应用的 Material You 预览")
        }.onFailure { error -> _uiState.value = _uiState.value.copy(message = error.message ?: "更新 Material You 预览失败") }
    }

    private fun resolveMaterialComponent(match: IconMatch): ResolvedMaterialComponent {
        val key = componentKey(match)
        val candidates = rawIconResolver.candidates(match.app)
        val nativeCandidate = MaterialCandidateDiscovery.firstAvailable(candidates.inPriorityOrder.map { candidate ->
            candidate.source to MonochromeResolver.nativeOrNull(candidate.drawable)?.takeIf { it.alphaMask != null }
        })
        val native = nativeCandidate?.second
        val themed = lawniconsProvider.lookup(match.app.packageName)
        val lawnGlyph = themed?.let { entry -> lawniconsProvider.drawable(entry)?.let { drawable -> lawniconsProvider.alphaMask(drawable)?.let { mask -> MonetGlyphResult(mask, MonetGlyphSource.LAWNICONS_PACKAGE, null) } } }
        val aospCandidate = MaterialCandidateDiscovery.firstAvailable(candidates.inPriorityOrder.map { candidate ->
            candidate.source to (candidate.drawable as? AdaptiveIconDrawable)?.let(AospMonochromeGenerator::generate)?.takeIf { it.alphaMask != null }
        })
        val aosp = aospCandidate?.second
        val providerState = lawniconsProvider.state
        val availability = MaterialSourceAvailability(native != null, lawnGlyph != null, aosp != null, providerState.status)
        val auto = MaterialSourcePriority.automatic(native, lawnGlyph, aosp)
            ?: MonetGlyphResult(null, MonetGlyphSource.UNAVAILABLE_LEGACY, null, MonetGlyphSource.UNAVAILABLE_LEGACY)
        val requested = overrideStore.get(key)
        val glyph = when (requested) {
            MaterialSourceOverride.AUTO -> auto
            MaterialSourceOverride.NATIVE -> native ?: auto
            MaterialSourceOverride.LAWNICONS -> lawnGlyph ?: auto
            MaterialSourceOverride.AOSP_FORCE -> aosp ?: auto
            MaterialSourceOverride.KEEP -> MonetGlyphResult(null, MonetGlyphSource.MANUAL_KEEP, null, MonetGlyphSource.MANUAL_KEEP)
        }
        // The sheet hides unavailable choices. If a stale persisted override becomes unavailable,
        // AUTO is selected safely rather than attempting a different forced source.
        val effectiveOverride = if (availability.supports(requested)) requested else MaterialSourceOverride.AUTO
        val diagnostic = MaterialSourceDiagnostic(
            match.app.packageName, match.app.launcherActivity,
            candidates.activityResource.drawable.typeName(), candidates.applicationResource.drawable.typeName(),
            native != null, nativeCandidate?.first?.name,
            providerState.status, themed != null, themed?.drawableResourceId ?: 0,
            aosp != null, aospCandidate?.first?.name, glyph.source
        )
        return ResolvedMaterialComponent(key, glyph, availability, effectiveOverride, diagnostic)
    }

    private fun componentKey(match: IconMatch) = match.app.packageName + "#" + match.app.launcherActivity
    private fun android.graphics.drawable.Drawable?.typeName() = this?.javaClass?.simpleName ?: "NOT_FOUND"

    /** Style changes only re-render cached glyph masks; provider discovery and source policy stay untouched. */
    fun updateMaterialStyle(style: MaterialStyle) = viewModelScope.launch {
        styleStore.set(style)
        val current = _uiState.value.monet
        if (!current.available || materialGlyphCache.isEmpty()) {
            _uiState.value = _uiState.value.copy(monet = current.copy(style = style)); return@launch
        }
        val resolution = withContext(Dispatchers.Default) { paletteResolver.resolve(style) } ?: return@launch
        val palette = resolution.palette
        val rendered = withContext(Dispatchers.Default) { materialGlyphCache.mapNotNull { (key, glyph) -> MaterialStyledGlyphRenderer.render(glyph, palette, current.dark, style.shape, current.previewTargetSize, iconVisualProfile)?.let { key to it } }.toMap() }

        _uiState.value = _uiState.value.copy(monet = current.copy(generationId = System.nanoTime(), palette = palette, generated = rendered, previewBitmaps = emptyMap(), paletteResolution = resolution, style = style, timestamp = System.currentTimeMillis()), message = "已按新颜色/形状重新渲染预览")
    }

    fun updateIconPackStyle(style: IconPackStyle) = viewModelScope.launch {
        iconPackStyleStore.set(style)
        _uiState.update { it.copy(iconPackStyle = style) }
        val snapshot = _uiState.value
        val previews = withContext(Dispatchers.Default) { prepareIconPackPreviews(snapshot.matches, snapshot.iconPack, style.shape, snapshot.iconPacks.associateBy { it.id }) }
        _uiState.update { current ->
            if (current.matches !== snapshot.matches || current.iconPackStyle != style) current
            else current.copy(iconPreviews = previews)
        }
    }

    private fun invalidatePickerRequests() = pickerRequests.invalidate()

    /** Test seam: installs loaded packs and opens the picker for [app] without touching storage. */
    internal fun installPickerForTest(packs: List<IconPack>, app: com.wikiglobal.iconconverter.model.InstalledApp) {
        val active = packs.firstOrNull()
        _uiState.value = _uiState.value.copy(
            loading = false,
            iconPacks = packs,
            iconPack = active,
            activeIconPackId = active?.id,
            iconPickerApp = app,
            pickerIconPackId = active?.id,
            iconSearchQuery = app.label,
            iconSearchResults = active?.entries.orEmpty(),
            pickerError = null,
        )
    }

    fun openIconPicker(app: com.wikiglobal.iconconverter.model.InstalledApp) {
        invalidatePickerRequests()
        val state = _uiState.value
        val pack = state.iconPack ?: return
        val pickerPack = state.iconPacks.firstOrNull { it.id == state.activeIconPackId } ?: pack
        val results = IconPackIndex.search(pickerPack.entries, app.label, app)
        logPickerSearch(pickerPack, app, app.label, results)
        _uiState.value = state.copy(iconPickerApp = app, pickerIconPackId = pickerPack.id, pickerError = null, iconSearchQuery = app.label, iconSearchResults = results)
    }

    fun closeIconPicker() {
        invalidatePickerRequests()
        _uiState.value = _uiState.value.copy(iconPickerApp = null, pickerIconPackId = null, pickerError = null)
    }

    fun selectPickerIconPack(iconPackId: String) {
        invalidatePickerRequests()
        val state = _uiState.value
        val app = state.iconPickerApp ?: return
        val pack = state.iconPacks.firstOrNull { it.id == iconPackId } ?: return
        val results = IconPackIndex.search(pack.entries, app.label, app)
        logPickerSearch(pack, app, app.label, results)
        _uiState.value = state.copy(pickerIconPackId = pack.id, pickerError = null, iconSearchQuery = app.label, iconSearchResults = results)
    }

    fun searchIcons(query: String) {
        val state = _uiState.value
        val app = state.iconPickerApp ?: return
        val pack = state.iconPacks.firstOrNull { it.id == state.pickerIconPackId } ?: state.iconPack ?: return
        val results = IconPackIndex.search(pack.entries, query, app)
        logPickerSearch(pack, app, query, results)
        _uiState.value = state.copy(iconSearchQuery = query, iconSearchResults = results)
    }

    fun chooseIcon(entry: IconEntry) = viewModelScope.launch {
        val state = _uiState.value
        val app = state.iconPickerApp ?: return@launch
        val pack = state.iconPacks.firstOrNull { it.id == entry.iconPackId } ?: state.iconPack ?: return@launch
        // Only decoding runs off the main thread. After it returns, the stale check, the mapping save
        // and closing the matching picker all run synchronously on main, so a slow earlier request can
        // neither overwrite a newer choice nor close a picker that was reopened for another app.
        val requestId = pickerRequests.begin()
        _uiState.update { it.copy(pickerError = null) }
        // A manual choice is only persisted when the icon really decodes; otherwise keep the picker
        // open and report it instead of saving a mapping that cannot be applied.
        val drawable = decodePickerEntry(pack, entry)
        if (!pickerRequests.isCurrent(requestId)) return@launch
        val current = _uiState.value
        if (current.iconPickerApp?.packageName != app.packageName) return@launch
        if (drawable == null) {
            _uiState.update { it.copy(pickerError = "该图标资源无法读取，未保存选择") }
            return@launch
        }
        val assignment = AppIconAssignment(app.packageName, pack.id, entry.resourceName, IconAssignmentType.MANUAL, resourceIdentifier = entry.resourceIdentifier)
        assignmentStore.save(assignment)
        recomputeMatches(
            current.copy(iconPickerApp = null, pickerIconPackId = null, pickerError = null),
            current.matches.map { it.app }, current.iconPacks, current.activeIconPackId ?: pack.id,
        )
    }

    fun restoreAutomaticIcon(appIdentifier: String) {
        invalidatePickerRequests()
        assignmentStore.remove(appIdentifier)
        val state = _uiState.value
        recomputeMatches(state, state.matches.map { it.app }, state.iconPacks, state.activeIconPackId)
    }

    fun setActiveIconPack(id: String) {
        iconPackProvider.setActiveId(id)
        val state = _uiState.value
        recomputeMatches(state, state.matches.map { it.app }, state.iconPacks, id)
    }

    fun rebuildCatalog() {
        if (_uiState.value.loading || _uiState.value.themeOperationRunning) return
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, message = null) }
            try {
                val (apps, packs) = withContext(Dispatchers.IO) {
                    val apps = appsRepository.launcherApps()
                    apps to iconPackProvider.rebuildCatalog()
                }
                val active = iconPackProvider.activeId()?.takeIf { id -> packs.any { it.id == id } }
                    ?: packs.firstOrNull()?.id
                val state = _uiState.value.copy(loading = false, catalogDamaged = false,
                    iconPacks = packs, activeIconPackId = active, packIssues = iconPackProvider.issues,
                    iconPickerApp = null, message = "已重建目录，恢复 ${packs.size} 个图标包")
                recomputeMatches(state, apps, packs, active)
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                _uiState.update { it.copy(loading = false, message = failure.message ?: "目录重建失败") }
            }
        }
    }

    fun deleteIconPack(id: String) {
        viewModelScope.launch {
            val previous = _uiState.value
            if (previous.catalogDamaged || previous.loading) return@launch
            val remaining = previous.iconPacks.filterNot { it.id == id }
            val active = if (previous.activeIconPackId == id) remaining.firstOrNull()?.id else previous.activeIconPackId?.takeIf { value -> remaining.any { it.id == value } }
            try {
                withContext(Dispatchers.IO) {
                    iconPackProvider.delete(id)
                    assignmentStore.removeForPack(id)
                    active?.let(iconPackProvider::setActiveId)
                }
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                _uiState.update { it.copy(catalogDamaged = iconPackProvider.catalogDamaged,
                    message = failure.message ?: "删除失败，已保留映射") }
                return@launch
            }
            val state = _uiState.value.copy(catalogDamaged = iconPackProvider.catalogDamaged, packIssues = iconPackProvider.issues, iconPacks = remaining, iconPack = remaining.firstOrNull { it.id == active }, activeIconPackId = active, iconPickerApp = null)
            recomputeMatches(state, state.matches.map { it.app }, remaining, active)
        }
    }

    /**
     * Repaints an existing System Monet preview from cached masks only.  It is
     * intentionally independent from provider discovery, WorkManager, Root and
     * the installed-theme recolor path.
     */
    fun refreshSystemMonetPreviewIfChanged() = viewModelScope.launch {
        previewRefreshMutex.withLock {
            val current = _uiState.value.monet
            if (current.style.colorMode !in setOf(MaterialColorMode.SYSTEM_MONET, MaterialColorMode.WALLPAPER_AUTO) ||
                !current.available || materialGlyphCache.isEmpty()) return@withLock
            val resolution = withContext(Dispatchers.Default) { paletteResolver.resolve(current.style) } ?: return@withLock
            val newPalette = resolution.palette
            val refreshPlan = MaterialPreviewRefreshPolicy.plan(
                    current.style.colorMode,
                    current.palette?.hash(),
                    resolution.renderHash,
                    materialGlyphCache.isNotEmpty(),
                    current.paletteResolution?.wallpaperStateHash,
                    resolution.wallpaperStateHash
                )
            if (!refreshPlan.rerender) {
                // Secondary/tertiary wallpaper swatches may change without changing
                // the primary-derived palette. Update only the resolver metadata.
                if (current.paletteResolution?.wallpaperStateHash != resolution.wallpaperStateHash || current.paletteResolution == null) {
                    _uiState.value = _uiState.value.copy(monet = current.copy(
                        paletteResolution = resolution,
                        timestamp = System.currentTimeMillis()
                    ))
                }
                return@withLock
            }
            val rendered = withContext(Dispatchers.Default) {
                materialGlyphCache.mapNotNull { (key, glyph) ->
                    MaterialStyledGlyphRenderer.render(glyph, newPalette, current.dark, current.style.shape, current.previewTargetSize, iconVisualProfile)
                        ?.let { key to it }
                }.toMap()
            }

            // Preserve source/override/availability/diagnostic maps verbatim. A palette
            // refresh is serialized rendering work only, never source discovery.
            _uiState.value = _uiState.value.copy(monet = current.copy(
                generationId = System.nanoTime(),
                palette = newPalette,
                generated = rendered,
                previewBitmaps = emptyMap(),
                paletteResolution = resolution,
                timestamp = System.currentTimeMillis()
            ))
        }
    }

    /** Re-renders only already-resolved glyph masks. Provider and source discovery are deliberately not invoked. */
    private fun rerenderCachedMaterial(current: MonetUiState, targetSize: Int): MonetUiState {
        if (!current.available || current.previewTargetSize == targetSize || materialGlyphCache.isEmpty()) return current
        val rendered = materialGlyphCache.mapNotNull { (key, glyph) ->
            MaterialStyledGlyphRenderer.render(glyph, current.palette!!, current.dark, current.style.shape, targetSize, iconVisualProfile)?.let { key to it }
        }.toMap()

        return current.copy(generationId = System.nanoTime(), generated = rendered, previewBitmaps = emptyMap(), previewTargetSize = targetSize, timestamp = System.currentTimeMillis())
    }

    private fun themeOperation(block: suspend () -> Unit) = viewModelScope.launch {
        val accepted = ThemeOperations.tryRun {
            _uiState.update { it.copy(themeOperationRunning = true) }
            try {
                block()
            } finally {
                _uiState.update { it.copy(themeOperationRunning = false) }
            }
        }
        if (!accepted) _uiState.update { it.copy(message = "主题操作正在进行，请稍后重试") }
    }

    fun applyMonetToSystem() = themeOperation { applyMonet() }
    private suspend fun applyMonet() {
        val state = _uiState.value
        _uiState.value = state.copy(themeOperationRunning = true, message = null)
        runCatching { withContext(Dispatchers.IO) {
            check(rootExecutor.isRootAvailable()) { "Root 不可用，未修改系统主题" }
            val monet = state.monet.takeIf { it.available && it.generated.isNotEmpty() } ?: error("请先生成 Material You 预览")
            check(backupManager.ownershipState() !is ThemeOwnershipState.ExternalChanged) { "当前图标主题已更换，需要先确认以当前主题为基础" }
            val session = backupManager.ensureOriginalBackup("UNKNOWN", "UNKNOWN").getOrThrow()
            val base = session.backup
            val profile = HyperOsThemeProfileDetector.detect(base)
            val canonicalMonet = rerenderCachedMaterial(monet, profile.staticIconSize)
            check(canonicalMonet.previewTargetSize == profile.staticIconSize) { "无法将 Material 预览重渲染为当前主题尺寸" }
            // Publish the rerender before patching so the visible preview and the
            // bytes about to be installed are the same canonical PNGs.
            _uiState.value = _uiState.value.copy(themeProfile = profile, monet = canonicalMonet)
            // Apply consumes the exact current canonical preview bytes. It never independently renders a second output set.
            val plan = themedReplacements(base, state.matches.mapNotNull { match -> canonicalMonet.generated[componentKey(match)]?.let { match to it } })
            check(plan.entryConflicts.isEmpty()) { "ENTRY_CONFLICT: ${plan.entryConflicts.joinToString { it.entryName }}" }
            check(plan.generatedComponentCount == plan.plannedComponentCount) { "UNROUTED_COMPONENT" }
            check(plan.replacements.isNotEmpty()) { "没有可应用的 Material You 图标" }
            val patched = java.io.File(getApplication<Application>().filesDir, "staging/patched-monet-icons.zip")
            HyperOs3ThemePatcher.patch(base, patched, plan.replacements, profile.staticIconSize)
            check(ThemeApplicationPlanVerifier.verify(patched, plan)) { "PATCH_PLAN_BYTES_VERIFICATION_FAILED" }
            val (installed, restarted) = backupManager.applyAndRestart(patched, "system-monet", "MATERIAL_YOU", monet.palette!!.hash())
            AppliedThemeResult(plan, installed.lastInstalledSha256.orEmpty(), if (restarted) LauncherRefreshStatus.SUCCESS else LauncherRefreshStatus.FAILED)
        } }.onSuccess { applied ->
            val monet = _uiState.value.monet
            installedMaterialStore.save(MaterialInstalledState(true, monet.style.colorMode, monet.palette!!.hash(), monet.style.customSeedColor, monet.style.shape, monet.dark, System.currentTimeMillis(), applied.archiveSha, monet.style.followWallpaperMonet, AutoRecolorStatus.IDLE))
            activeThemeModeStore.set(ActiveThemeMode.MATERIAL_YOU)
            _uiState.value = _uiState.value.copy(themeOperationRunning = false, lastApplySummary = summary("MATERIAL_YOU", applied), lastApplyRoutes = routeDiagnostics(applied), message = applyMessage(applied))
        }
            .onFailure { error -> _uiState.value = _uiState.value.copy(themeOperationRunning = false, message = error.message ?: "Material You 应用失败") }
    }

    private fun reloadApps() = viewModelScope.launch {
        val apps = withContext(Dispatchers.IO) { appsRepository.launcherApps() }
        val packs = withContext(Dispatchers.IO) { assignmentStore.loadAll(); iconPackProvider.loadPersisted() }
        val activeId = iconPackProvider.activeId()?.takeIf { id -> packs.any { it.id == id } } ?: packs.firstOrNull()?.id
        if (activeId != null && iconPackProvider.activeId() == null) iconPackProvider.setActiveId(activeId)
        val state = _uiState.value.copy(loading = false, packIssues = iconPackProvider.issues.toList(), catalogDamaged = iconPackProvider.catalogDamaged, iconPackStyle = iconPackStyleStore.get(), iconPacks = packs, activeIconPackId = activeId)
        recomputeMatches(state, apps, packs, activeId)
    }

    fun selectApk(uri: Uri) = viewModelScope.launch {
        _uiState.value = _uiState.value.copy(loading = true, message = null)
        runCatching {
            withContext(Dispatchers.IO) {
                assignmentStore.loadAll()
                val pack = iconPackProvider.import(uri)
                val apps = appsRepository.launcherApps()
                Triple(pack, apps, iconPackProvider.loadedPacks())
            }
        }.onSuccess { (pack, apps, packs) ->
            viewModelScope.launch {
                val diagnosticMessage = pack.diagnostics.takeIf { it.resourceIndexFailed }
                    ?.let { "图标包映射已读取，但图标资源索引失败（${it.summary}）" }
                recomputeMatches(_uiState.value.copy(loading = false, packIssues = iconPackProvider.issues.toList(), catalogDamaged = iconPackProvider.catalogDamaged, iconPacks = packs, activeIconPackId = pack.id, monet = MonetUiState(), message = diagnosticMessage), apps, packs, pack.id)
            }
        }.onFailure { error ->
            _uiState.value = _uiState.value.copy(loading = false, catalogDamaged = iconPackProvider.catalogDamaged, message = error.message ?: "解析 APK 失败")
        }
    }

    private var matchRevision = 0L
    private var matchJob: Job? = null

    /** Waits until the newest match recomputation (for example right after a manual pick) has published. */
    private suspend fun awaitLatestMatches() {
        while (true) {
            val job = matchJob ?: return
            job.join()
            if (matchJob === job) return
        }
    }

    private fun recomputeMatches(base: ConverterUiState, apps: List<com.wikiglobal.iconconverter.model.InstalledApp>, packs: List<IconPack>, activeId: String?) {
        val revision = ++matchRevision
        // Publish caller-owned changes before yielding. Only merge preview fields on completion.
        _uiState.value = base
        matchJob = viewModelScope.launch {
            val active = packs.firstOrNull { it.id == activeId }
            val enriched = active?.let { IconPackIndex.enrich(it, apps) }
            val normalizedPacks = packs.map { pack -> if (pack.id == enriched?.id) enriched else IconPackIndex.enrich(pack, apps) }
            val assignments = assignmentStore.all().map { assignment ->
                val source = normalizedPacks.firstOrNull { it.id == assignment.iconPackId }
                val available = source?.entries?.any {
                    it.resourceName == assignment.resourceName && (assignment.resourceIdentifier == 0 || it.resourceIdentifier == assignment.resourceIdentifier)
                } == true
                if (available != assignment.sourceAvailable) assignment.copy(sourceAvailable = available) else assignment
            }.associateBy { it.appIdentifier }
            val legacy = if (enriched == null) apps.map { IconMatch(it, MatchStatus.UNMATCHED, com.wikiglobal.iconconverter.model.MatchConfidence.NONE) }
                else IconMatcher.match(apps, enriched.mappings, enriched.calendars)
            val matches = if (enriched == null) legacy else legacy.map { match ->
                IconAssignmentResolver.resolve(match.app, enriched, normalizedPacks.associateBy { it.id }, assignments, match)
            }
            val mappedMatchCount = legacy.count { it.status != MatchStatus.UNMATCHED && it.status != MatchStatus.CONFLICT }
            val resolvedMatchCount = legacy.count { legacyMatch ->
                val name = legacyMatch.drawableName ?: return@count false
                enriched?.entries?.any { it.resourceName == name } == true
            }
            Log.i("IconPackRuntime", "pack=${enriched?.packageName ?: "none"} mappingMatches=$mappedMatchCount/${apps.size} resourceMatches=$resolvedMatchCount/${apps.size} entries=${enriched?.entries?.size ?: 0} mappings=${enriched?.mappings?.size ?: 0}")
            var previews: IconPackPreviewBitmaps
            var shape: IconShape
            do {
                shape = _uiState.value.iconPackStyle.shape
                previews = withContext(Dispatchers.Default) {
                    prepareIconPackPreviews(matches, enriched, shape, normalizedPacks.associateBy { it.id })
                }
                if (revision != matchRevision) return@launch
            } while (shape != _uiState.value.iconPackStyle.shape)
            _uiState.update { current ->
                current.withMatchPreview(enriched, normalizedPacks, matches, previews, mappedMatchCount, resolvedMatchCount)
            }
        }
    }

    private fun logPickerSearch(pack: IconPack, app: com.wikiglobal.iconconverter.model.InstalledApp, query: String, results: List<IconEntry>) {
        Log.i("IconPackRuntime", "picker pack=${pack.packageName} app=${app.label} package=${app.packageName} entries=${pack.entries.size} query=$query results=${results.size} top=${results.take(10).joinToString { it.resourceName }}")
    }

    /** Runs once after app/pack changes; no Lazy item may load or rasterize a Drawable. */
    /**
     * SIZE-02 experimental profile selected by A+C review: 0.98 candidate target, pack-level median
     * over unique icons; not a locked release default until the device matrix passes.
     */
    private val iconVisualProfile = IconVisualProfile.ACTIVE

    /**
     * Deterministic pack-level visual scale: median ideal scale over the unique matched icons of the
     * selection (A: deduplicated by resource identity so package/activity aliases are not double
     * counted; no fixed-size sampling, which skewed toward larger glyphs). Preview and apply call
     * this on the same matches, so both render with identical normalization geometry.
     */
    private fun iconPackVisualScale(matches: List<IconMatch>, packs: Map<String, IconPack>, fallback: IconPack?): Float {
        val boxes = ArrayList<com.wikiglobal.iconconverter.renderer.ContentBox?>(matches.size)
        val seenIcons = HashSet<String>(matches.size * 2)
        for (match in matches) {
            val identity = if (match.resourceIdentifier != 0) "id:${match.sourceIconPackId}:${match.resourceIdentifier}"
            else "name:${match.sourceIconPackId}:${match.drawableName.orEmpty()}"
            if (match.drawableName == null && match.resourceIdentifier == 0) continue
            if (!seenIcons.add(identity)) continue
            val source = packs[match.sourceIconPackId] ?: fallback ?: continue
            val drawable = source.loadMatchedDrawable(match) ?: continue
            boxes += IconAlphaAnalyzer.legacyContentBox(drawable, iconVisualProfile.alphaThreshold)
        }
        return if (boxes.isEmpty()) 1f else IconVisualNormalizer.packScale(boxes, iconVisualProfile)
    }

    private fun prepareIconPackPreviews(matches: List<IconMatch>, pack: IconPack?, shape: IconShape, packs: Map<String, IconPack> = emptyMap()): IconPackPreviewBitmaps {
        val original = linkedMapOf<String, android.graphics.Bitmap>()
        val target = linkedMapOf<String, android.graphics.Bitmap>()
        val visualScale = iconPackVisualScale(matches, packs, pack)
        matches.forEach { match ->
            val key = componentPreviewKey(match.app.packageName, match.app.launcherActivity)
            original[key] = PreviewBitmapPipeline.rasterizeIcon(match.app.originalIcon)
            val sourcePack = packs[match.sourceIconPackId] ?: pack
            sourcePack?.loadMatchedDrawable(match)
                ?.let { target[key] = AdaptiveIconPackRenderer.renderBitmap(it, shape, PreviewBitmapPipeline.ICON_PACK_PREVIEW_SIZE, null, iconVisualProfile, visualScale) }
        }
        return IconPackPreviewBitmaps(original, target)
    }


    fun generateTo(uri: Uri) = viewModelScope.launch {
        val state = _uiState.value; val pack = state.iconPack ?: return@launch
        _uiState.value = state.copy(loading = true, message = null)
        runCatching {
            withContext(Dispatchers.IO) {
                val named = state.matches.filter { it.drawableName != null && it.status != MatchStatus.CONFLICT }
                val packageDrawableCounts = named.groupBy { it.app.packageName }.mapValues { (_, values) -> values.mapNotNull { it.drawableName }.distinct().size }
                val entries = named.mapNotNull { match ->
                    val sourcePack = state.iconPacks.firstOrNull { it.id == match.sourceIconPackId } ?: pack
                    sourcePack.loadMatchedDrawable(match)?.let { drawable ->
                        XiaomiIconEntry(match.app.packageName, match.app.launcherActivity, IconRenderer.renderPng(drawable), packageDrawableCounts.getValue(match.app.packageName) > 1)
                    }
                }
                require(entries.isNotEmpty()) { "没有可生成的已匹配图标" }
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { XiaomiIconCompiler.writeIcons(it, entries) }
                    ?: error("无法写入所选文件")
                entries.size
            }
        }.onSuccess { count -> _uiState.value = _uiState.value.copy(loading = false, message = "已生成 icons（$count 个图标）") }
            .onFailure { error -> _uiState.value = _uiState.value.copy(loading = false, message = error.message ?: "生成失败") }
    }

    /** The only path that can invoke root writes; an external theme requires an explicit foreground rebase. */
    fun applyCurrentModeToSystem() = themeOperation {
        backupManager.recoveryNotice()?.let {
            _uiState.value = _uiState.value.copy(message = it)
            return@themeOperation
        }
        // A manual pick right before this tap may still be recomputing; never apply a stale match list.
        awaitLatestMatches()
        val external = withContext(Dispatchers.IO) { rootExecutor.isRootAvailable() && backupManager.ownershipState() is ThemeOwnershipState.ExternalChanged }
        if (external) {
            _uiState.value = _uiState.value.copy(themeOwnership = ThemeOwnershipState.ExternalChanged, rebaseConfirmationRequired = true)
        } else if (_uiState.value.themeMode == ThemeMode.MATERIAL_YOU) applyMonet() else applyIconPackToSystem()
    }

    /** Called only by the foreground confirmation dialog. Rebase itself is read-only to the active archive. */
    fun confirmRebaseAndApply() = themeOperation {
        _uiState.value = _uiState.value.copy(themeOperationRunning = true, rebaseConfirmationRequired = false, message = null)
        val result = withContext(Dispatchers.IO) { backupManager.rebaseToCurrentTheme("UNKNOWN", "UNKNOWN") }
        if (result.isFailure) {
            _uiState.value = _uiState.value.copy(themeOperationRunning = false, message = result.exceptionOrNull()?.message ?: "重新建立主题基础失败")
        } else {
            ThemeOperations.invalidate(getApplication())
            _uiState.value = _uiState.value.copy(themeOperationRunning = false, themeOwnership = ThemeOwnershipState.ManagedOriginal, themeBaseSha = result.getOrNull()?.original?.sha256)
            if (_uiState.value.themeMode == ThemeMode.MATERIAL_YOU) applyMonet() else applyIconPackToSystem()
        }
    }
    fun dismissRebaseConfirmation() { _uiState.value = _uiState.value.copy(rebaseConfirmationRequired = false) }
    private suspend fun applyIconPackToSystem() {
        val state = _uiState.value; val pack = state.iconPack ?: return
        val sources = activeThemeModeStore.capture(pack.id, state.matches, iconPackProvider)
        _uiState.value = state.copy(themeOperationRunning = true, message = null)
        runCatching { withContext(Dispatchers.IO) {
            check(rootExecutor.isRootAvailable()) { "Root 不可用，未修改系统主题" }
            check(backupManager.ownershipState() !is ThemeOwnershipState.ExternalChanged) { "当前图标主题已更换，需要先确认以当前主题为基础" }
            val session = backupManager.ensureOriginalBackup("UNKNOWN", "UNKNOWN").getOrThrow()
            val base = session.backup // Full apply always starts from the managed original, never the last transformed archive.
            val profile = HyperOsThemeProfileDetector.detect(base)
            val packMap = state.iconPacks.associateBy { it.id }
            val visualScale = iconPackVisualScale(state.matches, packMap, pack)
            val rendered = state.matches.filter { it.drawableName != null && it.status != MatchStatus.CONFLICT }.mapNotNull { match ->
                val sourcePack = packMap[match.sourceIconPackId] ?: pack
                sourcePack.loadMatchedDrawable(match)?.let { drawable -> Triple(match, requireNotNull(match.drawableName), AdaptiveIconPackRenderer.renderPng(drawable, state.iconPackStyle.shape, profile.staticIconSize, null, iconVisualProfile, visualScale)) }
            }
            val plan = themedReplacements(base, rendered.map { it.first to it.third })
            check(plan.entryConflicts.isEmpty()) { "ENTRY_CONFLICT: ${plan.entryConflicts.joinToString { it.entryName }}" }
            check(plan.generatedComponentCount == plan.plannedComponentCount) { "UNROUTED_COMPONENT" }
            check(plan.replacements.isNotEmpty()) { "没有可应用的匹配图标" }
            val patched = java.io.File(getApplication<Application>().filesDir, "staging/patched-icons.zip")
            HyperOs3ThemePatcher.patch(base, patched, plan.replacements, profile.staticIconSize)
            check(ThemeApplicationPlanVerifier.verify(patched, plan)) { "PATCH_PLAN_BYTES_VERIFICATION_FAILED" }
            val (installed, restarted) = backupManager.applyAndRestart(patched, pack.packageName, "ICON_PACK", null)
            AppliedThemeResult(plan, installed.lastInstalledSha256.orEmpty(), if (restarted) LauncherRefreshStatus.SUCCESS else LauncherRefreshStatus.FAILED)
        } }.onSuccess { applied -> installedMaterialStore.save(MaterialInstalledState()); activeThemeModeStore.saveApplied(sources); _uiState.value = _uiState.value.copy(themeOperationRunning = false, lastApplySummary = summary("ICON_PACK", applied), lastApplyRoutes = routeDiagnostics(applied), message = applyMessage(applied)) }
            .onFailure { error -> _uiState.value = _uiState.value.copy(themeOperationRunning = false, message = error.message ?: "应用失败，请检查主题状态") }
    }

    /** Delegates exact alias matching to the archive-only planner; never wildcard-matches package names. */
    private fun themedReplacements(base: java.io.File, rendered: List<Pair<IconMatch, ByteArray>>): ThemeApplicationPlan = rendered
        .map { (match, png) -> RenderedThemeActivityIcon(match.app.packageName, match.app.launcherActivity, match.app.activityAliases, match.app.targetActivity, png) }
        .let { HyperOsThemeReplacementPlanner.plan(base, it) }

    private fun summary(mode: String, applied: AppliedThemeResult) = ThemeApplySummary(mode, applied.plan.generatedComponentCount, applied.plan.plannedComponentCount, applied.plan.existingActivityRouteComponents, applied.plan.packageOnlyComponents, applied.plan.existingActivityEntriesMatched, applied.plan.legacyAliasComponents, applied.plan.packageBaseReplacementCount, applied.plan.activityAliasReplacementCount, applied.plan.totalReplacementCount, applied.plan.unroutedComponents.size, applied.plan.entryConflicts.size, true, true, applied.refreshStatus)
    private fun routeDiagnostics(applied: AppliedThemeResult): List<ThemeRouteDiagnostic> = applied.plan.components.map { route ->
        ThemeRouteDiagnostic(
            packageName = route.packageName,
            launcherActivity = route.launcherActivity,
            targetActivity = route.targetActivity,
            currentActivityEntry = route.currentActivityEntry,
            currentActivityEntryExisted = route.currentActivityEntryExisted,
            directMatchedEntries = route.directMatchedEntries,
            targetFallbackMatchedEntries = route.targetFallbackMatchedEntries,
            legacyThemeAliasEntries = route.legacyThemeAliasEntries,
            legacyAliasStatus = route.legacyAliasStatus.name,
            finalReplacementEntries = route.finalReplacementEntries
        )
    }
    private fun applyMessage(applied: AppliedThemeResult): String = "已应用 ${applied.plan.plannedComponentCount} 个应用 · 更新 ${applied.plan.totalReplacementCount} 个主题条目" + if (applied.refreshStatus == LauncherRefreshStatus.SUCCESS) " · 桌面已重启" else "；未确认桌面重启，请在设置中重试"

    fun restoreOriginalTheme() = themeOperation {
        _uiState.value = _uiState.value.copy(themeOperationRunning = true, message = null)
        val result = withContext(Dispatchers.IO) { backupManager.restore() }
        if (result.isSuccess) ThemeOperations.invalidate(getApplication())
        val verifiedOnly = result.getOrNull() == ThemeBackupManager.RestoreResult.VERIFIED_ONLY
        val restarted = !verifiedOnly && withContext(Dispatchers.IO) { ThemeApplyCompletion.restartAfterSuccess(rootExecutor, result) }
        _uiState.value = if (result.isSuccess) _uiState.value.copy(themeOperationRunning = false, message = if (verifiedOnly) "已确认原主题，备份已保留" else if (restarted) "原主题已恢复，桌面已重启" else "原主题已恢复，未确认桌面重启，请在设置中重试") else _uiState.value.copy(themeOperationRunning = false, message = result.exceptionOrNull()?.message ?: "恢复失败")
    }

    /**
     * If the user restored the system theme outside this tool (for example through the system theme
     * app) while we still had an applied record, clear the stale record and refresh the launcher icon
     * cache once on the next foreground, so the desktop stops showing the previous icon pack.
     */
    fun reconcileExternalRestore() = viewModelScope.launch {
        val recordedMode = activeThemeModeStore.get()
        val recordedSession = backupManager.currentSession()
        if (recordedMode == ActiveThemeMode.NONE && recordedSession?.lastInstalledSha256 == null) return@launch
        if (_uiState.value.themeOperationRunning) return@launch
        val outcome = withContext(Dispatchers.IO) {
            if (!rootExecutor.isRootAvailable()) return@withContext 0
            val active = rootExecutor.inspect(SuThemeRootExecutor.ACTIVE_ICONS)
            val absent = active == null && rootExecutor.overlayAbsent()
            if (absent) {
                // Read-only verification clears the stale session; no theme files are written.
                runCatching { backupManager.restore() }
                val refreshed = rootExecutor.refreshIconCache()
                activeThemeModeStore.set(ActiveThemeMode.NONE)
                return@withContext if (refreshed.success) 1 else 2
            }
            // Overlay still installed: the system Theme app may have reset is_default_icon to 0,
            // which brings back the rectangle-to-rounded icon animation jump on K90.
            if (backupManager.reassertCustomMode()) {
                rootExecutor.refreshIconCache()
                3
            } else 0
        }
        when (outcome) {
            1 -> _uiState.update { it.copy(message = "检测到系统已恢复默认图标，已自动刷新图标缓存") }
            2 -> _uiState.update { it.copy(message = "检测到系统已恢复默认图标，但刷新图标缓存失败") }
            3 -> _uiState.update { it.copy(message = "检测到系统图标状态被重置，已自动恢复自定义图标状态") }
        }
    }

    fun refreshIconCache() = themeOperation {
        _uiState.value = _uiState.value.copy(themeOperationRunning = true, message = null)
        val result = withContext(Dispatchers.IO) { rootExecutor.refreshIconCache() }
        _uiState.value = _uiState.value.copy(themeOperationRunning = false, message = if (result.success) "已请求刷新图标缓存" else "刷新图标缓存失败：${result.message}")
    }
    fun forceRestartLauncher() = themeOperation {
        _uiState.value = _uiState.value.copy(themeOperationRunning = true, message = null)
        val result = withContext(Dispatchers.IO) { rootExecutor.restartLauncher() }
        _uiState.value = _uiState.value.copy(themeOperationRunning = false, message = if (result.success) "已强制重启桌面" else "强制重启桌面失败：${result.message}")
    }

    fun checkHyperOsCompatibility() = viewModelScope.launch {
        _uiState.value = _uiState.value.copy(diagnosticRunning = true, diagnosticMessage = null)
        runCatching { withContext(Dispatchers.IO) { ThemeCompatibilityProbe(getApplication()).run() } }
            .onSuccess { report -> _uiState.value = _uiState.value.copy(diagnosticRunning = false, diagnosticReport = report, diagnosticMessage = "HyperOS 兼容性探针已完成") }
            .onFailure { error -> _uiState.value = _uiState.value.copy(diagnosticRunning = false, diagnosticMessage = error.message ?: "兼容性检测失败") }
    }

    fun exportDiagnosticReport(uri: Uri) = viewModelScope.launch {
        val snapshot = _uiState.value
        val report = snapshot.diagnosticReport ?: return@launch
        runCatching {
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(report.toText())
                    it.appendLine()
                    it.appendLine("THEME_OWNERSHIP=${snapshot.themeOwnership}")
                    it.appendLine("THEME_BASE_SHA=${snapshot.themeBaseSha ?: "UNKNOWN"}")
                    it.appendLine("THEME_PROFILE=${snapshot.themeProfile ?: "NOT_CHECKED"}")
                    it.appendLine("LAST_APPLY_SUMMARY=${snapshot.lastApplySummary ?: "NONE"}")
                }
                    ?: error("无法写入诊断报告")
            }
        }.onSuccess { _uiState.value = _uiState.value.copy(diagnosticMessage = "诊断报告已导出") }
            .onFailure { error -> _uiState.value = _uiState.value.copy(diagnosticMessage = error.message ?: "导出失败") }
    }

    /** Exports only exact archive route names from the last successful apply. */
    fun exportLastApplyRouteReport(uri: Uri) = viewModelScope.launch {
        val state = _uiState.value
        val summary = state.lastApplySummary ?: return@launch
        if (state.lastApplyRoutes.isEmpty()) return@launch
        runCatching {
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use {
                    it.write(ThemeRouteReport.format(summary, state.lastApplyRoutes))
                } ?: error("无法写入路由报告")
            }
        }.onSuccess { _uiState.value = _uiState.value.copy(message = "最近应用路由已导出") }
            .onFailure { error -> _uiState.value = _uiState.value.copy(message = error.message ?: "导出失败") }
    }

    fun setAutoAdaptEnabled(enabled: Boolean) { autoAdaptSettingsStore.setEnabled(enabled)
        com.wikiglobal.iconconverter.autoadapt.PackageMonitor.settingsChanged(getApplication(), enabled)
        if (!enabled) AutoAdaptDisableController(PendingPackageStore(getApplication()),WorkManagerAutoAdaptScheduler(getApplication())).disable(); _uiState.value = _uiState.value.copy(autoAdaptEnabled = enabled, pendingCount = if (enabled) _uiState.value.pendingCount else 0) }
    fun refreshAutoAdaptSummary() { _uiState.value = _uiState.value.copy(pendingCount = pendingEvents.snapshot().size, autoAdaptSummary = autoAdaptDryRunStore.summary()) }
    fun exportAutoAdaptReport(uri: Uri) = viewModelScope.launch {
        val report = autoAdaptDryRunStore.report() ?: return@launch
        runCatching { withContext(Dispatchers.IO) { getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(report) } ?: error("无法写入自动适配报告") } }
            .onSuccess { _uiState.value = _uiState.value.copy(message = "自动适配报告已导出") }
            .onFailure { error -> _uiState.value = _uiState.value.copy(message = error.message ?: "导出失败") }
    }

    /** Exports provider/candidate decisions only; no theme archive or PNG bytes leave the app. */
    fun exportMaterialSourceReport(uri: Uri) = viewModelScope.launch {
        val monet = _uiState.value.monet
        if (monet.diagnostics.isEmpty()) return@launch
        runCatching { withContext(Dispatchers.IO) {
            val report = buildString {
                appendLine("MATERIAL_SOURCE_REPORT")
                appendLine("PREVIEW_TARGET_SIZE=${monet.previewTargetSize}")
                appendLine("GENERATED_COUNT=${monet.generated.size}")
                appendLine("RETAINED_COUNT=${monet.sources.size - monet.generated.size}")
                appendLine("DARK=${monet.dark}")
                MonetGlyphSource.entries.forEach { source -> appendLine("SOURCE_COUNT_${source.name}=${monet.sourceCount(source)}") }
                monet.palette?.colors(monet.dark)?.let { colors ->
                    appendLine("PREVIEW_BACKGROUND=%08X".format(colors.first))
                    appendLine("PREVIEW_FOREGROUND=%08X".format(colors.second))
                }
                monet.paletteResolution?.let { resolution ->
                    appendLine("PALETTE_SOURCE=${resolution.source}")
                    appendLine("PALETTE_FALLBACK_USED=${resolution.fallbackUsed}")
                    appendLine("WALLPAPER_PRIMARY_SEED=${resolution.wallpaperColors?.primary?.let { "%08x".format(it) } ?: "NOT_AVAILABLE"}")
                    appendLine("PALETTE_SEED=${resolution.seedColor?.let { "%08x".format(it) } ?: "NOT_AVAILABLE"}")
                    appendLine("A1_100=%08x".format(resolution.palette.accent1_100))
                    appendLine("A1_700=%08x".format(resolution.palette.accent1_700))
                    appendLine("A2_800=%08x".format(resolution.palette.accent2_800 ?: 0))
                    appendLine("A1_200=%08x".format(resolution.palette.accent1_200))
                }
                appendLine("LAWNICONS_PROVIDER=${monet.lawniconsProvider.status}")
                appendLine("LAWNICONS_ENTRY_COUNT=${monet.lawniconsProvider.entryCount}")
                monet.lawniconsProvider.lastError?.let { appendLine("LAWNICONS_ERROR=$it") }
                monet.diagnostics.toSortedMap().forEach { (_, item) ->
                    appendLine()
                    appendLine("PACKAGE=${item.packageName}")
                    appendLine("LAUNCHER_ACTIVITY=${item.launcherActivity}")
                    appendLine("RAW_ACTIVITY_TYPE=${item.rawActivityType}")
                    appendLine("RAW_APPLICATION_TYPE=${item.rawApplicationType}")
                    appendLine("NATIVE_AVAILABLE=${item.nativeAvailable}")
                    appendLine("NATIVE_CANDIDATE_SOURCE=${item.nativeCandidateSource ?: "NONE"}")
                    appendLine("LAWNICONS_PROVIDER_STATUS=${item.lawniconsProviderStatus}")
                    appendLine("LAWNICONS_MAPPED=${item.lawniconsMapped}")
                    appendLine("LAWNICONS_DRAWABLE_ID=${item.lawniconsDrawableId}")
                    appendLine("AOSP_ADAPTIVE_AVAILABLE=${item.aospAdaptiveAvailable}")
                    appendLine("AOSP_CANDIDATE_SOURCE=${item.aospCandidateSource ?: "NONE"}")
                    appendLine("FINAL_SOURCE=${item.finalSource}")
                }
            }
            getApplication<Application>().contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(report) } ?: error("无法写入 Material 来源报告")
        } }.onSuccess { _uiState.value = _uiState.value.copy(message = "Material 来源诊断已导出") }
            .onFailure { error -> _uiState.value = _uiState.value.copy(message = error.message ?: "导出失败") }
    }
}
