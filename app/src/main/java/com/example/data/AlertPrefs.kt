package com.example.data

import android.content.Context
import androidx.core.content.edit

data class CachedAlertSummary(
    val shopName: String = "StockPulse NG",
    val lowCount: Int = 0,
    val outCount: Int = 0,
    val lowSummaryText: String = "",
    val slowCount: Int = 0,
    val slowDays: Int = 14,
    val slowSummaryText: String = "",
    val updatedAtMs: Long = 0L,
)

/**
 * Client-only preferences storing alert thresholds, notification toggles, deduplication state,
 * and the latest computed alert digest so the daily background reminder can notify while closed.
 */
class AlertPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("stockpulse_alert_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): AlertSettings = AlertSettings(
        notificationsEnabled = prefs.getBoolean(KEY_ENABLED, true),
        lowStockEnabled = prefs.getBoolean(KEY_LOW_ENABLED, true),
        slowMovingEnabled = prefs.getBoolean(KEY_SLOW_ENABLED, true),
        slowMovingDays = prefs.getInt(KEY_SLOW_DAYS, 14).takeIf { it > 0 } ?: 14,
        dailyReminderHour = prefs.getInt(KEY_REMINDER_HOUR, 9).coerceIn(6, 21),
    )

    fun saveSettings(settings: AlertSettings) {
        prefs.edit {
            putBoolean(KEY_ENABLED, settings.notificationsEnabled)
            putBoolean(KEY_LOW_ENABLED, settings.lowStockEnabled)
            putBoolean(KEY_SLOW_ENABLED, settings.slowMovingEnabled)
            putInt(KEY_SLOW_DAYS, settings.slowMovingDays.coerceAtLeast(1))
            putInt(KEY_REMINDER_HOUR, settings.dailyReminderHour.coerceIn(6, 21))
        }
    }

    fun shouldNotifyLow(signature: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (signature.isBlank()) return false
        val prevSig = prefs.getString(KEY_LAST_LOW_SIG, "").orEmpty()
        val prevAt = prefs.getLong(KEY_LAST_LOW_AT, 0L)
        if (signature != prevSig) return true
        return (nowMs - prevAt) >= ONE_DAY_MS
    }

    fun markLowNotified(signature: String, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit {
            putString(KEY_LAST_LOW_SIG, signature)
            putLong(KEY_LAST_LOW_AT, nowMs)
        }
    }

    fun shouldNotifySlow(signature: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (signature.isBlank()) return false
        val prevDay = prefs.getString(KEY_LAST_SLOW_DAY, "").orEmpty()
        val today = FormatUtils.todayStr()
        if (prevDay != today) return true
        val prevAt = prefs.getLong(KEY_LAST_SLOW_AT, 0L)
        val prevSig = prefs.getString(KEY_LAST_SLOW_SIG, "").orEmpty()
        return prevSig != signature && (nowMs - prevAt) >= SIX_HOURS_MS
    }

    fun markSlowNotified(signature: String, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit {
            putString(KEY_LAST_SLOW_SIG, signature)
            putString(KEY_LAST_SLOW_DAY, FormatUtils.todayStr())
            putLong(KEY_LAST_SLOW_AT, nowMs)
        }
    }

    fun saveCachedSummary(summary: CachedAlertSummary) {
        prefs.edit {
            putString(KEY_CACHE_SHOP, summary.shopName)
            putInt(KEY_CACHE_LOW_COUNT, summary.lowCount)
            putInt(KEY_CACHE_OUT_COUNT, summary.outCount)
            putString(KEY_CACHE_LOW_TEXT, summary.lowSummaryText)
            putInt(KEY_CACHE_SLOW_COUNT, summary.slowCount)
            putInt(KEY_CACHE_SLOW_DAYS, summary.slowDays)
            putString(KEY_CACHE_SLOW_TEXT, summary.slowSummaryText)
            putLong(KEY_CACHE_UPDATED_AT, summary.updatedAtMs)
        }
    }

    fun loadCachedSummary(): CachedAlertSummary = CachedAlertSummary(
        shopName = prefs.getString(KEY_CACHE_SHOP, "StockPulse NG").orEmpty().ifBlank { "StockPulse NG" },
        lowCount = prefs.getInt(KEY_CACHE_LOW_COUNT, 0),
        outCount = prefs.getInt(KEY_CACHE_OUT_COUNT, 0),
        lowSummaryText = prefs.getString(KEY_CACHE_LOW_TEXT, "").orEmpty(),
        slowCount = prefs.getInt(KEY_CACHE_SLOW_COUNT, 0),
        slowDays = prefs.getInt(KEY_CACHE_SLOW_DAYS, 14),
        slowSummaryText = prefs.getString(KEY_CACHE_SLOW_TEXT, "").orEmpty(),
        updatedAtMs = prefs.getLong(KEY_CACHE_UPDATED_AT, 0L),
    )

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_LOW_ENABLED = "low_enabled"
        private const val KEY_SLOW_ENABLED = "slow_enabled"
        private const val KEY_SLOW_DAYS = "slow_days"
        private const val KEY_REMINDER_HOUR = "reminder_hour"
        private const val KEY_LAST_LOW_SIG = "last_low_sig"
        private const val KEY_LAST_LOW_AT = "last_low_at"
        private const val KEY_LAST_SLOW_SIG = "last_slow_sig"
        private const val KEY_LAST_SLOW_DAY = "last_slow_day"
        private const val KEY_LAST_SLOW_AT = "last_slow_at"
        private const val KEY_CACHE_SHOP = "cache_shop"
        private const val KEY_CACHE_LOW_COUNT = "cache_low_count"
        private const val KEY_CACHE_OUT_COUNT = "cache_out_count"
        private const val KEY_CACHE_LOW_TEXT = "cache_low_text"
        private const val KEY_CACHE_SLOW_COUNT = "cache_slow_count"
        private const val KEY_CACHE_SLOW_DAYS = "cache_slow_days"
        private const val KEY_CACHE_SLOW_TEXT = "cache_slow_text"
        private const val KEY_CACHE_UPDATED_AT = "cache_updated_at"
        private const val ONE_DAY_MS = 24L * 60L * 60L * 1000L
        private const val SIX_HOURS_MS = 6L * 60L * 60L * 1000L
    }
}
