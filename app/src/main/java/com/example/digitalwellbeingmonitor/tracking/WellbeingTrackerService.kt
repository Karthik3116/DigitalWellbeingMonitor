package com.example.digitalwellbeingmonitor.tracking

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import androidx.core.app.NotificationCompat
import com.example.digitalwellbeingmonitor.R
import com.example.digitalwellbeingmonitor.data.AppDatabase
import com.example.digitalwellbeingmonitor.data.AppUsageEvent
import kotlinx.coroutines.*

class WellbeingTrackerService : AccessibilityService() {

    private val TAG = "WellbeingTrackerService"
    private val db by lazy { AppDatabase.getDatabase(this) }
    private val ioScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile private var currentTrackedPackage: String? = null
    @Volatile private var sessionStartTimestamp: Long = 0L

    private val lastScrollTimestamp = mutableMapOf<String, Long>()
    private val lastClickTimestamp = mutableMapOf<String, Long>()
    private val SCROLL_DEBOUNCE_MS = 750L
    private val CLICK_DEBOUNCE_MS = 500L

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "wellbeing_service_channel"
        private const val NOTIFICATION_ID = 1001

        // THE FIX: We use the raw integer value of TYPE_VIEW_PAGE_SCROLLED (which is 131072)
        // to ensure the app compiles on all SDK versions.
        private const val TYPE_VIEW_PAGE_SCROLLED_COMPAT = 131072
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val info = AccessibilityServiceInfo().apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
                    AccessibilityEvent.TYPE_VIEW_SCROLLED or
                    AccessibilityEvent.TYPE_VIEW_CLICKED

            // Only add the page scrolled event if the device supports it
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                eventTypes = eventTypes or TYPE_VIEW_PAGE_SCROLLED_COMPAT
            }

            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            notificationTimeout = 100
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        serviceInfo = info
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                ioScope.launch {
                    val foregroundApp = getForegroundApp()
                    withContext(Dispatchers.Main) { handleAppSwitch(foregroundApp) }
                }
            }

            // Both regular scrolls and page scrolls (swipes) are handled as a "SCROLL"
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            TYPE_VIEW_PAGE_SCROLLED_COMPAT -> { // THE FIX: Use our compatible constant
                currentTrackedPackage?.let { handleScroll(it) }
            }

            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                currentTrackedPackage?.let { handleClick(it) }
            }
        }
    }

    // --- All other methods are correct and remain unchanged ---

    private fun handleScroll(packageName: String) {
        val now = System.currentTimeMillis()
        val lastScroll = lastScrollTimestamp[packageName] ?: 0L
        if (now - lastScroll >= SCROLL_DEBOUNCE_MS) {
            lastScrollTimestamp[packageName] = now
            ioScope.launch {
                db.appUsageDao().insertEvent(AppUsageEvent(packageName = packageName, eventTimestamp = now, eventType = "SCROLL"))
                Log.d(TAG, "Logged SCROLL for $packageName")
            }
        }
    }

    private fun handleClick(packageName: String) {
        val now = System.currentTimeMillis()
        val lastClick = lastClickTimestamp[packageName] ?: 0L
        if (now - lastClick >= CLICK_DEBOUNCE_MS) {
            lastClickTimestamp[packageName] = now
            ioScope.launch {
                db.appUsageDao().insertEvent(AppUsageEvent(packageName = packageName, eventTimestamp = now, eventType = "CLICK"))
                Log.d(TAG, "Logged CLICK for $packageName")
            }
        }
    }

    private fun getForegroundApp(): String? {
        var foregroundApp: String? = null
        val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val time = System.currentTimeMillis()
        val events = usageStatsManager.queryEvents(time - 1000 * 5, time)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                foregroundApp = event.packageName
            }
        }
        return foregroundApp
    }

    private fun handleAppSwitch(newPackage: String?) {
        if (newPackage == null || newPackage == currentTrackedPackage) return
        val switchTimestamp = System.currentTimeMillis()
        currentTrackedPackage?.let { previousPackage ->
            if (sessionStartTimestamp > 0) {
                val duration = switchTimestamp - sessionStartTimestamp
                if (duration > 2000L) logSessionEnd(previousPackage, duration)
            }
        }
        if (shouldTrackApp(newPackage)) {
            currentTrackedPackage = newPackage
            sessionStartTimestamp = switchTimestamp
        } else {
            currentTrackedPackage = null
            sessionStartTimestamp = 0L
        }
    }

    private fun shouldTrackApp(packageName: String): Boolean =
        packageName != this.packageName && !packageName.contains("systemui") && !packageName.contains("launcher")

    private fun logSessionEnd(packageName: String, duration: Long) {
        ioScope.launch {
            db.appUsageDao().insertEvent(AppUsageEvent(packageName = packageName, eventTimestamp = System.currentTimeMillis(), eventType = "SESSION_END", duration = duration))
        }
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(NOTIFICATION_CHANNEL_ID, "Digital Wellbeing Monitoring", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle("Digital Wellbeing Monitor")
            .setContentText("Monitoring app usage to provide insights.")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()
    }

    override fun onInterrupt() { Log.d(TAG, "Accessibility Service interrupted") }
    override fun onDestroy() { super.onDestroy(); ioScope.cancel() }
}