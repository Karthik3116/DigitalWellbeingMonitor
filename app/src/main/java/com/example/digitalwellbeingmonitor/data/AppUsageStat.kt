package com.example.digitalwellbeingmonitor.data

// Holds the processed statistics for a single app to be displayed in the UI
data class AppUsageStat(
    val packageName: String,
    val totalTimeInMinutes: Long,
    val scrollCount: Int,
    val clickCount: Int
)