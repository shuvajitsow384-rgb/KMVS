package com.example

import android.app.Application
import com.example.notifications.AppNotificationHelper
import com.example.notifications.KhataSmsRetryWorker

class AmarDukanApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppNotificationHelper.createNotificationChannels(this)
        KhataSmsRetryWorker.scheduleIfPendingFailuresExist(this)
    }
}
