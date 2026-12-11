package com.geowake.data.template

import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.AlarmType
import com.geowake.data.entity.AutoAction
import com.geowake.data.entity.ReminderMode
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.SoundMode
import com.geowake.data.entity.TimeMode
import com.geowake.data.entity.TriggerType
import org.json.JSONArray
import org.json.JSONObject

/**
 * Превращает будильник в строку и обратно — для таблицы шаблонов.
 * Старые шаблоны без новых полей читаются с безопасными значениями по умолчанию.
 */
object AlarmTemplateMapper {

    fun toJson(alarm: AlarmEntity): String = JSONObject().apply {
        put("title", alarm.title)
        put("description", alarm.description ?: JSONObject.NULL)
        put("lat", alarm.lat)
        put("lon", alarm.lon)
        put("radius", alarm.radius)
        put("addressHint", alarm.addressHint ?: JSONObject.NULL)
        put("triggerType", alarm.triggerType.name)
        put("type", alarm.type.name)
        put("soundMode", alarm.soundMode.name)
        put("soundUri", alarm.soundUri ?: JSONObject.NULL)
        put("isVibrate", alarm.isVibrate)
        put("isQuestEnabled", alarm.isQuestEnabled)
        put("reminderMode", alarm.reminderMode.name)
        put("reminderMinutes", JSONArray(alarm.reminderMinutes))
        put("reminderDistanceMeters", alarm.reminderDistanceMeters)
        put("daysOfWeek", JSONArray(alarm.daysOfWeek))
        put("timeWindowStart", alarm.timeWindowStart ?: JSONObject.NULL)
        put("timeWindowEnd", alarm.timeWindowEnd ?: JSONObject.NULL)
        put("scheduleType", alarm.scheduleType.name)
        put("timeMode", alarm.timeMode.name)
        put("fixedTimeMinutes", alarm.fixedTimeMinutes ?: JSONObject.NULL)
        put("relativeMinutes", alarm.relativeMinutes ?: JSONObject.NULL)
        put("triggerAtMillis", alarm.triggerAtMillis ?: JSONObject.NULL)
        put("snoozeMinutes", alarm.snoozeMinutes)
        put("deleteAfterTrigger", alarm.deleteAfterTrigger)
        put("createdAt", alarm.createdAt)
        put("isActive", alarm.isActive)
        put("isChildMode", alarm.isChildMode)
        put("parentPhone", alarm.parentPhone ?: JSONObject.NULL)
        put("autoAction", alarm.autoAction.name)
    }.toString()

    fun fromJson(json: String?): AlarmEntity? {
        if (json.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(json)
            AlarmEntity(
                title = obj.optString("title", "Без названия").ifBlank { "Без названия" },
                description = obj.nullableString("description"),
                lat = obj.optDouble("lat", 0.0),
                lon = obj.optDouble("lon", 0.0),
                radius = obj.optInt("radius", 500).coerceIn(50, 5000),
                addressHint = obj.nullableString("addressHint"),
                triggerType = obj.enumValue("triggerType", TriggerType.ENTER),
                type = obj.enumValue("type", AlarmType.ALARM),
                soundMode = obj.enumValue("soundMode", SoundMode.STANDARD),
                soundUri = obj.nullableString("soundUri"),
                isVibrate = obj.optBoolean("isVibrate", true),
                isQuestEnabled = obj.optBoolean("isQuestEnabled", false),
                reminderMode = obj.enumValue("reminderMode", ReminderMode.TIME),
                reminderMinutes = obj.intList("reminderMinutes"),
                reminderDistanceMeters = obj.optInt("reminderDistanceMeters", 500)
                    .coerceIn(100, 10000),
                // Пустой массив — это осознанное «однократно», а не отсутствие
                // поля в старом шаблоне. Поэтому подставляем все дни только
                // когда поля действительно нет.
                daysOfWeek = if (obj.has("daysOfWeek") && !obj.isNull("daysOfWeek")) {
                    obj.intList("daysOfWeek")
                } else {
                    listOf(1, 2, 3, 4, 5, 6, 7)
                },
                timeWindowStart = obj.nullableInt("timeWindowStart"),
                timeWindowEnd = obj.nullableInt("timeWindowEnd"),
                scheduleType = obj.enumValue("scheduleType", ScheduleType.GEO),
                timeMode = obj.enumValue("timeMode", TimeMode.EXACT),
                fixedTimeMinutes = obj.nullableInt("fixedTimeMinutes"),
                relativeMinutes = obj.nullableInt("relativeMinutes"),
                triggerAtMillis = obj.nullableLong("triggerAtMillis"),
                snoozeMinutes = obj.optInt("snoozeMinutes", 5).coerceIn(1, 60),
                deleteAfterTrigger = obj.optBoolean("deleteAfterTrigger", false),
                createdAt = System.currentTimeMillis(),
                isActive = true,
                isChildMode = obj.optBoolean("isChildMode", false),
                parentPhone = obj.nullableString("parentPhone"),
                autoAction = obj.enumValue("autoAction", AutoAction.NONE)
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun JSONObject.nullableString(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONObject.nullableInt(key: String): Int? =
        if (isNull(key)) null else optInt(key)

    private fun JSONObject.nullableLong(key: String): Long? =
        if (isNull(key)) null else optLong(key)

    private fun JSONObject.intList(key: String): List<Int> {
        if (isNull(key)) return emptyList()
        val array = optJSONArray(key) ?: return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            array.optInt(index).takeIf { it > 0 }
        }
    }

    private inline fun <reified T : Enum<T>> JSONObject.enumValue(key: String, fallback: T): T {
        val raw = optString(key)
        return enumValues<T>().firstOrNull { it.name == raw } ?: fallback
    }
}
