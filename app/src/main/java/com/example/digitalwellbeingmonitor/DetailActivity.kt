package com.example.digitalwellbeingmonitor

import android.content.pm.PackageManager
import android.os.Bundle
import android.util.TypedValue
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.example.digitalwellbeingmonitor.data.AppDatabase
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.*
import com.github.mikephil.charting.formatter.ValueFormatter
import java.util.*
import java.util.concurrent.TimeUnit

class DetailActivity : AppCompatActivity() {

    private lateinit var barChart: BarChart
    private lateinit var lineChart: LineChart

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_detail)

        barChart = findViewById(R.id.barChartDetail)
        lineChart = findViewById(R.id.lineChartDetail)

        val packageName = intent.getStringExtra("PACKAGE_NAME")
        if (packageName == null) {
            finish()
            return
        }

        setupHeader(packageName)
        loadChartData(packageName)
    }

    private fun setupHeader(packageName: String) {
        val ivIcon: ImageView = findViewById(R.id.ivDetailAppIcon)
        val tvName: TextView = findViewById(R.id.tvDetailAppName)
        try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            ivIcon.setImageDrawable(packageManager.getApplicationIcon(appInfo))
            tvName.text = packageManager.getApplicationLabel(appInfo)
        } catch (e: PackageManager.NameNotFoundException) {
            tvName.text = packageName
        }
    }

    private fun loadChartData(packageName: String) {
        val db = AppDatabase.getDatabase(this)
        val startTime = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)

        db.appUsageDao().getAllEventsSince(startTime).observe(this) { events ->
            val appEvents = events.filter { it.packageName == packageName }

            val totalTime = appEvents.filter { it.eventType == "SESSION_END" }.sumOf { it.duration }
            val totalMinutes = TimeUnit.MILLISECONDS.toMinutes(totalTime)
            val scrollCount = appEvents.count { it.eventType == "SCROLL" }
            val clickCount = appEvents.count { it.eventType == "CLICK" }
            setupBarChart(totalMinutes, scrollCount, clickCount)

            val usageByHour = appEvents.filter { it.eventType == "SESSION_END" }
                .groupBy { Calendar.getInstance().apply { timeInMillis = it.eventTimestamp }.get(Calendar.HOUR_OF_DAY) }
                .mapValues { entry -> TimeUnit.MILLISECONDS.toMinutes(entry.value.sumOf { it.duration }) }
            setupLineChart(usageByHour)
        }
    }

    // THEME FIX: Helper function to get the correct text color from your current theme (light or dark)
    private fun getThemeTextColor(): Int {
        val typedValue = TypedValue()
        theme.resolveAttribute(com.google.android.material.R.attr.colorOnSurface, typedValue, true)
        return typedValue.data
    }

    private fun setupBarChart(minutes: Long, scrolls: Int, clicks: Int) {
        val textColor = getThemeTextColor() // Get the theme's text color
        val entries = ArrayList<BarEntry>().apply {
            add(BarEntry(0f, minutes.toFloat()))
            add(BarEntry(1f, scrolls.toFloat()))
            add(BarEntry(2f, clicks.toFloat()))
        }
        val labels = listOf("Minutes", "Scrolls", "Clicks")

        val dataSet = BarDataSet(entries, "Total Interactions")
        dataSet.colors = listOf(
            ContextCompat.getColor(this, R.color.chart_color_1),
            ContextCompat.getColor(this, R.color.chart_color_2),
            ContextCompat.getColor(this, R.color.chart_color_3)
        )
        dataSet.valueTextSize = 12f
        dataSet.valueTextColor = textColor // THEME FIX: Apply theme color to data values

        barChart.data = BarData(dataSet)
        barChart.description.isEnabled = false
        barChart.legend.isEnabled = false
        barChart.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            granularity = 1f
            valueFormatter = object : ValueFormatter() {
                override fun getFormattedValue(value: Float): String = labels.getOrNull(value.toInt()) ?: ""
            }
            this.textColor = textColor // THEME FIX: Apply theme color to X-axis labels
        }
        barChart.axisLeft.apply {
            axisMinimum = 0f
            this.textColor = textColor // THEME FIX: Apply theme color to Y-axis labels
        }
        barChart.axisRight.isEnabled = false
        barChart.animateY(1000)
        barChart.invalidate()
    }

    private fun setupLineChart(usageByHour: Map<Int, Long>) {
        val textColor = getThemeTextColor() // Get the theme's text color
        val entries = (0..23).map { hour ->
            Entry(hour.toFloat(), usageByHour[hour]?.toFloat() ?: 0f)
        }

        val dataSet = LineDataSet(entries, "Usage in Minutes per Hour").apply {
            color = ContextCompat.getColor(this@DetailActivity, R.color.chart_color_1)
            setCircleColor(ContextCompat.getColor(this@DetailActivity, R.color.chart_color_1))
            valueTextColor = textColor // THEME FIX: Apply theme color to data values
        }

        lineChart.data = LineData(dataSet)
        lineChart.description.isEnabled = false
        lineChart.legend.textColor = textColor // THEME FIX: Apply theme color to legend
        lineChart.xAxis.apply {
            position = XAxis.XAxisPosition.BOTTOM
            granularity = 2f
            this.textColor = textColor // THEME FIX: Apply theme color to X-axis labels
        }
        lineChart.axisLeft.apply {
            axisMinimum = 0f
            this.textColor = textColor // THEME FIX: Apply theme color to Y-axis labels
        }
        lineChart.axisRight.isEnabled = false
        lineChart.animateX(1000)
        lineChart.invalidate()
    }
}