package com.example.digitalwellbeingmonitor

import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.GridView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.digitalwellbeingmonitor.data.AppDatabase
import com.example.digitalwellbeingmonitor.data.AppUsageEvent
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.*
import com.github.mikephil.charting.formatter.PercentFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.utils.ColorTemplate
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class AnalysisActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_analysis)
        analyzeData()
    }

    /**
     * THE FIX: This is our new, smarter function to get a user-friendly app name.
     */
    private fun getFriendlyAppName(packageName: String): String {
        // Step 1: Try to get the real app name using PackageManager.
        try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            return packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            // Step 2: If that fails, use string manipulation as a fallback.
            // This logic turns "com.instagram.android" into "instagram".
            return packageName.substringBeforeLast('.').substringAfterLast('.')
        }
    }

    private fun analyzeData() {
        val db = AppDatabase.getDatabase(this)
        val startTime = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)

        db.appUsageDao().getAllEventsSince(startTime).observe(this) { events ->
            val sessionEvents = events.filter { it.eventType == "SESSION_END" }
            if (events.isNullOrEmpty() || sessionEvents.isEmpty()) {
                findViewById<TextView>(R.id.tvPatternAnalysis).text = "Not enough usage data to analyze patterns yet."
                return@observe
            }

            // --- Run all analyses ---
            generateTextualInsights(sessionEvents)
            calculateAndDisplayKeyMetrics(sessionEvents)
            calculateAndDisplayTimeOfDay(sessionEvents)
            calculateAndDisplayWeekdayVsWeekend(sessionEvents)
            generateAndDisplayHeatmap(sessionEvents)
        }
    }

    private fun generateTextualInsights(sessionEvents: List<AppUsageEvent>) {
        val busiestHour = sessionEvents
            .groupBy { Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }.get(Calendar.HOUR_OF_DAY) }
            .maxByOrNull { it.value.sumOf { event -> event.duration } }
            ?.key

        val mostUsedAppPackage = sessionEvents.groupingBy { it.packageName }.fold(0L) { acc, e -> acc + e.duration }
            .maxByOrNull { it.value }?.key

        val analysisText = buildString {
            if (busiestHour != null) {
                val period = when (busiestHour) {
                    in 6..11 -> "in the morning"
                    in 12..16 -> "in the afternoon"
                    in 17..22 -> "in the evening"
                    else -> "at night"
                }
                appendLine("• You are generally most active $period (around ${busiestHour}:00).")
            }
            if (mostUsedAppPackage != null) {
                // THE FIX: Use our new helper function here.
                appendLine("• Your most used app this week was ${getFriendlyAppName(mostUsedAppPackage)}.")
            }
        }
        findViewById<TextView>(R.id.tvPatternAnalysis).text = analysisText
    }

    private fun calculateAndDisplayKeyMetrics(sessionEvents: List<AppUsageEvent>) {
        val totalUsageMinutes = TimeUnit.MILLISECONDS.toMinutes(sessionEvents.sumOf { it.duration })
        val usageByDay = sessionEvents.groupBy { Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }.get(Calendar.DAY_OF_YEAR) }
        val daysWithUsage = usageByDay.keys.size.coerceAtLeast(1)
        val averageDailyMinutes = totalUsageMinutes / daysWithUsage
        val avgHours = averageDailyMinutes / 60
        val avgMins = averageDailyMinutes % 60
        findViewById<TextView>(R.id.tvAverageUsage).text = "• Daily Average: ${avgHours}h ${avgMins}m"
        val shortSessions = sessionEvents.count { it.duration < TimeUnit.MINUTES.toMillis(3) }
        val totalSessions = sessionEvents.size
        val distractionScore = if (totalSessions > 0) ((shortSessions.toDouble() / totalSessions) * 100).roundToInt() else 0
        findViewById<TextView>(R.id.tvDistractionScore).text = "• Distraction Score: $distractionScore/100 (lower is better)"
    }

    private fun calculateAndDisplayTimeOfDay(sessionEvents: List<AppUsageEvent>) {
        val pieChart: PieChart = findViewById(R.id.pieChartTimeOfDay)
        val timeOfDayMap = mutableMapOf("Morning (6-12)" to 0L, "Afternoon (12-5)" to 0L, "Evening (5-11)" to 0L, "Night (11-6)" to 0L)
        sessionEvents.forEach {
            val hour = Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }.get(Calendar.HOUR_OF_DAY)
            when (hour) {
                in 6..11 -> timeOfDayMap["Morning (6-12)"] = timeOfDayMap["Morning (6-12)"]!! + it.duration
                in 12..16 -> timeOfDayMap["Afternoon (12-5)"] = timeOfDayMap["Afternoon (12-5)"]!! + it.duration
                in 17..22 -> timeOfDayMap["Evening (5-11)"] = timeOfDayMap["Evening (5-11)"]!! + it.duration
                else -> timeOfDayMap["Night (11-6)"] = timeOfDayMap["Night (11-6)"]!! + it.duration
            }
        }
        val entries = timeOfDayMap.map { (period, duration) -> PieEntry(TimeUnit.MILLISECONDS.toMinutes(duration).toFloat(), period) }
            .filter { it.value > 0 }
        val dataSet = PieDataSet(entries, "").apply {
            colors = ColorTemplate.MATERIAL_COLORS.toList()
            valueFormatter = PercentFormatter(pieChart)
            valueTextSize = 12f
            sliceSpace = 2f
        }
        pieChart.data = PieData(dataSet).apply { setValueTextColor(Color.BLACK) }
        pieChart.description.isEnabled = false
        pieChart.isDrawHoleEnabled = true
        pieChart.setUsePercentValues(true)
        pieChart.setEntryLabelColor(Color.BLACK)
        pieChart.animateY(1000)
        pieChart.invalidate()
    }

    private fun calculateAndDisplayWeekdayVsWeekend(sessionEvents: List<AppUsageEvent>) {
        val barChart: BarChart = findViewById(R.id.barChartWeek)
        var weekdayMinutes = 0L
        var weekendMinutes = 0L
        val weekdayDays = mutableSetOf<Int>()
        val weekendDays = mutableSetOf<Int>()
        sessionEvents.forEach {
            val cal = Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }
            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
            val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
            if (dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY) {
                weekendMinutes += TimeUnit.MILLISECONDS.toMinutes(it.duration)
                weekendDays.add(dayOfYear)
            } else {
                weekdayMinutes += TimeUnit.MILLISECONDS.toMinutes(it.duration)
                weekdayDays.add(dayOfYear)
            }
        }
        val avgWeekday = if (weekdayDays.isNotEmpty()) (weekdayMinutes / weekdayDays.size).toFloat() else 0f
        val avgWeekend = if (weekendDays.isNotEmpty()) (weekendMinutes / weekendDays.size).toFloat() else 0f
        val entries = listOf(BarEntry(0f, avgWeekday), BarEntry(1f, avgWeekend))
        val labels = listOf("Weekdays", "Weekends")
        val dataSet = BarDataSet(entries, "Avg Daily Usage (min)")
        dataSet.colors = ColorTemplate.VORDIPLOM_COLORS.toList()
        barChart.data = BarData(dataSet)
        barChart.xAxis.apply {
            valueFormatter = object: ValueFormatter() { override fun getFormattedValue(value: Float): String = labels.getOrNull(value.toInt()) ?: "" }
            position = XAxis.XAxisPosition.BOTTOM
            granularity = 1f
            setDrawGridLines(false)
        }
        barChart.axisLeft.axisMinimum = 0f
        barChart.axisRight.isEnabled = false
        barChart.description.isEnabled = false
        barChart.legend.isEnabled = false
        barChart.invalidate()
    }

    private fun generateAndDisplayHeatmap(sessionEvents: List<AppUsageEvent>) {
        val heatmapGrid: GridView = findViewById(R.id.heatmapGrid)
        val dayLabelsLayout: LinearLayout = findViewById(R.id.dayLabels)
        dayLabelsLayout.removeAllViews()
        val usageByDayAndHour = Array(7) { IntArray(24) }
        val now = Calendar.getInstance()
        val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
        val dayLabels = (0..6).map { i ->
            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -i) }
            dayFormat.format(cal.time).first().toString()
        }.reversed()

        for(label in dayLabels) {
            val textView = TextView(this).apply {
                text = label
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0, 1f)
                gravity = Gravity.CENTER
            }
            dayLabelsLayout.addView(textView)
        }
        for (event in sessionEvents) {
            val cal = Calendar.getInstance().apply { timeInMillis = event.eventTimestamp }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val daysAgo = TimeUnit.MILLISECONDS.toDays(now.timeInMillis - cal.timeInMillis).toInt()
            if (daysAgo in 0..6) {
                val dayIndex = 6 - daysAgo
                usageByDayAndHour[dayIndex][hour] += TimeUnit.MILLISECONDS.toMinutes(event.duration).toInt()
            }
        }
        val heatmapData = usageByDayAndHour.flatMap { it.toList() }
        heatmapGrid.adapter = HeatmapAdapter(this, heatmapData)
    }
}
//package com.example.digitalwellbeingmonitor
//
//import android.content.pm.PackageManager
//import android.graphics.Color
//import android.os.Bundle
//import android.view.Gravity
//import android.widget.GridView
//import android.widget.LinearLayout
//import android.widget.TextView
//import androidx.appcompat.app.AppCompatActivity
//import com.example.digitalwellbeingmonitor.data.AppDatabase
//import com.example.digitalwellbeingmonitor.data.AppUsageEvent
//import com.github.mikephil.charting.charts.BarChart
//import com.github.mikephil.charting.charts.PieChart
//import com.github.mikephil.charting.components.XAxis
//import com.github.mikephil.charting.data.*
//import com.github.mikephil.charting.formatter.PercentFormatter
//import com.github.mikephil.charting.formatter.ValueFormatter
//import com.github.mikephil.charting.utils.ColorTemplate
//import java.text.SimpleDateFormat
//import java.util.*
//import java.util.concurrent.TimeUnit
//import kotlin.math.roundToInt
//
//class AnalysisActivity : AppCompatActivity() {
//
//    override fun onCreate(savedInstanceState: Bundle?) {
//        super.onCreate(savedInstanceState)
//        setContentView(R.layout.activity_analysis)
//        analyzeData()
//    }
//
//    private fun getAppName(packageName: String): String {
//        return try {
//            val appInfo = packageManager.getApplicationInfo(packageName, 0)
//            packageManager.getApplicationLabel(appInfo).toString()
//        } catch (e: PackageManager.NameNotFoundException) {
//            packageName.substringAfterLast('.')
//        }
//    }
//
//    private fun analyzeData() {
//        val db = AppDatabase.getDatabase(this)
//        val startTime = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
//
//        db.appUsageDao().getAllEventsSince(startTime).observe(this) { events ->
//            val sessionEvents = events.filter { it.eventType == "SESSION_END" }
//            if (events.isNullOrEmpty() || sessionEvents.isEmpty()) {
//                findViewById<TextView>(R.id.tvPatternAnalysis).text = "Not enough usage data to analyze patterns yet."
//                return@observe
//            }
//
//            // Run all analyses
//            generateTextualInsights(sessionEvents)
//            calculateAndDisplayKeyMetrics(sessionEvents)
//            calculateAndDisplayTimeOfDay(sessionEvents)
//            calculateAndDisplayWeekdayVsWeekend(sessionEvents)
//            generateAndDisplayHeatmap(sessionEvents) // This call will now work
//        }
//    }
//
//    private fun generateTextualInsights(sessionEvents: List<AppUsageEvent>) {
//        val busiestHour = sessionEvents
//            .groupBy { Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }.get(Calendar.HOUR_OF_DAY) }
//            .maxByOrNull { it.value.sumOf { event -> event.duration } }
//            ?.key
//
//        val mostUsedAppPackage = sessionEvents.groupingBy { it.packageName }.fold(0L) { acc, e -> acc + e.duration }
//            .maxByOrNull { it.value }?.key
//
//        val analysisText = buildString {
//            if (busiestHour != null) {
//                val period = when (busiestHour) {
//                    in 6..11 -> "in the morning"
//                    in 12..16 -> "in the afternoon"
//                    in 17..22 -> "in the evening"
//                    else -> "at night"
//                }
//                appendLine("• You are generally most active $period (around ${busiestHour}:00).")
//            }
//            if (mostUsedAppPackage != null) {
//                appendLine("• Your most used app this week was ${getAppName(mostUsedAppPackage)}.")
//            }
//        }
//        findViewById<TextView>(R.id.tvPatternAnalysis).text = analysisText
//    }
//
//    private fun calculateAndDisplayKeyMetrics(sessionEvents: List<AppUsageEvent>) {
//        val totalUsageMinutes = TimeUnit.MILLISECONDS.toMinutes(sessionEvents.sumOf { it.duration })
//        val usageByDay = sessionEvents.groupBy { Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }.get(Calendar.DAY_OF_YEAR) }
//        val daysWithUsage = usageByDay.keys.size.coerceAtLeast(1)
//        val averageDailyMinutes = totalUsageMinutes / daysWithUsage
//        val avgHours = averageDailyMinutes / 60
//        val avgMins = averageDailyMinutes % 60
//        findViewById<TextView>(R.id.tvAverageUsage).text = "• Daily Average: ${avgHours}h ${avgMins}m"
//        val shortSessions = sessionEvents.count { it.duration < TimeUnit.MINUTES.toMillis(3) }
//        val totalSessions = sessionEvents.size
//        val distractionScore = if (totalSessions > 0) ((shortSessions.toDouble() / totalSessions) * 100).roundToInt() else 0
//        findViewById<TextView>(R.id.tvDistractionScore).text = "• Distraction Score: $distractionScore/100 (lower is better)"
//    }
//
//    private fun calculateAndDisplayTimeOfDay(sessionEvents: List<AppUsageEvent>) {
//        val pieChart: PieChart = findViewById(R.id.pieChartTimeOfDay)
//        val timeOfDayMap = mutableMapOf("Morning (6-12)" to 0L, "Afternoon (12-5)" to 0L, "Evening (5-11)" to 0L, "Night (11-6)" to 0L)
//        sessionEvents.forEach {
//            val hour = Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }.get(Calendar.HOUR_OF_DAY)
//            when (hour) {
//                in 6..11 -> timeOfDayMap["Morning (6-12)"] = timeOfDayMap["Morning (6-12)"]!! + it.duration
//                in 12..16 -> timeOfDayMap["Afternoon (12-5)"] = timeOfDayMap["Afternoon (12-5)"]!! + it.duration
//                in 17..22 -> timeOfDayMap["Evening (5-11)"] = timeOfDayMap["Evening (5-11)"]!! + it.duration
//                else -> timeOfDayMap["Night (11-6)"] = timeOfDayMap["Night (11-6)"]!! + it.duration
//            }
//        }
//        val entries = timeOfDayMap.map { (period, duration) -> PieEntry(TimeUnit.MILLISECONDS.toMinutes(duration).toFloat(), period) }
//            .filter { it.value > 0 }
//        val dataSet = PieDataSet(entries, "").apply {
//            colors = ColorTemplate.MATERIAL_COLORS.toList()
//            valueFormatter = PercentFormatter(pieChart)
//            valueTextSize = 12f
//            valueTextColor = Color.BLACK
//            sliceSpace = 2f
//        }
//        pieChart.data = PieData(dataSet).apply { setValueTextColor(Color.BLACK) }
//        pieChart.description.isEnabled = false
//        pieChart.isDrawHoleEnabled = true
//        pieChart.setUsePercentValues(true)
//        pieChart.setEntryLabelColor(Color.BLACK)
//        pieChart.animateY(1000)
//        pieChart.invalidate()
//    }
//
//    private fun calculateAndDisplayWeekdayVsWeekend(sessionEvents: List<AppUsageEvent>) {
//        val barChart: BarChart = findViewById(R.id.barChartWeek)
//        var weekdayMinutes = 0L
//        var weekendMinutes = 0L
//        val weekdayDays = mutableSetOf<Int>()
//        val weekendDays = mutableSetOf<Int>()
//        sessionEvents.forEach {
//            val cal = Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }
//            val dayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
//            val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
//            if (dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY) {
//                weekendMinutes += TimeUnit.MILLISECONDS.toMinutes(it.duration)
//                weekendDays.add(dayOfYear)
//            } else {
//                weekdayMinutes += TimeUnit.MILLISECONDS.toMinutes(it.duration)
//                weekdayDays.add(dayOfYear)
//            }
//        }
//        val avgWeekday = if (weekdayDays.isNotEmpty()) (weekdayMinutes / weekdayDays.size).toFloat() else 0f
//        val avgWeekend = if (weekendDays.isNotEmpty()) (weekendMinutes / weekendDays.size).toFloat() else 0f
//        val entries = listOf(BarEntry(0f, avgWeekday), BarEntry(1f, avgWeekend))
//        val labels = listOf("Weekdays", "Weekends")
//        val dataSet = BarDataSet(entries, "Avg Daily Usage (min)")
//        dataSet.colors = ColorTemplate.VORDIPLOM_COLORS.toList()
//        barChart.data = BarData(dataSet)
//        barChart.xAxis.apply {
//            valueFormatter = object: ValueFormatter() { override fun getFormattedValue(value: Float): String = labels.getOrNull(value.toInt()) ?: "" }
//            position = XAxis.XAxisPosition.BOTTOM
//            granularity = 1f
//            setDrawGridLines(false)
//        }
//        barChart.axisLeft.axisMinimum = 0f
//        barChart.axisRight.isEnabled = false
//        barChart.description.isEnabled = false
//        barChart.legend.isEnabled = false
//        barChart.invalidate()
//    }
//
//    // THE FIX: This function was missing from your file.
//    private fun generateAndDisplayHeatmap(sessionEvents: List<AppUsageEvent>) {
//        val heatmapGrid: GridView = findViewById(R.id.heatmapGrid)
//        val dayLabelsLayout: LinearLayout = findViewById(R.id.dayLabels)
//        dayLabelsLayout.removeAllViews()
//        val usageByDayAndHour = Array(7) { IntArray(24) }
//        val now = Calendar.getInstance()
//        val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
//        val dayLabels = (0..6).map { i ->
//            val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -i) }
//            dayFormat.format(cal.time).first().toString()
//        }.reversed()
//
//        for(label in dayLabels) {
//            val textView = TextView(this).apply {
//                text = label
//                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 0, 1f)
//                gravity = Gravity.CENTER
//            }
//            dayLabelsLayout.addView(textView)
//        }
//        for (event in sessionEvents) {
//            val cal = Calendar.getInstance().apply { timeInMillis = event.eventTimestamp }
//            val hour = cal.get(Calendar.HOUR_OF_DAY)
//            val daysAgo = TimeUnit.MILLISECONDS.toDays(now.timeInMillis - cal.timeInMillis).toInt()
//            if (daysAgo in 0..6) {
//                val dayIndex = 6 - daysAgo
//                usageByDayAndHour[dayIndex][hour] += TimeUnit.MILLISECONDS.toMinutes(event.duration).toInt()
//            }
//        }
//        val heatmapData = usageByDayAndHour.flatMap { it.toList() }
//        heatmapGrid.adapter = HeatmapAdapter(this, heatmapData)
//    }
//}
