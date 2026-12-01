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
