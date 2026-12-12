package com.example.geowake_.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.geowake_.R
import com.example.geowake_.ui.alarm.AlarmRingingActivity
import com.example.geowake_.util.AlarmTextFormatter
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType

/** Каналы и уведомления будильников. */
object AlarmNotifier {

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val alarmChannel = NotificationChannel(
            AlarmContract.NOTIFICATION_CHANNEL_ALARM,
            context.getString(R.string.notification_channel_alarm),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_alarm_desc)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
            setBypassDnd(true)
        }

        val preChannel = NotificationChannel(
            AlarmContract.NOTIFICATION_CHANNEL_PRE,
            context.getString(R.string.notification_channel_pre),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_pre_desc)
            lockscreenVisibility = NotificationCompat.VISIBILITY_PUBLIC
            val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            setSound(sound, attrs)
            enableVibration(true)
        }

        val geoChannel = NotificationChannel(
            AlarmContract.NOTIFICATION_CHANNEL_GEOFENCE,
            context.getString(R.string.notification_channel_geo),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_geo_desc)
            setSound(null, null)
        }

        manager.createNotificationChannels(listOf(alarmChannel, preChannel, geoChannel))
    }

    fun ringingNotification(
        context: Context,
        alarm: AlarmEntity,
        offsetMinutes: Int,
        gpsWarning: Boolean = false
    ): android.app.Notification {
        // Текст нужен и в contentText, и в bigText — собираем его один раз.
        val text = ringingText(context, alarm, offsetMinutes, gpsWarning)
        // Один и тот же PendingIntent для тапа и full-screen intent.
        val activityIntent = ringingActivityIntent(context, alarm)
        return NotificationCompat.Builder(context, AlarmContract.NOTIFICATION_CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_notification_alarm)
            .setContentTitle(alarm.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setSound(null)
            .setContentIntent(activityIntent)
            .setFullScreenIntent(activityIntent, true)
            .addAction(
                R.drawable.ic_notification_stop,
                context.getString(R.string.alarm_stop),
                serviceAction(context, AlarmContract.ACTION_STOP, alarm.id)
            )
            .addAction(
                R.drawable.ic_notification_snooze,
                context.getString(R.string.alarm_snooze),
                serviceAction(context, AlarmContract.ACTION_SNOOZE, alarm.id)
            )
            .build()
    }

    fun preAlertNotification(
        context: Context,
        alarm: AlarmEntity,
        offsetMinutes: Int
    ) = NotificationCompat.Builder(context, AlarmContract.NOTIFICATION_CHANNEL_PRE)
        .setSmallIcon(R.drawable.ic_notification_alarm)
        .setContentTitle(context.getString(R.string.alarm_pre_title, offsetMinutes, alarm.title))
        .setContentText(summaryText(context, alarm))
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(ringingActivityIntent(context, alarm))
        .build()

    fun preAlertNotificationByEta(
        context: Context,
        alarm: AlarmEntity,
        etaMinutes: Float,
        thresholdMinutes: Int
    ) = NotificationCompat.Builder(context, AlarmContract.NOTIFICATION_CHANNEL_PRE)
        .setSmallIcon(R.drawable.ic_notification_alarm)
        .setContentTitle(context.getString(R.string.alarm_pre_eta_title, etaMinutes.toInt().coerceAtLeast(1), alarm.title))
        .setContentText(context.getString(R.string.alarm_pre_eta_text, thresholdMinutes, summaryText(context, alarm)))
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(ringingActivityIntent(context, alarm))
        .build()

    fun preAlertNotificationByDistance(
        context: Context,
        alarm: AlarmEntity,
        outsideByMeters: Float,
        thresholdMeters: Int
    ) = NotificationCompat.Builder(context, AlarmContract.NOTIFICATION_CHANNEL_PRE)
        .setSmallIcon(R.drawable.ic_notification_alarm)
        .setContentTitle(context.getString(R.string.alarm_pre_distance_title, outsideByMeters.toInt(), alarm.title))
        .setContentText(context.getString(R.string.alarm_pre_distance_text, thresholdMeters, summaryText(context, alarm)))
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setAutoCancel(true)
        .setContentIntent(ringingActivityIntent(context, alarm))
        .build()

    fun geofenceNotification(context: Context, text: String) =
        NotificationCompat.Builder(context, AlarmContract.NOTIFICATION_CHANNEL_GEOFENCE)
            .setSmallIcon(R.drawable.ic_notification_alarm)
            .setContentTitle(context.getString(R.string.notification_geo_title))
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setSilent(true)
            .build()

    fun show(context: Context, id: Int, notification: android.app.Notification) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // Уведомления запрещены пользователем — звук всё равно отработает.
        }
    }

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java)?.cancel(id)
    }

    fun preNotificationId(alarmId: Long, offsetMinutes: Int): Int =
        AlarmContract.NOTIFICATION_ID_PRE_BASE + ((alarmId * 100 + offsetMinutes) and 0xFFFF).toInt()

    private fun ringingText(
        context: Context,
        alarm: AlarmEntity,
        offsetMinutes: Int,
        gpsWarning: Boolean = false
    ): String {
        if (gpsWarning) return context.getString(R.string.alarm_gps_weak_text)
        if (offsetMinutes > 0) {
            return context.getString(R.string.alarm_pre_title, offsetMinutes, alarm.title)
        }
        val type = AlarmTextFormatter.typeLabel(context, alarm)
        return "$type · ${summaryText(context, alarm)}"
    }

    /** Для геозоны — место, для временного будильника — время. */
    private fun summaryText(context: Context, alarm: AlarmEntity): String =
        if (alarm.scheduleType == ScheduleType.TIME) {
            AlarmTextFormatter.timeLabel(context, alarm)
        } else {
            AlarmTextFormatter.placeLabel(alarm)
        }

    private fun ringingActivityIntent(context: Context, alarm: AlarmEntity): PendingIntent {
        val intent = Intent(context, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmContract.EXTRA_ALARM_ID, alarm.id)
            putExtra(AlarmContract.EXTRA_TITLE, alarm.title)
            putExtra(AlarmContract.EXTRA_TEXT, alarm.description.orEmpty())
            putExtra(AlarmContract.EXTRA_PLACE, summaryText(context, alarm))
        }
        return PendingIntent.getActivity(
            context,
            (alarm.id * 10 + 1).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun serviceAction(context: Context, action: String, alarmId: Long): PendingIntent {
        val intent = Intent(context, AlarmService::class.java).apply {
            this.action = action
            putExtra(AlarmContract.EXTRA_ALARM_ID, alarmId)
        }
        // Стабильные requestCode вместо hashCode(): у разных действий
        // не будет случайных коллизий PendingIntent.
        val actionCode = when (action) {
            AlarmContract.ACTION_STOP -> 1
            AlarmContract.ACTION_SNOOZE -> 2
            else -> 3
        }
        return PendingIntent.getService(
            context,
            (alarmId * 10 + actionCode).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
