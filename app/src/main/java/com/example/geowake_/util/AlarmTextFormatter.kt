package com.example.geowake_.util

import android.content.Context
import com.example.geowake_.R
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.AlarmType
import com.geowake.data.entity.ReminderMode
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.SoundMode
import com.geowake.data.entity.TimeMode
import com.geowake.data.entity.TriggerType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Человекочитаемые подписи для списка и редактора будильников. */
object AlarmTextFormatter {

    /** Форматтеры неизменяемы и потокобезопасны — создаём один раз на процесс. */
    private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val dateFormatter: DateTimeFormatter =
        DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.forLanguageTag("ru-RU"))

    fun formatTime(minutesFromMidnight: Int): String {
        val hour = (minutesFromMidnight / 60).coerceIn(0, 23)
        val minute = (minutesFromMidnight % 60).coerceIn(0, 59)
        // Без String.format: он парсит шаблон и создаёт Formatter на каждый вызов.
        return buildString(5) {
            if (hour < 10) append('0')
            append(hour)
            append(':')
            if (minute < 10) append('0')
            append(minute)
        }
    }

    fun formatTime(millis: Long): String =
        Instant.ofEpochMilli(millis)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .format(timeFormatter)

    fun formatDate(millis: Long): String =
        Instant.ofEpochMilli(millis)
            .atZone(ZoneId.systemDefault())
            .format(dateFormatter)

    fun timeLabel(context: Context, alarm: AlarmEntity): String = when {
        alarm.scheduleType == ScheduleType.TIME && alarm.timeMode == TimeMode.RELATIVE -> {
            val at = alarm.triggerAtMillis
            if (at != null) {
                context.getString(R.string.alarm_relative_at, formatDate(at))
            } else {
                context.getString(R.string.alarm_relative_never)
            }
        }

        alarm.scheduleType == ScheduleType.TIME -> {
            val time = alarm.fixedTimeMinutes?.let(::formatTime) ?: "—"
            context.getString(R.string.alarm_time_at, time)
        }

        else -> geoLabel(context, alarm)
    }

    fun geoLabel(context: Context, alarm: AlarmEntity): String {
        val direction = when (alarm.triggerType) {
            TriggerType.ENTER -> context.getString(R.string.alarm_geo_enter)
            TriggerType.EXIT -> context.getString(R.string.alarm_geo_exit)
        }
        return context.getString(R.string.alarm_geo_with_radius, direction, alarm.radius)
    }

    fun daysLabel(context: Context, alarm: AlarmEntity): String {
        val days = alarm.daysOfWeek
        return when {
            days.isEmpty() -> context.getString(R.string.alarm_days_once)
            days.size == 7 -> context.getString(R.string.alarm_days_every_day)
            // Частые случаи проверяем по множеству, не сортируя список.
            days.size == 5 && days.all { it in 1..5 } ->
                context.getString(R.string.alarm_days_weekdays)

            days.size == 2 && days.all { it == 6 || it == 7 } ->
                context.getString(R.string.alarm_days_weekends)

            else -> days.sorted().joinToString(", ") { dayName(it) }
        }
    }

    fun dayName(day: Int): String = when (day) {
        1 -> "Пн"
        2 -> "Вт"
        3 -> "Ср"
        4 -> "Чт"
        5 -> "Пт"
        6 -> "Сб"
        7 -> "Вс"
        else -> "?"
    }

    fun repeatLabel(context: Context, alarm: AlarmEntity): String? {
        if (alarm.reminderMode == ReminderMode.DISTANCE) {
            val meters = alarm.reminderDistanceMeters
            if (meters <= 0) return null
            return context.getString(R.string.alarm_repeats_distance, meters)
        }
        val minutes = alarm.reminderMinutes.filter { it > 0 }.distinct().sortedDescending()
        if (minutes.isEmpty()) return null
        return context.getString(
            R.string.alarm_repeats,
            minutes.joinToString(", ") { it.toString() }
        )
    }

    fun typeLabel(context: Context, alarm: AlarmEntity): String = when (alarm.type) {
        AlarmType.ALARM -> context.getString(R.string.alarm_type_alarm)
        AlarmType.REMINDER -> context.getString(R.string.alarm_type_reminder)
    }

    fun soundLabel(context: Context, mode: SoundMode): String = when (mode) {
        SoundMode.STANDARD -> context.getString(R.string.alarm_sound_standard)
        SoundMode.DRIVER -> context.getString(R.string.alarm_sound_driver)
        SoundMode.GENTLE -> context.getString(R.string.alarm_sound_gentle)
    }

    fun placeLabel(alarm: AlarmEntity): String {
        val address = alarm.addressHint?.takeIf { it.isNotBlank() }
        if (address != null) return address
        if (alarm.lat != 0.0 || alarm.lon != 0.0) {
            // Locale.US — стабильный формат с точкой, независимо от языка системы.
            return String.format(Locale.US, "%.5f, %.5f", alarm.lat, alarm.lon)
        }
        return "Место не выбрано"
    }

    fun nextLabel(context: Context, alarm: AlarmEntity, now: Long = System.currentTimeMillis()): String? {
        if (!alarm.isActive) return context.getString(R.string.alarm_inactive)
        if (alarm.scheduleType != ScheduleType.TIME) return null
        val at = AlarmTimeCalculatorProxy.next(alarm, now) ?: return null
        return context.getString(R.string.alarm_next_at, formatDate(at))
    }

    /** Отдельный объект-прокси, чтобы util не зависел от alarm-пакета в тестах. */
    private object AlarmTimeCalculatorProxy {
        fun next(alarm: AlarmEntity, now: Long): Long? =
            com.example.geowake_.alarm.AlarmTimeCalculator.nextTriggerAt(alarm, now)
    }
}
