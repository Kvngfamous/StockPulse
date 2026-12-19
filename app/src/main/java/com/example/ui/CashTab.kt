package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CashSubTab
import com.example.data.FormatUtils
import com.example.data.LocalizedLabels
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

@Composable
fun CashTab(
    ui: MainUiState,
    labels: LocalizedLabels,
    viewModel: StockPulseViewModel,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SubTabBar(
            items = listOf(
                CashSubTab.TILL to labels.dayClose,
                CashSubTab.CASHBACK to labels.posCb,
                CashSubTab.CUSTOMERS to labels.cust,
                CashSubTab.SUPPLIERS to labels.supp,
                CashSubTab.EXPENSES to labels.exp,
                CashSubTab.TAX to labels.salesTax,
            ),
            selected = ui.cashSubTab,
            onSelect = { viewModel.selectCashSubTab(it) },
            modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp),
            tagPrefix = "cash_sub",
        )

        when (ui.cashSubTab) {
            CashSubTab.TILL -> DayCloseView(ui, viewModel)
            CashSubTab.CASHBACK -> CashbackView(ui, viewModel)
            CashSubTab.CUSTOMERS -> CustomersView(ui, viewModel)
            CashSubTab.SUPPLIERS -> SuppliersView(ui, viewModel)
            CashSubTab.EXPENSES -> ExpensesView(ui, viewModel)
            CashSubTab.TAX -> SalesAndTaxView(ui, viewModel)
        }
    }
}

