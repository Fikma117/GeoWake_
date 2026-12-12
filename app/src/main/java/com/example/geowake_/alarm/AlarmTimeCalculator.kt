package com.example.geowake_.alarm

import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.TimeMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Расчёт следующего срабатывания временного будильника.
 * Геозоны планируются не AlarmManager'ом, а [GeofenceService].
 */
object AlarmTimeCalculator {

    fun nextTriggerAt(alarm: AlarmEntity, now: Long = System.currentTimeMillis()): Long? {
        if (!alarm.isActive || alarm.scheduleType != ScheduleType.TIME) return null

        if (alarm.timeMode == TimeMode.RELATIVE) {
            val at = alarm.triggerAtMillis ?: return null
            return at.takeIf { it > now }
        }

        val minutes = alarm.fixedTimeMinutes ?: return null
        val zone = ZoneId.systemDefault()
        val nowDateTime = Instant.ofEpochMilli(now).atZone(zone)
        val days = alarm.daysOfWeek.toSet()
        val hour = (minutes / 60).coerceIn(0, 23)
        val minute = (minutes % 60).coerceIn(0, 59)

        val maxOffset = if (days.isEmpty()) 1 else 7
        for (dayOffset in 0..maxOffset) {
            val date = nowDateTime.toLocalDate().plusDays(dayOffset.toLong())
            if (days.isNotEmpty() && date.dayOfWeek.value !in days) continue

            val candidate = date
                .atTime(LocalTime.of(hour, minute))
                .atZone(zone)
                .toInstant()
                .toEpochMilli()

            // Строго больше now. Буфер в 1 секунду приводил к тому, что
            // будильник, сохранённый в 07:59:59 на 08:00, переносился на сутки.
            if (candidate > now) return candidate
        }
        return null
    }

    /** Однократный будильник (после срабатывания выключается сам). */
    fun isOneTime(alarm: AlarmEntity): Boolean =
        alarm.scheduleType == ScheduleType.TIME &&
            (alarm.timeMode == TimeMode.RELATIVE || alarm.daysOfWeek.isEmpty())

    /**
     * Просроченный relative-будильник: его абсолютное время уже прошло,
     * поэтому [nextTriggerAt] вернёт null и будильник никогда не сработает.
     * Нужен после перезагрузки, чтобы не оставлять такую запись активной.
     */
    fun isExpiredRelative(alarm: AlarmEntity, now: Long = System.currentTimeMillis()): Boolean {
        if (alarm.scheduleType != ScheduleType.TIME) return false
        if (alarm.timeMode != TimeMode.RELATIVE) return false
        val at = alarm.triggerAtMillis ?: return false
        return at <= now
    }

    /** Попадает ли текущий момент в разрешённые дни недели. */
    fun isDayAllowed(alarm: AlarmEntity, now: Long = System.currentTimeMillis()): Boolean {
        if (alarm.daysOfWeek.isEmpty()) return true
        val date: LocalDate = Instant.ofEpochMilli(now)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        return date.dayOfWeek.value in alarm.daysOfWeek
    }

    /** Окно активности геозоны; поддерживает окно через полночь. */
    fun isInTimeWindow(alarm: AlarmEntity, now: Long = System.currentTimeMillis()): Boolean {
        val start = alarm.timeWindowStart ?: return true
        val end = alarm.timeWindowEnd ?: return true
        if (start == end) return true

        val time = Instant.ofEpochMilli(now)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
        val currentMinutes = time.hour * 60 + time.minute

        return if (start < end) {
            currentMinutes in start..end
        } else {
            currentMinutes >= start || currentMinutes <= end
        }
    }
}
