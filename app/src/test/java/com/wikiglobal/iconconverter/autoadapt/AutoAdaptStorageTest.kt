package com.wikiglobal.iconconverter.autoadapt

import android.content.Context
import com.wikiglobal.iconconverter.model.IconPack
import com.wikiglobal.iconconverter.model.IconEffects
import com.wikiglobal.iconconverter.model.IconEntry
import android.graphics.drawable.ColorDrawable
import com.wikiglobal.iconconverter.model.AppIconAssignment
import com.wikiglobal.iconconverter.model.IconAssignmentType
import com.wikiglobal.iconconverter.model.IconMatch
import com.wikiglobal.iconconverter.model.InstalledApp
import com.wikiglobal.iconconverter.model.MatchConfidence
import com.wikiglobal.iconconverter.model.MatchStatus
import com.wikiglobal.iconconverter.iconpack.IconPackProvider
import com.wikiglobal.iconconverter.hyperos.HyperOs3ThemePatcher
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Uses real SharedPreferences and filesDir; no in-memory stand-ins for durable state. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutoAdaptStorageTest {
    private lateinit var context: Context

    @Test fun brokenPackDoesNotHideHealthyPacksOrChangeActiveSelection() {
        val prefs = context.getSharedPreferences("icon-pack-catalog", 0)
        for (order in listOf("BAC", "ABC", "ACB")) {
            val records = org.json.JSONArray()
            for (name in order) {
                val file = File(context.filesDir, "$name.apk").apply { writeText(name.toString()) }
                records.put(org.json.JSONObject().put("id", name.toString()).put("path", file.path))
            }
            prefs.edit().putString("packs", records.toString()).putString("activeId", "C").commit()
            val provider = IconPackProvider(context) { file, _ ->
                val id = file.readText()
                if (id == "B") throw IOException("bad APK")
                IconPack(id, id, emptyList(), emptyList(), IconEffects(), { null },
                    entries = listOf(IconEntry(id, "sample", 1)))
            }
            assertEquals(listOf("A", "C"), provider.loadPersisted().map { it.id })
            assertEquals("C", provider.activeId())
            assertTrue(provider.issues.single().startsWith("B"))
            assertNotNull(provider.sourceFile("B"))
        }
    }

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        listOf("auto-adapt-pending", "selected-icon-pack", "active-theme-mode").forEach {
            context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        File(context.filesDir, "icon-pack").deleteRecursively()
    }

    @Test fun restoreDuringWorkRejectsOldSnapshotAcrossStoreInstances() {
        val mode = ActiveThemeModeStore(context)
        mode.saveApplied(mapOf("active" to "old"))
        val initial = mode.revision()
        val pending = PendingPackageStore(context)
        pending.record("pkg", AutoAdaptEventType.NEW_INSTALL)
        var scheduled = false
        val scheduler = object : AutoAdaptWorkScheduler {
            override fun enqueue() { scheduled = true }
            override fun cancel() = Unit
        }
        val sink = AutoAdaptDryRunStore(context)
        val before = sink.report()
        val drain = AutoAdaptWorkerDrain(pending, sink, { true }, {
            com.wikiglobal.iconconverter.hyperos.ThemeOperations.invalidate(context)
            AutoAdaptDryRunResult(1, emptyList())
        }, scheduler, mode::revision)
        assertTrue(drain.drain(pending.snapshot()))
        assertTrue(scheduled)
        assertTrue(mode.revision() > initial)
        assertEquals(ActiveThemeMode.NONE, mode.get())
        assertEquals(before, sink.report())
        assertEquals(1, pending.snapshot().size)
    }

    @Test fun activePackSurvivesReopenAndAuditRejectsChangedFile() {
        val file = File(context.filesDir, "source.apk").apply { writeText("changed") }
        val prefs = context.getSharedPreferences("icon-pack-catalog", Context.MODE_PRIVATE)
        val packs = """[{"id":"a"},{"id":"b","path":"$file","signature":"old"}]"""
        prefs.edit().putString("packs", packs).commit()
        IconPackProvider(context).setActiveId("b")
        IconPackProvider(context).setActiveId("unknown")
        assertEquals("b", IconPackProvider(context).activeId())
        val mode = ActiveThemeModeStore(context)
        val provider = IconPackProvider(context)
        mode.saveApplied(mode.capture("b", emptyList(), provider))
        assertEquals(IconPackReadResult.ShaMismatch, AndroidAutoAdaptReadOnlyDependencies(context).selectedIconPack("pkg"))
        provider.setActiveId("a")
        assertEquals(IconPackReadResult.Changed, AndroidAutoAdaptReadOnlyDependencies(context).selectedIconPack("pkg"))
        provider.setActiveId("b")
        prefs.edit().putString("packs", packs.replace("old", "new")).commit()
        assertEquals(IconPackReadResult.Changed, AndroidAutoAdaptReadOnlyDependencies(context).selectedIconPack("pkg"))
        prefs.edit().putString("packs", packs).commit()
        assertEquals(packs, prefs.getString("packs", null))
    }

    @Test fun manualChangesOnlyBlockTheAffectedEventAndRestoreClearsSnapshot() {
        val prefs = context.getSharedPreferences("icon-pack-catalog", Context.MODE_PRIVATE)
        val packs = """[{"id":"a","signature":"primary"},{"id":"b","signature":"manual"}]"""
        prefs.edit().putString("packs", packs).commit()
        val provider = IconPackProvider(context)
        val mode = ActiveThemeModeStore(context)
        val manual = AppIconAssignment("pkg", "b", "star", IconAssignmentType.MANUAL, resourceIdentifier = 42)
        val match = IconMatch(InstalledApp("pkg", "main", "app", ColorDrawable()),
            MatchStatus.PACKAGE, MatchConfidence.HIGH, "star",
            assignmentType = IconAssignmentType.MANUAL, sourceIconPackId = "b", resourceIdentifier = 42)
        mode.saveApplied(mode.capture("a", listOf(match), provider))
        assertTrue(mode.agreesWith("a", "pkg", manual, provider))
        assertFalse(mode.agreesWith("a", "pkg", manual.copy(resourceName = "moon"), provider))
        assertFalse(mode.agreesWith("a", "pkg", null, provider))
        prefs.edit().putString("packs", packs.replace("manual", "updated")).commit()
        val reopened = IconPackProvider(context)
        assertFalse(mode.agreesWith("a", "pkg", manual, reopened))
        assertTrue(mode.agreesWith("a", "unrelated", null, reopened))
        mode.set(ActiveThemeMode.NONE)
        assertFalse(mode.agreesWith("a", "unrelated", null, reopened))
    }

    @Test fun auditSummaryRefreshesAcrossStoreInstancesUntilUnsubscribed() {
        val ui = AutoAdaptDryRunStore(context)
        var seen = 0L
        val stop = ui.observeSummary { seen = ui.summary().timestamp }
        val worker = AutoAdaptDryRunStore(context)
        worker.save(AutoAdaptDryRunResult(10, emptyList()), true)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(10L, seen)
        stop()
        worker.save(AutoAdaptDryRunResult(11, emptyList()), true)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(10L, seen)
    }

    @After fun tearDown() { File(context.filesDir, "icon-pack").deleteRecursively() }

    @Test fun PENDING_STORE_PROCESS_RECREATE() {
        PendingPackageStore(context).record("pkg.one", AutoAdaptEventType.NEW_INSTALL)
        val reopened = PendingPackageStore(context)
        assertEquals(PendingPackageEvent::class, reopened.snapshot().single()::class)
        assertEquals("pkg.one", reopened.snapshot().single().packageName)
    }

    @Test fun PENDING_STORE_REPLACED_WINS_AND_DIFFERENT_PACKAGES_PERSIST() {
        val store = PendingPackageStore(context)
        store.record("pkg.one", AutoAdaptEventType.NEW_INSTALL)
        store.record("pkg.one", AutoAdaptEventType.REPLACED)
        store.record("pkg.two", AutoAdaptEventType.NEW_INSTALL)
        val events = PendingPackageStore(context).snapshot().associateBy { it.packageName }
        assertEquals(AutoAdaptEventType.REPLACED, events.getValue("pkg.one").eventType)
        assertEquals(AutoAdaptEventType.NEW_INSTALL, events.getValue("pkg.two").eventType)
    }

    @Test fun SAME_PACKAGE_EVENT_UPDATED_DURING_WORK_NOT_LOST() {
        val store = PendingPackageStore(context)
        val snapshot = listOf(store.record("pkg", AutoAdaptEventType.NEW_INSTALL))
        store.record("pkg", AutoAdaptEventType.REPLACED)
        store.clearProcessed(snapshot)
        assertEquals(AutoAdaptEventType.REPLACED, PendingPackageStore(context).snapshot().single().eventType)
    }

    @Test fun LAST_APPLIED_MODE_NOT_UI_TAB() {
        ActiveThemeModeStore(context).set(ActiveThemeMode.ICON_PACK)
        val currentlySelectedTab = ActiveThemeMode.MATERIAL_YOU
        assertEquals(ActiveThemeMode.MATERIAL_YOU, currentlySelectedTab)
        assertEquals(ActiveThemeMode.ICON_PACK, ActiveThemeModeStore(context).get())
    }

    @Test fun RESTORE_CLEARS_ACTIVE_MODE() {
        val store = ActiveThemeModeStore(context)
        store.set(ActiveThemeMode.ICON_PACK)
        store.set(ActiveThemeMode.NONE)
        assertEquals(ActiveThemeMode.NONE, ActiveThemeModeStore(context).get())
    }

    @Test fun INITIAL_ICON_PACK_IMPORT() {
        val selected = import("old apk")
        assertTrue(selected.isFile)
        assertEquals("old apk", selected.readText())
        assertTrue(SelectedIconPackStore(context).validateSelected() is SelectedIconPackValidation.Valid)
    }

    @Test fun ICON_PACK_SOURCE_RESTORED_AFTER_STORE_RECREATE() {
        import("durable apk")
        val reopened = SelectedIconPackStore(context)
        val validated = reopened.validateSelected() as SelectedIconPackValidation.Valid
        assertEquals("durable apk", validated.file.readText())
        assertEquals("package.old", validated.metadata.packageName)
    }

    @Test fun FAILED_REPLACEMENT_PRESERVES_OLD_PACK() {
        val old = import("old apk")
        val temp = File(old.parentFile, "selected.apk.tmp").apply { writeText("new apk") }
        val store = SelectedIconPackStore(context, FailingReplacementMover)
        runCatching { store.commitTemporary(temp, metadataFor(temp, "package.new")) }.onSuccess { error("expected failed replacement") }
        assertEquals("old apk", old.readText())
        assertEquals("package.old", (store.validateSelected() as SelectedIconPackValidation.Valid).metadata.packageName)
    }

    @Test fun METADATA_UPDATED_ONLY_AFTER_FILE_COMMIT() {
        import("old apk")
        val wrongDirectoryTemp = File(context.cacheDir, "selected.apk.tmp").apply { writeText("new apk") }
        runCatching { SelectedIconPackStore(context).commitTemporary(wrongDirectoryTemp, metadataFor(wrongDirectoryTemp, "package.new")) }
        assertEquals("package.old", (SelectedIconPackStore(context).validateSelected() as SelectedIconPackValidation.Valid).metadata.packageName)
    }

    @Test fun TEMP_FILE_NOT_ACTIVE_SOURCE() {
        val active = import("active apk")
        File(active.parentFile, "selected.apk.tmp").writeText("temporary apk")
        val selected = (SelectedIconPackStore(context).validateSelected() as SelectedIconPackValidation.Valid).file
        assertEquals("active apk", selected.readText())
    }

    @Test fun ICON_PACK_SHA_MISMATCH_BLOCKED() {
        val selected = import("good apk")
        selected.writeText("tampered apk")
        assertTrue(SelectedIconPackStore(context).validateSelected() is SelectedIconPackValidation.ShaMismatch)
    }

    private fun import(contents: String): File {
        val store = SelectedIconPackStore(context)
        val directory = File(context.filesDir, "icon-pack").apply { mkdirs() }
        val temp = File(directory, "selected.apk.tmp").apply { writeText(contents) }
        return store.commitTemporary(temp, metadataFor(temp, "package.old"))
    }

    private fun metadataFor(file: File, packageName: String) = SelectedIconPackMetadata(
        packageName = packageName,
        displayName = packageName,
        sha256 = HyperOs3ThemePatcher.sha256(file),
        importedAt = 42,
    )

    private object FailingReplacementMover : IconPackFileMover {
        override fun move(source: File, target: File, atomic: Boolean) {
            if (atomic) throw AtomicMoveNotSupportedException(source.path, target.path, "test fallback")
            if (source.name == "selected.apk.tmp" && target.name == "selected.apk") throw IOException("test replacement failure")
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
