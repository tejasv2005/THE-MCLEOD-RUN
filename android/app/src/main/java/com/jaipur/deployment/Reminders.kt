package com.jaipur.deployment

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.time.LocalDateTime
import java.time.ZoneId

object Reminders {
    const val CHANNEL = "jaipur-reminders"
    const val PREFS = "jaipur-native"
    const val KEY_ENABLED = "notifications"

    private data class Event(
        val id: Int,
        val at: LocalDateTime,
        val title: String,
        val body: String
    )

    private val events = listOf(
        Event(1, LocalDateTime.of(2026, 12, 26, 8, 0), "Exam day", "IGNOU TEE BCOS184, 10:00 at Smt. Sushma Swaraj Govt College, Faridabad."),
        Event(2, LocalDateTime.of(2026, 12, 26, 18, 30), "Train 12958 at 19:55", "NDLS to Jaipur. PNR 2747679333, coach B4, seats 15–16."),
        Event(3, LocalDateTime.of(2026, 12, 27, 10, 0), "Haldi at 11:00", "Lohagarh Fort. Light colours, no heavy jewellery."),
        Event(4, LocalDateTime.of(2026, 12, 27, 18, 30), "Sangeet at 19:30", "Lohagarh Fort. Dancing shoes, phone charged."),
        Event(5, LocalDateTime.of(2026, 12, 28, 13, 30), "Baraat at 15:00", "Lohagarh Fort. Pheras at 18:00."),
        Event(6, LocalDateTime.of(2026, 12, 28, 18, 30), "After party at 19:00", "Lohagarh Fort. Last night in Jaipur."),
        Event(7, LocalDateTime.of(2026, 12, 30, 4, 45), "Train 12985 at 05:45", "Jaipur to Delhi Sarai Rohilla. PNR 2100546421, coach C6, seats 90–89.")
    )

    fun schedule(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        val now = System.currentTimeMillis()
        events.forEach { event ->
            val trigger = event.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            if (trigger <= now) return@forEach
            val pending = pendingIntent(context, event)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            } else {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pending)
            }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, true).apply()
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java)
        events.forEach { alarm.cancel(pendingIntent(context, it)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, false).apply()
    }

    fun rescheduleIfEnabled(context: Context) {
        if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, false)
        ) schedule(context)
    }

    fun notify(context: Context, id: Int, title: String, body: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    private fun pendingIntent(context: Context, event: Event): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            putExtra("id", event.id)
            putExtra("title", event.title)
            putExtra("body", event.body)
        }
        return PendingIntent.getBroadcast(
            context,
            event.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
