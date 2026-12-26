package com.example

import com.example.data.AppState
import com.example.data.CartLine
import com.example.data.InventoryAlertEngine
import com.example.data.SaleRecord
import com.example.data.SkuItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class InventoryAlertEngineTest {

    private fun daysAgoIso(days: Int): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return fmt.format(Date(System.currentTimeMillis() - days * 86_400_000L))
    }

    @Test
    fun detectsOutOfStockLowStockAndSlowMovingAccurately() {
        val skus = listOf(
            SkuItem(id = 1, name = "Peak Milk", unit = "tin", costPrice = 500.0, currentQty = 0, reorderLevel = 5),
            SkuItem(id = 2, name = "Indomie Pack", unit = "pack", costPrice = 300.0, currentQty = 3, reorderLevel = 5),
            SkuItem(id = 3, name = "Old Cable", unit = "pcs", costPrice = 1000.0, currentQty = 4, reorderLevel = 1),
            SkuItem(id = 4, name = "Fresh Bread", unit = "loaf", costPrice = 700.0, currentQty = 10, reorderLevel = 2),
            SkuItem(id = 5, name = "Never Sold Lamp", unit = "pcs", costPrice = 2000.0, currentQty = 2, reorderLevel = 1),
        )
        val sales = listOf(
            SaleRecord(
                id = 10,
                createdAt = "${daysAgoIso(2)} 10:00",
                items = listOf(CartLine(skuId = 4, skuCode = "B1", name = "Fresh Bread", qty = 2)),
            ),
            SaleRecord(
                id = 11,
                createdAt = "${daysAgoIso(20)} 14:30",
                items = listOf(CartLine(skuId = 3, skuCode = "C1", name = "Old Cable", qty = 1)),
            ),
        )
        val snap = InventoryAlertEngine.compute(AppState(skus = skus, sales = sales), slowMovingDays = 14)

        assertEquals(listOf(1), snap.outOfStock.map { it.sku.id })
        assertEquals(listOf(2), snap.lowStock.map { it.sku.id })
        // Slow moving excludes out-of-stock (#1) and recently sold (#4). Includes #5 (never sold), #3 (20d), and #2 (in stock, never sold).
        assertEquals(listOf(5, 2, 3), snap.slowMoving.map { it.sku.id })
        assertEquals(8900.0, snap.totalTrappedCostValue, 0.01)
    }

    @Test
    fun sellerModeHidesTrappedCostInNotificationSummaryAndDigest() {
        val sku = SkuItem(id = 9, name = "Power Bank", unit = "pcs", costPrice = 10000.0, currentQty = 3, reorderLevel = 1)
        val snap = InventoryAlertEngine.compute(AppState(skus = listOf(sku)), slowMovingDays = 14)

        val ownerSummary = InventoryAlertEngine.buildSlowMovingSummaryText(snap, "₦", sellerMode = false)
        val sellerSummary = InventoryAlertEngine.buildSlowMovingSummaryText(snap, "₦", sellerMode = true)
        assertTrue(ownerSummary.contains("30,000"))
        assertFalse(sellerSummary.contains("30,000"))

        val sellerDigest = InventoryAlertEngine.buildWhatsAppDigest("My Shop", "₦", sellerMode = true, snap)
        assertFalse(sellerDigest.contains("30,000"))
    }
}
