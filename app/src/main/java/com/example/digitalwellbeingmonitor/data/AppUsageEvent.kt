package com.example.digitalwellbeingmonitor.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "app_usage_events")
data class AppUsageEvent(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val packageName: String,
    val eventTimestamp: Long,
    val eventType: String, // "SESSION_END", "SCROLL", or "CLICK"
    val duration: Long = 0
)