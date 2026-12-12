package com.example.geowake_.ui.alarm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.example.geowake_.App
import com.example.geowake_.R
import com.example.geowake_.alarm.GeofenceService
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType
import com.geowake.data.entity.TimeMode
import com.geowake.data.entity.TemplateEntity
import com.geowake.data.template.AlarmTemplateMapper
import kotlinx.coroutines.launch

/** Состояние и операции экрана создания/изменения будильника. */
class AlarmEditorViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as App
    private val repository = app.alarmRepository
    private val templateRepository = app.templateRepository
    private val scheduler = app.alarmScheduler

    private val _draft = MutableLiveData(AlarmDraft())
    val draft: LiveData<AlarmDraft> = _draft

    private val _result = MutableLiveData<EditorResult?>()
    val result: LiveData<EditorResult?> = _result

    private var loaded = false

    fun load(alarmId: Long, templateJson: String?) {
        if (loaded) return
        loaded = true

        if (alarmId > 0L) {
            viewModelScope.launch {
                val entity = repository.getById(alarmId)
                if (entity != null) {
                    _draft.value = AlarmDraft.fromEntity(entity)
                }
            }
            return
        }

        if (!templateJson.isNullOrBlank()) {
            val entity = AlarmTemplateMapper.fromJson(templateJson)
            if (entity != null) {
                _draft.value = AlarmDraft.fromEntity(entity).copy(
                    id = 0L,
                    isActive = true,
                    createdAt = System.currentTimeMillis()
                )
                _result.value = EditorResult.Message(
                    app.getString(R.string.alarm_template_applied)
                )
            }
        }
    }

    fun update(transform: (AlarmDraft) -> AlarmDraft) {
        val current = _draft.value ?: AlarmDraft()
        _draft.value = transform(current)
    }

    fun save() {
        val draft = _draft.value ?: return
        val validation = validate(draft)
        if (validation != 0) {
            _result.value = EditorResult.Message(app.getString(validation))
            return
        }

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val entity = draft.toEntity(now)
            if (entity.id == 0L) {
                val id = repository.insert(entity)
                // До вставки у сущности не было id: подставляем его, чтобы
                // запланировать PendingIntent именно для новой записи.
                scheduler.applyChange(null, entity.copy(id = id))
                _result.value = EditorResult.Saved(id)
            } else {
                val old = repository.getById(entity.id)
                repository.update(entity)
                // Старое состояние зоны (внутри/снаружи) может быть уже
                // неверным после смены места, радиуса или включения будильника.
                if (old != null) resetGeoStateIfNeeded(old, entity)
                scheduler.applyChange(old, entity)
                _result.value = EditorResult.Saved(entity.id)
            }
        }
    }

    fun delete() {
        val draft = _draft.value ?: return
        if (draft.id == 0L) return

        viewModelScope.launch {
            val entity = repository.getById(draft.id)
            if (entity != null) {
                GeofenceService.clearAlarmState(app, entity.id)
                repository.delete(entity)
                scheduler.applyChange(entity, null)
            }
            _result.value = EditorResult.Deleted
        }
    }

    fun saveAsTemplate(name: String) {
        val draft = _draft.value ?: return
        val cleanName = name.trim().ifBlank {
            app.getString(R.string.editor_template_default)
        }
        val entity = draft.toEntity().copy(id = 0L)
        val json = AlarmTemplateMapper.toJson(entity)

        viewModelScope.launch {
            templateRepository.insert(TemplateEntity(name = cleanName, dataJson = json))
            _result.value = EditorResult.TemplateSaved(cleanName)
        }
    }

    fun clearResult() {
        _result.value = null
    }

    fun buildEntityForPreview(): com.geowake.data.entity.AlarmEntity =
        (_draft.value ?: AlarmDraft()).toEntity()

    /**
     * Сбрасывает запомненное положение относительно зоны, если правка могла
     * сделать его неверным. Иначе после смены места старый флаг «внутри»
     * не даст будильнику сработать или, наоборот, вызовет ложный звонок.
     */
    private fun resetGeoStateIfNeeded(old: AlarmEntity, new: AlarmEntity) {
        if (old.scheduleType != ScheduleType.GEO && new.scheduleType != ScheduleType.GEO) {
            return
        }
        val geoChanged = old.isActive != new.isActive ||
            old.scheduleType != new.scheduleType ||
            old.triggerType != new.triggerType ||
            old.lat != new.lat ||
            old.lon != new.lon ||
            old.radius != new.radius
        if (geoChanged) {
            GeofenceService.clearAlarmState(app, new.id)
        }
    }

    private fun validate(draft: AlarmDraft): Int = when {
        draft.title.isBlank() -> R.string.editor_title_required
        draft.scheduleType == ScheduleType.GEO && !draft.hasPlace ->
            R.string.editor_place_required
        draft.scheduleType == ScheduleType.TIME &&
            draft.timeMode == TimeMode.RELATIVE &&
            draft.relativeMinutes <= 0 -> R.string.editor_relative_required
        else -> 0
    }

    sealed class EditorResult {
        data class Saved(val id: Long) : EditorResult()
        object Deleted : EditorResult()
        data class Message(val text: String) : EditorResult()
        data class TemplateSaved(val name: String) : EditorResult()
    }
}
