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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

fun nextSuggestionTime(now: LocalDateTime, settings: SuggestionSettingsEntity?): LocalDateTime {
    var date = now.toLocalDate()
    repeat(2) {
        val at = MediaData.scheduledTime(settings, date)
        if (at.isAfter(now)) return at
        date = date.plusDays(1)
    }
    error("Could not find the next suggestion time")
}

object MediaSuggestionAlarms {
    private const val channel = "watch-suggestions"
    const val actionFire = "com.c1131g.reminder.SUGGEST_WATCH"
    const val extraOwner = "owner-id"
    const val extraDate = "date"
    const val extraOpenWatch = "open-watch"
    private const val requestCode = 824103
    private const val notificationId = 824104

    private fun alarmIntent(context: Context, ownerId: String, date: LocalDate, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, requestCode,
            Intent(context, MediaSuggestionReceiver::class.java).apply {
                action = actionFire
                data = Uri.parse("reminder://watch-suggestion")
                putExtra(extraOwner, ownerId)
                putExtra(extraDate, date.toString())
            }, flag or PendingIntent.FLAG_IMMUTABLE)

    private fun cancelAlarm(context: Context) {
        val pending = alarmIntent(context, "", LocalDate.now(), PendingIntent.FLAG_NO_CREATE) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pending)
        pending.cancel()
    }

    fun cancel(context: Context) {
        cancelAlarm(context)
        NotificationManagerCompat.from(context).cancel(notificationId)
    }

    fun schedule(context: Context, ownerId: String, settings: SuggestionSettingsEntity?) {
        cancelAlarm(context)
        val at = nextSuggestionTime(LocalDateTime.now(), settings)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pending = requireNotNull(alarmIntent(context, ownerId, at.toLocalDate(), PendingIntent.FLAG_UPDATE_CURRENT))
        val manager = context.getSystemService(AlarmManager::class.java)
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

    @Suppress("MissingPermission")
    fun notify(context: Context, item: MediaEntity) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channel, "Watch suggestions", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(context, requestCode,
            Intent(context, MainActivity::class.java).apply {
                putExtra(extraOpenWatch, true)
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = if (item.mediaType == "MOVIE") "Today's movie" else "Today's series"
        NotificationManagerCompat.from(context).notify(notificationId,
            NotificationCompat.Builder(context, channel)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title)
                .setContentText(item.title)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build())
    }
}

class MediaSuggestionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != MediaSuggestionAlarms.actionFire) return
        val owner = intent.getStringExtra(MediaSuggestionAlarms.extraOwner) ?: return
        val scheduledDate = intent.getStringExtra(MediaSuggestionAlarms.extraDate)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        if (context.getSharedPreferences("reminder-session", Context.MODE_PRIVATE).getString("owner-id", null) != owner) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (scheduledDate == LocalDate.now()) {
                    MediaData.suggestToday(context, owner, scheduledDate)?.let { MediaSuggestionAlarms.notify(context, it) }
                }
                MediaSuggestionAlarms.schedule(context, owner, ReminderDatabase.get(context).dao().settings(owner))
            } finally {
                pending.finish()
            }
        }
    }
}
