package com.moneylens.app

import android.app.Application
import com.moneylens.app.ingest.Notifier
import com.moneylens.app.ingest.Sync
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MoneyLensApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannel(this)
        // Periodic safety net for anything the real-time receiver missed (Doze, OEM restrictions).
        Sync.schedulePeriodic(this)
    }
}
