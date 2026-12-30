package uz.tiyil

import android.accessibilityservice.AccessibilityService
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import java.util.Calendar

class BlockService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var current = ""
    private val check = object : Runnable {
        override fun run() {
            val limit = getSharedPreferences("limits", MODE_PRIVATE).getInt(current, 0)
            if (limit > 0 && usedToday(current) >= limit * 60000L) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                Toast.makeText(this@BlockService, "Tiyil: bugungi limit tugadi", Toast.LENGTH_LONG).show()
                current = ""
            }
            handler.postDelayed(this, 15000)
        }
    }

    private fun usedToday(pkg: String): Long {
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val now = System.currentTimeMillis()
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = manager.queryEvents(start, now)
        val e = UsageEvents.Event()
        val active = HashSet<String>()
        var from = 0L
        var total = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val screenOff = e.eventType == 16 || e.eventType == 26
            if (!screenOff && e.packageName != pkg) continue
            if (e.eventType == 1) {
                if (active.isEmpty()) from = e.timeStamp
                active.add(e.className ?: "")
            } else if (screenOff || e.eventType == 2 || e.eventType == 23) {
                if (screenOff) active.clear() else active.remove(e.className ?: "")
                if (active.isEmpty() && from > 0) { total += e.timeStamp - from; from = 0 }
            }
        }
        if (from > 0) total += now - from
        return total
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.android.systemui") return
        current = pkg
        handler.removeCallbacks(check)
        handler.post(check)
    }

    override fun onInterrupt() {}

    override fun onDestroy() { handler.removeCallbacks(check); super.onDestroy() }
}
