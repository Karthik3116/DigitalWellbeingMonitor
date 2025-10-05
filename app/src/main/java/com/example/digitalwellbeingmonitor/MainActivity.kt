package com.example.digitalwellbeingmonitor

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.ImageView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.digitalwellbeingmonitor.data.AppDatabase
import com.example.digitalwellbeingmonitor.data.AppUsageStat
import com.example.digitalwellbeingmonitor.tracking.WellbeingTrackerService
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var permissionCard: CardView
    private lateinit var btnRequestUsage: Button
    private lateinit var ivUsageCheck: ImageView
    private lateinit var btnRequestAccessibility: Button
    private lateinit var ivAccessCheck: ImageView
    private lateinit var btnAnalysis: Button
    private lateinit var appUsageRecyclerView: RecyclerView
    private lateinit var usageAdapter: AppUsageAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Initialize all views
        permissionCard = findViewById(R.id.permissionCard)
        btnRequestUsage = findViewById(R.id.btnRequestUsagePermission)
        ivUsageCheck = findViewById(R.id.ivUsageCheck)
        btnRequestAccessibility = findViewById(R.id.btnRequestAccessibility)
        ivAccessCheck = findViewById(R.id.ivAccessCheck)
        btnAnalysis = findViewById(R.id.btnAnalysis)
        appUsageRecyclerView = findViewById(R.id.rvAppUsage)

        // Setup RecyclerView
        usageAdapter = AppUsageAdapter(emptyList())
        appUsageRecyclerView.layoutManager = LinearLayoutManager(this)
        appUsageRecyclerView.adapter = usageAdapter

        // Setup Button Listeners
        btnRequestUsage.setOnClickListener { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        btnRequestAccessibility.setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        btnAnalysis.setOnClickListener { startActivity(Intent(this, AnalysisActivity::class.java)) }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionUi()
    }

    private fun updatePermissionUi() {
        val hasUsagePerms = hasUsageStatsPermission()
        val hasAccessPerms = isAccessibilityServiceEnabled()

        // --- Logic for Step 1: Usage Stats ---
        if (hasUsagePerms) {
            btnRequestUsage.visibility = View.GONE
            ivUsageCheck.visibility = View.VISIBLE
            btnRequestAccessibility.isEnabled = true
        } else {
            btnRequestUsage.visibility = View.VISIBLE
            ivUsageCheck.visibility = View.GONE
            btnRequestAccessibility.isEnabled = false
        }

        // --- Logic for Step 2: Accessibility Service ---
        if (hasAccessPerms) {
            btnRequestAccessibility.visibility = View.GONE
            ivAccessCheck.visibility = View.VISIBLE
        } else {
            btnRequestAccessibility.visibility = View.VISIBLE
            ivAccessCheck.visibility = View.GONE
        }

        // --- Logic for Overall UI ---
        if (hasUsagePerms && hasAccessPerms) {
            permissionCard.visibility = View.GONE // Hide the entire card
            loadAndProcessUsageData()
        } else {
            permissionCard.visibility = View.VISIBLE
            usageAdapter.updateData(emptyList()) // Clear data if perms are missing
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val serviceName = WellbeingTrackerService::class.java.canonicalName
        val service = "$packageName/$serviceName"
        val enabledServices = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        return enabledServices?.contains(service) == true
    }

    private fun loadAndProcessUsageData() {
        val db = AppDatabase.getDatabase(this)
        val startTime = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        db.appUsageDao().getAllEventsSince(startTime).observe(this) { events ->
            val sessionEvents = events.filter { it.eventType == "SESSION_END" }
            val scrollEvents = events.filter { it.eventType == "SCROLL" }
            val clickEvents = events.filter { it.eventType == "CLICK" }

            val usageByApp = sessionEvents.groupBy { it.packageName }
                .map { (packageName, sessionList) ->
                    val totalTimeInMinutes = TimeUnit.MILLISECONDS.toMinutes(sessionList.sumOf { it.duration })
                    val scrollCount = scrollEvents.count { it.packageName == packageName }
                    val clickCount = clickEvents.count { it.packageName == packageName }
                    AppUsageStat(packageName, totalTimeInMinutes, scrollCount, clickCount)
                }
                .sortedByDescending { it.totalTimeInMinutes }
                .take(10)
            usageAdapter.updateData(usageByApp)
        }
    }
}