package uz.tiyil

import android.app.Activity
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import java.util.Calendar

class MainActivity : Activity() {
    private var days = 1
    private class Usage(var ms: Long = 0, var opens: Int = 0)

    override fun onResume() { super.onResume(); show() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun text(s: String, size: Float) = TextView(this).apply {
        text = s; textSize = size; setPadding(0, dp(6), 0, dp(6))
    }

    private fun button(s: String, action: () -> Unit) = Button(this).apply {
        text = s; setOnClickListener { action() }
    }

    private fun allowed(): Boolean {
        val ops = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun load(): Map<String, Usage> {
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val start = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -(days - 1))
        }.timeInMillis

        val result = HashMap<String, Usage>()
        val active = HashMap<String, MutableSet<String>>()
        val since = HashMap<String, Long>()
        var last = ""

        fun close(pkg: String, time: Long) {
            val from = since.remove(pkg) ?: return
            val length = time - maxOf(from, start)
            if (length > 0) result.getOrPut(pkg) { Usage() }.ms += length
        }

        val events = manager.queryEvents(start - 3 * 60 * 60 * 1000, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val pkg = e.packageName
            val name = e.className ?: ""
            when (e.eventType) {
                1 -> { // ilova ochildi
                    active.getOrPut(pkg) { HashSet() }.add(name)
                    since.putIfAbsent(pkg, e.timeStamp)
                    if (pkg != last && e.timeStamp >= start) result.getOrPut(pkg) { Usage() }.opens++
                    last = pkg
                }
                2, 23 -> { // ilova yopildi
                    active[pkg]?.remove(name)
                    if (active[pkg].isNullOrEmpty()) close(pkg, e.timeStamp)
                }
                16, 26 -> { // ekran yoki telefon o'chdi
                    since.keys.toList().forEach { close(it, e.timeStamp) }
                    active.clear()
                    last = ""
                }
            }
        }
        since.keys.toList().forEach { close(it, now) }

        // bosh ekran hisobga kirmaydi
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        packageManager.queryIntentActivities(home, 0).forEach { result.remove(it.activityInfo.packageName) }
        return result
    }

    private fun time(ms: Long): String {
        val m = ms / 60000
        return if (m >= 60) "${m / 60} soat ${m % 60} daqiqa" else "$m daqiqa"
    }

    private fun setLimit(pkg: String, label: String) {
        val minutes = intArrayOf(0, 15, 30, 60, 120)
        val names = arrayOf("Limitsiz", "15 daqiqa", "30 daqiqa", "1 soat", "2 soat")
        android.app.AlertDialog.Builder(this).setTitle("$label: kunlik limit")
            .setItems(names) { _, i ->
                getSharedPreferences("limits", MODE_PRIVATE).edit().putInt(pkg, minutes[i]).apply()
                Toast.makeText(this, "Saqlandi: ${names[i]}", Toast.LENGTH_SHORT).show()
            }.show()
    }

    private fun show() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(20))
        }
        setContentView(ScrollView(this).apply { addView(page) })
        page.addView(text("Tiyil", 28f))

        if (!allowed()) {
            page.addView(text("Statistikani ko'rsatish uchun ruxsat kerak. Ro'yxatdan Tiyil'ni tanlab, ruxsatni yoqing.", 16f))
            page.addView(button("Ruxsat berish") { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) })
            return
        }

        val tabs = LinearLayout(this)
        tabs.addView(button("Bugun") { days = 1; show() }, LinearLayout.LayoutParams(0, -2, 1f))
        tabs.addView(button("Hafta") { days = 7; show() }, LinearLayout.LayoutParams(0, -2, 1f))
        page.addView(tabs)

        page.addView(text("Limit qo'yish uchun ilovani bosing.", 14f))
        page.addView(button("Bloklashni yoqish") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        val usage = load()
        page.addView(text((if (days == 1) "Bugun: " else "7 kun: ") + time(usage.values.sumOf { it.ms }), 22f))

        val list = usage.entries.filter { it.value.ms > 5 * 60000 }.sortedByDescending { it.value.ms }
        if (list.isEmpty()) page.addView(text("5 daqiqadan ko'p ishlatilgan ilova yo'q.", 16f))

        for ((pkg, u) in list) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(10), 0, dp(10)) }
            val info = try { packageManager.getApplicationInfo(pkg, 0) } catch (e: Exception) { null }
            val icon = ImageView(this)
            info?.let { icon.setImageDrawable(packageManager.getApplicationIcon(it)) }
            row.addView(icon, LinearLayout.LayoutParams(dp(44), dp(44)))
            val label = info?.let { packageManager.getApplicationLabel(it).toString() } ?: pkg
            row.addView(text("$label\n${time(u.ms)} · ${u.opens} marta ochilgan", 16f).apply { setPadding(dp(14), 0, 0, 0) })
            row.setOnClickListener { setLimit(pkg, label) }
            page.addView(row)
        }
    }
}
