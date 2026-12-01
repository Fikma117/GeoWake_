package com.geowake.data.dao

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.geowake.data.entity.TriggerLogEntity

@Dao
interface LogDao {

    @Insert
    suspend fun insert(log: TriggerLogEntity): Long

    /** Последние 50 событий для экрана истории. */
    @Query("SELECT * FROM trigger_logs ORDER BY timestamp DESC LIMIT 50")
    fun getLast50(): LiveData<List<TriggerLogEntity>>
}
