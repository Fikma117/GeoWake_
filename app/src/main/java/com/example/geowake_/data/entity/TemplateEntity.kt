package com.geowake.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Пользовательский шаблон будильника.
 * [dataJson] — снимок полей [AlarmEntity] без id.
 */
@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,

    val name: String,

    val dataJson: String
)
