package com.wikiglobal.iconconverter.hyperos

/** Only for explicit foreground operations. A launcher failure must not undo a verified install. */
object ThemeApplyCompletion {
    fun restartAfterSuccess(root: ThemeRootExecutor, result: Result<*>): Boolean {
        if (result.isFailure) return false
        return try {
            root.restartLauncher().success
        } catch (_: Exception) {
            false
        }
    }
}
