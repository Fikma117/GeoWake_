package com.example.geowake_.ui.alarm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.viewModelScope
import com.example.geowake_.App
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.TemplateEntity
import com.geowake.data.entity.TimeMode
import kotlinx.coroutines.launch

/** Список будильников и операции над ним. */
class AlarmListViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as App
    private val repository = app.alarmRepository
    private val templateRepository = app.templateRepository
    private val scheduler = app.alarmScheduler

    val alarms: LiveData<List<AlarmEntity>> = repository.alarms
    val templates: LiveData<List<TemplateEntity>> = templateRepository.templates

    fun setActive(alarm: AlarmEntity, active: Boolean) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val updated = if (
                active &&
                alarm.scheduleType == ScheduleType.TIME &&
                alarm.timeMode == TimeMode.RELATIVE &&
                (alarm.triggerAtMillis ?: 0L) <= now
            ) {
                // Отработавший относительный будильник нельзя просто включить
                // обратно: его абсолютная метка уже в прошлом. Пересчитываем её.
                alarm.copy(
                    isActive = true,
                    triggerAtMillis = now +
                        (alarm.relativeMinutes ?: 30).coerceIn(1, 24 * 60) * 60_000L
                )
            } else {
                alarm.copy(isActive = active)
            }

            if (active && alarm.scheduleType == ScheduleType.GEO) {
                // Сбрасываем состояние геозоны, чтобы повторное включение
                // могло сработать сразу, даже если пользователь уже внутри зоны.
                com.example.geowake_.alarm.GeofenceService.clearAlarmState(app, alarm.id)
            }

            repository.update(updated)
            // Геозоне не нужен AlarmManager: достаточно обновить состояние сервиса.
            // Временным будильникам нужен полный перепланировщик.
            if (updated.scheduleType == ScheduleType.GEO) {
                scheduler.syncGeofences()
            } else {
                scheduler.rescheduleAll()
            }
        }
    }

    fun delete(alarm: AlarmEntity) {
        viewModelScope.launch {
            scheduler.cancel(alarm)
            repository.delete(alarm)
            scheduler.rescheduleAll()
        }
    }

    fun deleteTemplate(template: TemplateEntity) {
        viewModelScope.launch {
            templateRepository.delete(template)
        }
    }
}
