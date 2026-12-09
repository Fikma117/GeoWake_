package com.geowake.data.db

import androidx.room.TypeConverter
import com.geowake.data.entity.AlarmType
import com.geowake.data.entity.AutoAction
import com.geowake.data.entity.ReminderMode
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.SoundMode
import com.geowake.data.entity.TimeMode
import com.geowake.data.entity.TriggerEventType
import com.geowake.data.entity.TriggerType

/**
 * Преобразования типов для Room.
 * Списки хранятся строкой "1,2,3", перечисления — именем константы.
 */
class Converters {

    @TypeConverter
    fun fromIntList(value: List<Int>?): String =
        value?.joinToString(SEPARATOR).orEmpty()

    @TypeConverter
    fun toIntList(value: String?): List<Int> =
        value
            ?.takeIf { it.isNotBlank() }
            ?.split(SEPARATOR)
            ?.mapNotNull { it.toIntOrNull() }
            ?: emptyList()

    @TypeConverter
    fun fromTriggerType(value: TriggerType): String = value.name

    @TypeConverter
    fun toTriggerType(value: String): TriggerType = TriggerType.valueOf(value)

    @TypeConverter
    fun fromAlarmType(value: AlarmType): String = value.name

    @TypeConverter
    fun toAlarmType(value: String): AlarmType = AlarmType.valueOf(value)

    @TypeConverter
    fun fromSoundMode(value: SoundMode): String = value.name

    @TypeConverter
    fun toSoundMode(value: String): SoundMode = SoundMode.valueOf(value)

    @TypeConverter
    fun fromAutoAction(value: AutoAction): String = value.name

    @TypeConverter
    fun toAutoAction(value: String): AutoAction = AutoAction.valueOf(value)

    @TypeConverter
    fun fromTriggerEventType(value: TriggerEventType): String = value.name

    @TypeConverter
    fun toTriggerEventType(value: String): TriggerEventType = TriggerEventType.valueOf(value)

    @TypeConverter
    fun fromScheduleType(value: ScheduleType): String = value.name

    @TypeConverter
    fun toScheduleType(value: String): ScheduleType = ScheduleType.valueOf(value)

    @TypeConverter
    fun fromTimeMode(value: TimeMode): String = value.name

    @TypeConverter
    fun toTimeMode(value: String): TimeMode = TimeMode.valueOf(value)

    @TypeConverter
    fun fromReminderMode(value: ReminderMode): String = value.name

    @TypeConverter
    fun toReminderMode(value: String): ReminderMode = ReminderMode.valueOf(value)

    private companion object {
        const val SEPARATOR = ","
    }
}
