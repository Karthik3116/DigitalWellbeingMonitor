package com.example.digitalwellbeingmonitor

import android.content.Context
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView

class HeatmapAdapter(
    private val context: Context,
    private val usageData: List<Int> // List of usage minutes for each hour
) : BaseAdapter() {

    private val inflater: LayoutInflater = LayoutInflater.from(context)

    override fun getCount(): Int = usageData.size
    override fun getItem(position: Int): Any = usageData[position]
    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: inflater.inflate(R.layout.grid_item_heatmap, parent, false)
        val textView = view.findViewById<TextView>(R.id.tvGridItem)
        val usageMinutes = usageData[position]

        // Calculate color based on usage. More usage = darker color.
        val maxUsage = (usageData.maxOrNull() ?: 60).coerceAtLeast(1)
        val intensity = (usageMinutes.toFloat() / maxUsage).coerceIn(0f, 1f)
        val alpha = (intensity * 255).toInt()

        // Using a simple blue color. More alpha = more opaque/darker.
        textView.setBackgroundColor(Color.argb(alpha, 0, 0, 255))

        return view
    }
}