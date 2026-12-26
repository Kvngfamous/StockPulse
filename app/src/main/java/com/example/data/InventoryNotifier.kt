package com.example.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import java.util.Calendar

object InventoryNotifier {
    const val CHANNEL_ID = "stockpulse_inventory_alerts"
    const val EXTRA_OPEN_ALERTS = "open_alerts"
    const val EXTRA_ALERT_FILTER = "alert_filter"

    private const val NOTIF_ID_LOW = 4101
    private const val NOTIF_ID_SLOW = 4102
    private const val ALARM_REQUEST_CODE = 4200

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notif_channel_inventory_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.notif_channel_inventory_desc)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun needsRuntimePermission(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun evaluateAndNotify(
        context: Context,
        state: AppState,
        snapshot: InventoryAlertsSnapshot,
        prefs: AlertPrefs,
        force: Boolean = false,
    ): Int {
        val settings = prefs.loadSettings()
        prefs.saveCachedSummary(
            CachedAlertSummary(
                shopName = state.shopName.ifBlank { "StockPulse NG" },
                lowCount = snapshot.lowStock.size,
                outCount = snapshot.outOfStock.size,
                lowSummaryText = if (snapshot.allLowAndOut.isNotEmpty()) {
                    InventoryAlertEngine.buildLowStockSummaryText(snapshot)
                } else "",
                slowCount = snapshot.slowMoving.size,
                slowDays = snapshot.slowMovingDays,
                slowSummaryText = if (snapshot.slowMoving.isNotEmpty()) {
                    InventoryAlertEngine.buildSlowMovingSummaryText(
                        snapshot = snapshot,
                        currency = state.currency,
                        sellerMode = state.sellerMode,
                    )
                } else "",
                updatedAtMs = System.currentTimeMillis(),
            )
        )

        if (!settings.notificationsEnabled && !force) return 0
        if (!hasPermission(context)) return 0
        ensureChannel(context)

        var posted = 0
        val manager = NotificationManagerCompat.from(context)

        val wantLow = (settings.lowStockEnabled || force) && snapshot.allLowAndOut.isNotEmpty()
        if (wantLow && (force || prefs.shouldNotifyLow(snapshot.lowSignature))) {
            val totalLow = snapshot.allLowAndOut.size
            val title = if (snapshot.outOfStock.isNotEmpty()) {
                "${state.shopName}: ${snapshot.outOfStock.size} sold out, ${snapshot.lowStock.size} low"
            } else {
                "${state.shopName}: $totalLow item(s) going low"
            }
            val summary = InventoryAlertEngine.buildLowStockSummaryText(snapshot)
            val lines = InventoryAlertEngine.buildLowStockLines(snapshot)
            postInboxNotification(
                context = context,
                manager = manager,
                notifId = NOTIF_ID_LOW,
                title = title,
                summary = summary,
                lines = lines,
                filterTag = "LOW",
            )
            prefs.markLowNotified(snapshot.lowSignature)
            posted++
        }

        val wantSlow = (settings.slowMovingEnabled || force) && snapshot.slowMoving.isNotEmpty()
        if (wantSlow && (force || prefs.shouldNotifySlow(snapshot.slowSignature))) {
            val title = "${state.shopName}: ${snapshot.slowMoving.size} item(s) not sold in ${snapshot.slowMovingDays}+ days"
            val summary = InventoryAlertEngine.buildSlowMovingSummaryText(
                snapshot = snapshot,
                currency = state.currency,
                sellerMode = state.sellerMode,
            )
            val lines = InventoryAlertEngine.buildSlowMovingLines(
                snapshot = snapshot,
                currency = state.currency,
                sellerMode = state.sellerMode,
            )
            postInboxNotification(
                context = context,
                manager = manager,
                notifId = NOTIF_ID_SLOW,
                title = title,
                summary = summary,
                lines = lines,
                filterTag = "SLOW",
            )
            prefs.markSlowNotified(snapshot.slowSignature)
            posted++
        }

        return posted
    }

    fun postFromCache(context: Context): Int {
        val prefs = AlertPrefs(context)
        val settings = prefs.loadSettings()
        if (!settings.notificationsEnabled || !hasPermission(context)) return 0
        val cache = prefs.loadCachedSummary()
        ensureChannel(context)
        val manager = NotificationManagerCompat.from(context)
        var posted = 0

        val totalLow = cache.lowCount + cache.outCount
        if (settings.lowStockEnabled && totalLow > 0 && cache.lowSummaryText.isNotBlank()) {
            val title = if (cache.outCount > 0) {
                "${cache.shopName}: ${cache.outCount} sold out, ${cache.lowCount} low"
            } else {
                "${cache.shopName}: $totalLow item(s) going low"
            }
            postInboxNotification(
                context = context,
                manager = manager,
                notifId = NOTIF_ID_LOW,
                title = title,
                summary = cache.lowSummaryText,
                lines = listOf(cache.lowSummaryText),
                filterTag = "LOW",
            )
            posted++
        }

        if (settings.slowMovingEnabled && cache.slowCount > 0 && cache.slowSummaryText.isNotBlank()) {
            val title = "${cache.shopName}: ${cache.slowCount} item(s) not sold in ${cache.slowDays}+ days"
            postInboxNotification(
                context = context,
                manager = manager,
                notifId = NOTIF_ID_SLOW,
                title = title,
                summary = cache.slowSummaryText,
                lines = listOf(cache.slowSummaryText),
                filterTag = "SLOW",
            )
            posted++
        }

        return posted
    }

    fun scheduleDailyReminder(context: Context, settings: AlertSettings) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pendingIntent = buildAlarmPendingIntent(context)
        alarmManager.cancel(pendingIntent)

        if (!settings.notificationsEnabled || (!settings.lowStockEnabled && !settings.slowMovingEnabled)) {
            return
        }

        val triggerCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, settings.dailyReminderHour.coerceIn(6, 21))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 60_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        runCatching {
            alarmManager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                triggerCal.timeInMillis,
                AlarmManager.INTERVAL_DAY,
                pendingIntent,
            )
        }
    }

    private fun buildAlarmPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, InventoryAlertReceiver::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, ALARM_REQUEST_CODE, intent, flags)
    }

    private fun postInboxNotification(
        context: Context,
        manager: NotificationManagerCompat,
        notifId: Int,
        title: String,
        summary: String,
        lines: List<String>,
        filterTag: String,
    ) {
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ALERTS, true)
            putExtra(EXTRA_ALERT_FILTER, filterTag)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val inboxStyle = NotificationCompat.InboxStyle().setBigContentTitle(title)
        lines.forEach { inboxStyle.addLine(it) }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(inboxStyle)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()

        runCatching {
            manager.notify(notifId, notification)
        }
    }
}
