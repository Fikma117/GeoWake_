package com.geowake.data.repository

import androidx.lifecycle.LiveData
import com.geowake.data.dao.TemplateDao
import com.geowake.data.entity.TemplateEntity

/** Локальные шаблоны будильников. */
class TemplateRepository(private val templateDao: TemplateDao) {

    val templates: LiveData<List<TemplateEntity>> = templateDao.getAll()

    fun observeById(id: Long): LiveData<TemplateEntity?> = templateDao.getById(id)

    suspend fun getById(id: Long): TemplateEntity? = templateDao.getByIdOnce(id)

    suspend fun insert(template: TemplateEntity): Long = templateDao.insert(template)

    suspend fun update(template: TemplateEntity) = templateDao.update(template)

    suspend fun delete(template: TemplateEntity) = templateDao.delete(template)

    suspend fun deleteById(id: Long) = templateDao.deleteById(id)
}
