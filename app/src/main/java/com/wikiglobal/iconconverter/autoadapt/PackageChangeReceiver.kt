package com.wikiglobal.iconconverter.autoadapt

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class PackageChangeReceiver : BroadcastReceiver() {
    private companion object {
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.data?.scheme != "package") return
        val settings = AutoAdaptSettingsStore(context)
        val generation = settings.generation()
        if (!settings.enabled()) return
        val token = goAsync()
        executor.execute {
            try {
                PackageEventHandler(
                        context.packageName,
                        settings,
                        PendingPackageStore(context),
                        WorkManagerAutoAdaptScheduler(context),
                    )
                    .handle(
                        intent.action,
                        intent.data?.schemeSpecificPart,
                        intent.getBooleanExtra(Intent.EXTRA_REPLACING, false),
                        generation,
                    )
            } finally {
                token.finish()
            }
        }
    }
}
