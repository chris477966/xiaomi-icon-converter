package com.wikiglobal.iconconverter.autoadapt

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class PackageChangeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.data?.scheme != "package") return
        val pkg = intent.data?.schemeSpecificPart ?: return
        if (intent.action != Intent.ACTION_PACKAGE_ADDED && intent.action != Intent.ACTION_PACKAGE_REPLACED) return
        val token = goAsync()
        PackageMonitor.event(context.applicationContext, pkg,
            intent.action == Intent.ACTION_PACKAGE_REPLACED || intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
        ) { token.finish() }
    }
}
