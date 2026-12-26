package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

data class AlertSettings(
    val notificationsEnabled: Boolean = true,
    val lowStockEnabled: Boolean = true,
    val slowMovingEnabled: Boolean = true,
    val slowMovingDays: Int = 14,
    val dailyReminderHour: Int = 9,
)

data class LowStockAlertItem(
    val sku: SkuItem,
    val isOutOfStock: Boolean,
    val suggestedBuyUnits: Int,
)

data class SlowMovingAlertItem(
    val sku: SkuItem,
    val lastSoldDate: String?,
    val daysSinceLastSale: Int?,
    val trappedCostValue: Double,
)

data class ExpiringAlertItem(
    val sku: SkuItem,
    val status: String, // EXPIRED or SOON
)

data class InventoryAlertsSnapshot(
    val slowMovingDays: Int,
    val outOfStock: List<LowStockAlertItem>,
    val lowStock: List<LowStockAlertItem>,
    val slowMoving: List<SlowMovingAlertItem>,
    val expiring: List<ExpiringAlertItem>,
    val totalTrappedCostValue: Double,
    val lowSignature: String,
    val slowSignature: String,
) {
    val allLowAndOut: List<LowStockAlertItem> get() = outOfStock + lowStock
    val totalAlertCount: Int get() = outOfStock.size + lowStock.size + slowMoving.size + expiring.size
}

object InventoryAlertEngine {
    val SLOW_MOVING_DAY_OPTIONS = listOf(7, 14, 30, 60)

    private val dateFormatPattern = "yyyy-MM-dd"

    fun compute(
        state: AppState,
        slowMovingDays: Int = 14,
        nowMs: Long = System.currentTimeMillis(),
    ): InventoryAlertsSnapshot {
        val thresholdDays = slowMovingDays.coerceAtLeast(1)
        val outOfStock = mutableListOf<LowStockAlertItem>()
        val lowStock = mutableListOf<LowStockAlertItem>()

        for (sku in state.skus) {
            if (sku.currentQty <= sku.reorderLevel) {
                val ps = sku.packSize.coerceAtLeast(1)
                val targetUnits = max(ps, sku.reorderLevel * 2 - sku.currentQty)
                val item = LowStockAlertItem(
                    sku = sku,
                    isOutOfStock = sku.currentQty <= 0,
                    suggestedBuyUnits = targetUnits,
                )
                if (sku.currentQty <= 0) outOfStock.add(item) else lowStock.add(item)
            }
        }
        outOfStock.sortBy { it.sku.name.lowercase(Locale.ROOT) }
        lowStock.sortWith(compareBy<LowStockAlertItem> { it.sku.currentQty }.thenBy { it.sku.name.lowercase(Locale.ROOT) })

        val lastSoldBySku = mutableMapOf<Int, String>()
        for (sale in state.sales) {
            val saleDate = sale.createdAt.take(10)
            if (!isValidIsoDate(saleDate)) continue
            for (line in sale.items) {
                val prev = lastSoldBySku[line.skuId]
                if (prev == null || saleDate > prev) {
                    lastSoldBySku[line.skuId] = saleDate
                }
            }
        }

        val todayStartMs = startOfDayMs(nowMs)
        val slowMoving = mutableListOf<SlowMovingAlertItem>()
        for (sku in state.skus) {
            if (sku.currentQty <= 0) continue
            val lastDate = lastSoldBySku[sku.id]
            val daysAgo = lastDate?.let { daysBetween(it, todayStartMs) }
            if (daysAgo == null || daysAgo >= thresholdDays) {
                slowMoving.add(
                    SlowMovingAlertItem(
                        sku = sku,
                        lastSoldDate = lastDate,
                        daysSinceLastSale = daysAgo,
                        trappedCostValue = sku.currentQty * sku.costPrice,
                    )
                )
            }
        }
        slowMoving.sortWith(
            compareByDescending<SlowMovingAlertItem> { it.daysSinceLastSale == null }
                .thenByDescending { it.daysSinceLastSale ?: 0 }
                .thenByDescending { it.trappedCostValue }
                .thenBy { it.sku.name.lowercase(Locale.ROOT) }
        )

        val expiring = state.skus.mapNotNull { sku ->
            val status = FormatUtils.isExpiring(sku.expiryDate) ?: return@mapNotNull null
            ExpiringAlertItem(sku = sku, status = status)
        }.sortedWith(compareBy<ExpiringAlertItem> { if (it.status == "EXPIRED") 0 else 1 }.thenBy { it.sku.expiryDate })

        val lowSig = (outOfStock + lowStock).joinToString(",") { "${it.sku.id}:${it.sku.currentQty}" }
        val slowSig = "$thresholdDays|" + slowMoving.joinToString(",") { "${it.sku.id}:${it.lastSoldDate ?: "never"}" }

        return InventoryAlertsSnapshot(
            slowMovingDays = thresholdDays,
            outOfStock = outOfStock,
            lowStock = lowStock,
            slowMoving = slowMoving,
            expiring = expiring,
            totalTrappedCostValue = slowMoving.sumOf { it.trappedCostValue },
            lowSignature = lowSig,
            slowSignature = slowSig,
        )
    }