@Composable
private fun DayCloseView(ui: MainUiState, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val till = FormatUtils.getTillNumbers(st)
    var countedInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SpCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Tonight's Till Check", style = MaterialTheme.typography.titleMedium)
                    SpActionButton(
                        text = "Oga WA",
                        icon = Icons.AutoMirrored.Filled.Chat,
                        containerColor = ext.whatsapp,
                        onClick = { viewModel.sendOgaSummary() },
                    )
                }
                Spacer(Modifier.height(10.dp))
                TillRow("Cash Sales", "+${FormatUtils.money(till.cashSales, st.currency)}", MaterialTheme.colorScheme.primary)
                TillRow("Debts & Wallets Paid (Cash)", "+${FormatUtils.money(till.debtCashIn, st.currency)}", MaterialTheme.colorScheme.primary)
                TillRow(
                    "POS Cashback Net",
                    "${if (till.cbNet >= 0) "+" else ""}${FormatUtils.money(till.cbNet, st.currency)}",
                    MaterialTheme.colorScheme.onSurface,
                )
                TillRow(
                    "Cash Expenses & Suppliers",
                    "-${FormatUtils.money(till.expCashOut + till.suppCashOut, st.currency)}",
                    ext.danger,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = ext.cardBorder)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Expected Cash in Drawer", style = MaterialTheme.typography.titleMedium)
                    Text(
                        FormatUtils.money(till.expectedCash, st.currency),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = countedInput,
                    onValueChange = { countedInput = it },
                    label = { Text("Counted Physical Cash (${st.currency})") },
                    placeholder = { Text("Count cash in drawer") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("till_counted_input"),
                )
                Spacer(Modifier.height(8.dp))
                SpActionButton(
                    text = "Close Till Tonight",
                    onClick = {
                        viewModel.closeTill(till.expectedCash, countedInput)
                        countedInput = ""
                    },
                    modifier = Modifier.fillMaxWidth().testTag("close_till_btn"),
                )
            }
        }

        items(st.dayCloses.take(10), key = { it.id }) { dc ->
            SpCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(dc.createdAt, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Exp: ${FormatUtils.money(dc.expected, st.currency)} • Count: ${FormatUtils.money(dc.counted, st.currency)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.mutedText,
                        )
                    }
                    SpBadge(
                        text = if (dc.diff == 0.0) "Matched" else FormatUtils.money(dc.diff, st.currency),
                        tone = when {
                            dc.diff == 0.0 -> BadgeTone.OK
                            dc.diff < 0.0 -> BadgeTone.DANGER
                            else -> BadgeTone.WARN
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TillRow(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = valueColor)
    }
}

@Composable
private fun CashbackView(ui: MainUiState, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    var type by remember { mutableStateOf("WITHDRAWAL") }
    var amount by remember { mutableStateOf("") }
    var fee by remember { mutableStateOf("100") }
    var feeInCash by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SpCard {
                Text("POS Agent Withdrawal / Deposit", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SpDropdownField(
                        label = "Type",
                        selectedText = if (type == "WITHDRAWAL") "Withdrawal (Cash Out)" else "Deposit (Cash In)",
                        options = listOf("WITHDRAWAL" to "Withdrawal (Cash Out)", "DEPOSIT" to "Deposit (Cash In)"),
                        onSelect = { type = it },
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount (${st.currency})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = fee,
                        onValueChange = { fee = it },
                        label = { Text("Agent Fee (${st.currency})") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    )
                    SpDropdownField(
                        label = "Fee Paid In",
                        selectedText = if (feeInCash) "Cash (In Till)" else "Deducted on POS",
                        options = listOf(true to "Cash (In Till)", false to "Deducted on POS"),
                        onSelect = { feeInCash = it },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                SpActionButton(
                    text = "Log POS Transaction",
                    onClick = {
                        viewModel.addCashback(type, amount, fee, feeInCash)
                        amount = ""
                    },
                    modifier = Modifier.fillMaxWidth().testTag("poscb_log_btn"),
                )
            }
        }

        if (st.cashback.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.AccountBalanceWallet,
                    title = "No POS cashback transactions",
                    message = "Track POS agent cash withdrawals, deposits, and agent fees here.",
                )
            }
        } else {
            items(st.cashback.take(25), key = { it.id }) { tx ->
                SpCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(tx.type, style = MaterialTheme.typography.titleMedium)
                                SpBadge("Fee: ${FormatUtils.money(tx.fee, st.currency)}", BadgeTone.OK)
                            }
                            Text(tx.createdAt, style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                        }
                        Text(
                            "${if (tx.type == "DEPOSIT") "+" else "-"}${FormatUtils.money(tx.amount, st.currency)}",
                            fontWeight = FontWeight.Bold,
                            color = if (tx.type == "DEPOSIT") MaterialTheme.colorScheme.primary else ext.danger,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomersView(ui: MainUiState, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val ext = StockPulseColors.extended

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SpActionButton(
                text = "Add Customer",
                icon = Icons.Filled.Add,
                onClick = { viewModel.openModal(ActiveModal.AddParty("cust")) },
                modifier = Modifier.fillMaxWidth().testTag("cust_add_btn"),
            )
        }

        if (st.customers.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.People,
                    title = "No customers yet",
                    message = "Add regular buyers to track credit debts, advance layaway wallets, and empty crates.",
                )
            }
        } else {
            items(st.customers, key = { it.id }) { c ->
                val hasPhone = c.phone.replace(Regex("[^0-9]"), "").isNotEmpty()
                val msg = buildString {
                    append("Hello ${c.name}, update from ${st.shopName}: ")
                    if (c.balance > 0) append("Balance owed: ${FormatUtils.money(c.balance, st.currency)}. ")
                    if (c.wallet > 0) append("Advance Wallet: ${FormatUtils.money(c.wallet, st.currency)}. ")
                    if (c.emptiesOwed > 0) append("Empty crates/cylinders owed: ${c.emptiesOwed}. ")
                    append("Thank you!")
                }

                SpCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(c.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (c.balance > 0) SpBadge("Owes ${FormatUtils.money(c.balance, st.currency)}", BadgeTone.DANGER)
                            if (c.wallet > 0) SpBadge("Wallet ${FormatUtils.money(c.wallet, st.currency)}", BadgeTone.OK)
                            if (c.emptiesOwed > 0) SpBadge("Empties: ${c.emptiesOwed}", BadgeTone.WARN)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Bought: ${FormatUtils.money(c.totalBought, st.currency)}" +
                            if (c.layawayNote.isNotBlank()) " • Saving for: ${c.layawayNote}" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (c.balance > 0) {
                            SpActionButton(
                                text = "Pay Debt",
                                onClick = { viewModel.openModal(ActiveModal.DebtPay("cust", c.id)) },
                            )
                        }
                        SpActionButton(
                            text = "+ Wallet / Layaway",
                            containerColor = ext.bulkBlue,
                            onClick = { viewModel.openModal(ActiveModal.DebtPay("wallet", c.id)) },
                        )
                        if (c.emptiesOwed > 0) {
                            SpActionButton(
                                text = "Return Empty",
                                containerColor = ext.warn,
                                onClick = { viewModel.openModal(ActiveModal.ReturnEmpty(c.id)) },
                            )
                        }
                        if (hasPhone) {
                            SpActionButton(
                                text = "WA",
                                icon = Icons.AutoMirrored.Filled.Chat,
                                containerColor = ext.whatsapp,
                                onClick = { viewModel.triggerWhatsApp(FormatUtils.encodeWaUrl(c.phone, msg)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SuppliersView(ui: MainUiState, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val ext = StockPulseColors.extended

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SpActionButton(
                text = "Add Supplier",
                icon = Icons.Filled.Add,
                onClick = { viewModel.openModal(ActiveModal.AddParty("supp")) },
                modifier = Modifier.fillMaxWidth().testTag("supp_add_btn"),
            )
        }

        if (st.suppliers.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Store,
                    title = "No suppliers yet",
                    message = "Add distributors to track credit restocks and supplier payments.",
                )
            }
        } else {
            items(st.suppliers, key = { it.id }) { sp ->
                SpCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(sp.name, style = MaterialTheme.typography.titleMedium)
                            if (sp.phone.isNotBlank()) {
                                Text(sp.phone, style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                            }
                        }
                        Text(
                            if (sp.balance > 0) "Owe ${FormatUtils.money(sp.balance, st.currency)}" else "Settled",
                            fontWeight = FontWeight.Bold,
                            color = if (sp.balance > 0) ext.danger else MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (sp.balance > 0) {
                        Spacer(Modifier.height(8.dp))
                        SpActionButton(
                            text = "Pay Supplier",
                            onClick = { viewModel.openModal(ActiveModal.DebtPay("supp", sp.id)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpensesView(ui: MainUiState, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    var desc by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var fromTill by remember { mutableStateOf(true) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SpCard {
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Description *") },
                    placeholder = { Text("Fuel, Nylon, Dispatch") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("Amount (${st.currency}) *") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    )
                    SpDropdownField(
                        label = "Paid From",
                        selectedText = if (fromTill) "Shop Till (Cash)" else "Bank Transfer",
                        options = listOf(true to "Shop Till (Cash)", false to "Bank Transfer"),
                        onSelect = { fromTill = it },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                SpActionButton(
                    text = "Save Expense",
                    onClick = {
                        viewModel.addExpense(desc, amount, fromTill)
                        desc = ""
                        amount = ""
                    },
                    modifier = Modifier.fillMaxWidth().testTag("exp_save_btn"),
                )
            }
        }

        if (st.expenses.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.ReceiptLong,
                    title = "No expenses yet",
                    message = "Log daily shop expenses like generator fuel, nylon bags, or dispatch riders.",
                )
            }
        } else {
            items(st.expenses, key = { it.id }) { e ->
                SpCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(e.desc, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${e.createdAt} • ${if (e.fromTill) "Till Cash" else "Bank"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                        Text(
                            "-${FormatUtils.money(e.amount, st.currency)}",
                            fontWeight = FontWeight.Bold,
                            color = ext.danger,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SalesAndTaxView(ui: MainUiState, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val gross = st.sales.sumOf { it.total }
    val vatTot = st.sales.sumOf { it.vatTotal }
    val cogs = st.sales.sumOf { it.costTotal }
    val exps = st.expenses.sumOf { it.amount }
    val net = gross - vatTot - cogs - exps

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            SpCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Sales & Profit Summary", style = MaterialTheme.typography.titleMedium)
                    SpActionButton(
                        text = "Export CSV",
                        onClick = { viewModel.exportTaxCsv() },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Gross Sales: ${FormatUtils.money(gross, st.currency)} • VAT: ${if (st.enableVat) FormatUtils.money(vatTot, st.currency) else "OFF (Enable in ⚙)"}\n" +
                        "COGS: ${FormatUtils.secret(cogs, st.currency, st.sellerMode)} • Expenses: ${FormatUtils.money(exps, st.currency)}\n" +
                        "Net Profit: ${FormatUtils.secret(net, st.currency, st.sellerMode)}",
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                    color = ext.mutedText,
                )
            }
        }

        if (st.sales.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.ReceiptLong,
                    title = "No sales yet",
                    message = "Complete your first sale in the Sell tab to view receipts and profit reports.",
                )
            }
        } else {
            items(st.sales.take(30), key = { it.id }) { s ->
                SpCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${s.ref} - ${s.custName}", style = MaterialTheme.typography.titleMedium)
                        SpBadge(s.method, BadgeTone.OK)
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        s.items.joinToString(", ") { "${it.name} (${it.qty} ${it.unitLabel})" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(FormatUtils.money(s.total, st.currency), fontWeight = FontWeight.Bold)
                        val soldBy = if (s.cashierName.isNotBlank()) " • ${s.cashierName}" else ""
                        Text("${s.createdAt}$soldBy", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                    }
                }
            }
        }
    }
}
