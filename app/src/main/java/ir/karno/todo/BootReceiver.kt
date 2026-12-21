package ir.karno.todo

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.icu.util.PersianCalendar
import org.json.JSONArray

/** Restores pending local reminders after the device restarts. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val prefs = context.getSharedPreferences("karno_store", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("notifications_enabled", true)) return
        val raw = prefs.getString("tasks", "[]") ?: "[]"
        val tasks = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (index in 0 until tasks.length()) {
            val task = tasks.optJSONObject(index) ?: continue
            if (!task.optBoolean("reminder") || task.optString("status") == "انجام‌شده") continue
            try {
                val id = task.optLong("id")
                val date = task.optString("date").split("/").map { it.toInt() }
                val time = task.optString("time").split(":").map { it.toInt() }
                if (date.size != 3 || time.size != 2) continue
                val calendar = PersianCalendar().apply {
                    clear()
                    set(PersianCalendar.YEAR, date[0]); set(PersianCalendar.MONTH, date[1] - 1)
                    set(PersianCalendar.DAY_OF_MONTH, date[2]); set(PersianCalendar.HOUR_OF_DAY, time[0])
                    set(PersianCalendar.MINUTE, time[1]); set(PersianCalendar.SECOND, 0)
                }
                if (calendar.timeInMillis <= System.currentTimeMillis()) continue
                val reminderIntent = Intent(context, ReminderReceiver::class.java)
                    .putExtra("title", task.optString("title", "یادآوری کارنو"))
                    .putExtra("id", id.toInt())
                val pending = PendingIntent.getBroadcast(
                    context, id.toInt(), reminderIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calendar.timeInMillis, pending)
            } catch (_: Exception) { /* Ignore malformed task records and continue restoring others. */ }
        }
    }
}