    fun formatSlowMovingLabel(item: SlowMovingAlertItem): String {
        val days = item.daysSinceLastSale
        return if (days == null) "Not sold yet" else "No sale in ${days}d"
    }

    fun buildLowStockSummaryText(snapshot: InventoryAlertsSnapshot): String {
        val combined = snapshot.allLowAndOut
        val preview = combined.take(3).joinToString(", ") {
            val status = if (it.isOutOfStock) "0 left" else "${it.sku.currentQty} ${it.sku.unit}"
            "${it.sku.name} ($status)"
        }
        val extra = if (combined.size > 3) " +${combined.size - 3} more" else ""
        return preview + extra
    }

    fun buildLowStockLines(snapshot: InventoryAlertsSnapshot): List<String> =
        snapshot.allLowAndOut.take(5).map {
            val status = if (it.isOutOfStock) "SOLD OUT" else "${it.sku.currentQty} ${it.sku.unit} left (min ${it.sku.reorderLevel})"
            "${it.sku.name}: $status"
        }

    fun buildSlowMovingSummaryText(
        snapshot: InventoryAlertsSnapshot,
        currency: String,
        sellerMode: Boolean,
    ): String {
        val preview = snapshot.slowMoving.take(3).joinToString(", ") {
            val label = it.daysSinceLastSale?.let { d -> "${d}d" } ?: "no sales"
            "${it.sku.name} ($label)"
        }
        val extra = if (snapshot.slowMoving.size > 3) " +${snapshot.slowMoving.size - 3} more" else ""
        val valuePart = if (!sellerMode && snapshot.totalTrappedCostValue > 0.0) {
            " • ${FormatUtils.money(snapshot.totalTrappedCostValue, currency)} tied up"
        } else ""
        return preview + extra + valuePart
    }

    fun buildSlowMovingLines(
        snapshot: InventoryAlertsSnapshot,
        currency: String,
        sellerMode: Boolean,
    ): List<String> =
        snapshot.slowMoving.take(5).map {
            val age = formatSlowMovingLabel(it)
            val valSuffix = if (!sellerMode && it.trappedCostValue > 0.0) {
                " (${FormatUtils.money(it.trappedCostValue, currency)})"
            } else ""
            "${it.sku.name}: $age$valSuffix"
        }

    fun buildWhatsAppDigest(
        shopName: String,
        currency: String,
        sellerMode: Boolean,
        snapshot: InventoryAlertsSnapshot,
    ): String {
        val sb = StringBuilder("*$shopName - STOCK ALERTS (${FormatUtils.todayStr()})*\n")
        if (snapshot.allLowAndOut.isNotEmpty()) {
            sb.append("\n*Low / Out of Stock (${snapshot.allLowAndOut.size}):*\n")
            snapshot.allLowAndOut.take(10).forEach {
                val qty = if (it.isOutOfStock) "SOLD OUT" else "${it.sku.currentQty} ${it.sku.unit} left"
                sb.append("- ${it.sku.name}: $qty\n")
            }
        }
        if (snapshot.slowMoving.isNotEmpty()) {
            sb.append("\n*Not Sold in ${snapshot.slowMovingDays}+ Days (${snapshot.slowMoving.size}):*\n")
            snapshot.slowMoving.take(10).forEach {
                val costNote = if (!sellerMode) " • Cost: ${FormatUtils.money(it.trappedCostValue, currency)}" else ""
                sb.append("- ${it.sku.name}: ${formatSlowMovingLabel(it)}$costNote\n")
            }
        }
        if (snapshot.expiring.isNotEmpty()) {
            sb.append("\n*Expiring / Expired (${snapshot.expiring.size}):*\n")
            snapshot.expiring.take(8).forEach {
                sb.append("- ${it.sku.name}: ${it.status} (${it.sku.expiryDate})\n")
            }
        }
        if (snapshot.totalAlertCount == 0) {
            sb.append("\nAll stock looks healthy today.")
        }
        return sb.toString().trim()
    }

    private fun isValidIsoDate(raw: String): Boolean =
        raw.length == 10 && raw[4] == '-' && raw[7] == '-'

    private fun startOfDayMs(timeMs: Long): Long {
        val fmt = SimpleDateFormat(dateFormatPattern, Locale.US)
        val dayStr = fmt.format(Date(timeMs))
        return fmt.parse(dayStr)?.time ?: timeMs
    }

    private fun daysBetween(isoDate: String, todayStartMs: Long): Int? {
        return runCatching {
            val fmt = SimpleDateFormat(dateFormatPattern, Locale.US)
            val dateMs = fmt.parse(isoDate)?.time ?: return null
            ((todayStartMs - dateMs) / 86_400_000L).toInt().coerceAtLeast(0)
        }.getOrNull()
    }
}
