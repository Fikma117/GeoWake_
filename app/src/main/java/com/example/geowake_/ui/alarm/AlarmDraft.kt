package com.example.geowake_.ui.alarm

import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.AlarmType
import com.geowake.data.entity.ReminderMode
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.SoundMode
import com.geowake.data.entity.TimeMode
import com.geowake.data.entity.TriggerType

/** Черновик будильника для экрана редактирования. */
data class AlarmDraft(
    val id: Long = 0L,
    val title: String = "",
    val description: String = "",
    val scheduleType: ScheduleType = ScheduleType.GEO,
    val lat: Double = DEFAULT_LAT,
    val lon: Double = DEFAULT_LON,
    val hasPlace: Boolean = false,
    val radius: Int = 500,
    val addressHint: String = "",
    val triggerType: TriggerType = TriggerType.ENTER,
    val timeMode: TimeMode = TimeMode.EXACT,
    val fixedHour: Int = 8,
    val fixedMinute: Int = 0,
    val relativeMinutes: Int = 30,
    val days: Set<Int> = ALL_DAYS,
    val type: AlarmType = AlarmType.ALARM,
    val soundMode: SoundMode = SoundMode.STANDARD,
    val soundUri: String? = null,
    val isVibrate: Boolean = true,
    val reminderMode: ReminderMode = ReminderMode.TIME,
    val reminderMinutes: Set<Int> = setOf(5),
    val reminderDistanceMeters: Int = 500,
    val snoozeMinutes: Int = 5,
    val deleteAfterTrigger: Boolean = false,
    val windowStart: Int? = null,
    val windowEnd: Int? = null,
    val isActive: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
) {

    fun toEntity(now: Long = System.currentTimeMillis()): AlarmEntity {
        val isTime = scheduleType == ScheduleType.TIME
        val fixed = if (isTime && timeMode == TimeMode.EXACT) {
            (fixedHour.coerceIn(0, 23) * 60 + fixedMinute.coerceIn(0, 59))
        } else {
            null
        }
        val relative = if (isTime && timeMode == TimeMode.RELATIVE) {
            relativeMinutes.coerceIn(1, 24 * 60)
        } else {
            null
        }
        val triggerAt = relative?.let { now + it * 60_000L }

        var dayList = days.sorted()
        if (scheduleType == ScheduleType.GEO && dayList.isEmpty()) {
            dayList = ALL_DAYS.toList()
        }
        if (isTime && timeMode == TimeMode.RELATIVE) {
            dayList = emptyList()
        }

        return AlarmEntity(
            id = id,
            title = title.trim().ifBlank { "Будильник" },
            description = description.trim().takeIf { it.isNotBlank() },
            lat = if (hasPlace) lat else 0.0,
            lon = if (hasPlace) lon else 0.0,
            radius = radius.coerceIn(50, 5000),
            addressHint = addressHint.trim().takeIf { it.isNotBlank() },
            triggerType = triggerType,
            type = type,
            soundMode = soundMode,
            soundUri = soundUri,
            isVibrate = isVibrate,
            isQuestEnabled = type == AlarmType.ALARM && reminderMinutes.isNotEmpty(),
            reminderMode = reminderMode,
            reminderMinutes = reminderMinutes.filter { it > 0 }.sortedDescending(),
            reminderDistanceMeters = reminderDistanceMeters.coerceIn(100, 10000),
            daysOfWeek = dayList,
            timeWindowStart = windowStart,
            timeWindowEnd = windowEnd,
            scheduleType = scheduleType,
            timeMode = timeMode,
            fixedTimeMinutes = fixed,
            relativeMinutes = relative,
            triggerAtMillis = triggerAt,
            snoozeMinutes = snoozeMinutes.coerceIn(1, 60),
            deleteAfterTrigger = deleteAfterTrigger,
            createdAt = if (createdAt > 0) createdAt else now,
            isActive = isActive
        )
    }

    companion object {
        const val DEFAULT_LAT = 55.7558
        const val DEFAULT_LON = 37.6173
        val ALL_DAYS = setOf(1, 2, 3, 4, 5, 6, 7)

        fun fromEntity(entity: AlarmEntity): AlarmDraft {
            val fixed = entity.fixedTimeMinutes ?: (8 * 60)
            val hasPlace = entity.lat != 0.0 || entity.lon != 0.0
            return AlarmDraft(
                id = entity.id,
                title = entity.title,
                description = entity.description.orEmpty(),
                scheduleType = entity.scheduleType,
                lat = if (hasPlace) entity.lat else DEFAULT_LAT,
                lon = if (hasPlace) entity.lon else DEFAULT_LON,
                hasPlace = hasPlace,
                radius = entity.radius.coerceIn(50, 5000),
                addressHint = entity.addressHint.orEmpty(),
                triggerType = entity.triggerType,
                timeMode = entity.timeMode,
                fixedHour = (fixed / 60).coerceIn(0, 23),
                fixedMinute = (fixed % 60).coerceIn(0, 59),
                relativeMinutes = entity.relativeMinutes ?: 30,
                days = entity.daysOfWeek.toSet(),
                type = entity.type,
                soundMode = entity.soundMode,
                soundUri = entity.soundUri,
                isVibrate = entity.isVibrate,
                reminderMode = entity.reminderMode,
                reminderMinutes = entity.reminderMinutes.filter { it > 0 }.toSet(),
                reminderDistanceMeters = entity.reminderDistanceMeters.coerceIn(100, 10000),
                snoozeMinutes = entity.snoozeMinutes,
                deleteAfterTrigger = entity.deleteAfterTrigger,
                windowStart = entity.timeWindowStart,
                windowEnd = entity.timeWindowEnd,
                isActive = entity.isActive,
                createdAt = if (entity.createdAt > 0) entity.createdAt else System.currentTimeMillis()
            )
        }
    }
}
