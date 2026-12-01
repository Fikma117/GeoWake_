package com.geowake.data.dao

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.geowake.data.entity.TemplateEntity

@Dao
interface TemplateDao {

    @Query("SELECT * FROM templates ORDER BY id ASC")
    fun getAll(): LiveData<List<TemplateEntity>>

    @Query("SELECT * FROM templates WHERE id = :id")
    fun getById(id: Long): LiveData<TemplateEntity?>

    @Query("SELECT * FROM templates WHERE id = :id")
    suspend fun getByIdOnce(id: Long): TemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(template: TemplateEntity): Long

    @Update
    suspend fun update(template: TemplateEntity)

    @Delete
    suspend fun delete(template: TemplateEntity)

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun deleteById(id: Long)
}
