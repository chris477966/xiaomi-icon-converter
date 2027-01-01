package com.wikiglobal.iconconverter.iconpack

import android.content.Context
import android.net.Uri
import com.wikiglobal.iconconverter.model.*
import java.io.File
import java.io.FileInputStream
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogRecoveryTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("icon-pack-catalog", 0)
    private val root get() = File(context.filesDir, "icon-packs").apply { mkdirs() }
    private val backups get() = File(context.filesDir, "catalog-backups")
    private val raw = "{bad json"

    private fun newProvider() = IconPackProvider(context) { file, _ ->
        val id = file.readText()
        check(id != "bad")
        IconPack(id, id, emptyList(), emptyList(), IconEffects(), { null },
            entries = listOf(IconEntry(id, "sample", 42)))
    }

    @Test fun explicitRecoveryPreservesFilesSelectionAndManualAssignments() {
        val a = File(root, "old.apk").apply { writeText("A") }
        val b = File(root, "active.apk").apply { writeText("B") }
        val bad = File(root, "bad.apk").apply { writeText("bad") }
        File(root, "import.tmp").writeText("unfinished")
        val manual = AppIconAssignment("pkg", "A", "sample", IconAssignmentType.MANUAL)
        AppIconAssignmentStore(context).save(manual)
        prefs.edit().putString("packs", raw).putString("activeId", "B").commit()
        val provider = newProvider()
        assertTrue(provider.loadPersisted().isEmpty())
        assertTrue(provider.catalogDamaged)
        assertEquals(raw, prefs.getString("packs", null))
        assertFalse(backups.exists())
        assertEquals(setOf("A", "B"), provider.rebuildCatalog().map { it.id }.toSet())
        assertFalse(provider.catalogDamaged)
        assertEquals(raw, backups.listFiles()!!.single().readText())
        assertEquals(1, provider.issues.size)
        assertEquals("bad", bad.readText())
        assertEquals(manual, AppIconAssignmentStore(context).get("pkg"))
        val reopened = newProvider()
        assertEquals(2, reopened.loadPersisted().size)
        assertEquals("B", reopened.activeId())
        assertEquals(b, reopened.sourceFile("B"))
        assertEquals(a, reopened.sourceFile("A"))
        assertThrows(IllegalStateException::class.java) { reopened.rebuildCatalog() }
    }

    @Test fun noLocalApksAllowsReimportOnlyAfterConfirmedRebuild() {
        prefs.edit().putString("packs", raw).commit()
        val provider = newProvider()
        val source = File(context.cacheDir, "sample.apk").apply { writeText("testpack") }
        val uri = Uri.fromFile(source)
        assertThrows(IllegalStateException::class.java) { provider.import(uri) }
        assertTrue(provider.rebuildCatalog().isEmpty())
        FileInputStream(source).use {
            Shadows.shadowOf(context.contentResolver).registerInputStream(uri, it)
            assertEquals("testpack", provider.import(uri).id)
        }
        assertEquals("testpack", newProvider().loadPersisted().single().id)
    }

    @Test fun corruptionAfterLoadStopsDeletionEvenWithWarmCache() {
        val apk = File(root, "a.apk").apply { writeText("A") }
        prefs.edit().putString("packs", raw).putString("activeId", "A").commit()
        val provider = newProvider()
        provider.rebuildCatalog()
        prefs.edit().putString("packs", "broken-again").commit()
        assertThrows(IllegalStateException::class.java) { provider.delete("A") }
        assertTrue(provider.catalogDamaged)
        assertEquals("A", apk.readText())
        assertEquals("A", provider.activeId())
        assertEquals("broken-again", prefs.getString("packs", null))
    }

    @Test fun failedBackupStopsRebuildWithoutReplacingOriginal() {
        prefs.edit().putString("packs", raw).commit()
        backups.writeText("not a directory")
        val source = File(root, "A.apk").apply { writeText("A") }
        assertThrows(IllegalStateException::class.java) { newProvider().rebuildCatalog() }
        assertEquals(raw, prefs.getString("packs", null))
        assertEquals("A", source.readText())
    }

    private fun importPack(provider: IconPackProvider, id: String) {
        val source = File(context.cacheDir, "incoming.apk").apply { writeText(id) }
        val uri = Uri.fromFile(source)
        FileInputStream(source).use {
            Shadows.shadowOf(context.contentResolver).registerInputStream(uri, it)
            assertEquals(id, provider.import(uri).id)
        }
    }

    @Test fun replacementOnlyReclaimsVerifiedExclusiveApk() {
        val provider = newProvider()
        importPack(provider, "A")
        val old = provider.sourceFile("A")!!
        importPack(provider, "A")
        assertFalse(old.exists())
        val changed = provider.sourceFile("A")!!.apply { writeText("changed") }
        importPack(provider, "A")
        assertEquals("changed", changed.readText())
        assertEquals("A", provider.sourceFile("A")!!.readText())
    }

    @Test fun forgedRecordWithCorrectDigestCannotDeleteAnotherPackage() {
        val provider = newProvider()
        importPack(provider, "B")
        val old = provider.sourceFile("B")!!
        val records = org.json.JSONArray(prefs.getString("packs", null))
        records.getJSONObject(0).put("id", "A").put("packageName", "A")
        prefs.edit().putString("packs", records.toString()).commit()
        importPack(provider, "A")
        assertEquals("B", old.readText())
        assertTrue(provider.catalogDamaged)
    }

    @Test fun sharedPathSurvivesReplacementAndExplicitRemoval() {
        val provider = newProvider()
        importPack(provider, "A")
        fun alias(): File {
            val old = provider.sourceFile("A")!!
            val records = org.json.JSONArray(prefs.getString("packs", null))
            val ref = org.json.JSONObject().put("id", "other").put("path", old.path)
            prefs.edit().putString("packs", org.json.JSONArray().put(records.getJSONObject(
                (0 until records.length()).first { records.getJSONObject(it).getString("id") == "A" }
            )).put(ref).toString()).commit()
            return old
        }
        val first = alias()
        importPack(provider, "A")
        assertEquals("A", first.readText())
        val second = alias()
        assertThrows(IllegalStateException::class.java) { provider.delete("A") }
        assertEquals("A", second.readText())
        assertEquals(second, provider.sourceFile("other"))
    }

    @Test fun missingEmptyPartialAndMisboundIndexesCanBeRebuilt() {
        val a = File(root, "a.apk").apply { writeText("A") }
        val b = File(root, "b.apk").apply { writeText("B") }
        for (raw in listOf(null, "[]", """[{"id":"A","path":"$a"}]""",
                """[{"id":"B","path":"$a"},{"id":"A","path":"$b"}]""")) {
            prefs.edit().putString("packs", raw).putString("activeId", "B").commit()
            val provider = newProvider()
            provider.loadPersisted()
            assertTrue(provider.catalogDamaged)
            assertEquals(raw, prefs.getString("packs", null))
            assertEquals(setOf("A", "B"), provider.rebuildCatalog().map { it.id }.toSet())
            assertEquals(a, provider.sourceFile("A"))
            assertEquals(b, provider.sourceFile("B"))
            assertEquals("B", provider.activeId())
            assertFalse(provider.catalogDamaged)
        }
    }

    @Test fun incompleteCatalogBlocksDeleteBeforeManualMappingsCanBeCleared() {
        val provider = newProvider()
        importPack(provider, "A")
        val apk = provider.sourceFile("A")!!
        val manual = AppIconAssignment("pkg", "A", "sample", IconAssignmentType.MANUAL)
        val assignments = AppIconAssignmentStore(context)
        assignments.save(manual)
        File(root, "extra.apk").writeText("B")
        val raw = prefs.getString("packs", null)
        assertThrows(IllegalStateException::class.java) {
            provider.delete("A")
            assignments.removeForPack("A")
        }
        assertTrue(provider.catalogDamaged)
        assertEquals(raw, prefs.getString("packs", null))
        assertEquals(manual, AppIconAssignmentStore(context).get("pkg"))
        assertTrue(apk.exists())
    }

    @Test fun quarantinedApkDoesNotRequestRebuildAfterReopen() {
        val bad = File(root, "broken.apk").apply { writeText("bad") }
        prefs.edit().putString("packs", raw).commit()
        newProvider().rebuildCatalog()
        repeat(2) {
            val reopened = newProvider()
            assertTrue(reopened.loadPersisted().isEmpty())
            assertFalse(reopened.catalogDamaged)
            assertTrue(reopened.issues.single().contains("已隔离"))
            assertEquals("bad", bad.readText())
        }
        bad.writeText("repaired")
        val reopened = newProvider()
        reopened.loadPersisted()
        assertTrue(reopened.catalogDamaged)
    }
}
