# 整合前的 Git 记录

共同祖先 b4ecfe52d4314ea2c8aa49ef78e2709fe6846f9c。左侧为 main，右侧为 v1.0。

```
<e1990d5ef4bf612b82b1b139a30955738551e04a docs: add v1.0 README to repository homepage
>e50bc1c9269eaef96e8fde9985a09fb5c1f73c54 release: v1.0
>ea05769727731f2d24d3e058a9833b3b79fcb95b docs: improve README for v0.5.0
>1cadd5c4014240f40b6836a48b5b655c5b74fcdb release: v0.5.0
>d86b1184a0a740311f5a8442348409c1697ff5bc chore: bump version to 0.3.1
>54eceb6ca7b1d7bf0cf7c0558ceb24dea1f94910 perf(ui): simplify diagnostics and lazy-load previews
>5817c4e00a85a077d5c23fc0962577885d658cf9 fix: resolve imported icon pack resources for picker
>2a301ba0ca9cec4e84f1a21df6c7ba8f36568c15 fix: produce installable signed release build
>6c8fae40f1b8be33da03cd5526010cf3cd0cc85e feat: add icon pack browser and app icon overrides
<9d1d144fb997a45cff0f11c28227d212b0926c6f fix: harden auto-adapt dry-run audit coverage
<58bfbb30288d18069c61f8ab790a81b1dce79a7e Add auto adapt dry run phase

origin/HEAD                     -> origin/main
  origin/feature/v0.3.0-icon-pack e50bc1c9269eaef96e8fde9985a09fb5c1f73c54 release: v1.0
  origin/main                     e1990d5ef4bf612b82b1b139a30955738551e04a docs: add v1.0 README to repository homepage
```

## GitHub Releases 与标签

|标签|提交|源码版本|
|---|---|---|
|v1.0|e50bc1c9269eaef96e8fde9985a09fb5c1f73c54|21 / 1.0.0|
|v0.5.0|1cadd5c4014240f40b6836a48b5b655c5b74fcdb|20 / 0.5.0|
|v0.3.1-test1|d86b1184a0a740311f5a8442348409c1697ff5bc|19 / 0.3.1|
|v0.3.0-icon-pack.4-ui-test|54eceb6ca7b1d7bf0cf7c0558ceb24dea1f94910|18 / 0.3.0|
|v0.4.0|9d1d144fb997a45cff0f11c28227d212b0926c6f|16 / 0.4.0|
|v0.3.0-icon-pack.2|2a301ba0ca9cec4e84f1a21df6c7ba8f36568c15|17 / 0.3.0|
|v0.3.0-icon-pack.1|6c8fae40f1b8be33da03cd5526010cf3cd0cc85e|15 / 0.3.0|
|v0.3.0-icon-pack.3-test1|5817c4e00a85a077d5c23fc0962577885d658cf9|18 / 0.3.0|
|v0.3.0|b4ecfe52d4314ea2c8aa49ef78e2709fe6846f9c|15 / 0.3.0|
|v0.2.9|e6247f2e9d3903f04103b7a6947e5e71e431750a|14 / 0.2.9|
|v0.2.8|96f4557c43b32736bb69c6b82175e94e2ce9d25c|13 / 0.2.8|
|v0.2.7|61233249fbcd249f77aeafbb48dba063744948a9|12 / 0.2.7|
|v0.2.6|228294ae460635df73f05cd9a925bb832100a3e5|11 / 0.2.6|
|v0.2.5|f6cb724fb490886bca6b0816f2b4c0874feb0e78|10 / 0.2.5|
|v0.2.4|f7e6d0674450fcabb267313b1f71723bb415b6f3|9 / 0.2.4|
|v0.2.3|2c70ed0bc1f82c0e582b74b5694df575c252b39f|8 / 0.2.3|
|v0.2.2|14a69a5c8aeb9d130ef16aaa9c8fd39710a25feb|7 / 0.2.2|
|v0.2.1|88d275165f1a4342091d4e85112b43e2e57cbde3|6 / 0.2.1|
|v0.2.0|5fddb16e109a064721b9263b828a73c636baaace|5 / 0.2.0|
|v0.1.3-diagnostic|707d7d5d1a0d6877f12e911240e6b39c2305e4c3|4 / 0.1.3|
|v0.1.2-diagnostic|b10ba23b9d3e8e8d05bed4a6789be032c18c1056|3 / 0.1.2|
|v0.1.1-mvp|5cbd8e3c5717526e0cb2d8847a8aed2e265a547e|2 / 0.1.1|
|v0.1.0-mvp|e018e91dba805747a32d95d0b7fec39c8a158285|1 / 0.1.0|

