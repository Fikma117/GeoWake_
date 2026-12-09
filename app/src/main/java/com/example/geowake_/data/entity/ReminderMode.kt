package com.geowake.data.entity

/** Режим предварительного предупреждения для геозоны. */
enum class ReminderMode {
    /** Предупреждать за N минут до прибытия (ETA). */
    TIME,

    /** Предупреждать, когда до точки осталось N метров. */
    DISTANCE
}
