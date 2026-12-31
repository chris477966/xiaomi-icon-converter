package com.wikiglobal.iconconverter.autoadapt

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Process
import android.os.UserHandle
import java.util.concurrent.Executors

internal data class PackageStamp(val first: Long, val update: Long) {
    fun encode() = "$first:$update"
    fun changeSince(previous: String?, replacing: Boolean?): AutoAdaptEventType? = when {
        previous == encode() -> null
        replacing == true -> AutoAdaptEventType.REPLACED
        previous == null || previous.substringBefore(':') != first.toString() -> AutoAdaptEventType.NEW_INSTALL
        else -> AutoAdaptEventType.REPLACED
    }
}

/** Same-user events only. No polling, services, root or system changes. */
internal object PackageMonitor {
    private val executor = Executors.newSingleThreadExecutor()
    private const val FILE = "auto-adapt-launchers"
    private const val GENERATION = "#generation"

    fun register(context: Context) {
        val launcher = context.getSystemService(LauncherApps::class.java) ?: return
        try {
            launcher.registerCallback(object : LauncherApps.Callback() {
                override fun onPackageAdded(pkg: String, user: UserHandle) {
                    if (user == Process.myUserHandle()) event(context, pkg, false)
                }
                override fun onPackageChanged(pkg: String, user: UserHandle) {
                    // Also fires for changes unrelated to updates. Compare timestamps first.
                    if (user == Process.myUserHandle()) event(context, pkg, null)
                }
                override fun onPackageRemoved(pkg: String, user: UserHandle) {
                    if (user == Process.myUserHandle()) executor.execute {
                        context.getSharedPreferences(FILE, 0).edit().remove(pkg).apply()
                    }
                }
                override fun onPackagesAvailable(names: Array<String>, user: UserHandle, replacing: Boolean) = Unit
                override fun onPackagesUnavailable(names: Array<String>, user: UserHandle, replacing: Boolean) = Unit
            })
        } catch (_: SecurityException) {
            // Some OEM builds restrict callbacks. Keep foreground reconciliation and broadcasts.
        }
    }

    fun settingsChanged(context: Context, enabled: Boolean) {
        if (enabled) reconcile(context)
        else synchronized(queueLock) { context.getSharedPreferences(FILE, 0).edit().clear().apply() }
    }

    fun event(context: Context, pkg: String, replacing: Boolean?, finish: () -> Unit = {}) {
        val settings = AutoAdaptSettingsStore(context)
        val generation = settings.generation()
        if (!settings.enabled() || pkg == context.packageName) return finish()
        executor.execute {
            try {
                val stamp = stamp(context, pkg) ?: return@execute
                synchronized(queueLock) {
                    if (generation != settings.generation() || !settings.enabled()) return@synchronized
                    val prefs = context.getSharedPreferences(FILE, 0)
                    val previous = prefs.getString(pkg, null)
                    if (replacing == null && previous == null &&
                        (prefs.getLong(GENERATION,-1) != generation ||
                        context.packageManager.getLaunchIntentForPackage(pkg) == null)) return@synchronized
                    val change = stamp.changeSince(previous, replacing) ?: return@synchronized
                    dispatch(context, pkg, change, generation)
                    prefs.edit().putString(pkg, stamp.encode()).apply()
                }
            } finally { finish() }
        }
    }

    @Suppress("DEPRECATION")
    private fun stamp(context: Context, pkg: String): PackageStamp? = try {
        val info = context.packageManager.getPackageInfo(pkg, 0)
        PackageStamp(info.firstInstallTime, info.lastUpdateTime)
    } catch (_: PackageManager.NameNotFoundException) { null }

    @Suppress("DEPRECATION")
    fun reconcile(context: Context) {
        val settings = AutoAdaptSettingsStore(context)
        val generation = settings.generation()
        if (!settings.enabled()) return
        executor.execute {
            val prefs = context.getSharedPreferences(FILE, 0)
            val initialized = prefs.getLong(GENERATION, -1) == generation
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val names = context.packageManager.queryIntentActivities(intent, 0)
                .map { it.activityInfo.packageName }.toSet() - context.packageName
            val stamps = names.mapNotNull { name -> stamp(context, name)?.let { name to it } }
            synchronized(queueLock) {
                if (!settings.enabled() || settings.generation() != generation) return@synchronized
                val edit = prefs.edit().putLong(GENERATION, generation)
                val pending = PendingPackageStore(context)
                var changed = false
                for ((pkg, current) in stamps) {
                    val previous = prefs.getString(pkg, null)
                    if (initialized) current.changeSince(previous, null)?.let {
                        pending.record(pkg, it)
                        changed = true
                    }
                    edit.putString(pkg, current.encode())
                }
                if (changed) WorkManagerAutoAdaptScheduler(context).enqueue()
                edit.apply()
            }
        }
    }

    private fun dispatch(context: Context, pkg: String, change: AutoAdaptEventType, generation: Long) {
        PackageEventHandler(context.packageName, AutoAdaptSettingsStore(context),
            PendingPackageStore(context), WorkManagerAutoAdaptScheduler(context)
        ).handle(Intent.ACTION_PACKAGE_ADDED, pkg, change == AutoAdaptEventType.REPLACED, generation)
    }
}