## main 相对共同祖先

按文件列出增删行数及变动行中的声明。函数体内部差异见下方命令。

```
97	0	README.md
2	2	app/build.gradle.kts
7	0	app/src/main/AndroidManifest.xml
4	0	app/src/main/java/com/wikiglobal/iconconverter/MainActivity.kt
100	0	app/src/main/java/com/wikiglobal/iconconverter/autoadapt/AutoAdaptCore.kt
  + ActiveThemeMode, ActiveThemeModeStore, AndroidAutoAdaptReadOnlyDependencies, AutoAdaptDisableController, AutoAdaptDryRunEngine, AutoAdaptDryRunResult, AutoAdaptDryRunStore, AutoAdaptDryRunWorker, AutoAdaptEventType, AutoAdaptPackageResult, AutoAdaptReadOnlyDependencies, AutoAdaptReport, AutoAdaptResultSink, AutoAdaptRoutePlan, AutoAdaptSettings, AutoAdaptSettingsStore, AutoAdaptSourceStatus, AutoAdaptSummary, AutoAdaptWorkScheduler, AutoAdaptWorkerDrain, Available, ComponentThemeRoute.toAutoPlan, IconPackFileMover, IconPackReadResult, Invalid, Missing, NioIconPackFileMover, PackageEventHandler, PendingPackageEvent, PendingPackageEvents, PendingPackageStore, SelectedIconPackMetadata, SelectedIconPackStore, SelectedIconPackValidation, ShaMismatch, Valid, WorkManagerAutoAdaptScheduler, activeMode, baseline, blocked, cancel, clear, clearProcessed, commitTemporary, copyToTemporary, deliberately, disable, doWork, drain, enabled, enqueue, format, get, handle, launcherApps, metadata, move, plan, record, replaceWithRollback, report, run, save, selectedApk, selectedIconPack, set, setEnabled, snapshot, summary, validateSelected
12	0	app/src/main/java/com/wikiglobal/iconconverter/autoadapt/PackageChangeReceiver.kt
  + PackageChangeReceiver, onReceive
9	2	app/src/main/java/com/wikiglobal/iconconverter/repository/InstalledAppsRepository.kt
  + launcherAppsForIntent, launcherAppsForPackage
15	3	app/src/main/java/com/wikiglobal/iconconverter/ui/IconConverterScreen.kt
  + IconConverterScreen, SystemToolsScreen
  - IconConverterScreen, SystemToolsScreen
33	2	app/src/main/java/com/wikiglobal/iconconverter/ui/IconConverterViewModel.kt
  + exportAutoAdaptReport, refreshAutoAdaptSummary, setAutoAdaptEnabled
60	0	app/src/test/java/com/wikiglobal/iconconverter/autoadapt/AutoAdaptCoreTest.kt
  + AUTO_DRY_RUN_HAS_NO_ROOT_DEPENDENCY, AUTO_DRY_RUN_HAS_NO_THEME_INSTALL_DEPENDENCY, AUTO_DRY_RUN_NEVER_CALLS_ROOT, AUTO_DRY_RUN_NEVER_FORCE_STOPS_LAUNCHER, AUTO_DRY_RUN_NEVER_INSTALLS_THEME, AUTO_DRY_RUN_NEVER_REFRESHES_LAUNCHER, AutoAdaptCoreTest, DISABLED_RECEIVER_NO_WORK, DISABLE_CANCELS_PENDING_WORK, DISABLE_CLEARS_PENDING_EVENTS, Deps, ENGINE_FAILURE_PRESERVES_PENDING, ICON_PACK_INVALID_APK_BLOCKED, ICON_PACK_MATCHED_COMPONENT_HAS_PATCH_ENTRIES, ICON_PACK_SHA_MISMATCH_BLOCKED, ICON_PACK_UNMATCHED_COMPONENT_HAS_NO_PATCH_ENTRIES, MATERIAL_MODE_ROUTE_DRY_RUN, MIXED_MULTI_LAUNCHER_ONLY_MATCHED_COMPONENT_PATCHES, MULTIPLE_PACKAGES_BATCHED, NO_ACTIVE_MODE_BLOCKED, OWN_PACKAGE_IGNORED, PACKAGE_ADDED_NEW_INSTALL, PACKAGE_ADDED_PLUS_PACKAGE_REPLACED_DEDUPED, PACKAGE_ADDED_REPLACING_BECOMES_REPLACED, PACKAGE_REMOVED_NOT_REGISTERED, Pending, SAME_PACKAGE_EVENT_UPDATED_DURING_WORK_NOT_LOST, Scheduler, Settings, Sink, WORKER_SUCCESS_SAVES_REPORT_BEFORE_CLEARING_SNAPSHOT, WOULD_PATCH_ENTRY_COUNT_UNIQUE, activeMode, app, assertNoForbiddenDependency, baseline, cancel, clear, clearProcessed, enabled, engine, enqueue, launcherApps, pack, record, save, selectedIconPack, snapshot
142	0	app/src/test/java/com/wikiglobal/iconconverter/autoadapt/AutoAdaptStorageTest.kt
  + AutoAdaptStorageTest, FAILED_REPLACEMENT_PRESERVES_OLD_PACK, FailingReplacementMover, ICON_PACK_SHA_MISMATCH_BLOCKED, ICON_PACK_SOURCE_RESTORED_AFTER_STORE_RECREATE, INITIAL_ICON_PACK_IMPORT, LAST_APPLIED_MODE_NOT_UI_TAB, METADATA_UPDATED_ONLY_AFTER_FILE_COMMIT, PENDING_STORE_PROCESS_RECREATE, PENDING_STORE_REPLACED_WINS_AND_DIFFERENT_PACKAGES_PERSIST, RESTORE_CLEARS_ACTIVE_MODE, SAME_PACKAGE_EVENT_UPDATED_DURING_WORK_NOT_LOST, TEMP_FILE_NOT_ACTIVE_SOURCE, import, metadataFor, move, setUp, tearDown
git diff --function-context b4ecfe52d4314ea2c8aa49ef78e2709fe6846f9c e1990d5ef4bf612b82b1b139a30955738551e04a -- app
```

