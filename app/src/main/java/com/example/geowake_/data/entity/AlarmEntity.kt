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

    // Репетативы в минутах до/после срабатывания
    val reminderMinutes: List<Int> = emptyList(),

    // Дни недели: 1 — понедельник, 7 — воскресенье
    val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),

    // Окно активности, минуты от полуночи; null — без ограничения
    val timeWindowStart: Int? = null,
    val timeWindowEnd: Int? = null,

    val isActive: Boolean = true,
    val isChildMode: Boolean = false,
    val parentPhone: String? = null,
    val autoAction: AutoAction = AutoAction.NONE
)
