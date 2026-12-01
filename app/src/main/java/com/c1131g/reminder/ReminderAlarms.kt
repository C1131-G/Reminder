package com.c1131g.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object ReminderAlarms {
    private const val channel = "personal-reminders"
    const val actionFire = "com.c1131g.reminder.FIRE"
    const val actionComplete = "com.c1131g.reminder.COMPLETE"
    const val actionSnooze = "com.c1131g.reminder.SNOOZE"
    const val extraId = "reminder-id"
    const val extraOwner = "owner-id"
    const val extraFriendCompletion = "complete-friend-id"

    fun scheduleAll(context: Context, items: List<ReminderItem>) = items.forEach { schedule(context, it) }

    fun schedule(context: Context, item: ReminderItem) {
        cancel(context, item.id)
        val at = item.alertAt() ?: return
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (millis <= System.currentTimeMillis()) return
        val manager = context.getSystemService(AlarmManager::class.java)
        val pending = requireNotNull(alarmIntent(context, item.id, item.ownerId, PendingIntent.FLAG_UPDATE_CURRENT))
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
            }
        } catch (_: SecurityException) {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pending)
        }
    }

    fun cancel(context: Context, id: String) {
        val pending = alarmIntent(context, id, "", PendingIntent.FLAG_NO_CREATE) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pending)
        pending.cancel()
    }

    fun dismiss(context: Context, id: String) {
        NotificationManagerCompat.from(context).cancel(id.hashCode())
    }

    private fun alarmIntent(context: Context, id: String, ownerId: String, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context, id.hashCode(),
            Intent(context, ReminderReceiver::class.java).apply {
                action = actionFire
                data = Uri.parse("reminder://alarm/$id")
                putExtra(extraId, id)
                putExtra(extraOwner, ownerId)
            },
            flag or PendingIntent.FLAG_IMMUTABLE,
        )

    @Suppress("MissingPermission")
    fun notify(context: Context, item: ReminderItem) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, "Reminders", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            context, item.id.hashCode(), Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun actionIntent(action: String, offset: Int) = PendingIntent.getBroadcast(
            context, item.id.hashCode() + offset,
            Intent(context, ReminderReceiver::class.java).apply {
                this.action = action
                data = Uri.parse("reminder://$action/${item.id}")
                putExtra(extraId, item.id)
                putExtra(extraOwner, item.ownerId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        NotificationManagerCompat.from(context).notify(
            item.id.hashCode(),
            NotificationCompat.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(item.displayTitle())
                .setContentText(item.note.ifBlank { "Your reminder is due." })
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .addAction(0, if (item.kind == ReminderKind.FRIEND) "Called · add note" else "Complete",
                    if (item.kind == ReminderKind.FRIEND) PendingIntent.getActivity(
                        context, item.id.hashCode() + 1,
                        Intent(context, MainActivity::class.java).apply {
                            putExtra(extraFriendCompletion, item.id)
                            putExtra(extraOwner, item.ownerId)
                            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ) else requireNotNull(actionIntent(actionComplete, 1)))
                .addAction(0, "Snooze 15 min", requireNotNull(actionIntent(actionSnooze, 2)))
                .build(),
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(ReminderAlarms.actionFire, ReminderAlarms.actionComplete, ReminderAlarms.actionSnooze)) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handle(context, intent)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handle(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderAlarms.actionFire, ReminderAlarms.actionComplete, ReminderAlarms.actionSnooze -> {
                val id = intent.getStringExtra(ReminderAlarms.extraId) ?: return
                val owner = intent.getStringExtra(ReminderAlarms.extraOwner) ?: return
                if (context.getSharedPreferences("reminder-session", Context.MODE_PRIVATE).getString("owner-id", null) != owner) return
                val item = ReminderData.all(context, owner).firstOrNull { it.id == id } ?: return
                if (item.alertAt()?.isAfter(LocalDateTime.now().plusMinutes(1)) != false) return
                when (intent.action) {
                    ReminderAlarms.actionComplete -> ReminderData.complete(context, owner, id)
                    ReminderAlarms.actionSnooze -> ReminderData.snooze(context, owner, id)
                    else -> ReminderAlarms.notify(context, item)
                }
            }
        }
    }
}

class ReminderSystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(
                Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_MY_PACKAGE_REPLACED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            )) return
        val owner = context.getSharedPreferences("reminder-session", Context.MODE_PRIVATE).getString("owner-id", null) ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderAlarms.scheduleAll(context, ReminderData.all(context, owner))
                MediaSuggestionAlarms.schedule(context, owner, ReminderDatabase.get(context).dao().settings(owner))
                ReminderSync.schedule(context)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
