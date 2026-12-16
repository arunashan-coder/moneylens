package com.moneylens.app

import android.app.Application
import com.moneylens.app.ingest.Notifier
import com.moneylens.app.ingest.Sync
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MoneyLensApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.moneylens.app.security.Keys.appContext = this
        // The app starts locked in every new process; it also relocks when the screen turns off.
        com.moneylens.app.security.AppLock.registerScreenOffWatcher(this)
        Notifier.ensureChannel(this)
        // Periodic safety net for anything the real-time receiver missed (Doze, OEM restrictions).
        Sync.schedulePeriodic(this)
    }
}
