package com.example.geowake_.alarm

/** Общие ключи для Intent'ов будильников и уведомлений. */
object AlarmContract {

    const val ACTION_TRIGGER = "com.example.geowake_.alarm.TRIGGER"
    const val ACTION_STOP = "com.example.geowake_.alarm.STOP"
    const val ACTION_SNOOZE = "com.example.geowake_.alarm.SNOOZE"
    const val ACTION_SYNC_GEOFENCES = "com.example.geowake_.alarm.SYNC_GEOFENCES"

    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_OFFSET_MINUTES = "extra_offset_minutes"
    const val EXTRA_SNOOZE = "extra_snooze"
    const val EXTRA_TITLE = "extra_title"
    const val EXTRA_TEXT = "extra_text"
    const val EXTRA_PLACE = "extra_place"
    const val EXTRA_GPS_WARNING = "extra_gps_warning"

    const val NOTIFICATION_CHANNEL_ALARM = "geowake_alarm"
    const val NOTIFICATION_CHANNEL_PRE = "geowake_pre_alert"
    const val NOTIFICATION_CHANNEL_GEOFENCE = "geowake_geofence"

    const val NOTIFICATION_ID_RINGING = 1001
    const val NOTIFICATION_ID_GEOFENCE = 1002
    const val NOTIFICATION_ID_PRE_BASE = 2000
}
