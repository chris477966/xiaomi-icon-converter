package com.wikiglobal.iconconverter.hyperos

import android.content.Context
import com.wikiglobal.iconconverter.autoadapt.ActiveThemeMode
import com.wikiglobal.iconconverter.autoadapt.ActiveThemeModeStore
import java.io.File
import kotlinx.coroutines.sync.Mutex

/** Serialize staging, installation and state publication across UI and wallpaper tasks. */
internal object ThemeOperations {
    private val mutex = Mutex()
    suspend fun tryRun(operation: suspend () -> Unit): Boolean {
        if (!mutex.tryLock()) return false
        try {
            operation()
            return true
        } finally {
            mutex.unlock()
        }
    }

    fun invalidate(context: Context) {
        ActiveThemeModeStore(context).set(ActiveThemeMode.NONE)
        MaterialInstalledStateStore(context).save(MaterialInstalledState())
    }

    fun manager(context: Context, root: ThemeRootExecutor) = ThemeBackupManager(
        context.filesDir, root, FileThemeSessionStore(File(context.filesDir, "theme-session.txt"))
    ) { invalidate(context) }
}
