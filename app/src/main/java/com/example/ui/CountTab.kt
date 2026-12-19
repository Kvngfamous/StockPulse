package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.CountSubTab
import com.example.data.FormatUtils
import com.example.data.LocalizedLabels
import com.example.data.ReconciliationReasons
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

@Composable
fun CountTab(
    ui: MainUiState,
    labels: LocalizedLabels,
    viewModel: StockPulseViewModel,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SubTabBar(
            items = listOf(
                CountSubTab.COUNT to labels.stTake,
                CountSubTab.RECONCILIATION to labels.recon,
                CountSubTab.LEDGER to labels.ledger,
            ),
            selected = ui.countSubTab,
            onSelect = { viewModel.selectCountSubTab(it) },
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp),
            tagPrefix = "count_sub",
        )

        when (ui.countSubTab) {
            CountSubTab.COUNT -> StockTakingView(ui, viewModel)
            CountSubTab.RECONCILIATION -> ReconciliationView(ui, viewModel)
            CountSubTab.LEDGER -> AuditLedgerView(ui)
        }
    }
}

@Composable
private fun StockTakingView(ui: MainUiState, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val active = st.stockTakes.firstOrNull { it.id == st.activeStockTakeId } ?: st.stockTakes.firstOrNull()
    var quickCode by remember { mutableStateOf("") }
    var showScanner by remember { mutableStateOf(false) }

    if (showScanner && active != null) {
        BarcodeScannerDialog(
            title = "Scan to Count (+1)",
            subtitle = "Point at a product barcode to add +1 to the physical count",
            onScanned = { code ->
                showScanner = false
                viewModel.quickCount(active.id, code)
            },
            onDismiss = { showScanner = false },
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SpDropdownField(
                    label = "",
                    selectedText = active?.let { "${it.refCode} - ${it.title} [${it.status}]" } ?: "No sessions",
                    options = st.stockTakes.map { it.id to "${it.refCode} - ${it.title} [${it.status}]" },
                    onSelect = { viewModel.setActiveStockTake(it) },
                    enabled = st.stockTakes.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                )
                SpActionButton(
                    text = "New",
                    icon = Icons.Filled.Add,
                    onClick = { viewModel.openNewStockTake() },
                    modifier = Modifier.testTag("count_new_session_btn"),
                )
            }
        }

        if (active == null) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Checklist,
                    title = "No stock count sessions yet",
                    message = "Tap + New to count your shelf and spot shortages or overages.",
                    actionLabel = "Start Stock Count",
                    onAction = { viewModel.openNewStockTake() },
                )
            }
            return@LazyColumn
        }

        val editable = active.status == "DRAFT"
        val countedCount = active.items.count { it.countedQty != null }

        item {
            SpCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(active.refCode, fontFamily = MonoFontFamily, fontWeight = FontWeight.Bold)
                    SpBadge(
                        text = active.status,
                        tone = when (active.status) {
                            "RECONCILED" -> BadgeTone.OK
                            "COUNTED" -> BadgeTone.WARN
                            else -> BadgeTone.BLUE
                        },
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Counted $countedCount / ${active.items.size} items",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.mutedText,
                )
                Spacer(Modifier.height(8.dp))
                if (editable) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = quickCode,
                            onValueChange = { quickCode = it },
                            placeholder = { Text("SKU / barcode (+1)") },
                            leadingIcon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = "Quick count") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                viewModel.quickCount(active.id, quickCode)
                                quickCode = ""
                            }),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).testTag("count_quick_input"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = ext.cardBorder,
                            ),
                        )
                        SpActionButton(
                            text = "Scan",
                            icon = Icons.Filled.QrCodeScanner,
                            onClick = { showScanner = true },
                            modifier = Modifier.testTag("count_scan_btn"),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SpActionButton(
                        text = "Submit for Reconciliation",
                        onClick = { viewModel.submitStockTake(active.id) },
                        modifier = Modifier.fillMaxWidth().testTag("count_submit_btn"),
                    )
                } else {
                    SpActionButton(
                        text = "Open Reconciliation",
                        containerColor = ext.bulkBlue,
                        onClick = { viewModel.selectCountSubTab(CountSubTab.RECONCILIATION) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        items(active.items, key = { "${active.id}_${it.skuId}" }) { item ->
            val highlighted = ui.highlightedSkuId == item.skuId
            SpCard(
                containerColor = if (highlighted) ext.brandSoft else MaterialTheme.colorScheme.surface,
                borderColor = if (highlighted) MaterialTheme.colorScheme.primary else ext.cardBorder,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.skuCode, fontFamily = MonoFontFamily, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(item.name, style = MaterialTheme.typography.titleMedium)
                        Text("System: ${item.systemQty} ${item.unit}", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                    }
                    QtyStepper(
                        qtyText = item.countedQty?.toString().orEmpty(),
                        onDecrement = { viewModel.stepStockTakeItem(active.id, item.skuId, -1) },
                        onIncrement = { viewModel.stepStockTakeItem(active.id, item.skuId, 1) },
                        onQtyChange = { viewModel.setStockTakeItemQty(active.id, item.skuId, it) },
                        enabled = editable,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReconciliationView(ui: MainUiState, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val active = st.stockTakes.firstOrNull { it.id == st.activeStockTakeId }
        ?: st.stockTakes.firstOrNull { it.status == "COUNTED" }
        ?: st.stockTakes.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SpDropdownField(
                label = "",
                selectedText = active?.let { "${it.refCode} - ${it.title} [${it.status}]" } ?: "No sessions",
                options = st.stockTakes.map { it.id to "${it.refCode} - ${it.title} [${it.status}]" },
                onSelect = { viewModel.setActiveStockTake(it) },
                enabled = st.stockTakes.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (active == null) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Checklist,
                    title = "No stock counts yet",
                    message = "Run a physical stock count first to reconcile variances.",
                )
            }
            return@LazyColumn
        }

        var shortCount = 0
        var overCount = 0
        var netVal = 0.0
        for (i in active.items) {
            val counted = i.countedQty ?: continue
            val base = if (active.status == "RECONCILED" && i.recSysQty != null) i.recSysQty else i.systemQty
            val diff = counted - base
            netVal += diff * i.unitCost
            if (diff < 0) shortCount++ else if (diff > 0) overCount++
        }
        val editable = active.status == "COUNTED"

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiCard(
                    label = "Short / Over",
                    value = "$shortCount / $overCount",
                    valueColor = if (shortCount > 0) ext.danger else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                KpiCard(
                    label = "Cost Impact",
                    value = FormatUtils.secret(netVal, st.currency, st.sellerMode),
                    valueColor = if (netVal < 0) ext.danger else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SpActionButton(
                    text = "Export CSV",
                    outlined = true,
                    onClick = { viewModel.exportRecCsv(active.id) },
                    modifier = Modifier.weight(1f),
                )
                if (editable) {
                    SpActionButton(
                        text = "Recount",
                        outlined = true,
                        onClick = { viewModel.reopenStockTake(active.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (editable) {
                Spacer(Modifier.height(6.dp))
                SpActionButton(
                    text = "Approve & Adjust Stock",
                    onClick = { viewModel.requestApproveReconciliation(active.id) },
                    modifier = Modifier.fillMaxWidth().testTag("rec_approve_btn"),
                )
            }
        }

        items(active.items, key = { "rec_${active.id}_${it.skuId}" }) { item ->
            val base = if (active.status == "RECONCILED" && item.recSysQty != null) item.recSysQty else item.systemQty
            val diff = item.countedQty?.let { it - base }
            SpCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${item.skuCode} - ${item.name}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (diff == null) {
                        SpBadge("Uncounted", BadgeTone.MUTED)
                    } else {
                        val sign = if (diff > 0) "+" else ""
                        val impact = FormatUtils.secret(diff * item.unitCost, st.currency, st.sellerMode)
                        SpBadge(
                            text = "$sign$diff ($impact)",
                            tone = when {
                                diff == 0 -> BadgeTone.OK
                                diff < 0 -> BadgeTone.DANGER
                                else -> BadgeTone.BLUE
                            },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "System: $base • Counted: ${item.countedQty ?: "-"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ext.mutedText,
                )
                Spacer(Modifier.height(6.dp))
                SpDropdownField(
                    label = "",
                    selectedText = item.reasonCode.ifBlank { "-- Variance Reason --" },
                    options = ReconciliationReasons.ALL.map { it to it.ifBlank { "-- Variance Reason --" } },
                    onSelect = { viewModel.setRecReason(active.id, item.skuId, it) },
                    enabled = editable,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun AuditLedgerView(ui: MainUiState) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val entries = st.ledger.asReversed().take(80)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (entries.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.History,
                    title = "No audit records yet",
                    message = "Every sale, restock, reconciliation, price override, debt payment, and wallet deposit is logged here.",
                )
            }
        } else {
            items(entries, key = { it.id }) { l ->
                val isQty = l.qtyChange != null
                val rawVal = if (isQty) l.qtyChange!!.toDouble() else (l.amount ?: 0.0)
                val valText = if (isQty) {
                    "${if (l.qtyChange!! > 0) "+" else ""}${l.qtyChange}"
                } else {
                    FormatUtils.money(l.amount ?: 0.0, st.currency)
                }
                val beforeAfter = if (l.qtyBefore != null && l.qtyAfter != null) {
                    "Before: ${l.qtyBefore} -> After: ${l.qtyAfter} • "
                } else ""

                SpCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                l.skuCode ?: l.ref,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            SpBadge(l.movementType, BadgeTone.BLUE)
                        }
                        Text(
                            text = valText,
                            fontWeight = FontWeight.Bold,
                            color = if (rawVal >= 0) MaterialTheme.colorScheme.primary else ext.danger,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(l.skuName ?: l.reason, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "$beforeAfter${l.reason} • ${l.createdAt}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                }
            }
        }
    }
}
