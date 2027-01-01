package com.wikiglobal.iconconverter.hyperos

import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ThemeSessionCompatibilityTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root, "theme-session.txt")
    private val store get() = FileThemeSessionStore(file)
    private val backup by lazy {
        File(folder.newFolder("backups", "original"), "icons").apply { writeText("original") }
    }
    private val installed = "a".repeat(64)
    private val pending = "b".repeat(64)
    private val transaction = "16d9849a-9976-4959-bbf6-29235aa71603"

    // Written independently of the current serializer to exercise the actual legacy formats.
    private fun legacy(absent: Boolean) = """
        originallyAbsent=$absent
        backup=${backup.absolutePath}
        sha=${HyperOs3ThemePatcher.sha256(backup)}
        size=${backup.length()}
        uid=6101
        gid=6101
        mode=644
        context=u:object_r:theme_data_file:s0
        installed=$installed
        palette=${"c".repeat(64)}
        hyperOsVersion=OS4.0
        launcherVersion=RELEASE-8.01.02.9259-261013-11161138-R
    """.trimIndent() + "\n"

    private fun signed(body: String) = "checksum=${HyperOs3ThemePatcher.sha256(body.toByteArray())}\n$body"

    private fun roundTrip(raw: String): ThemeSession {
        file.writeText(raw)
        assertFalse(store.damaged())
        val first = requireNotNull(store.load())
        assertEquals(raw, file.readText())
        store.save(first)
        val written = file.readText()
        val body = written.substringAfter('\n')
        assertEquals("schema=1", body.substringBefore('\n'))
        assertEquals(signed(body), written)
        val reopened = requireNotNull(store.load())
        assertEquals(backup, reopened.backup)
        assertEquals("original", backup.readText())
        assertEquals(ThemeFileMetadata(HyperOs3ThemePatcher.sha256(backup), backup.length(),
            6101, 6101, "644", "u:object_r:theme_data_file:s0"), reopened.original)
        assertEquals(installed, reopened.lastInstalledSha256)
        assertEquals("c".repeat(64), reopened.paletteHash)
        assertEquals("OS4.0", reopened.hyperOsVersion)
        assertEquals("RELEASE-8.01.02.9259-261013-11161138-R", reopened.launcherVersion)
        return reopened
    }

    @Test fun legacyChecksummedTransactionPreservesPendingArchiveAndRestorePhase() {
        val body = "transactionId=$transaction\npendingSha=$pending\nrestoring=true\n" + legacy(false)
        val session = roundTrip(signed(body))
        assertEquals(transaction, session.transactionId)
        assertEquals(pending, session.pendingSha)
        assertTrue(session.restoring)
        assertFalse(session.originallyAbsent)
        assertNull(session.stockModeChange)
    }

    @Test fun unversionedAnimationRecordsKeepEveryOwnedModePhase() {
        for (phase in listOf(StockModeChange.APPLYING, StockModeChange.ACTIVE, StockModeChange.RESTORING)) {
            val session = roundTrip("stockModeChange=${phase.name}\n" + legacy(true))
            assertEquals(phase, session.stockModeChange)
            assertTrue(session.originallyAbsent)
        }
    }

    private fun assertBlocked(raw: String) {
        file.writeText(raw)
        assertNull(store.load())
        assertTrue(store.damaged())
        var calls = 0
        val type = ThemeRootExecutor::class.java
        val root = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
            calls++
            error("Unexpected Root call: ${method.name}")
        } as ThemeRootExecutor
        val manager = ThemeBackupManager(folder.root, root, store)
        assertTrue(manager.ensureOriginalBackup("OS", "Home").isFailure)
        assertTrue(manager.rebaseToCurrentTheme("OS", "Home").isFailure)
        assertEquals(0, calls)
        assertEquals(raw, file.readText())
        assertEquals("original", backup.readText())
    }

    @Test fun futureSchemaEvenWithValidChecksumCannotCreateOrReplaceBaseline() {
        val current = roundTrip("stockModeChange=ACTIVE\n" + legacy(true))
        assertEquals(StockModeChange.ACTIVE, current.stockModeChange)
        val body = file.readText().substringAfter('\n').replaceFirst("schema=1\n", "schema=99\n")
        assertBlocked(signed(body))
    }

    @Test fun checksumDamagePreservesEvidenceAndBlocksWrites() {
        val body = "transactionId=$transaction\npendingSha=$pending\nrestoring=false\n" + legacy(false)
        assertBlocked(signed(body).replace("restoring=false", "restoring=true"))
    }

    @Test fun absentRecordIsDistinctFromCorruption() {
        assertNull(store.load())
        assertFalse(store.damaged())
        assertFalse(file.exists())
    }
}
