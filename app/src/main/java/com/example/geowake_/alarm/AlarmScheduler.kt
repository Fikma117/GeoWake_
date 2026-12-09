package com.example.geowake_.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.geowake_.ui.alarm.AlarmRingingActivity
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType
import com.geowake.data.repository.AlarmRepository

/**
 * Планирует временные будильники и их предупреждения через AlarmManager.
 * Геозоны обслуживает [GeofenceService].
 */
class AlarmScheduler(
    private val context: Context,
    private val repository: AlarmRepository
) {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    suspend fun rescheduleAll() {
        val alarms = repository.getAllOnce()
        // Активные отменяет сам schedule(), поэтому здесь только выключенные:
        // вдвое меньше операций с PendingIntent при каждом сохранении.
        alarms.filter { !it.isActive }.forEach { cancel(it) }
        alarms.filter { it.isActive }.forEach { schedule(it) }

        val hasGeo = alarms.any { it.isActive && it.scheduleType == ScheduleType.GEO }
        GeofenceService.sync(context, hasGeo)
    }

    /**
     * Лёгкая синхронизация геозон: нужна при включении/выключении будильника,
     * когда менять время остальных будильников в AlarmManager не требуется.
     */
    suspend fun syncGeofences() {
        val hasGeo = repository.getActiveOnce().any { it.scheduleType == ScheduleType.GEO }
        GeofenceService.sync(context, hasGeo)
    }

    fun schedule(alarm: AlarmEntity) {
        if (!alarm.isActive) return
        cancel(alarm)
        if (alarm.scheduleType != ScheduleType.TIME) return

        val now = System.currentTimeMillis()
        val triggerAt = AlarmTimeCalculator.nextTriggerAt(alarm, now) ?: return

        scheduleAt(alarm, triggerAt, offsetMinutes = 0, isMain = true)

        alarm.reminderMinutes
            .asSequence()
            .filter { it > 0 }
            .distinct()
            .forEach { offset ->
                val preAt = triggerAt - offset * 60_000L
                if (preAt > now + 10_000L) {
                    scheduleAt(alarm, preAt, offsetMinutes = offset, isMain = false)
                }
            }
    }

    fun cancel(alarm: AlarmEntity) {
        val offsets = mutableSetOf(0, SNOOZE_OFFSET)
        offsets.addAll(alarm.reminderMinutes.filter { it > 0 })
        offsets.addAll(DEFAULT_OFFSETS)

        offsets.forEach { offset ->
            alarmManager?.cancel(triggerPendingIntent(alarm.id, offset, isSnooze = offset == SNOOZE_OFFSET))
        }
    }

    fun snooze(alarm: AlarmEntity) {
        val minutes = alarm.snoozeMinutes.coerceIn(1, 60)
        val at = System.currentTimeMillis() + minutes * 60_000L
        scheduleAt(alarm, at, SNOOZE_OFFSET, isMain = false, isSnooze = true)
    }

    fun canScheduleExactAlarms(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager?.canScheduleExactAlarms() == true
        } else {
            true
        }

    private fun scheduleAt(
        alarm: AlarmEntity,
        at: Long,
        offsetMinutes: Int,
        isMain: Boolean,
        isSnooze: Boolean = false
    ) {
        val manager = alarmManager ?: return
        val pendingIntent = triggerPendingIntent(alarm.id, offsetMinutes, isSnooze)

        try {
            if (isMain && canScheduleExactAlarms()) {
                val showIntent = ringingScreenIntent(alarm.id)
                manager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(at, showIntent),
                    pendingIntent
                )
            } else if (canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
            }
        } catch (e: SecurityException) {
            // Пользователь запретил точные будильники — используем неточное время.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent)
        }
    }

    private fun triggerPendingIntent(
        alarmId: Long,
        offsetMinutes: Int,
        isSnooze: Boolean
    ): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmContract.ACTION_TRIGGER
            putExtra(AlarmContract.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmContract.EXTRA_OFFSET_MINUTES, offsetMinutes)
            putExtra(AlarmContract.EXTRA_SNOOZE, isSnooze)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode(alarmId, offsetMinutes, isSnooze),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ringingScreenIntent(alarmId: Long): PendingIntent {
        val intent = Intent(context, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmContract.EXTRA_ALARM_ID, alarmId)
        }
        return PendingIntent.getActivity(
            context,
            (alarmId * 10 + 2).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCode(alarmId: Long, offsetMinutes: Int, isSnooze: Boolean): Int {
        val salt = if (isSnooze) 1 else 0
        return ((alarmId * 1000L + offsetMinutes * 2L + salt) and 0x7FFFFFFF).toInt()
    }

    companion object {
        const val SNOOZE_OFFSET = 999

        private val DEFAULT_OFFSETS = listOf(1, 2, 3, 5, 10, 15, 20, 30, 45, 60, 90, 120)
    }
}
