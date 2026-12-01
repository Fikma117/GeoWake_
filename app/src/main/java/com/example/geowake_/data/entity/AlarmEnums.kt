package com.geowake.data.entity

/** Как пересечение границы геозоны связано со срабатыванием. */
enum class TriggerType {
    /** Сработать при входе в зону. */
    ENTER,

    /** Сработать при выходе из зоны. */
    EXIT
}

/** Назначение будильника. */
enum class AlarmType {
    /** Громкий будильник. */
    ALARM,

    /** Мягкое напоминание. */
    REMINDER
}

/** Профиль воспроизведения звука. */
enum class SoundMode {
    STANDARD,
    DRIVER,
    GENTLE
}

/** Автоматическое действие телефона при срабатывании. */
enum class AutoAction {
    NONE,
    SILENT_ON_ENTER,
    SILENT_ON_EXIT
}

/** Что запускает будильник: геозона или время. */
enum class ScheduleType {
    /** Срабатывание при входе/выходе из зоны на карте. */
    GEO,

    /** Срабатывание по времени. */
    TIME
}

/** Как задано время срабатывания. */
enum class TimeMode {
    /** Точное время суток, например 08:30. */
    EXACT,

    /** Через заданное количество минут после сохранения. */
    RELATIVE
}
