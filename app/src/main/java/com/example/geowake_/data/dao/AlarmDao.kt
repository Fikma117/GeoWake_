package com.geowake.data.dao

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.geowake.data.entity.AlarmEntity

@Dao
interface AlarmDao {

    /** Активные будильники идут первыми, внутри группы — новые сверху. */
    @Query("SELECT * FROM alarms ORDER BY isActive DESC, id DESC")
    fun getAll(): LiveData<List<AlarmEntity>>

    @Query("SELECT * FROM alarms WHERE id = :id")
    fun getById(id: Long): LiveData<AlarmEntity?>

    /** Однократное чтение для фонового слоя и корутин. */
    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun getByIdOnce(id: Long): AlarmEntity?

    /** Однократное чтение всего списка для планировщика и сервисов. */
    @Query("SELECT * FROM alarms ORDER BY id ASC")
    suspend fun getAllOnce(): List<AlarmEntity>

    /** Только активные будильники — для геозон и перепланирования. */
    @Query("SELECT * FROM alarms WHERE isActive = 1")
    suspend fun getActiveOnce(): List<AlarmEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(alarm: AlarmEntity): Long

    @Update
    suspend fun update(alarm: AlarmEntity)

    @Delete
    suspend fun delete(alarm: AlarmEntity)

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun deleteById(id: Long)

    /** Инвертирует флаг активности одним запросом, без гонки чтение-запись. */
    @Query(
        "UPDATE alarms SET isActive = CASE WHEN isActive = 1 THEN 0 ELSE 1 END WHERE id = :id"
    )
    suspend fun toggleActive(id: Long)
}
