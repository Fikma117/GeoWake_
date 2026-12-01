package com.geowake.data.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Тип события, попавшего в журнал срабатываний. */
enum class TriggerEventType {
    ENTER,
    EXIT
}

/**
 * Журнал срабатываний геозон.
 * При удалении будильника его записи удаляются каскадно.
 */
@Entity(
    tableName = "trigger_logs",
    foreignKeys = [
        ForeignKey(
            entity = AlarmEntity::class,
            parentColumns = ["id"],
            childColumns = ["alarmId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("alarmId")]
)
data class TriggerLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    val alarmId: Long,
    val timestamp: Long = System.currentTimeMillis(),
    val eventType: TriggerEventType,
    val lat: Double,
    val lon: Double
)
