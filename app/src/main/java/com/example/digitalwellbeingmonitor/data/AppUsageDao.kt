package com.example.digitalwellbeingmonitor.data

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AppUsageDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: AppUsageEvent)

    @Query("SELECT * FROM app_usage_events WHERE eventTimestamp >= :startTime")
    fun getAllEventsSince(startTime: Long): LiveData<List<AppUsageEvent>>
}