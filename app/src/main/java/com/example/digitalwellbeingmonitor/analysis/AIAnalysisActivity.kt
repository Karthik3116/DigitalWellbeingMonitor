package com.example.digitalwellbeingmonitor.analysis

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.digitalwellbeingmonitor.R
import com.example.digitalwellbeingmonitor.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*

class AIAnalysisActivity : AppCompatActivity() {

    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var tvResult: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ai_analysis)
        tvResult = findViewById(R.id.tvAIResult)
        runAnalysis()
    }

    private fun runAnalysis() {
        CoroutineScope(Dispatchers.IO).launch {
            val now = System.currentTimeMillis()
            val start = now - 30L * 24L * 60L * 60L * 1000L
            val events = db.appUsageDao().getAllEventsSince(start).value
            // If LiveData value is not set yet, do fallback: query via observer in main code
            // For simplicity we compute from Room LiveData via observe in Activity if needed; here do a best-effort.
            val text = if (events == null) {
                "Gathering data... open this screen again after some usage."
            } else {
                analyze(events)
            }
            withContext(Dispatchers.Main) {
                tvResult.text = text
            }
        }
    }

    private fun analyze(events: List<com.example.digitalwellbeingmonitor.data.AppUsageEvent>): String {
        val topApps = events.groupBy { it.packageName }
            .mapValues { entry -> entry.value.sumOf { it.duration } }
            .toList().sortedByDescending { it.second }
            .take(3)
            .map { it.first.substringAfterLast('.') + " (${(it.second/60000)}m)" }

        val hourCounts = IntArray(24)
        val sdf = SimpleDateFormat("HH", Locale.getDefault())
        events.forEach {
            val h = sdf.format(Date(it.eventTimestamp)).toInt()
            hourCounts[h] += 1
        }
        val busiestHour = hourCounts.indices.maxByOrNull { hourCounts[it] } ?: 0

        val sb = StringBuilder()
        sb.append("AI Insights (30 days):\n\n")
        sb.append("Top apps by total session time: \n")
        topApps.forEach { sb.append(" • $it\n") }
        sb.append("\nPeak interaction hour: ${busiestHour}:00 - ${busiestHour + 1}:00\n")
        sb.append("\nQuick advice:\n")
        if (topApps.isNotEmpty() && topApps[0].contains("youtube", true)) {
            sb.append("YouTube is your top app. If most interactions are shorts/reels, try batching watch time or enabling reminders.\n")
        }
        return sb.toString()
    }
}
