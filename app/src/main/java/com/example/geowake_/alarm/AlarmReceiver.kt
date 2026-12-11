package com.example.geowake_.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.geowake_.App
import com.geowake.data.entity.ScheduleType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Принимает срабатывания AlarmManager и показывает будильник или предупреждение. */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmContract.EXTRA_ALARM_ID, 0L)
        if (alarmId == 0L) return

        val offset = intent.getIntExtra(AlarmContract.EXTRA_OFFSET_MINUTES, 0)
        val isSnooze = intent.getBooleanExtra(AlarmContract.EXTRA_SNOOZE, false)
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as App
                val repository = app.alarmRepository
                val alarm = repository.getById(alarmId) ?: return@launch

                if (isSnooze) {
                    AlarmLauncher.trigger(context, alarm, 0)
                    return@launch
                }

                if (!alarm.isActive) return@launch

                if (offset > 0) {
                    AlarmNotifier.show(
                        context,
                        AlarmNotifier.preNotificationId(alarm.id, offset),
                        AlarmNotifier.preAlertNotification(context, alarm, offset)
                    )
                    return@launch
                }

                // Основной сигнал пришёл — предупреждения «за N минут» больше не нужны.
                alarm.reminderMinutes
                    .filter { it > 0 }
                    .distinct()
                    .forEach { offset ->
                        AlarmNotifier.cancel(
                            context,
                            AlarmNotifier.preNotificationId(alarm.id, offset)
                        )
                    }

                AlarmLauncher.trigger(context, alarm, 0)

                if (alarm.deleteAfterTrigger) {
                    // Удаление делаем в AlarmService при остановке/авто-остановке,
                    // чтобы не удалить запись раньше, чем экран/звук её прочитают.
                    AlarmScheduler(context, repository).cancel(alarm)
                    if (alarm.scheduleType == ScheduleType.GEO) {
                        GeofenceService.clearAlarmState(context, alarm.id)
                    }
                    return@launch
                }

                if (alarm.scheduleType == ScheduleType.TIME) {
                    if (AlarmTimeCalculator.isOneTime(alarm)) {
                        repository.update(alarm.copy(isActive = false))
                    } else {
                        AlarmScheduler(context, repository).schedule(alarm)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Ошибка обработки будильника", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        const val TAG = "AlarmReceiver"
    }
}
