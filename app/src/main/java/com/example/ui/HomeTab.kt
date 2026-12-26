package com.example.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FormatUtils
import com.example.data.InventoryAlertEngine
import com.example.data.LocalizedLabels
import com.example.data.MainTab
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

@Composable
fun HomeTab(
    ui: MainUiState,
    labels: LocalizedLabels,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    viewModel: StockPulseViewModel,
) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val td = FormatUtils.todayStr()
    val todaySales = st.sales.filter { it.createdAt.startsWith(td) }
    val rev = todaySales.sumOf { it.total }
    val cogs = todaySales.sumOf { it.costTotal }
    val expToday = st.expenses.filter { it.createdAt.startsWith(td) }.sumOf { it.amount }
    val cbFees = st.cashback.filter { it.createdAt.startsWith(td) }.sumOf { it.fee }
    val profit = rev - cogs - expToday + cbFees
    val till = FormatUtils.getTillNumbers(st)
    val custDebt = st.customers.sumOf { it.balance }
    val emptiesTotal = st.customers.sumOf { it.emptiesOwed }
    val snapshot = ui.alertsSnapshot
    val lowItems = snapshot.allLowAndOut
    val slowItems = snapshot.slowMoving
    val expItems = snapshot.expiring

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KpiCard(
                    label = labels.tSales,
                    value = FormatUtils.money(rev, st.currency),
                    subtext = "${todaySales.size} sale(s)",
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = labels.tillCash,
                    value = FormatUtils.money(till.expectedCash, st.currency),
                    subtext = "POS/Trf: ${FormatUtils.money(till.bankSales, st.currency)}",
                    valueColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KpiCard(
                    label = labels.netProf,
                    value = FormatUtils.secret(profit, st.currency, st.sellerMode),
                    subtext = "POS Fees: ${FormatUtils.money(cbFees, st.currency)}",
                    valueColor = if (profit >= 0) MaterialTheme.colorScheme.primary else ext.danger,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = labels.debtOwe,
                    value = FormatUtils.money(custDebt, st.currency),
                    subtext = "Empties: $emptiesTotal",
                    valueColor = ext.danger,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Spacer(Modifier.height(2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpActionButton(
                    text = labels.newSale,
                    icon = Icons.Filled.ShoppingCart,
                    onClick = { viewModel.selectTab(MainTab.SELL) },
                    modifier = Modifier.weight(1f).testTag("home_new_sale_btn"),
                )
                SpActionButton(
                    text = labels.countShelf,
                    icon = Icons.Filled.Checklist,
                    containerColor = ext.bulkBlue,
                    onClick = { viewModel.selectTab(MainTab.COUNT) },
                    modifier = Modifier.weight(1f).testTag("home_count_shelf_btn"),
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpActionButton(
                    text = labels.marketRun,
                    icon = Icons.Filled.ShoppingBag,
                    containerColor = ext.warn,
                    onClick = { viewModel.openModal(ActiveModal.MarketRun) },
                    modifier = Modifier.weight(1f).testTag("home_market_run_btn"),
                )
                SpActionButton(
                    text = labels.ogaWa,
                    icon = Icons.AutoMirrored.Filled.Chat,
                    containerColor = ext.whatsapp,
                    onClick = { viewModel.sendOgaSummary() },
                    modifier = Modifier.weight(1f).testTag("home_oga_wa_btn"),
                )
            }
        }

        if (st.skus.isEmpty()) {
            item {
                Spacer(Modifier.height(4.dp))
                EmptyStateCard(
                    icon = Icons.Filled.Storefront,
                    title = "Start Fast with Demo Store",
                    message = "Load Peak Milk, Indomie, Malta Guinness & Oraimo PowerBank to test POS, cartons, voice sell, empties, and low-stock alerts.",
                    actionLabel = "Load Demo Store",
                    onAction = { viewModel.requestSeedDemo() },
                )
            }
        }

        item {
            SectionHeader(
                title = labels.alerts,
                trailing = "${snapshot.totalAlertCount}",
            )
        }

        if (st.skus.isNotEmpty()) {
            item {
                SpCard(
                    containerColor = if (snapshot.totalAlertCount > 0) ext.surfaceAlt else MaterialTheme.colorScheme.surface,
                    borderColor = if (lowItems.any { it.isOutOfStock }) ext.dangerBorder else ext.cardBorder,
                    contentPadding = PaddingValues(11.dp),
                    modifier = Modifier
                        .clickable { viewModel.openInventoryAlerts() }
                        .testTag("home_alerts_summary_card"),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.NotificationsActive,
                                contentDescription = "Stock and sales alerts",
                                tint = if (snapshot.totalAlertCount > 0) ext.warn else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column {
                                Text("Stock & Sales Alerts", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = if (!hasNotificationPermission) {
                                        "Tap to turn on phone notifications"
                                    } else if (ui.alertSettings.notificationsEnabled) {
                                        "Alerts active • Slow-moving after ${snapshot.slowMovingDays}d"
                                    } else {
                                        "Phone alerts paused • Tap to manage"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.mutedText,
                                )
                            }
                        }
                        SpActionButton(
                            text = if (!hasNotificationPermission) "Enable" else "View",
                            outlined = hasNotificationPermission,
                            onClick = {
                                if (!hasNotificationPermission) {
                                    onRequestNotificationPermission()
                                } else {
                                    viewModel.openInventoryAlerts()
                                }
                            },
                            modifier = Modifier.testTag("home_alerts_action_btn"),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SpBadge(
                            text = "Low: ${lowItems.size}",
                            tone = if (lowItems.any { it.isOutOfStock }) BadgeTone.DANGER else if (lowItems.isNotEmpty()) BadgeTone.WARN else BadgeTone.OK,
                        )
                        SpBadge(
                            text = "Not Sold (${snapshot.slowMovingDays}d+): ${slowItems.size}",
                            tone = if (slowItems.isNotEmpty()) BadgeTone.BLUE else BadgeTone.OK,
                        )
                        if (expItems.isNotEmpty()) {
                            SpBadge(
                                text = "Exp: ${expItems.size}",
                                tone = if (expItems.any { it.status == "EXPIRED" }) BadgeTone.DANGER else BadgeTone.WARN,
                            )
                        }
                    }
                }
            }
        }

        if (snapshot.totalAlertCount == 0) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.CheckCircle,
                    title = labels.allHealthy,
                    message = "No sold-out, low stock, slow-moving, or expiring items right now.",
                )
            }
        } else {
            items(lowItems.take(4), key = { "low_${it.sku.id}" }) { item ->
                val s = item.sku
                SpCard(
                    modifier = Modifier.clickable { viewModel.openInventoryAlerts("LOW") },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Min ${s.reorderLevel} ${s.unit} • ${s.skuCode}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                        SpBadge(
                            text = if (item.isOutOfStock) "SOLD OUT" else "Low: ${FormatUtils.formatQty(s)}",
                            tone = if (item.isOutOfStock) BadgeTone.DANGER else BadgeTone.WARN,
                        )
                    }
                }
            }
            items(slowItems.take(3), key = { "slow_${it.sku.id}" }) { item ->
                val s = item.sku
                SpCard(
                    modifier = Modifier.clickable { viewModel.openInventoryAlerts("SLOW") },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.HourglassEmpty,
                                contentDescription = "Slow moving item",
                                tint = ext.bulkBlue,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${FormatUtils.formatQty(s)} • Tied up: ${FormatUtils.secret(item.trappedCostValue, st.currency, st.sellerMode)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.mutedText,
                                )
                            }
                        }
                        SpBadge(
                            text = InventoryAlertEngine.formatSlowMovingLabel(item),
                            tone = BadgeTone.BLUE,
                        )
                    }
                }
            }
            items(expItems.take(3), key = { "exp_${it.sku.id}" }) { item ->
                val s = item.sku
                val status = item.status
                SpCard(
                    modifier = Modifier.clickable { viewModel.openInventoryAlerts("EXP") },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            Text(
                                "Exp: ${s.expiryDate}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                        SpBadge(
                            text = status,
                            tone = if (status == "EXPIRED") BadgeTone.DANGER else BadgeTone.WARN,
                        )
                    }
                }
            }
        }
    }
}
