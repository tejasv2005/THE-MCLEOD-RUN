package com.jaipur.deployment

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.notify(
            context,
            intent.getIntExtra("id", 100),
            intent.getStringExtra("title") ?: "Jaipur Deployment",
            intent.getStringExtra("body") ?: ""
        )
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Reminders.rescheduleIfEnabled(context)
        }
    }
}
