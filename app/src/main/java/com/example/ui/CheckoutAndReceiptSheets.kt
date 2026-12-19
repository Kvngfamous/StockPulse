package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.data.FormatUtils
import com.example.data.LocalizedLabels
import com.example.data.PaymentMethod
import com.example.data.SaleReceiptData
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutSheet(
    ui: MainUiState,
    labels: LocalizedLabels,
    viewModel: StockPulseViewModel,
) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val draft = ui.checkoutDraft
    val (sub, vat, total) = viewModel.cartTotals()
    val hasEmpty = ui.cart.any { it.hasEmpty }
    val showCustomer = draft.method == PaymentMethod.CREDIT ||
        draft.method == PaymentMethod.SPLIT ||
        draft.method == PaymentMethod.WALLET ||
        (hasEmpty && draft.emptyAction == "OWES")
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissModal() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(labels.checkout, style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { viewModel.clearCart() }) {
                    Text("Clear", color = ext.danger, fontWeight = FontWeight.Bold)
                }
            }

            // Cart items with +/- steppers, editable unit price, and serial picker
            ui.cart.forEachIndexed { idx, line ->
                val sku = st.skus.firstOrNull { it.id == line.skuId }
                var priceDraft by remember(line.skuId, line.mode, line.unitPrice) {
                    mutableStateOf(
                        if (line.unitPrice % 1.0 == 0.0) line.unitPrice.toLong().toString()
                        else line.unitPrice.toString()
                    )
                }
                SpCard(contentPadding = PaddingValues(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(line.name, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            SpBadge(line.unitLabel, BadgeTone.BLUE)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Qty",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText,
                            )
                            QtyStepper(
                                qtyText = line.qty.toString(),
                                onDecrement = { viewModel.cartStep(idx, -1) },
                                onIncrement = { viewModel.cartStep(idx, 1) },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Unit Price (${st.currency}):", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                        OutlinedTextField(
                            value = priceDraft,
                            onValueChange = {
                                priceDraft = it
                                if (it.toDoubleOrNull() != null) {
                                    viewModel.editCartPrice(idx, it)
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${line.qty} × ${FormatUtils.money(line.unitPrice, st.currency)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ext.mutedText,
                        )
                        Text(
                            text = "Line Total: ${FormatUtils.money(line.qty * line.unitPrice, st.currency)}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (line.trackSerial) {
                        val serials = sku?.serials.orEmpty()
                        Spacer(Modifier.height(6.dp))
                        SpDropdownField(
                            label = "IMEI / Serial",
                            selectedText = line.serial.ifBlank { if (serials.isEmpty()) "No serials" else "Select serial" },
                            options = serials.map { it to it },
                            onSelect = { viewModel.updateCartSerial(idx, it) },
                            enabled = serials.isNotEmpty(),
                        )
                    }
                }
            }

            // Summary Box
            SpCard(containerColor = ext.surfaceAlt, contentPadding = PaddingValues(12.dp)) {
                if (st.enableVat) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal", style = MaterialTheme.typography.bodyMedium)
                        Text(FormatUtils.money(sub, st.currency), style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("VAT (${st.vatRate}%)", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                        Text(FormatUtils.money(vat, st.currency), style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Total Due", style = MaterialTheme.typography.titleMedium)
                    Text(
                        FormatUtils.money(total, st.currency),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (st.bankInfo.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Transfer: ${st.bankInfo}", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                }
            }

            // Empty Crate / Cylinder Return option
            if (hasEmpty) {
                SpCard(containerColor = ext.warnSoft, borderColor = ext.warnBorder, contentPadding = PaddingValues(10.dp)) {
                    SpDropdownField(
                        label = "Empty Crate / Cylinder Return",
                        selectedText = if (draft.emptyAction == "RETURNED") {
                            "Customer Returned Empties"
                        } else "Customer Took Empties (Owes Empties)",
                        options = listOf(
                            "RETURNED" to "Customer Returned Empties",
                            "OWES" to "Customer Took Empties (Owes Empties)",
                        ),
                        onSelect = { act -> viewModel.updateCheckoutDraft { it.copy(emptyAction = act) } },
                    )
                }
            }

            // Payment Method
            SpDropdownField(
                label = "Payment Method",
                selectedText = draft.method.label,
                options = PaymentMethod.entries.map { it to it.label },
                onSelect = { m ->
                    viewModel.updateCheckoutDraft {
                        it.copy(
                            method = m,
                            splitCash = if (m == PaymentMethod.SPLIT) "0" else it.splitCash,
                            splitBank = if (m == PaymentMethod.SPLIT) "0" else it.splitBank,
                        )
                    }
                },
            )

            // Split Payment inputs
            if (draft.method == PaymentMethod.SPLIT) {
                val cashAmt = max(0.0, draft.splitCash.toDoubleOrNull() ?: 0.0)
                val bankAmt = max(0.0, draft.splitBank.toDoubleOrNull() ?: 0.0)
                val creditRem = max(0.0, total - cashAmt - bankAmt)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = draft.splitCash,
                        onValueChange = { v -> viewModel.updateCheckoutDraft { it.copy(splitCash = v) } },
                        label = { Text("Cash") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.splitBank,
                        onValueChange = { v -> viewModel.updateCheckoutDraft { it.copy(splitBank = v) } },
                        label = { Text("Trf/POS") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = "%.2f".format(creditRem),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Credit") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Customer picker for Credit / Wallet / Split / Empties Owed
            if (showCustomer) {
                val custOptions = listOf(0 to "-- Select Customer --") + st.customers.map {
                    it.id to "${it.name} (Debt:${FormatUtils.money(it.balance, st.currency)} | Wallet:${FormatUtils.money(it.wallet, st.currency)})"
                }
                SpDropdownField(
                    label = "Select Customer",
                    selectedText = custOptions.firstOrNull { it.first == draft.selectedCustomerId }?.second
                        ?: "-- Select Customer --",
                    options = custOptions,
                    onSelect = { cid -> viewModel.updateCheckoutDraft { it.copy(selectedCustomerId = cid) } },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = draft.newCustomerName,
                        onValueChange = { v -> viewModel.updateCheckoutDraft { it.copy(newCustomerName = v) } },
                        label = { Text("Or New Customer") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.newCustomerPhone,
                        onValueChange = { v -> viewModel.updateCheckoutDraft { it.copy(newCustomerPhone = v) } },
                        label = { Text("WhatsApp / Phone") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (st.staffNames.isNotEmpty()) {
                val cashierOptions = listOf("Owner" to "Owner") + st.staffNames.map { it to it }
                SpDropdownField(
                    label = "Sold By (Cashier)",
                    selectedText = draft.cashierName.ifBlank { "Owner" },
                    options = cashierOptions,
                    onSelect = { name -> viewModel.updateCheckoutDraft { it.copy(cashierName = name) } },
                )
            }

            OutlinedTextField(
                value = draft.walkInNote,
                onValueChange = { v -> viewModel.updateCheckoutDraft { it.copy(walkInNote = v) } },
                label = { Text("Walk-in Name (Optional)") },
                placeholder = { Text("Walk-in Customer") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpActionButton(
                    text = "Back",
                    outlined = true,
                    onClick = { viewModel.dismissModal() },
                    modifier = Modifier.weight(1f),
                )
                SpActionButton(
                    text = if (draft.isPushingPos) "Waiting on POS..." else labels.completeSale,
                    enabled = !draft.isPushingPos,
                    onClick = { viewModel.completeSale() },
                    modifier = Modifier.weight(1.4f).testTag("complete_sale_btn"),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptSheet(
    data: SaleReceiptData,
    viewModel: StockPulseViewModel,
) {
    val ext = StockPulseColors.extended
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissModal() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Instant "Stock Remaining" Confirmation Box — NO PRINTER NEEDED!
            SpCard(
                containerColor = ext.brandSoft,
                borderColor = MaterialTheme.colorScheme.primary,
                contentPadding = PaddingValues(14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Sale saved",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        "Sale Saved & Stock Updated!",
                        style = MaterialTheme.typography.titleMedium,
                        color = ext.brandBadgeText,
                    )
                }
                Spacer(Modifier.height(8.dp))
                data.stockRemaining.forEach { info ->
                    val (label, tone) = when {
                        info.left <= 0 -> "FINISHED (0 left)!" to BadgeTone.DANGER
                        info.left <= info.reorderLevel -> "LOW: ${info.left} ${info.unit} left" to BadgeTone.WARN
                        else -> "${info.left} ${info.unit} left" to BadgeTone.OK
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(info.name, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                        SpBadge(text = label, tone = tone)
                    }
                }
            }

            // Big obvious Done (Next Sale) button
            SpActionButton(
                text = "Done (Next Sale)",
                onClick = { viewModel.dismissModal() },
                modifier = Modifier.fillMaxWidth().testTag("receipt_done_btn"),
            )

            // Thermal monospace receipt preview
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = ext.surfaceAlt,
                border = BorderStroke(1.dp, ext.cardBorder),
            ) {
                Text(
                    text = data.previewText,
                    fontFamily = MonoFontFamily,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(12.dp),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpActionButton(
                    text = "Send WhatsApp",
                    icon = Icons.AutoMirrored.Filled.Chat,
                    containerColor = ext.whatsapp,
                    onClick = { viewModel.triggerWhatsApp(data.whatsappUrl) },
                    modifier = Modifier.weight(1f).testTag("receipt_whatsapp_btn"),
                )
                SpActionButton(
                    text = "Print (Optional)",
                    icon = Icons.Filled.Print,
                    containerColor = ext.bulkBlue,
                    onClick = { viewModel.triggerPrintForReceipt(data) },
                    modifier = Modifier.weight(1f).testTag("receipt_print_btn"),
                )
            }

            SpActionButton(
                text = "RawBT Smart POS Print",
                outlined = true,
                onClick = { viewModel.triggerRawBtPrint(data) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
