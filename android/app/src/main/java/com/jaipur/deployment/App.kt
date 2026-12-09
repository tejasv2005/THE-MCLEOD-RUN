package com.jaipur.deployment

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                Reminders.CHANNEL,
                "Deployment reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Exam, trains and wedding events."
                enableVibration(true)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}
