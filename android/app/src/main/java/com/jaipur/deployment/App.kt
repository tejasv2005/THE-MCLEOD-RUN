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
            val downloads = NotificationChannel(
                "jaipur-downloads",
                "Briefing downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progress while videos are saved to the phone."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            getSystemService(NotificationManager::class.java).createNotificationChannel(downloads)
        }
    }
}
