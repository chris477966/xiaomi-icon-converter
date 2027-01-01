package com.wikiglobal.iconconverter.hyperos

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VerifiedThemeRootTest {
    private val previous = ThemeFileMetadata("a".repeat(64), 77, 6101, 6101, "644", "u:object_r:theme_data_file:s0", "254:111")
    private val target = SuThemeRootExecutor.ACTIVE_ICONS

    private fun publish(result: RootOperation, checkScript: (String) -> Unit = {}): RootOperation {
        val archive = Files.createTempFile("theme", ".zip").toFile()
        return try {
            archive.writeText("proposed")
            val executor = SuThemeRootExecutor { command ->
                when {
                    command.contains("PREPARED:") -> RootOperation(true, "PREPARED:254:222")
                    command.contains("PUBLISHED:") -> result
                    else -> RootOperation(true)
                }.also { checkScript(command) }
            }
            executor.publishVerified(archive, previous.copy(identity = null), previous) { assertEquals("254:222", it.identity) }
        } finally { archive.delete() }
    }

    @Test fun mutationCommandsAreStagingOnlyAndPublishIsGuarded() {
        var script = ""
        val result = publish(RootOperation(true, "PUBLISHED:254:222")) { script += it + "\n" }
        val move = script.indexOf("mv ")
        assertTrue(move > 0)
        for (operation in listOf("chown ", "chmod ", "restorecon ", "chcon ")) {
            val mutation = script.lineSequence().single { it.trimStart().startsWith(operation) }
            assertTrue(script.indexOf(mutation) < move)
            assertTrue(mutation.contains("/data/system/theme/.xic-"))
            assertFalse(mutation.contains(target))
        }
        assertTrue(script.substring(0, move).contains("254:111'' 77 6101 6101 644"))
        assertTrue(script.substring(0, move).contains(previous.sha256))
        assertTrue(script.substring(move).contains("stat -c '%d:%i %s %u %g %a' $target"))
        assertTrue(script.substring(move).contains("sha256sum $target"))
        assertEquals("254:222", result.publishedIdentity)
        assertTrue(result.success)
    }

    @Test fun sameDigestExternalReplacementBeforePublishIsNotClaimed() {
        val rejected = publish(RootOperation(false, "ROOT_FAILURE:MV_FAIL", RootOperationFailure.MV_FAIL))
        assertFalse(rejected.success)
        assertNull(rejected.publishedIdentity)
        assertFalse(rejected.targetMayHaveChanged)
    }

    @Test fun externalReplacementAfterPublishKeepsOnlyStagedIdentity() {
        val failed = publish(RootOperation(false, "PUBLISHED:254:222\nROOT_FAILURE:POST_INSTALL_METADATA_MISMATCH",
            RootOperationFailure.POST_INSTALL_METADATA_MISMATCH))
        assertFalse(failed.success)
        assertTrue(failed.targetMayHaveChanged)
        assertEquals("254:222", failed.publishedIdentity)
    }

    @Test fun missingOrAmbiguousOutputIsNeverSuccess() {
        for (text in listOf("", "PUBLISHED:bad", "PUBLISHED:254:222\nPUBLISHED:254:223")) {
            val result = publish(RootOperation(true, text))
            assertFalse(result.success)
            assertNull(result.publishedIdentity)
        }
    }

    @Test fun journalFailureCleansUpWithoutPublishing() {
        val archive = Files.createTempFile("theme", ".zip").toFile()
        val events = mutableListOf<String>()
        try {
            archive.writeText("proposed")
            val executor = SuThemeRootExecutor { command ->
                when {
                    command.contains("PREPARED:") -> {
                        assertFalse(command.contains("ln "))
                        assertFalse(command.contains("mv "))
                        events += "prepare"
                        RootOperation(true, "PREPARED:254:222")
                    }
                    command.startsWith("rm -f ") -> { events += "clean"; RootOperation(true) }
                    else -> error("Unexpected publication")
                }
            }
            val problem = runCatching {
                executor.publishVerified(archive, previous, null) {
                    events += "journal"
                    assertEquals("254:222", it.identity)
                    assertEquals(archive.length(), it.size)
                    assertEquals(HyperOs3ThemePatcher.sha256(archive), it.sha256)
                    error("journal full")
                }
            }.exceptionOrNull()
            assertEquals("journal full", problem?.message)
            assertEquals(listOf("prepare", "journal", "clean"), events)
        } finally { archive.delete() }
    }

    @Test fun overlayPublicationOnlyAfterCallbackAndRevalidation() {
        val archive = Files.createTempFile("theme", ".zip").toFile()
        var recorded = false
        var cleaned = false
        try {
            val executor = SuThemeRootExecutor { command ->
                when {
                    command.contains("PREPARED:") -> RootOperation(true, "PREPARED:254:222")
                    command.contains("PUBLISHED:") -> {
                        assertTrue(recorded)
                        assertTrue(command.contains("ln "))
                        assertTrue(command.substringBefore("ln ").contains("254:222"))
                        RootOperation(true, "PUBLISHED:254:333")
                    }
                    else -> { cleaned = true; RootOperation(true) }
                }
            }
            val result = executor.publishVerified(archive, previous, null) { recorded = true }
            assertFalse(result.success)
            assertTrue(result.targetMayHaveChanged)
            assertNull(result.publishedIdentity)
            assertTrue(cleaned)
        } finally { archive.delete() }
    }

    @Test fun missingIdentityNeverInvokesRoot() {
        var calls = 0
        val executor = SuThemeRootExecutor { calls++; RootOperation(true) }
        val unknown = previous.copy(identity = null)
        assertFalse(executor.publishVerified(File("unused"), previous, unknown) { fail() }.success)
        assertFalse(executor.removeVerified(unknown))
        assertFalse(executor.changeVerifiedMode(true, unknown))
        assertEquals(0, calls)
    }

    @Test fun repeatRemovalMustStillCheckOriginalIdentity() {
        val commands = mutableListOf<String>()
        val executor = SuThemeRootExecutor { commands.add(it); RootOperation(false) }
        repeat(2) { assertFalse(executor.removeVerified(previous)) }
        assertEquals(2, commands.size)
        for (command in commands) {
            assertTrue(command.substringBefore("unlink ").contains("254:111'' 77 6101 6101 644"))
            assertTrue(command.substringBefore("unlink ").contains(previous.sha256))
        }
    }
}
