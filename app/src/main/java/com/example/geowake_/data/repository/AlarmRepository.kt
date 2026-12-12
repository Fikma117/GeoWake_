package com.geowake.data.repository

import androidx.lifecycle.LiveData
import com.geowake.data.dao.AlarmDao
import com.geowake.data.entity.AlarmEntity
import com.geowake.data.entity.ScheduleType

/**
 * Репозиторий будильников. ViewModel'и работают только с ним,
 * не зная о Room и SQL.
 */
class AlarmRepository(private val alarmDao: AlarmDao) {

    /** Весь список, активные первыми. Обновляется автоматически. */
    val alarms: LiveData<List<AlarmEntity>> = alarmDao.getAll()

    /** Наблюдение за одним будильником (экран редактирования). */
    fun observeById(id: Long): LiveData<AlarmEntity?> = alarmDao.getById(id)

    suspend fun getById(id: Long): AlarmEntity? = alarmDao.getByIdOnce(id)

    suspend fun getAllOnce(): List<AlarmEntity> = alarmDao.getAllOnce()

    suspend fun getActiveByTypeOnce(type: ScheduleType): List<AlarmEntity> =
        alarmDao.getActiveByTypeOnce(type)

    suspend fun hasActiveOfType(type: ScheduleType): Boolean =
        alarmDao.countActiveByType(type) > 0

    suspend fun insert(alarm: AlarmEntity): Long = alarmDao.insert(alarm)

    suspend fun update(alarm: AlarmEntity) = alarmDao.update(alarm)

    suspend fun delete(alarm: AlarmEntity) = alarmDao.delete(alarm)

    suspend fun deleteById(id: Long) = alarmDao.deleteById(id)

    suspend fun toggleActive(id: Long) = alarmDao.toggleActive(id)
}
