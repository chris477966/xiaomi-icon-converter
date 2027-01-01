package com.wikiglobal.iconconverter.hyperos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ThemeBackupManagerTest {
    @Test fun `ownership state is explicit and confirmed rebase copies current without writing active theme`() {
        val dir = Files.createTempDirectory("theme-rebase").toFile()
        val source = File(dir, "source").apply { writeBytes(byteArrayOf(1,2,3)) }
        val fake = FakeRoot(source); val store = MemoryStore(); val manager = ThemeBackupManager(dir, fake, store)
        val old = manager.ensureOriginalBackup("OS", "Launcher").getOrThrow()
        fake.replace(byteArrayOf(9,8,7))
        assertTrue(manager.ownershipState() is ThemeOwnershipState.ExternalChanged)
        val rebased = manager.rebaseToCurrentTheme("OS3", "Launcher2").getOrThrow()
        assertEquals(fake.currentSha, HyperOs3ThemePatcher.sha256(rebased.backup))
        assertTrue(File(rebased.backup.parentFile, "metadata.json").readText().contains("Launcher2"))
        assertEquals(0, fake.atomicWrites)
        assertTrue(old.backup.exists())
        assertTrue(manager.ownershipState() is ThemeOwnershipState.ManagedOriginal)
        assertEquals("OS3", rebased.hyperOsVersion)
        assertEquals("Launcher2", rebased.launcherVersion)
    }
    @Test fun `backup sha metadata and atomic install are guarded and never touch real system`() {
        val dir = Files.createTempDirectory("theme-backup").toFile(); val archive = File(dir, "source.zip").apply { writeBytes(byteArrayOf(1,2,3)) }
        val fake = FakeRoot(archive); val store = MemoryStore(); val manager = ThemeBackupManager(dir, fake, store)
        val session = manager.ensureOriginalBackup("OS3", "Launcher").getOrThrow()
        assertEquals(HyperOs3ThemePatcher.sha256(archive), HyperOs3ThemePatcher.sha256(session.backup)); assertTrue(File(session.backup.parentFile, "metadata.json").exists())
        val patched = File(dir, "patched.zip").apply { writeBytes(archive.readBytes()) }
        // Invalid archive is rejected before the fake executor receives a system install request.
        assertTrue(manager.install(patched, "pack", "ORIGINAL", null).isFailure); assertEquals(0, fake.atomicWrites)
    }
    @Test fun `restore refuses externally changed theme`() {
        val dir = Files.createTempDirectory("theme-guard").toFile(); val source = File(dir, "source").apply { writeBytes(byteArrayOf(1)) }; val fake = FakeRoot(source); val store = MemoryStore()
        val session = ThemeSession(source, fake.metadata(), lastInstalledSha256 = "managed", installedIdentity = "253:2"); store.save(session); fake.currentSha = "external"
        val result = ThemeBackupManager(dir, fake, store).restore()
        assertTrue(result.isFailure); assertTrue(result.exceptionOrNull()!!.message!!.contains("本工具之外")); assertEquals(0, fake.atomicWrites)
    }
    @Test fun `pre install external theme is refused before any atomic write`() {
        val dir = Files.createTempDirectory("theme-preinstall").toFile(); val source = File(dir, "source").apply { writeBytes(byteArrayOf(5)) }; val fake = FakeRoot(source); val store = MemoryStore()
        store.save(ThemeSession(source, fake.metadata().copy(sha256 = "original"), lastInstalledSha256 = "installed", installedIdentity = "253:2")); fake.currentSha = "external"
        val result = ThemeBackupManager(dir, fake, store).install(source, "p", "m", null)
        assertTrue(result.isFailure); assertTrue(result.exceptionOrNull()!!.message!!.contains("已停止应用")); assertEquals(0, fake.atomicWrites)
    }
    @Test fun `successful restore clears session and next apply path creates a fresh backup`() {
        val dir = Files.createTempDirectory("theme-session").toFile(); val source = File(dir, "source").apply { writeBytes(byteArrayOf(8, 9)) }; val fake = FakeRoot(source); val store = MemoryStore()
        val initial = ThemeBackupManager(dir, fake, store).ensureOriginalBackup("OS", "Launcher").getOrThrow()
        store.save(initial.copy(lastInstalledSha256 = fake.currentSha))
        ThemeBackupManager(dir, fake, store).restore().getOrThrow(); assertNull(store.load())
        val fresh = ThemeBackupManager(dir, fake, store).ensureOriginalBackup("OS", "Launcher").getOrThrow()
        assertTrue(fresh.backup.parentFile != initial.backup.parentFile)
    }
    @Test fun `CONTEXT_MISMATCH_TRIGGERS_ROLLBACK`() {
        val dir = Files.createTempDirectory("theme-context-rollback").toFile()
        val source = archive(File(dir, "source.zip"), "base")
        val patched = archive(File(dir, "patched.zip"), "patched")
        val fake = FakeRoot(source).apply { mutateNextInstall = { it.copy(selinuxContext = "u:object_r:wrong_theme:s0") } }
        val store = MemoryStore(); val manager = ThemeBackupManager(dir, fake, store)
        val original = manager.ensureOriginalBackup("OS", "Launcher").getOrThrow()
        val result = manager.install(patched, "pack", "MATERIAL", null)
        assertTrue(result.isFailure)
        val error = result.exceptionOrNull()!!.message!!
        assertTrue(error.contains("ROLLBACK_SUCCEEDED:")); assertTrue(error.contains("context=false"))
        assertTrue(error.contains("expectedContext=${original.original.selinuxContext}")); assertTrue(error.contains("actualContext=u:object_r:wrong_theme:s0"))
        assertEquals(2, fake.atomicWrites)
    }
    @Test fun `ROLLBACK_PRESERVES_ORIGINAL_METADATA`() {
        val dir = Files.createTempDirectory("theme-metadata-rollback").toFile()
        val source = archive(File(dir, "source.zip"), "base")
        val patched = archive(File(dir, "patched.zip"), "patched")
        val fake = FakeRoot(source).apply { mutateNextInstall = { it.copy(mode = "600") } }
        val manager = ThemeBackupManager(dir, fake, MemoryStore())
        val original = manager.ensureOriginalBackup("OS", "Launcher").getOrThrow()
        assertTrue(manager.install(patched, "pack", "MATERIAL", null).isFailure)
        assertEquals(original.original.copy(identity = "253:11"), fake.inspect(SuThemeRootExecutor.ACTIVE_ICONS))
    }
    @Test fun `INSTALL_OPERATION_FAILURE_POSTCONDITION_PASS`() {
        val fixture = fixture("install-operation-warning")
        fixture.fake.atomicResults += RootOperation(false, "restorecon warning", RootOperationFailure.RESTORECON_FAIL)
        val installed = fixture.manager.install(fixture.patched, "pack", "MATERIAL", null).getOrThrow()
        assertEquals(HyperOs3ThemePatcher.sha256(fixture.patched), installed.lastInstalledSha256)
        assertEquals(1, fixture.fake.atomicWrites)
    }
    @Test fun `ROLLBACK_OPERATION_FAILURE_POSTCONDITION_PASS`() {
        val fixture = fixture("rollback-operation-warning")
        fixture.fake.mutateNextInstall = { it.copy(mode = "600") }
        fixture.fake.atomicResults += RootOperation(true)
        fixture.fake.atomicResults += RootOperation(false, "restorecon warning", RootOperationFailure.RESTORECON_FAIL)
        val result = fixture.manager.install(fixture.patched, "pack", "MATERIAL", null)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("ROLLBACK_SUCCEEDED_WITH_OPERATION_WARNING"))
        assertEquals(fixture.session.original.copy(identity = "253:11"), fixture.fake.inspect(SuThemeRootExecutor.ACTIVE_ICONS))
    }
    @Test fun `RESTORECON_SUCCESS_CONTEXT_MATCH_PASS`() {
        val fixture = fixture("restorecon-success")
        assertTrue(fixture.manager.install(fixture.patched, "pack", "MATERIAL", null).isSuccess)
    }
    @Test fun `RESTORECON_NONZERO_CONTEXT_ALREADY_MATCH_PASS`() {
        val fixture = fixture("restorecon-nonzero-match")
        fixture.fake.atomicResults += RootOperation(false, "restorecon nonzero", RootOperationFailure.RESTORECON_FAIL)
        assertTrue(fixture.manager.install(fixture.patched, "pack", "MATERIAL", null).isSuccess)
        assertEquals(1, fixture.fake.atomicWrites)
    }
    @Test fun `RESTORECON_NONZERO_CONTEXT_MISMATCH_CHCON_PASS`() {
        val fixture = fixture("restorecon-chcon-pass")
        fixture.fake.atomicResults += RootOperation(true, warnings = listOf(RootOperationWarning.RESTORECON_NONZERO_BUT_CONTEXT_VALID))
        assertTrue(fixture.manager.install(fixture.patched, "pack", "MATERIAL", null).isSuccess)
        assertEquals(HyperOs3ThemePatcher.sha256(fixture.patched), fixture.store.load()!!.lastInstalledSha256)
    }
    @Test fun `RESTORECON_NONZERO_CHCON_FAIL_FINAL_MISMATCH_FAIL`() {
        val fixture = fixture("restorecon-chcon-fail")
        fixture.fake.mutateNextInstall = { it.copy(selinuxContext = "u:object_r:wrong:s0") }
        fixture.fake.atomicResults += RootOperation(false, "chcon failed", RootOperationFailure.CHCON_FAIL, targetMayHaveChanged = true)
        val result = fixture.manager.install(fixture.patched, "pack", "MATERIAL", null)
        assertTrue(result.isFailure); assertTrue(result.exceptionOrNull()!!.message!!.contains("ROLLBACK_SUCCEEDED"))
    }
    @Test fun `FINAL_CONTEXT_IS_SOURCE_OF_TRUTH`() {
        val fixture = fixture("final-context-truth")
        fixture.fake.atomicResults += RootOperation(false, "restorecon nonzero", RootOperationFailure.RESTORECON_FAIL)
        val installed = fixture.manager.install(fixture.patched, "pack", "MATERIAL", null).getOrThrow()
        assertEquals(HyperOs3ThemePatcher.sha256(fixture.patched), installed.lastInstalledSha256)
    }
    @Test fun rollbackSuccessClearsAppliedModeAndInstalledHash() {
        var applied = true
        val f = fixture("after-apply") { applied = false }
        f.manager.install(f.patched, "pack", "ICON_PACK", null).getOrThrow()
        assertTrue(applied)
        f.fake.mutateNextInstall = { it.copy(mode = "600") }
        val failure = f.manager.install(f.patched, "monet", "MATERIAL_YOU", "new").exceptionOrNull()
        assertEquals(RollbackOutcome.RESTORED, (failure as ThemeRollbackException).outcome)
        assertTrue(!applied)
        assertEquals(null, f.store.load()!!.lastInstalledSha256)
        assertEquals(f.session.original.copy(identity = "253:12"), f.fake.metadata())
    }

    @Test fun rollbackFailureInvalidatesAuditButKeepsRecoveryBackup() {
        var applied = true
        val f = fixture("rollback-unknown") { applied = false }
        f.fake.mutateNextInstall = { first ->
            f.fake.mutateNextInstall = { it.copy(mode = "601") }
            first.copy(mode = "600")
        }
        val failure = f.manager.install(f.patched, "pack", "ICON_PACK", null).exceptionOrNull()
        assertEquals(RollbackOutcome.UNKNOWN, (failure as ThemeRollbackException).outcome)
        assertTrue(!applied)
        assertTrue(f.store.load()!!.backup.isFile)
    }

    @Test fun failedPreinstallPreservesAppliedMode() {
        var applied = true
        val f = fixture("bad-input") { applied = false }
        f.patched.writeText("invalid")
        assertTrue(f.manager.install(f.patched, "pack", "ICON_PACK", null).isFailure)
        assertTrue(applied)
        assertEquals(0, f.fake.atomicWrites)
    }

    @Test fun applyRecoversWhenSystemIconFlagWasResetButOwnedOverlayRemains() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        assertEquals(StockModeChange.ACTIVE, f.store.load()?.stockModeChange)
        f.state = IconMode.STOCK // system flag reset outside the tool, overlay still ours
        f.applyIcons()
        assertEquals(IconMode.CUSTOM, f.state)
        assertEquals(StockModeChange.ACTIVE, f.store.load()?.stockModeChange)
    }

    @Test fun restoreSucceedsWhenSystemIconFlagIsAlreadyStock() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        f.state = IconMode.STOCK
        assertEquals(ThemeBackupManager.RestoreResult.CHANGED, f.manager().restore().getOrThrow())
        assertNull(f.overlay)
        assertNull(f.store.load())
    }

    @Test fun applyStillRefusesWhenFlagResetAndOverlayIsNoLongerOwned() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        f.state = IconMode.STOCK
        f.overlay = f.overlay!!.copy(sha256 = "external")
        assertTrue(runCatching { f.applyIcons() }.isFailure)
        assertEquals(StockModeChange.ACTIVE, f.store.load()?.stockModeChange)
    }

    @Test fun reassertCustomModeRestoresFlagOnlyWhenOwnedOverlayRemains() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        f.state = IconMode.STOCK // system Theme app reset the flag
        assertTrue(f.manager().reassertCustomMode())
        assertEquals(IconMode.CUSTOM, f.state)
        assertEquals(StockModeChange.ACTIVE, f.store.load()?.stockModeChange)
        f.state = IconMode.STOCK
        f.overlay = f.overlay!!.copy(sha256 = "external")
        assertTrue(!f.manager().reassertCustomMode())
        assertEquals(IconMode.STOCK, f.state)
    }

    private class DefaultFixture {
        val dir = Files.createTempDirectory("missing-overlay").toFile()
        val stock = File(dir, "stock.zip")
        val patched = File(dir, "patched.zip")
        val store = FileThemeSessionStore(File(dir, "session"))
        var overlay: ThemeFileMetadata? = null
        var readable = true
        var corruptMode = false
        var sequence = 10
        var removals = 0
        var recoveryMode = IconMode.UNREADABLE
        var state = IconMode.UNSUPPORTED
        var writes = 0
        var failWrite = false
        var failRestart = false
        fun applyIcons() = manager().applyAndRestart(patched, "pack", "ICON_PACK", null)
        val root = object : ThemeRootExecutor {
            override fun isRootAvailable() = true
            override fun inspect(path: String) = overlay
            override fun readModeForRecovery() = recoveryMode
            override fun iconMode() = state
            override fun changeIconMode(custom: Boolean, expectedSha: String): Boolean {
                assertEquals(expectedSha, overlay?.sha256)
                assertEquals(if (custom) StockModeChange.APPLYING else StockModeChange.RESTORING,
                    store.load()?.stockModeChange)
                writes++
                state = if (custom) IconMode.CUSTOM else IconMode.STOCK
                return !failWrite
            }
            override fun overlayAbsent() = readable && overlay == null
            override fun defaultOverlayMetadata() = ThemeFileMetadata(HyperOs3ThemePatcher.sha256(stock),
                stock.length(), 6101, 6101, "644", "u:object_r:theme_data_file:s0")
            override fun copySystemFileTo(source: String, destination: File): RootOperation {
                assertEquals(SuThemeRootExecutor.DEFAULT_ICONS, source)
                stock.copyTo(destination)
                return RootOperation(true)
            }
            override fun publishVerified(localArchive: File, original: ThemeFileMetadata, expected: ThemeFileMetadata?,
                beforePublish: (ThemeFileMetadata) -> Unit): RootOperation {
                val staged = original.copy(identity = "254:${++sequence}", size = localArchive.length(),
                    sha256 = HyperOs3ThemePatcher.sha256(localArchive))
                beforePublish(staged)
                check(overlay == expected)
                overlay = null
                return createOverlay(localArchive, staged).copy(publishedIdentity = staged.identity)
            }
            override fun createOverlay(localArchive: File, metadata: ThemeFileMetadata): RootOperation {
                check(overlay == null)
                overlay = metadata.copy(sha256 = HyperOs3ThemePatcher.sha256(localArchive),
                    mode = if (corruptMode) "600" else metadata.mode)
                return RootOperation(true)
            }
            override fun removeOverlay(expectedSha: String): Boolean {
                if (expectedSha != overlay?.sha256) return false
                removals++
                overlay = null
                return true
            }
            override fun atomicInstall(localArchive: File, target: String, original: ThemeFileMetadata) =
                createOverlay(localArchive.also { check(it != stock && overlay != null); overlay = null }, original)
            override fun refreshIconCache() = error("unexpected refresh")
            override fun restartLauncher() = RootOperation(!failRestart)
        }
        fun manager() = ThemeBackupManager(dir, root, store)
        fun install() = manager().install(patched, "pack", "ICON_PACK", null)
    }

    @Test fun launcherUpgradeRequiresThemeStoreResetAndReadOnlyVerification() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        val original = f.store.load()!!
        f.state = IconMode.UNSUPPORTED
        assertTrue(f.manager().restore().exceptionOrNull()!!.message!!.contains("主题壁纸"))
        assertEquals(original, f.store.load())
        assertEquals(0, f.removals)
        f.overlay = null
        assertTrue(f.manager().restore().isFailure)
        f.recoveryMode = IconMode.STOCK
        f.manager().restore().getOrThrow()
        assertEquals(1, f.writes)
        assertEquals(0, f.removals)
        assertTrue(original.backup.exists())
        assertNull(f.store.load())
    }

    @Test fun equalBytesWithAnotherIdentityStopRestoreAndReapply() {
        val f = defaults()
        f.install().getOrThrow()
        f.store.save(f.store.load()!!.copy(installedIdentity = "254:1"))
        f.overlay = f.overlay!!.copy(identity = "254:2")
        assertTrue(f.manager().restore().isFailure)
        assertTrue(f.install().isFailure)
        assertEquals(0, f.removals)
        assertEquals("254:1", f.store.load()!!.installedIdentity)
    }

    @Test fun r1InterruptedPublishAndRestoreOnBothBaselines() {
        for (absent in listOf(true, false)) for (stop in listOf("before", "ready", "moved", "accepted", "recover", "foreign")) {
            val f = defaults()
            if (!absent) f.overlay = f.root.defaultOverlayMetadata()!!.copy(identity = "42:1")
            val journal = object : ThemeSessionStore by f.store {
                override fun save(session: ThemeSession) {
                    if (stop == "accepted" && session.lastInstalledSha256 != null && !session.restoring) error("disk full")
                    f.store.save(session)
                }
            }
            var publications = 0
            val root = object : ThemeRootExecutor by f.root {
                override fun copySystemFileTo(source: String, destination: File): RootOperation {
                    f.stock.copyTo(destination)
                    return RootOperation(true)
                }
                override fun publishVerified(localArchive: File, original: ThemeFileMetadata, expected: ThemeFileMetadata?,
                    beforePublish: (ThemeFileMetadata) -> Unit): RootOperation {
                    if (stop == "before") error("prepare")
                    val staged = original.copy(identity = "42:${10 + publications}", size = localArchive.length(),
                        sha256 = HyperOs3ThemePatcher.sha256(localArchive))
                    beforePublish(staged)
                    val record = f.store.load()!!
                    check(record.transactionId != null)
                    assertEquals(staged.identity, if (record.restoring) record.restoreIdentity else record.pendingIdentity)
                    if (stop == "ready") error("ready")
                    assertEquals(expected, f.overlay)
                    f.overlay = staged
                    publications++
                    if (stop in listOf("moved", "foreign") && publications == 1 || stop == "recover" && record.restoring) error("lost reply")
                    return RootOperation(true, publishedIdentity = staged.identity)
                }
                override fun removeVerified(expected: ThemeFileMetadata): Boolean {
                    check(f.overlay == expected)
                    check(f.root.removeVerified(expected))
                    if (stop == "recover") error("lost reply")
                    return true
                }
            }
            fun reopen() = ThemeBackupManager(f.dir, root, journal)
            val result = reopen().install(f.patched, "p", "m", null)
            assertEquals(stop == "recover", result.isSuccess)
            val original = f.store.load()!!
            if (stop == "foreign") {
                f.overlay = f.overlay!!.copy(identity = "42:999")
                assertTrue(reopen().restore().isFailure)
                assertEquals("42:999", f.overlay!!.identity)
                assertEquals(1, publications)
                assertEquals(0, f.removals)
                continue
            }
            if (stop == "recover") assertTrue(reopen().restore().isFailure)
            reopen().restore().getOrThrow()
            assertNull(f.store.load())
            assertTrue(original.backup.exists())
            assertEquals(if (absent) null else original.original.sha256, f.overlay?.sha256)
            val writes = publications + f.removals
            assertTrue(reopen().restore().isFailure)
            assertEquals(writes, publications + f.removals)
        }
    }

    @Test fun r1JournalReadbackFailurePreventsPublication() {
        val f = defaults()
        val stale = f.manager().ensureOriginalBackup("OS", "Home").getOrThrow()
        val journal = object : ThemeSessionStore by f.store {
            override fun load() = f.store.load()?.let { if (it.pendingIdentity != null) stale else it }
        }
        val result = ThemeBackupManager(f.dir, f.root, journal).install(f.patched, "p", "m", null)
        assertTrue(result.isFailure)
        assertNull(f.overlay)
        assertTrue(f.store.load()?.pendingIdentity != null)
        assertEquals(ThemeBackupManager.RestoreResult.VERIFIED_ONLY, f.manager().restore().getOrThrow())
        assertEquals(0, f.removals)
    }

    @Test fun r2SupportedLauncherConfirmsStockWithoutWritingAndCanReapply() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        val session = f.store.load()!!
        f.overlay = null
        for (state in listOf(IconMode.CUSTOM, IconMode.OTHER, IconMode.UNREADABLE)) {
            f.state = state
            assertTrue(f.manager().restore().isFailure)
        }
        f.state = IconMode.STOCK
        f.readable = false
        assertTrue(f.manager().restore().isFailure)
        f.readable = true
        session.backup.writeText("damaged")
        assertTrue(f.manager().restore().isFailure)
        f.stock.copyTo(session.backup, overwrite = true)
        assertEquals(session, f.store.load())
        assertEquals(ThemeBackupManager.RestoreResult.VERIFIED_ONLY, f.manager().restore().getOrThrow())
        assertEquals(1, f.writes)
        assertEquals(0, f.removals)
        assertNull(f.store.load())
        f.applyIcons()
        f.manager().restore().getOrThrow()
        assertEquals(1, f.removals)
        assertTrue(session.backup.exists())
    }

    @Test fun r3AndR4NeitherLegacyFormatCanAdoptAnUnverifiedInode() {
        for (stock in listOf(false, true)) {
            val f = defaults()
            val original = f.root.defaultOverlayMetadata()!!
            val digest = HyperOs3ThemePatcher.sha256(f.patched)
            val body = """originallyAbsent=$stock
backup=${f.stock.absolutePath}
sha=${original.sha256}
size=${original.size}
uid=6101
gid=6101
mode=644
context=${original.selinuxContext}
installed=$digest
palette=original
hyperOsVersion=OS4.0
launcherVersion=test
"""
            val signed = "transactionId=\npendingSha=\nrestoring=false\n$body"
            val raw = if (stock) "stockModeChange=ACTIVE\n$body" else "checksum=${HyperOs3ThemePatcher.sha256(signed.toByteArray())}\n$signed"
            val file = File(f.dir, "session").apply { writeText(raw) }
            f.state = IconMode.CUSTOM
            for (inode in listOf("42:1", "42:2")) {
                f.overlay = original.copy(identity = inode, sha256 = digest, size = f.patched.length())
                assertTrue(f.install().isFailure)
                assertTrue(runCatching { f.applyIcons() }.isFailure)
                assertTrue(f.manager().restore().isFailure)
                assertTrue(f.manager().rebaseToCurrentTheme("OS","Home").isFailure)
                assertEquals(raw, file.readText())
                assertEquals(inode, f.overlay?.identity)
                assertEquals(10, f.sequence)
            }
            f.store.save(f.store.load()!!)
            assertTrue(f.store.load()!!.legacy)
            assertNull(f.store.load()!!.installedIdentity)
            assertTrue(f.manager().restore().isFailure)
            f.overlay = if (stock) null else original.copy(identity = "42:99")
            f.state = IconMode.STOCK
            assertEquals(ThemeBackupManager.RestoreResult.VERIFIED_ONLY, f.manager().restore().getOrThrow())
            assertEquals(0, f.writes + f.removals)
            assertTrue(f.stock.isFile)
        }
    }

    private fun defaults() = DefaultFixture().also { archive(it.stock, "stock"); archive(it.patched, "custom") }

    @Test fun iconModeReadDistinguishesUnavailableFromMissing() {
        assertEquals(IconMode.UNREADABLE, IconMode.parse(RootOperation(false, "null")))
        assertEquals(IconMode.MISSING, IconMode.parse(RootOperation(true, "null")))
        assertEquals(IconMode.OTHER, IconMode.parse(RootOperation(true, "2")))
        assertEquals(IconMode.STOCK, IconMode.parse(RootOperation(true, "0")))
        assertEquals(IconMode.CUSTOM, IconMode.parse(RootOperation(true, "1")))
    }

    @Test fun reapplyKeepsOriginalSettingAcrossReopen() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        assertEquals(IconMode.CUSTOM, f.state)
        archive(f.patched, "changed")
        f.manager().applyAndRestart(f.patched, "system-monet", "MATERIAL_YOU", "palette")
        assertEquals(1, f.writes)
        f.manager().restore().getOrThrow()
        assertEquals(IconMode.STOCK, f.state)
        assertEquals(2, f.writes)
        assertNull(f.overlay)
        assertNull(f.store.load())
    }

    @Test fun neverWritesUnverifiedOrAlreadyCustomState() {
        for (mode in IconMode.entries.filterNot { it == IconMode.STOCK }) {
            val f = defaults()
            f.state = mode
            f.applyIcons()
            f.manager().restore().getOrThrow()
            assertEquals(0, f.writes)
            assertEquals(mode, f.state)
        }
    }

    @Test fun backgroundInstallDoesNotAcquireMode() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.install().getOrThrow()
        assertEquals(0, f.writes)
    }

    @Test fun failedBackgroundUpdateNeverReleasesGlobalSetting() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        archive(f.patched, "recolor")
        f.corruptMode = true
        assertTrue(f.install().isFailure)
        assertEquals(1, f.writes)
        assertEquals(IconMode.CUSTOM, f.state)
        f.manager().restore().getOrThrow()
        assertEquals(IconMode.STOCK, f.state)
    }

    @Test fun interruptedWriteCanBeRestoredFromDisk() {
        for (observed in listOf(IconMode.STOCK, IconMode.CUSTOM)) {
            val f = defaults()
            f.store.save(f.install().getOrThrow().copy(stockModeChange = StockModeChange.APPLYING))
            f.state = observed
            f.manager().restore().getOrThrow()
            assertEquals(IconMode.STOCK, f.state)
            assertNull(f.overlay)
        }
    }

    @Test fun externalArchiveChangeStopsRestoreAndReapply() {
        // A reset system flag with our own overlay still active is recoverable (see the recovery tests);
        // an externally replaced archive must still block both paths.
        val f = defaults()
        f.state = IconMode.STOCK
        f.applyIcons()
        f.overlay = f.overlay!!.copy(sha256 = "other")
        assertTrue(f.manager().restore().isFailure)
        assertTrue(runCatching { f.applyIcons() }.isFailure)
        assertEquals(1, f.writes)
        assertEquals(0, f.removals)
    }

    @Test fun launcherFailureRestoresBoth() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.failRestart = true
        val error = runCatching { f.applyIcons() }.exceptionOrNull() as ThemeRollbackException
        assertEquals(RollbackOutcome.RESTORED, error.outcome)
        assertEquals(IconMode.STOCK, f.state)
        assertNull(f.overlay)
    }

    @Test fun failedReadbackRetainsRecoveryRecordUntilRetry() {
        val f = defaults()
        f.state = IconMode.STOCK
        f.failWrite = true
        val error = runCatching { f.applyIcons() }.exceptionOrNull() as ThemeRollbackException
        assertEquals(RollbackOutcome.UNKNOWN, error.outcome)
        assertEquals(StockModeChange.RESTORING, f.store.load()?.stockModeChange)
        assertTrue(f.store.load()?.restoring == true)
        assertTrue(f.store.load()?.transactionId != null)
        assertTrue(f.manager().recoveryNotice() != null)
        f.failWrite = false
        f.manager().restore().getOrThrow()
        assertNull(f.overlay)
        assertEquals(IconMode.STOCK, f.state)
    }

    @Test fun defaultThemeRestoresAbsenceAcrossReopen() {
        val f = defaults()
        val sha = HyperOs3ThemePatcher.sha256(f.stock)
        assertTrue(f.install().getOrThrow().originallyAbsent)
        assertTrue(f.manager().ownershipState() is ThemeOwnershipState.ManagedInstalled)
        f.manager().restore().getOrThrow()
        assertNull(f.overlay)
        assertNull(f.store.load())
        assertEquals(1, f.removals)
        assertEquals(sha, HyperOs3ThemePatcher.sha256(f.stock))
    }

    @Test fun unreadableIsNotMissing() {
        val f = defaults()
        f.readable = false
        assertTrue(f.install().isFailure)
        assertNull(f.store.load())
        assertNull(f.overlay)
    }

    @Test fun changedDefaultOverlayIsNeverRemoved() {
        val f = defaults()
        f.install().getOrThrow()
        f.overlay = f.overlay!!.copy(sha256 = "external")
        assertTrue(f.manager().restore().isFailure)
        assertEquals(0, f.removals)
        assertEquals("external", f.overlay?.sha256)
    }

    @Test fun overlayAppearingDuringPreparationBlocksInstall() {
        val f = defaults()
        val session = f.manager().ensureOriginalBackup("OS", "Home").getOrThrow()
        f.overlay = session.original
        assertTrue(f.install().isFailure)
        assertEquals(0, f.removals)
    }

    @Test fun failedPublishDoesNotClaimIdenticalExternalOverlay() {
        val f = defaults()
        val competing = object : ThemeRootExecutor by f.root {
            override fun publishVerified(localArchive: File, original: ThemeFileMetadata, expected: ThemeFileMetadata?,
                beforePublish: (ThemeFileMetadata) -> Unit): RootOperation {
                f.overlay = original.copy(sha256 = HyperOs3ThemePatcher.sha256(localArchive))
                return RootOperation(false, "already exists", RootOperationFailure.MV_FAIL)
            }
        }
        val manager = ThemeBackupManager(f.dir, competing, f.store)
        assertTrue(manager.install(f.patched, "pack", "ICON_PACK", null).isFailure)
        assertNull(f.store.load()?.pendingSha)
        assertTrue(f.manager().ownershipState() is ThemeOwnershipState.ExternalChanged)
        assertTrue(f.manager().restore().isFailure)
        assertEquals(0, f.removals)
    }

    @Test fun failedPublishDoesNotClaimIdenticalExternalArchive() {
        val f = fixture("publish-conflict")
        f.fake.atomicResults += RootOperation(false, "external change", RootOperationFailure.MV_FAIL)
        assertTrue(f.manager.install(f.patched, "pack", "ICON_PACK", null).isFailure)
        assertNull(f.store.load()?.lastInstalledSha256)
        assertTrue(f.manager.restore().isFailure)
        assertEquals(1, f.fake.atomicWrites)
    }

    @Test fun defaultThemeRollbackRemovesOnlyVerifiedNewOverlay() {
        val f = defaults()
        f.corruptMode = true
        assertEquals(RollbackOutcome.RESTORED, (f.install().exceptionOrNull() as ThemeRollbackException).outcome)
        assertNull(f.overlay)
        assertEquals(1, f.removals)
    }

    @Test fun rebaseToDefaultPreservesPreviousBackup() {
        val f = defaults()
        val previous = f.manager().ensureOriginalBackup("OS", "Home").getOrThrow()
        val fresh = f.manager().rebaseToCurrentTheme("OS", "Home").getOrThrow()
        assertTrue(fresh.originallyAbsent && fresh.backup != previous.backup && previous.backup.exists())
        assertNull(f.overlay)
    }

    @Test fun damagedJournalCannotBecomeNewBaseline() {
        val f = defaults()
        f.manager().ensureOriginalBackup("OS", "Home").getOrThrow()
        File(f.dir, "session").appendText("installed=forged")
        assertTrue(f.store.damaged())
        assertTrue(f.manager().recoveryNotice() != null)
        assertTrue(f.install().isFailure)
        assertTrue(f.manager().rebaseToCurrentTheme("OS", "Home").isFailure)
        assertNull(f.overlay)
    }

    @Test fun lostFinalRecordRecoversOnlyThePublishedOverlay() {
        val f = defaults()
        val before = f.manager().ensureOriginalBackup("OS", "Home").getOrThrow()
        val failing = object : ThemeSessionStore by f.store {
            override fun save(session: ThemeSession) {
                if (session.lastInstalledSha256 != null) error("disk full")
                f.store.save(session)
            }
        }
        assertTrue(ThemeBackupManager(f.dir, f.root, failing).install(f.patched, "p", "m", null).isFailure)
        assertEquals(f.overlay?.sha256, f.store.load()?.pendingSha)
        assertTrue(f.manager().recoveryNotice() != null)
        assertTrue(f.install().isFailure)
        assertEquals(0, f.removals)
        f.manager().restore().getOrThrow()
        assertEquals(1, f.removals)
        assertTrue(before.backup.exists())
    }

    @Test fun interruptedRestoreRecognizesAbsenceWithoutSecondUnlink() {
        val f = defaults()
        val installed = f.install().getOrThrow()
        f.store.save(installed.copy(transactionId = "test", restoring = true))
        f.overlay = null
        f.manager().restore().getOrThrow()
        assertEquals(0, f.removals)
        assertNull(f.store.load())
    }

    @Test fun interruptedApplyNeverReplacesThirdPartyArchive() {
        val f = fixture("external-change")
        f.store.save(f.session.copy(transactionId = "test", pendingSha = HyperOs3ThemePatcher.sha256(f.patched)))
        f.fake.replace(byteArrayOf(4, 5))
        assertTrue(f.manager.restore().isFailure)
        assertEquals(0, f.fake.atomicWrites)
        assertTrue(f.session.backup.isFile)
    }

    @Test fun interruptedArchiveApplyCanBeRestoredAfterReopen() {
        val f = fixture("archive-commit")
        f.store.save(f.session.copy(transactionId = "test", pendingSha = HyperOs3ThemePatcher.sha256(f.patched)))
        f.fake.replace(f.patched.readBytes())
        f.fake.currentMetadata = f.fake.currentMetadata.copy(identity = "253:2")
        f.store.save(f.store.load()!!.copy(pendingIdentity = "253:2", pendingSize = f.patched.length()))
        f.manager.restore().getOrThrow()
        assertEquals(f.session.original.sha256, f.fake.currentSha)
        assertEquals(1, f.fake.atomicWrites)
    }

    @Test fun stageGuardRefusesDifferentArchive() {
        val f = fixture("stage-race")
        f.fake.replace(byteArrayOf(42))
        assertTrue(!f.fake.replaceOwned(f.patched, f.session.original, f.session.original.sha256).success)
        assertEquals(0, f.fake.atomicWrites)
    }

    private data class Fixture(val fake: FakeRoot, val store: MemoryStore, val manager: ThemeBackupManager, val session: ThemeSession, val patched: File)
    private fun fixture(name: String, invalidate: () -> Unit = {}): Fixture {
        val dir = Files.createTempDirectory(name).toFile(); val source = archive(File(dir, "source.zip"), "base"); val patched = archive(File(dir, "patched.zip"), "patched")
        val fake = FakeRoot(source); val store = MemoryStore(); val manager = ThemeBackupManager(dir, fake, store, invalidate)
        return Fixture(fake, store, manager, manager.ensureOriginalBackup("OS", "Launcher").getOrThrow(), patched)
    }
    private fun archive(file: File, marker: String): File = ZipOutputStream(file.outputStream()).use { out ->
        out.putNextEntry(ZipEntry("transform_config.xml")); out.write(marker.toByteArray()); out.closeEntry()
        file
    }
    private class MemoryStore : ThemeSessionStore { var value: ThemeSession? = null; override fun load() = value; override fun save(session: ThemeSession) { value = session }; override fun clear() { value = null } }
    private class FakeRoot(private val source: File) : ThemeRootExecutor {
        var currentSha = HyperOs3ThemePatcher.sha256(source); var atomicWrites = 0
        var currentMetadata = ThemeFileMetadata(currentSha, source.length(), 6101,6101,"755","u:object_r:theme_data_file:s0", "253:1")
        var mutateNextInstall: ((ThemeFileMetadata) -> ThemeFileMetadata)? = null
        val atomicResults = mutableListOf<RootOperation>()
        fun metadata() = currentMetadata.copy(sha256 = currentSha)
        override fun isRootAvailable() = true
        override fun inspect(path: String) = metadata().copy(sha256 = currentSha)
        fun replace(bytes: ByteArray) { source.writeBytes(bytes); currentSha = HyperOs3ThemePatcher.sha256(source); currentMetadata = currentMetadata.copy(sha256 = currentSha, size = source.length()) }
        override fun copySystemFileTo(source: String, destination: File) = runCatching { destination.parentFile?.mkdirs(); this.source.copyTo(destination, overwrite = true); RootOperation(true) }.getOrElse { RootOperation(false) }
        override fun publishVerified(localArchive: File, original: ThemeFileMetadata, expected: ThemeFileMetadata?,
            beforePublish: (ThemeFileMetadata) -> Unit): RootOperation {
            val staged = original.copy(identity = "253:${atomicWrites + 10}", size = localArchive.length(),
                sha256 = HyperOs3ThemePatcher.sha256(localArchive))
            beforePublish(staged)
            check(metadata() == expected)
            return atomicInstall(localArchive, SuThemeRootExecutor.ACTIVE_ICONS, staged).copy(publishedIdentity = staged.identity)
        }
        override fun atomicInstall(localArchive: File, target: String, original: ThemeFileMetadata): RootOperation {
            atomicWrites++
            currentSha = HyperOs3ThemePatcher.sha256(localArchive)
            val installed = original.copy(sha256 = currentSha, size = localArchive.length())
            currentMetadata = mutateNextInstall?.let { mutation -> mutateNextInstall = null; mutation(installed) } ?: installed
            return if (atomicResults.isEmpty()) RootOperation(true) else atomicResults.removeAt(0)
        }
        override fun refreshIconCache() = RootOperation(true)
        override fun restartLauncher() = RootOperation(true)
    }
}
