package com.example

import android.app.Application
import com.example.notifications.AppNotificationHelper
import com.example.notifications.KhataSmsRetryWorker
import com.example.util.FirestoreReadTelemetry

class AmarDukanApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FirestoreReadTelemetry.init(this)
        AppNotificationHelper.createNotificationChannels(this)
        KhataSmsRetryWorker.scheduleIfPendingFailuresExist(this)
    }
}
