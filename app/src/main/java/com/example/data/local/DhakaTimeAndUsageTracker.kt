package com.example.data.local

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Local-only Bangladesh time (Asia/Dhaka, UTC+6) and daily conversation counter.
 *
 * Guarantees:
 * - Always uses Asia/Dhaka (UTC+6) timezone regardless of device timezone.
 * - Stored strictly on-device in SharedPreferences; NEVER sent to cloud or Gemini memory.
 * - Keeps only the last [KEEP_DAYS] days and automatically prunes older dates.
 */
object DhakaTimeAndUsageTracker {
    const val DHAKA_TIMEZONE_ID = "Asia/Dhaka"
    const val KEEP_DAYS = 7
    private const val PREFS_NAME = "jarvis_local_usage_dhaka_v1"
    private const val KEY_DAILY_COUNTS_JSON = "daily_counts_json"

    val dhakaTimeZone: TimeZone
        get() = TimeZone.getTimeZone(DHAKA_TIMEZONE_ID)

    fun formatDateKey(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = dhakaTimeZone
        return fmt.format(Date(epochMs))
    }

    fun formatTimeLabel(epochMs: Long): String {
        val fmt = SimpleDateFormat("hh:mm a", Locale.US)
        fmt.timeZone = dhakaTimeZone
        return fmt.format(Date(epochMs))
    }

    fun formatDateTimeLabel(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fmt.timeZone = dhakaTimeZone
        return "${fmt.format(Date(epochMs))} BST"
    }

    fun computeCutoffDateKey(todayEpochMs: Long, keepDays: Int = KEEP_DAYS): String {
        val safeDays = keepDays.coerceAtLeast(1)
        val cal = Calendar.getInstance(dhakaTimeZone, Locale.US)
        cal.timeInMillis = todayEpochMs
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        cal.add(Calendar.DAY_OF_YEAR, -(safeDays - 1))
        return formatDateKey(cal.timeInMillis)
    }

    /**
     * Pure helper that keeps only date keys >= cutoffKey (last [keepDays] days in Asia/Dhaka).
     */
    fun pruneMapToRecentDays(
        counts: Map<String, Int>,
        todayEpochMs: Long,
        keepDays: Int = KEEP_DAYS
    ): Map<String, Int> {
        val cutoffKey = computeCutoffDateKey(todayEpochMs, keepDays)
        return counts.entries
            .filter { (k, v) -> v > 0 && k.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) && k >= cutoffKey }
            .sortedByDescending { it.key }
            .associate { it.key to it.value }
    }

    fun encodeCounts(counts: Map<String, Int>): String {
        val obj = JSONObject()
        counts.forEach { (k, v) ->
            if (v > 0) obj.put(k, v)
        }
        return obj.toString()
    }

    fun decodeCounts(json: String?): Map<String, Int> {
        if (json.isNullOrBlank()) return emptyMap()
        return try {
            val obj = JSONObject(json)
            val map = LinkedHashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optInt(key, 0)
                if (value > 0) map[key] = value
            }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    /**
     * Natural first greeting helper so Maya starts cleanly without repeating
     * previous days' conversations or asking the exact same line repeatedly in one session.
     */
    fun pickNaturalGreeting(
        isBengali: Boolean,
        alreadyAskedInSession: Boolean
    ): String {
        return if (isBengali) {
            if (alreadyAskedInSession) "বলুন, শুনছি।" else "কেমন আছো?"
        } else {
            if (alreadyAskedInSession) "I'm listening." else "How are you?"
        }
    }

    fun recordTurn(context: Context, epochMs: Long = System.currentTimeMillis()): Int {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_DAILY_COUNTS_JSON, null)
        val existing = decodeCounts(raw).toMutableMap()
        val todayKey = formatDateKey(epochMs)
        existing[todayKey] = (existing[todayKey] ?: 0) + 1
        val pruned = pruneMapToRecentDays(existing, epochMs, KEEP_DAYS)
        prefs.edit().putString(KEY_DAILY_COUNTS_JSON, encodeCounts(pruned)).apply()
        return pruned[todayKey] ?: 0
    }

    fun getRecentCounts(context: Context, epochMs: Long = System.currentTimeMillis()): Map<String, Int> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val decoded = decodeCounts(prefs.getString(KEY_DAILY_COUNTS_JSON, null))
        val pruned = pruneMapToRecentDays(decoded, epochMs, KEEP_DAYS)
        if (pruned.size != decoded.size) {
            prefs.edit().putString(KEY_DAILY_COUNTS_JSON, encodeCounts(pruned)).apply()
        }
        return pruned
    }

    fun getTodayCount(context: Context, epochMs: Long = System.currentTimeMillis()): Int {
        val todayKey = formatDateKey(epochMs)
        return getRecentCounts(context, epochMs)[todayKey] ?: 0
    }

    fun clearAll(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_DAILY_COUNTS_JSON).apply()
    }
}
