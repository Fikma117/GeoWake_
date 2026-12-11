package com.geowake.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Будильник по местоположению.
 *
 * Время в [timeWindowStart] и [timeWindowEnd] хранится в минутах от полуночи
 * (0..1439), чтобы окно было удобно сравнивать без парсинга строк.
 */
@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    val title: String,
    val description: String? = null,

    // Центр геозоны
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val radius: Int = 200,
    val addressHint: String? = null,

    val triggerType: TriggerType = TriggerType.ENTER,
    val type: AlarmType = AlarmType.ALARM,
    val soundMode: SoundMode = SoundMode.STANDARD,
    val soundUri: String? = null,
    val isVibrate: Boolean = true,
    val isQuestEnabled: Boolean = false,

    // Репетативы в минутах до срабатывания (5, 3, 1 …)
    // Предупреждение заранее: режим и значение.
    val reminderMode: ReminderMode = ReminderMode.TIME,
    /** Порог ETA в минутах (для режима TIME). */
    val reminderMinutes: List<Int> = emptyList(),
    /** Порог расстояния в метрах (для режима DISTANCE). */
    val reminderDistanceMeters: Int = 500,

    // Дни недели: 1 — понедельник, 7 — воскресенье; пусто — однократно
    val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),

    // Окно активности, минуты от полуночи; null — без ограничения
    val timeWindowStart: Int? = null,
    val timeWindowEnd: Int? = null,

    // ---- Временные будильники ----
    /** Геозона или точное время. */
    val scheduleType: ScheduleType = ScheduleType.GEO,

    /** Точное время суток или «через сколько минут». */
    val timeMode: TimeMode = TimeMode.EXACT,

    /** Время суток в минутах от полуночи (0..1439) для [TimeMode.EXACT]. */
    val fixedTimeMinutes: Int? = null,

    /** Через сколько минут сработать для [TimeMode.RELATIVE]. */
    val relativeMinutes: Int? = null,

    /** Абсолютная метка срабатывания для [TimeMode.RELATIVE]. */
    val triggerAtMillis: Long? = null,

    /** Через сколько минут отложить повторно. */
    val snoozeMinutes: Int = 5,

    /** Удалить будильник сразу после срабатывания. */
    val deleteAfterTrigger: Boolean = false,

    /** Когда будильник был создан — для расчёта относительного времени. */
    val createdAt: Long = System.currentTimeMillis(),

    val isActive: Boolean = true,
    val isChildMode: Boolean = false,
    val parentPhone: String? = null,
    val autoAction: AutoAction = AutoAction.NONE
)
