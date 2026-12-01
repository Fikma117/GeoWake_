package com.example.geowake_.ui.alarm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.viewModelScope
import com.example.geowake_.App
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.TemplateEntity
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
            repository.update(alarm.copy(isActive = active))
            scheduler.rescheduleAll()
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
