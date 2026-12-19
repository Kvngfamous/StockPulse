package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FormatUtils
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
    val lowItems = st.skus.filter { it.currentQty <= it.reorderLevel }
    val expItems = st.skus.filter { FormatUtils.isExpiring(it.expiryDate) != null }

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
                trailing = "${lowItems.size + expItems.size}",
            )
        }

        if (lowItems.isEmpty() && expItems.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.CheckCircle,
                    title = labels.allHealthy,
                    message = "No sold-out, low stock, or expiring items right now.",
                )
            }
        } else {
            items(lowItems.take(6), key = { "low_${it.id}" }) { s ->
                SpCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                s.skuCode,
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                        SpBadge(
                            text = if (s.currentQty <= 0) "SOLD OUT" else "Low: ${FormatUtils.formatQty(s)}",
                            tone = if (s.currentQty <= 0) BadgeTone.DANGER else BadgeTone.WARN,
                        )
                    }
                }
            }
            items(expItems.take(4), key = { "exp_${it.id}" }) { s ->
                val status = FormatUtils.isExpiring(s.expiryDate) ?: "SOON"
                SpCard {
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
