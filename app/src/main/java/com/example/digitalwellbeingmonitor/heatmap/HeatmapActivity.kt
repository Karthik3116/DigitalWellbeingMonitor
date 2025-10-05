package com.example.digitalwellbeingmonitor.heatmap

import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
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

class HeatmapActivity : AppCompatActivity() {

    private val db by lazy { AppDatabase.getDatabase(this) }
    private lateinit var grid: GridLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        grid = GridLayout(this).apply {
            columnCount = 7
            rowCount = 5
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setPadding(12,12,12,12)
        }
        setContentView(grid)

        // Optional: get package from intent extras to show single-app heatmap
        val pkg = intent.getStringExtra("packageName")
        buildHeatmap(pkg)
    }

    private fun buildHeatmap(packageFilter: String?) {
        CoroutineScope(Dispatchers.IO).launch {
            val now = System.currentTimeMillis()
            val start = now - 30L * 24L * 60L * 60L * 1000L
            val events = db.appUsageDao().getAllEventsSince(start).value ?: emptyList()
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
            val counts = mutableMapOf<String, Int>()
            val cal = Calendar.getInstance()
            for (i in 29 downTo 0) {
                cal.timeInMillis = System.currentTimeMillis() - i * 24L * 60L * 60L * 1000L
                counts[sdf.format(cal.time)] = 0
            }
            events.filter { packageFilter == null || it.packageName == packageFilter }
                .forEach {
                    val k = sdf.format(Date(it.eventTimestamp))
                    counts[k] = (counts[k] ?: 0) + 1
                }

            val max = counts.values.maxOrNull() ?: 1
            withContext(Dispatchers.Main) {
                grid.removeAllViews()
                counts.keys.sorted().forEach { date ->
                    val v = TextView(this@HeatmapActivity).apply {
                        val cnt = counts[date] ?: 0
                        text = ""
                        val intensity = if (max == 0) 0f else cnt.toFloat() / max.toFloat()
                        val color = interpolateColor(Color.parseColor("#FFFFFF"), Color.parseColor("#FF5722"), intensity)
                        setBackgroundColor(color)
                        val params = GridLayout.LayoutParams().apply {
                            width = 0
                            height = 120
                            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                            setMargins(6,6,6,6)
                        }
                        layoutParams = params
                    }
                    grid.addView(v)
                }
            }
        }
    }

    private fun interpolateColor(from: Int, to: Int, fraction: Float): Int {
        val r = Color.red(from) + ((Color.red(to) - Color.red(from)) * fraction).toInt()
        val g = Color.green(from) + ((Color.green(to) - Color.green(from)) * fraction).toInt()
        val b = Color.blue(from) + ((Color.blue(to) - Color.blue(from)) * fraction).toInt()
        return Color.rgb(r.coerceIn(0,255), g.coerceIn(0,255), b.coerceIn(0,255))
    }
}
