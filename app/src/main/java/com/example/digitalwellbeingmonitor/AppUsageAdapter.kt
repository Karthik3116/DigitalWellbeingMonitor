package com.example.digitalwellbeingmonitor

import android.content.Intent
import android.content.pm.PackageManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.digitalwellbeingmonitor.data.AppUsageStat

class AppUsageAdapter(private var stats: List<AppUsageStat>) :
    RecyclerView.Adapter<AppUsageAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val appIcon: ImageView = view.findViewById(R.id.ivAppIcon)
        val appName: TextView = view.findViewById(R.id.tvAppName)
        val usageTime: TextView = view.findViewById(R.id.tvUsageTime)
        val interactions: TextView = view.findViewById(R.id.tvInteractions)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.list_item_app_usage, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val stat = stats[position]
        val context = holder.itemView.context
        val packageManager = context.packageManager

        // Set the formatted stats
        holder.usageTime.text = "${stat.totalTimeInMinutes} min"
        holder.interactions.text = "${stat.scrollCount + stat.clickCount} interactions"

        // THE FIX: Use PackageManager to get the real app name and icon
        try {
            val appInfo = packageManager.getApplicationInfo(stat.packageName, 0)
            holder.appName.text = packageManager.getApplicationLabel(appInfo)
            holder.appIcon.setImageDrawable(packageManager.getApplicationIcon(appInfo))
        } catch (e: PackageManager.NameNotFoundException) {
            // Fallback to package name if app is uninstalled or can't be found
            holder.appName.text = stat.packageName
            holder.appIcon.setImageResource(R.mipmap.ic_launcher)
        }

        holder.itemView.setOnClickListener {
            val intent = Intent(context, DetailActivity::class.java).apply {
                putExtra("PACKAGE_NAME", stat.packageName)
            }
            context.startActivity(intent)
        }
    }

    override fun getItemCount() = stats.size

    fun updateData(newStats: List<AppUsageStat>) {
        this.stats = newStats
        notifyDataSetChanged()
    }
}