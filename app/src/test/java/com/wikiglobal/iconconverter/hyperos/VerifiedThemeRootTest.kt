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
                checkScript(command)
                result
            }
            executor.replaceVerified(archive, previous.copy(identity = null), previous)
        } finally { archive.delete() }
    }

    @Test fun mutationCommandsAreStagingOnlyAndPublishIsGuarded() {
        var script = ""
        val result = publish(RootOperation(true, "PUBLISHED:254:222")) { script = it }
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

    @Test fun missingIdentityNeverInvokesRoot() {
        var calls = 0
        val executor = SuThemeRootExecutor { calls++; RootOperation(true) }
        val unknown = previous.copy(identity = null)
        assertFalse(executor.replaceVerified(File("unused"), previous, unknown).success)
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