## v1.0 相对共同祖先

按文件列出增删行数及变动行中的声明。函数体内部差异见下方命令。

```
97	0	README.md
25	3	app/build.gradle.kts
11	7	app/src/main/java/com/wikiglobal/iconconverter/MainActivity.kt
0	35	app/src/main/java/com/wikiglobal/iconconverter/hyperos/LawniconsProvider.kt
  - LawniconsIndex, LawniconsMatch, LawniconsMatchType, LawniconsProvider, alphaMask, load, match, sha
6	2	app/src/main/java/com/wikiglobal/iconconverter/hyperos/LawniconsThemedProvider.kt
239	0	app/src/main/java/com/wikiglobal/iconconverter/iconpack/IconPackProvider.kt
  + AppIconAssignmentStore, IconAssignmentResolver, IconPackIndex, IconPackProvider, JSONArray, activeId, all, catalogArray, delete, enrich, get, import, key, loadAll, loadPersisted, loadedPacks, read, readEntries, remove, removeForPack, resolve, safe, save, saveCatalog, score, search, setActiveId, sha256, sourceFile
50	2	app/src/main/java/com/wikiglobal/iconconverter/model/IconModels.kt
  + AppIconAssignment, IconAssignmentType, IconEntry, IconPackParseDiagnostics
6	1	app/src/main/java/com/wikiglobal/iconconverter/parser/AppFilterParser.kt
  + String.normalizedDrawableName
251	13	app/src/main/java/com/wikiglobal/iconconverter/parser/IconPackParser.kt
  + NamedResourceCandidate, ResourceCandidate, XmlResourceDiscovery, XmlSource, ZipResourceDiscovery, addCandidate, discoverXmlResources, discoverZipResources, inspect, normalizeResourceName, readXmlSource, recordDiagnostic, recordError, resolveResource, resourceReference, secureDocumentBuilderFactory
144	0	app/src/main/java/com/wikiglobal/iconconverter/ui/HyperIconTheme.kt
  + HyperIconTheme
1149	118	app/src/main/java/com/wikiglobal/iconconverter/ui/IconConverterScreen.kt
  + AppleCard, AppleHeader, CachedPreview, ColorModeOption, EmptyState, GlassBottomDock, GlassIconButton, IconConverterScreen, IconEntryTile, IconPackAppTile, IconPackManagementDialog, IconPackScreen, IconPickerSheet, MaterialAppTile, MaterialColorSheet, MaterialOverrideOption, MaterialOverrideSheet, MaterialShapePreview, MaterialStatusCard, MaterialYouPreview, MaterialYouScreen, ModeSegment, OptionPill, PaletteSwatch, PreviewTile, ProcessingOverlay, SectionEyebrow, SeedColorDialog, SettingsAction, SettingsDivider, SettingsGroup, SettingsPreview, SharedShapeSheet, SourceCard, StatusDot, SystemToolsScreen, materialColorModeLabel, materialSourceLabel, shapeLabel
  - CachedPreview, ColorModeOption, IconConverterScreen, IconPackScreen, MaterialColorSheet, MaterialOverrideOption, MaterialOverrideSheet, MaterialShapePreview, MaterialYouScreen, PaletteSwatch, SeedColorDialog, SharedShapeSheet, SourceCard, SystemToolsScreen, lawniconsProviderLabel, materialColorModeLabel, materialSourceLabel, shapeLabel
172	45	app/src/main/java/com/wikiglobal/iconconverter/ui/IconConverterViewModel.kt
  + chooseIcon, closeIconPicker, deleteIconPack, loadDrawable, logPickerSearch, openIconPicker, prepareIconPackPreviews, recomputeMatches, restoreAutomaticIcon, searchIcons, selectPickerIconPack, setActiveIconPack
  - prepareIconPackPreviews
26	0	app/src/main/java/com/wikiglobal/iconconverter/ui/MaterialPreviewBitmapCache.kt
  + Key, MaterialPreviewBitmapCache, entryCount, preview
2	2	app/src/main/java/com/wikiglobal/iconconverter/ui/PreviewBitmapPipeline.kt
12	0	app/src/main/java/com/wikiglobal/iconconverter/ui/ThemeRouteReport.kt
0	13	app/src/test/java/com/wikiglobal/iconconverter/hyperos/LawniconsIndexTest.kt
  - LawniconsIndexTest, app
1	1	app/src/test/java/com/wikiglobal/iconconverter/hyperos/LawniconsThemedProviderTest.kt
84	0	app/src/test/java/com/wikiglobal/iconconverter/iconpack/IconPackIndexTest.kt
  + IconPackIndexTest, app, entry, pack
60	0	app/src/test/java/com/wikiglobal/iconconverter/ui/MaterialPreviewBitmapCacheTest.kt
  + MaterialPreviewBitmapCacheTest, png
12	0	app/src/test/java/com/wikiglobal/iconconverter/ui/ThemeRouteReportTest.kt
  + HIDDEN_SETTINGS_VERIFICATION_REMAINS_EXPORTABLE
git diff --function-context b4ecfe52d4314ea2c8aa49ef78e2709fe6846f9c e50bc1c9269eaef96e8fde9985a09fb5c1f73c54 -- app
```
