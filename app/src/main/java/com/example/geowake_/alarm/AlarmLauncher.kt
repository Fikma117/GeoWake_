package com.example.geowake_.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.geowake_.ui.alarm.AlarmRingingActivity
import com.example.geowake_.util.AlarmTextFormatter
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.AlarmType
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.SoundMode
import com.geowake.data.entity.TimeMode
import com.geowake.data.entity.TriggerType

/** Запускает экран звонка или резервное уведомление. */
object AlarmLauncher {

    private const val TAG = "AlarmLauncher"

    fun trigger(
        context: Context,
        alarm: AlarmEntity,
        offsetMinutes: Int = 0,
        gpsWarning: Boolean = false
    ) {
        val intent = Intent(context, AlarmService::class.java).apply {
            putExtra(AlarmContract.EXTRA_ALARM_ID, alarm.id)
            putExtra(AlarmContract.EXTRA_OFFSET_MINUTES, offsetMinutes)
            putExtra(AlarmContract.EXTRA_TITLE, alarm.title)
            putExtra(AlarmContract.EXTRA_GPS_WARNING, gpsWarning)
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось запустить foreground-сервис, показываем уведомление", e)
            AlarmNotifier.show(
                context,
                AlarmContract.NOTIFICATION_ID_RINGING,
                AlarmNotifier.ringingNotification(context, alarm, offsetMinutes, gpsWarning)
            )
        }
    }

    /** Резервный объект-заглушка для уведомления до чтения базы. */
    fun placeholder(id: Long, title: String, text: String?, offset: Int): AlarmEntity =
        AlarmEntity(
            id = id,
            title = title,
            description = text,
            type = AlarmType.ALARM,
            scheduleType = ScheduleType.TIME,
            timeMode = TimeMode.EXACT,
            soundMode = SoundMode.STANDARD,
            triggerType = TriggerType.ENTER,
            reminderMinutes = listOf(offset).filter { it > 0 }
        )

    fun openRingingScreen(context: Context, alarm: AlarmEntity, gpsWarning: Boolean = false) {
        val warning = if (gpsWarning) context.getString(com.example.geowake_.R.string.alarm_gps_weak_text) else null
        val intent = Intent(context, AlarmRingingActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(AlarmContract.EXTRA_ALARM_ID, alarm.id)
            putExtra(AlarmContract.EXTRA_TITLE, alarm.title)
            putExtra(AlarmContract.EXTRA_TEXT, alarm.description.orEmpty())
            putExtra(AlarmContract.EXTRA_PLACE, AlarmTextFormatter.placeLabel(alarm))
            putExtra(AlarmContract.EXTRA_GPS_WARNING, gpsWarning)
            if (warning != null) putExtra(AlarmContract.EXTRA_TEXT, warning)
        }
        runCatching { context.startActivity(intent) }
    }

    fun canPostNotifications(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
}
