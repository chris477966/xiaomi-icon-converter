package com.wikiglobal.iconconverter.hyperos

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThemeApplyCompletionTest {
    @Test fun verifiedApplyRestartsHomeOnce() {
        val root = FakeRoot(true)
        assertTrue(ThemeApplyCompletion.restartAfterSuccess(root, Result.success("verified")))
        org.junit.Assert.assertEquals(1, root.restarts)
        assertFalse(root.refreshCalled)
    }

    @Test fun verifiedRestoreRestartsHomeOnce() {
        val root = FakeRoot(true)
        assertTrue(ThemeApplyCompletion.restartAfterSuccess(root, Result.success(Unit)))
        org.junit.Assert.assertEquals(1, root.restarts)
    }

    @Test fun failedThemeOperationNeverRestartsHome() {
        val root = FakeRoot(true)
        assertFalse(ThemeApplyCompletion.restartAfterSuccess(root, Result.failure<Unit>(Exception())))
        org.junit.Assert.assertEquals(0, root.restarts)
    }

    @Test fun restartFailureDoesNotReinstallOrRollback() {
        val root = FakeRoot(false)
        assertFalse(ThemeApplyCompletion.restartAfterSuccess(root, Result.success(Unit)))
        assertFalse(root.atomicCalled)
    }

    private class FakeRoot(private val refreshSuccess: Boolean) : ThemeRootExecutor {
        var refreshCalled=false;var restarts=0;var atomicCalled=false
        override fun isRootAvailable()=true
        override fun inspect(path:String):ThemeFileMetadata?=null
        override fun copySystemFileTo(source:String,destination:File)=RootOperation(true)
        override fun atomicInstall(localArchive:File,target:String,original:ThemeFileMetadata):RootOperation{atomicCalled=true;return RootOperation(true)}
        override fun refreshIconCache():RootOperation{refreshCalled=true;return RootOperation(refreshSuccess)}
        override fun restartLauncher():RootOperation{restarts++;return RootOperation(refreshSuccess)}
    }
}
