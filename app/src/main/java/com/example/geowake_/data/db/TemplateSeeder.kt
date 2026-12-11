package com.geowake.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import com.geowake.data.entity.AlarmType
import com.geowake.data.entity.AutoAction
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.SoundMode
import com.geowake.data.entity.TimeMode
import com.geowake.data.entity.TriggerType
import org.json.JSONArray
import org.json.JSONObject

/**
 * Три предустановленных шаблона, которые создаются вместе с базой.
 * dataJson — снимок полей AlarmEntity без id.
 */
internal object TemplateSeeder {

    private const val INSERT_SQL = "INSERT INTO templates (name, dataJson) VALUES (?, ?)"

    private val ALL_DAYS = listOf(1, 2, 3, 4, 5, 6, 7)
    private val WORK_DAYS = listOf(1, 2, 3, 4, 5)

    fun seed(db: SupportSQLiteDatabase) {
        insert(
            db = db,
            name = "Проспать остановку",
            dataJson = alarmJson(
                title = "Проспать остановку",
                description = "Разбудить за 5 минут до нужной остановки",
                radius = 500,
                triggerType = TriggerType.ENTER,
                type = AlarmType.ALARM,
                soundMode = SoundMode.STANDARD,
                isVibrate = true,
                isQuestEnabled = true,
                reminderMinutes = listOf(10, 5, 2),
                daysOfWeek = ALL_DAYS,
                autoAction = AutoAction.NONE
            )
        )

        insert(
            db = db,
            name = "Выйти из дома",
            dataJson = alarmJson(
                title = "Выйти из дома",
                description = "Напомнить взять ключи и закрыть дверь",
                radius = 150,
                triggerType = TriggerType.EXIT,
                type = AlarmType.ALARM,
                soundMode = SoundMode.STANDARD,
                isVibrate = true,
                isQuestEnabled = false,
                reminderMinutes = listOf(5, 1),
                daysOfWeek = ALL_DAYS,
                autoAction = AutoAction.NONE
            )
        )

        insert(
            db = db,
            name = "Тихое напоминание у работы",
            dataJson = alarmJson(
                title = "Тихое напоминание у работы",
                description = "Мягко напомнить о задачах при приходе в офис",
                radius = 300,
                triggerType = TriggerType.ENTER,
                type = AlarmType.REMINDER,
                soundMode = SoundMode.GENTLE,
                isVibrate = false,
                isQuestEnabled = false,
                reminderMinutes = listOf(5),
                daysOfWeek = WORK_DAYS,
                timeWindowStart = 9 * 60,
                timeWindowEnd = 18 * 60,
                autoAction = AutoAction.SILENT_ON_ENTER
            )
        )

        insert(
            db = db,
            name = "Подъём в 7:00",
            dataJson = alarmJson(
                title = "Подъём",
                description = "Временной будильник на будни",
                radius = 200,
                triggerType = TriggerType.ENTER,
                type = AlarmType.ALARM,
                soundMode = SoundMode.STANDARD,
                isVibrate = true,
                isQuestEnabled = false,
                reminderMinutes = listOf(5, 3),
                daysOfWeek = WORK_DAYS,
                scheduleType = ScheduleType.TIME,
                timeMode = TimeMode.EXACT,
                fixedTimeMinutes = 7 * 60,
                autoAction = AutoAction.NONE
            )
        )
    }

    private fun insert(db: SupportSQLiteDatabase, name: String, dataJson: String) {
        db.compileStatement(INSERT_SQL).use { statement ->
            statement.bindString(1, name)
            statement.bindString(2, dataJson)
            statement.executeInsert()
        }
    }

    private fun alarmJson(
        title: String,
        description: String?,
        radius: Int,
        triggerType: TriggerType,
        type: AlarmType,
        soundMode: SoundMode,
        isVibrate: Boolean,
        isQuestEnabled: Boolean,
        reminderMinutes: List<Int>,
        daysOfWeek: List<Int>,
        timeWindowStart: Int? = null,
        timeWindowEnd: Int? = null,
        scheduleType: ScheduleType = ScheduleType.GEO,
        timeMode: TimeMode = TimeMode.EXACT,
        fixedTimeMinutes: Int? = null,
        autoAction: AutoAction = AutoAction.NONE
    ): String = JSONObject().apply {
        put("title", title)
        put("description", description ?: JSONObject.NULL)
        put("lat", 0.0)
        put("lon", 0.0)
        put("radius", radius)
        put("addressHint", JSONObject.NULL)
        put("triggerType", triggerType.name)
        put("type", type.name)
        put("soundMode", soundMode.name)
        put("soundUri", JSONObject.NULL)
        put("isVibrate", isVibrate)
        put("isQuestEnabled", isQuestEnabled)
        put("reminderMinutes", JSONArray(reminderMinutes))
        put("daysOfWeek", JSONArray(daysOfWeek))
        put("timeWindowStart", timeWindowStart ?: JSONObject.NULL)
        put("timeWindowEnd", timeWindowEnd ?: JSONObject.NULL)
        put("scheduleType", scheduleType.name)
        put("timeMode", timeMode.name)
        put("fixedTimeMinutes", fixedTimeMinutes ?: JSONObject.NULL)
        put("relativeMinutes", JSONObject.NULL)
        put("triggerAtMillis", JSONObject.NULL)
        put("snoozeMinutes", 5)
        put("deleteAfterTrigger", false)
        put("isActive", true)
        put("isChildMode", false)
        put("parentPhone", JSONObject.NULL)
        put("autoAction", autoAction.name)
    }.toString()
}

