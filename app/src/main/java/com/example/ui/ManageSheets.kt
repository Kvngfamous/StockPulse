package com.example.ui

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
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Store
import com.example.data.AppLang
import com.example.data.BusinessRole
import com.example.data.FormatUtils
import com.example.data.ImageUtils
import com.example.data.SkuItem
import com.example.data.WorkspaceMode
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel
import kotlin.math.ceil
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SkuFormSheet(
    ui: MainUiState,
    editId: Int?,
    prefillBarcode: String,
    viewModel: StockPulseViewModel,
) {
    val st = ui.appState
    val existing = editId?.let { id -> st.skus.firstOrNull { it.id == id } }
    var code by remember(editId) { mutableStateOf(existing?.skuCode ?: "SKU-${(st.skus.size + 1).toString().padStart(3, '0')}") }
    var barcode by remember(editId, prefillBarcode) { mutableStateOf(existing?.barcode ?: prefillBarcode) }
    var name by remember(editId) { mutableStateOf(existing?.name.orEmpty()) }
    var category by remember(editId) { mutableStateOf(existing?.category ?: "General") }
    var shelf by remember(editId) { mutableStateOf(existing?.shelf.orEmpty()) }
    var unit by remember(editId) { mutableStateOf(existing?.unit ?: "pcs") }
    var bulkUnit by remember(editId) { mutableStateOf(existing?.bulkUnit ?: "carton") }
    var packSize by remember(editId) { mutableStateOf((existing?.packSize ?: 1).toString()) }
    var cost by remember(editId) { mutableStateOf(existing?.costPrice?.let { if (it == 0.0) "0" else it.toString() } ?: "0") }
    var sell by remember(editId) { mutableStateOf(existing?.sellingPrice?.let { if (it == 0.0) "0" else it.toString() } ?: "0") }
    var whole by remember(editId) { mutableStateOf(existing?.wholesalePrice?.let { if (it == 0.0) "0" else it.toString() } ?: "0") }
    var vip by remember(editId) { mutableStateOf(existing?.vipPrice?.let { if (it == 0.0) "0" else it.toString() } ?: "0") }
    var minPrice by remember(editId) { mutableStateOf(existing?.minPrice?.let { if (it == 0.0) "0" else it.toString() } ?: "0") }
    var bulkPrice by remember(editId) { mutableStateOf(existing?.bulkPrice?.let { if (it == 0.0) "0" else it.toString() } ?: "0") }
    var reorder by remember(editId) { mutableStateOf((existing?.reorderLevel ?: 5).toString()) }
    var openQty by remember(editId) { mutableStateOf("") }
    var editQty by remember(editId, existing?.currentQty) { mutableStateOf((existing?.currentQty ?: 0).toString()) }
    var expiry by remember(editId) { mutableStateOf(existing?.expiryDate.orEmpty()) }
    var taxable by remember(editId) { mutableStateOf(existing?.taxable ?: false) }
    var hasEmpty by remember(editId) { mutableStateOf(existing?.hasEmpty ?: false) }
    var trackSerial by remember(editId) { mutableStateOf(existing?.trackSerial ?: false) }
    var serialsText by remember(editId) { mutableStateOf(existing?.serials?.joinToString("\n").orEmpty()) }
    var photoBase64 by remember(editId) { mutableStateOf(existing?.photoBase64.orEmpty()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showBarcodeScanner by remember { mutableStateOf(false) }
    var showCameraCapture by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val encoded = ImageUtils.compressUriToBase64(context, uri)
            if (encoded != null) {
                photoBase64 = encoded
                errorMsg = null
            } else {
                errorMsg = "Could not load that image. Please try another photo."
            }
        }
    }

    if (showBarcodeScanner) {
        BarcodeScannerDialog(
            title = "Scan Product Barcode",
            subtitle = "Point camera at the barcode to fill this product field",
            onScanned = { scanned ->
                barcode = scanned
                showBarcodeScanner = false
            },
            onDismiss = { showBarcodeScanner = false },
        )
    }

    if (showCameraCapture) {
        PhotoCaptureDialog(
            title = "Snap Product Photo",
            onCaptured = { encoded ->
                photoBase64 = encoded
                errorMsg = null
                showCameraCapture = false
            },
            onDismiss = { showCameraCapture = false },
        )
    }

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissModal() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
            Text(
                if (existing != null) "Edit ${existing.skuCode}" else "Add Product / SKU",
                style = MaterialTheme.typography.titleLarge,
            )
            errorMsg?.let { Text(it, color = StockPulseColors.extended.danger, style = MaterialTheme.typography.bodyMedium) }

            SpCard(
                containerColor = StockPulseColors.extended.surfaceAlt,
                contentPadding = PaddingValues(10.dp),
            ) {
                val previewBitmap = remember(photoBase64) {
                    ImageUtils.decodeBase64ToImageBitmap(photoBase64)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (previewBitmap != null) {
                        Image(
                            bitmap = previewBitmap,
                            contentDescription = "Product photo preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Product Photo (Optional)", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Shows on Sell tiles so staff recognize items faster.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = StockPulseColors.extended.mutedText,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SpActionButton(
                        text = "Take Photo",
                        icon = Icons.Filled.CameraAlt,
                        containerColor = MaterialTheme.colorScheme.primary,
                        onClick = { showCameraCapture = true },
                        modifier = Modifier.weight(1f).testTag("sku_take_photo_btn"),
                    )
                    SpActionButton(
                        text = if (photoBase64.isBlank()) "Gallery" else "Change",
                        icon = Icons.Filled.AddPhotoAlternate,
                        outlined = true,
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("sku_pick_photo_btn"),
                    )
                }
                if (photoBase64.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    SpActionButton(
                        text = "Remove Photo",
                        icon = Icons.Filled.DeleteOutline,
                        outlined = true,
                        onClick = { photoBase64 = "" },
                        modifier = Modifier.fillMaxWidth().testTag("sku_remove_photo_btn"),
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    enabled = existing == null,
                    label = { Text("SKU Code *") },
                    singleLine = true,
                    modifier = Modifier.weight(0.9f),
                )
                OutlinedTextField(
                    value = barcode,
                    onValueChange = { barcode = it },
                    label = { Text("Barcode") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(
                            onClick = { showBarcodeScanner = true },
                            modifier = Modifier.testTag("sku_scan_barcode_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.QrCodeScanner,
                                contentDescription = "Scan barcode with camera",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                    modifier = Modifier.weight(1.1f),
                )
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Product Name *") },
                placeholder = { Text("e.g. Peak Milk 170g") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = shelf, onValueChange = { shelf = it }, label = { Text("Shelf / Loc") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Base Unit *") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = bulkUnit, onValueChange = { bulkUnit = it }, label = { Text("Carton Name") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = packSize, onValueChange = { packSize = it }, label = { Text("Units/Ctn") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("Unit Cost (${st.currency})") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(value = sell, onValueChange = { sell = it }, label = { Text("Unit Price (${st.currency}) *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = whole, onValueChange = { whole = it }, label = { Text("Wholesale") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(value = vip, onValueChange = { vip = it }, label = { Text("VIP Price") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(value = minPrice, onValueChange = { minPrice = it }, label = { Text("Last Price") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = bulkPrice, onValueChange = { bulkPrice = it }, label = { Text("Ctn Price") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
                OutlinedTextField(value = reorder, onValueChange = { reorder = it }, label = { Text("Reorder At") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
                if (existing == null) {
                    OutlinedTextField(
                        value = openQty,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) openQty = it },
                        label = { Text("Opening Qty") },
                        placeholder = { Text("0") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("sku_opening_qty_input"),
                    )
                } else {
                    OutlinedTextField(
                        value = editQty,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) editQty = it },
                        label = { Text("Stock Qty") },
                        placeholder = { Text("0") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("sku_edit_qty_input"),
                    )
                }
            }
            OutlinedTextField(
                value = expiry,
                onValueChange = { expiry = it },
                label = { Text("Expiry Date (YYYY-MM-DD)") },
                placeholder = { Text("2027-06-30") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (st.enableVat) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = taxable, onCheckedChange = { taxable = it })
                    Text("Charge ${st.vatRate}% VAT on this item", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = hasEmpty, onCheckedChange = { hasEmpty = it })
                Text("Track Empty Crate / Cylinder / Jar Return", style = MaterialTheme.typography.bodyMedium)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = trackSerial, onCheckedChange = { trackSerial = it })
                Text("Track IMEI / Serial Numbers", style = MaterialTheme.typography.bodyMedium)
            }
            if (trackSerial) {
                OutlinedTextField(
                    value = serialsText,
                    onValueChange = { serialsText = it },
                    label = { Text("In-Stock Serials (one per line)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpActionButton(text = "Cancel", outlined = true, onClick = { viewModel.dismissModal() }, modifier = Modifier.weight(1f))
                SpActionButton(
                    text = "Save Product",
                    onClick = {
                        val sers = if (trackSerial) serialsText.split(Regex("\\r?\\n")).map { it.trim() }.filter { it.isNotEmpty() } else emptyList()
                        val item = SkuItem(
                            skuCode = code, barcode = barcode, name = name, category = category.ifBlank { "General" },
                            shelf = shelf, unit = unit.ifBlank { "pcs" }, bulkUnit = bulkUnit.ifBlank { "carton" },
                            packSize = max(1, packSize.toIntOrNull() ?: 1),
                            costPrice = max(0.0, cost.toDoubleOrNull() ?: 0.0),
                            sellingPrice = max(0.0, sell.toDoubleOrNull() ?: 0.0),
                            wholesalePrice = max(0.0, whole.toDoubleOrNull() ?: 0.0),
                            vipPrice = max(0.0, vip.toDoubleOrNull() ?: 0.0),
                            minPrice = max(0.0, minPrice.toDoubleOrNull() ?: 0.0),
                            bulkPrice = max(0.0, bulkPrice.toDoubleOrNull() ?: 0.0),
                            reorderLevel = max(0, reorder.toIntOrNull() ?: 5),
                            expiryDate = expiry.trim(), taxable = taxable, hasEmpty = hasEmpty,
                            trackSerial = trackSerial, serials = sers,
                            photoBase64 = photoBase64,
                        )
                        errorMsg = viewModel.saveSku(
                            editId = editId,
                            skuData = item,
                            openingQty = openQty.toIntOrNull() ?: 0,
                            editedQty = if (existing != null) (editQty.toIntOrNull() ?: existing.currentQty) else null,
                        )
                    },
                    modifier = Modifier.weight(1.3f).testTag("sku_save_btn"),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RestockSheet(
    ui: MainUiState,
    skuId: Int,
    viewModel: StockPulseViewModel,
) {
    val st = ui.appState
    val sku = st.skus.firstOrNull { it.id == skuId } ?: return
    var type by remember { mutableStateOf("RECEIPT") }
    var mode by remember { mutableStateOf("UNIT") }
    var qty by remember { mutableStateOf("1") }
    var cost by remember { mutableStateOf(sku.costPrice.toString()) }
    var serials by remember { mutableStateOf("") }
    var payCredit by remember { mutableStateOf(false) }
    var supplierId by remember { mutableStateOf(st.suppliers.firstOrNull()?.id ?: 0) }
    var note by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var inflationSuggested by remember { mutableStateOf<Double?>(null) }

    if (inflationSuggested != null) {
        AlertDialog(
            onDismissRequest = { inflationSuggested = null },
            title = { Text("Inflation Alert!") },
            text = {
                Text(
                    "Cost jumped to ${FormatUtils.money(cost.toDoubleOrNull() ?: sku.costPrice, st.currency)}. " +
                        "Update retail price to ${FormatUtils.money(inflationSuggested!!, st.currency)}?"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val sug = inflationSuggested
                    inflationSuggested = null
                    errorMsg = viewModel.saveMovement(
                        skuId, type, mode, qty.toIntOrNull() ?: 1,
                        cost.toDoubleOrNull() ?: sku.costPrice, serials, payCredit, supplierId, note, sug
                    )
                }) { Text("Update Price") }
            },
            dismissButton = {
                TextButton(onClick = {
                    inflationSuggested = null
                    errorMsg = viewModel.saveMovement(
                        skuId, type, mode, qty.toIntOrNull() ?: 1,
                        cost.toDoubleOrNull() ?: sku.costPrice, serials, payCredit, supplierId, note, null
                    )
                }) { Text("Keep Old Price") }
            },
        )
    }

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissModal() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
            Text("Restock / Adjust Stock", style = MaterialTheme.typography.titleLarge)
            Text("${sku.skuCode} - ${sku.name} (${FormatUtils.formatQty(sku)})", style = MaterialTheme.typography.bodyMedium, color = StockPulseColors.extended.mutedText)
            errorMsg?.let { Text(it, color = StockPulseColors.extended.danger, style = MaterialTheme.typography.bodyMedium) }

            SpDropdownField(
                label = "Action",
                selectedText = if (type == "RECEIPT") "Stock In (Delivery / Restock)" else "Stock Out (Damage / Expired)",
                options = listOf("RECEIPT" to "Stock In (Delivery / Restock)", "ISSUE" to "Stock Out (Damage / Expired)"),
                onSelect = { type = it },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val measureOpts = if (sku.packSize > 1) {
                    listOf("UNIT" to sku.unit, "BULK" to "${sku.bulkUnit.ifBlank { "Carton" }} (${sku.packSize})")
                } else listOf("UNIT" to sku.unit)
                SpDropdownField(
                    label = "Measure",
                    selectedText = measureOpts.firstOrNull { it.first == mode }?.second ?: sku.unit,
                    options = measureOpts,
                    onSelect = { mode = it },
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("Qty *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(0.7f))
                OutlinedTextField(value = cost, onValueChange = { cost = it }, label = { Text("Cost (${st.currency})") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            }
            if (sku.trackSerial && type == "RECEIPT") {
                OutlinedTextField(value = serials, onValueChange = { serials = it }, label = { Text("Add Serials / IMEIs (one per line)") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
            if (type == "RECEIPT") {
                SpDropdownField(
                    label = "Supplier Payment",
                    selectedText = if (payCredit) "Bought on Credit" else "Paid (Cash / Transfer)",
                    options = listOf(false to "Paid (Cash / Transfer)", true to "Bought on Credit"),
                    onSelect = { payCredit = it },
                )
                if (payCredit) {
                    val suppOpts = if (st.suppliers.isEmpty()) listOf(0 to "Add supplier first") else st.suppliers.map { it.id to it.name }
                    SpDropdownField(
                        label = "Supplier",
                        selectedText = suppOpts.firstOrNull { it.first == supplierId }?.second ?: "Select supplier",
                        options = suppOpts,
                        onSelect = { supplierId = it },
                    )
                }
            }
            OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Note (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpActionButton(text = "Cancel", outlined = true, onClick = { viewModel.dismissModal() }, modifier = Modifier.weight(1f))
                SpActionButton(
                    text = "Save",
                    onClick = {
                        val newCost = cost.toDoubleOrNull() ?: sku.costPrice
                        if (type == "RECEIPT" && newCost > sku.costPrice && sku.sellingPrice < newCost * 1.12) {
                            inflationSuggested = ceil((newCost * 1.2) / 50.0) * 50.0
                        } else {
                            errorMsg = viewModel.saveMovement(
                                skuId, type, mode, qty.toIntOrNull() ?: 1,
                                newCost, serials, payCredit, supplierId, note, null
                            )
                        }
                    },
                    modifier = Modifier.weight(1.3f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarketRunSheet(
    ui: MainUiState,
    viewModel: StockPulseViewModel,
) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val low = st.skus.filter { it.currentQty <= it.reorderLevel }
    val dead = FormatUtils.getDeadStock(st)
    var estCash = 0.0

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissModal() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Market Run & Dead Stock", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { viewModel.dismissModal() }) { Text("Close") }
            }

            SectionHeader("1. Market Buy List (Low Stock)", "${low.size}")
            if (low.isEmpty()) {
                SpCard { Text("Nothing below reorder level!", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText) }
            } else {
                low.forEach { s ->
                    val ps = s.packSize.coerceAtLeast(1)
                    val needUnits = max(ps, s.reorderLevel * 2 - s.currentQty)
                    val buyCtns = if (ps > 1) ceil(needUnits.toDouble() / ps).toInt() else needUnits
                    val costEst = buyCtns * (if (ps > 1) ps else 1) * s.costPrice
                    estCash += costEst
                    val unitLabel = if (ps > 1) s.bulkUnit.ifBlank { "carton" } else s.unit
                    SpCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                Text("Left: ${s.currentQty} • Buy: $buyCtns $unitLabel", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText)
                            }
                            Text(FormatUtils.secret(costEst, st.currency, st.sellerMode), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                SpCard(containerColor = ext.brandSoft, borderColor = MaterialTheme.colorScheme.primary) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Estimated Market Cash", style = MaterialTheme.typography.titleMedium)
                        Text(FormatUtils.secret(estCash, st.currency, st.sellerMode), fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    SpActionButton(
                        text = "Send Order to Supplier (WhatsApp)",
                        icon = Icons.AutoMirrored.Filled.Chat,
                        containerColor = ext.whatsapp,
                        onClick = { viewModel.sendMarketOrderWhatsApp() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            val deadVal = dead.sumOf { it.currentQty * it.costPrice }
            SectionHeader("2. Dead Stock (30+ Days No Sale)", FormatUtils.secret(deadVal, st.currency, st.sellerMode))
            if (dead.isEmpty()) {
                SpCard { Text("No dead stock trapped on shelf!", style = MaterialTheme.typography.bodyMedium, color = ext.mutedText) }
            } else {
                dead.take(12).forEach { s ->
                    SpCard {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(s.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${FormatUtils.formatQty(s)} • Trapped: ${FormatUtils.secret(s.currentQty * s.costPrice, st.currency, st.sellerMode)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.mutedText,
                                )
                            }
                            SpActionButton(
                                text = "-10% Promo",
                                containerColor = ext.warn,
                                onClick = { viewModel.promoDiscount(s.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkPasteSheet(viewModel: StockPulseViewModel) {
    var text by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = { viewModel.dismissModal() }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Bulk Paste Products", style = MaterialTheme.typography.titleLarge)
            Text("Format: SKU, Name, Category, Unit, Cost, Sell, Qty, Barcode", style = MaterialTheme.typography.bodyMedium, color = StockPulseColors.extended.mutedText)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("BEV-010, Maltina 33cl, Drinks, can, 450, 600, 24, 615110001") },
                minLines = 5,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpActionButton(text = "Cancel", outlined = true, onClick = { viewModel.dismissModal() }, modifier = Modifier.weight(1f))
                SpActionButton(text = "Import", onClick = { viewModel.importBulkCsv(text) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewStockTakeSheet(ui: MainUiState, viewModel: StockPulseViewModel) {
    val cats = listOf("" to "All Categories") + ui.appState.skus.map { it.category }.distinct().sorted().map { it to it }
    var title by remember { mutableStateOf("Shelf Count ${FormatUtils.todayStr()}") }
    var scope by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = { viewModel.dismissModal() }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Start Physical Stock Count", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            SpDropdownField(
                label = "Scope",
                selectedText = cats.firstOrNull { it.first == scope }?.second ?: "All Categories",
                options = cats,
                onSelect = { scope = it },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpActionButton(text = "Cancel", outlined = true, onClick = { viewModel.dismissModal() }, modifier = Modifier.weight(1f))
                SpActionButton(text = "Start", onClick = { viewModel.createStockTake(title, scope) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebtPaySheet(ui: MainUiState, kind: String, partyId: Int, viewModel: StockPulseViewModel) {
    val st = ui.appState
    val (title, subtitle, defaultAmt, existingNote) = if (kind == "supp") {
        val sp = st.suppliers.firstOrNull { it.id == partyId } ?: return
        listOf("Supplier Payment", "${sp.name} (Balance: ${FormatUtils.money(sp.balance, st.currency)})", sp.balance.toString(), "")
    } else {
        val c = st.customers.firstOrNull { it.id == partyId } ?: return
        if (kind == "wallet") {
            listOf("Deposit to Advance Wallet", "${c.name} (Current Wallet: ${FormatUtils.money(c.wallet, st.currency)})", "1000", c.layawayNote)
        } else {
            listOf("Customer Debt Payment", "${c.name} (Balance: ${FormatUtils.money(c.balance, st.currency)})", c.balance.toString(), "")
        }
    }
    var amount by remember { mutableStateOf(defaultAmt) }
    var method by remember { mutableStateOf("CASH") }
    var note by remember { mutableStateOf(existingNote) }

    ModalBottomSheet(onDismissRequest = { viewModel.dismissModal() }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = StockPulseColors.extended.mutedText)
            OutlinedTextField(value = amount, onValueChange = { amount = it }, label = { Text("Amount (${st.currency}) *") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
            SpDropdownField(
                label = "Method",
                selectedText = method,
                options = listOf("CASH" to "Cash (Till)", "TRANSFER" to "Transfer", "POS" to "POS"),
                onSelect = { method = it },
            )
            if (kind == "wallet") {
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Layaway / Item Saving For") }, placeholder = { Text("e.g. Christmas Rice / Phone") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpActionButton(text = "Cancel", outlined = true, onClick = { viewModel.dismissModal() }, modifier = Modifier.weight(1f))
                SpActionButton(text = "Save", onClick = { viewModel.submitDebtOrWalletPayment(kind, partyId, amount, method, note) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPartySheet(kind: String, viewModel: StockPulseViewModel) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = { viewModel.dismissModal() }, containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (kind == "cust") "Add Customer" else "Add Supplier", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("WhatsApp / Phone") }, placeholder = { Text("080...") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpActionButton(text = "Cancel", outlined = true, onClick = { viewModel.dismissModal() }, modifier = Modifier.weight(1f))
                SpActionButton(text = "Save", onClick = { viewModel.saveParty(kind, name, phone) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    ui: MainUiState,
    viewModel: StockPulseViewModel,
    onPickRestoreJson: () -> Unit,
    onSignOut: () -> Unit,
) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    var shopName by remember { mutableStateOf(st.shopName) }
    var lang by remember { mutableStateOf(st.lang) }
    var ownerPhone by remember { mutableStateOf(st.ownerPhone) }
    var bankInfo by remember { mutableStateOf(st.bankInfo) }
    var bridgeUrl by remember { mutableStateOf(st.bridgeUrl) }
    var enableVat by remember { mutableStateOf(st.enableVat) }
    var vatRate by remember { mutableStateOf(st.vatRate.toString()) }
    var printMode by remember { mutableStateOf(st.printMode) }
    var currency by remember { mutableStateOf(st.currency) }
    var pin by remember { mutableStateOf(st.pin) }
    var staffNamesRaw by remember { mutableStateOf(st.staffNames.joinToString(", ")) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissModal() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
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
            Text("Shop, Language, Tax & Printer", style = MaterialTheme.typography.titleLarge)
            SpCard(
                containerColor = ext.brandSoft,
                borderColor = MaterialTheme.colorScheme.primary,
                contentPadding = PaddingValues(10.dp),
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
                            imageVector = Icons.Filled.CloudDone,
                            contentDescription = "Cloud Sync Active",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = "Cloud Sync Active",
                                style = MaterialTheme.typography.titleMedium,
                                color = ext.brandBadgeText,
                            )
                            Text(
                                text = ui.userEmail.ifBlank { ui.userDisplayName.ifBlank { "Signed in with Google" } },
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                    }
                    SpActionButton(
                        text = "Sign Out",
                        icon = Icons.AutoMirrored.Filled.Logout,
                        outlined = true,
                        onClick = {
                            viewModel.dismissModal()
                            onSignOut()
                        },
                        modifier = Modifier.testTag("settings_sign_out_btn"),
                    )
                }
            }
            // Phase 2 Multi-Branch Business & Migration Card
            SpCard(
                containerColor = ext.surfaceAlt,
                borderColor = ext.cardBorder,
                contentPadding = PaddingValues(10.dp),
            ) {
                val ws = ui.workspace
                val isBiz = ws.mode == WorkspaceMode.BUSINESS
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
                            imageVector = Icons.Filled.Store,
                            contentDescription = "Business workspace",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = "Multi-Branch Business",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = if (isBiz) {
                                    "Active: ${ws.activeBranch?.name ?: "Main Branch"}"
                                } else if (ws.isVerifiedBusinessReady) {
                                    "Migration verified • Ready to switch"
                                } else {
                                    "Legacy mode • Back up & migrate safely"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                    }
                    SpBadge(
                        text = if (isBiz) "BUSINESS" else if (ws.isVerifiedBusinessReady) "VERIFIED" else "V1",
                        tone = if (isBiz || ws.isVerifiedBusinessReady) BadgeTone.OK else BadgeTone.MUTED,
                    )
                }
                Spacer(Modifier.height(8.dp))
                SpActionButton(
                    text = if (isBiz) "Manage Branches & Backup" else "Backup & Migrate to Business",
                    icon = Icons.Filled.Store,
                    outlined = !isBiz,
                    onClick = { viewModel.openBusinessMigration() },
                    modifier = Modifier.fillMaxWidth().testTag("settings_open_migration_btn"),
                )
            }
            // Phase 3 Staff Accounts & Roles Card
            SpCard(
                containerColor = ext.surfaceAlt,
                borderColor = ext.cardBorder,
                contentPadding = PaddingValues(10.dp),
            ) {
                val ws = ui.workspace
                val hasBiz = ws.business != null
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
                            imageVector = Icons.Filled.Group,
                            contentDescription = "Staff and roles",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = "Staff & Roles",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = if (hasBiz) {
                                    "Your role: ${ws.activeRole.name} • ${ws.members.size.coerceAtLeast(1)} member(s)"
                                } else {
                                    "Join another shop with an invite code"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                    }
                    if (hasBiz) {
                        SpBadge(
                            text = ws.activeRole.name,
                            tone = if (ws.activeRole == BusinessRole.OWNER) BadgeTone.OK else BadgeTone.BLUE,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hasBiz) {
                        SpActionButton(
                            text = if (ws.activeRole == BusinessRole.OWNER) "Manage Staff" else "View Team",
                            icon = Icons.Filled.Group,
                            outlined = ws.activeRole != BusinessRole.OWNER,
                            onClick = { viewModel.openStaffManagement() },
                            modifier = Modifier.weight(1f).testTag("settings_open_staff_btn"),
                        )
                    }
                    SpActionButton(
                        text = "Join Business",
                        icon = Icons.Filled.GroupAdd,
                        outlined = true,
                        onClick = { viewModel.openJoinBusiness() },
                        modifier = Modifier.weight(1f).testTag("settings_join_business_btn"),
                    )
                }
            }
            // Phase 4 WhatsApp Business Assistant Card
            if (ui.workspace.business != null) {
                SpCard(
                    containerColor = ext.surfaceAlt,
                    borderColor = ext.cardBorder,
                    contentPadding = PaddingValues(10.dp),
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
                                imageVector = Icons.AutoMirrored.Filled.Chat,
                                contentDescription = "WhatsApp Assistant",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column {
                                Text(
                                    text = "WhatsApp Assistant",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Check stock, log sales & get reports via WhatsApp",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.mutedText,
                                )
                            }
                        }
                        SpBadge(
                            text = "${ui.workspace.whatsappLinks.count { it.pairingStatus == "ACTIVE" }} LIVE",
                            tone = BadgeTone.OK,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SpActionButton(
                        text = "Manage WhatsApp Pairing",
                        icon = Icons.AutoMirrored.Filled.Chat,
                        outlined = true,
                        onClick = { viewModel.openWhatsappAssistant() },
                        modifier = Modifier.fillMaxWidth().testTag("settings_open_whatsapp_btn"),
                    )
                }
            }
            // Stock & Slow-Moving Alerts Card
            SpCard(
                containerColor = ext.surfaceAlt,
                borderColor = ext.cardBorder,
                contentPadding = PaddingValues(10.dp),
            ) {
                val snap = ui.alertsSnapshot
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
                            imageVector = Icons.Filled.NotificationsActive,
                            contentDescription = "Stock and sales alerts",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column {
                            Text(
                                text = "Stock & Sales Alerts",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "${snap.allLowAndOut.size} low • ${snap.slowMoving.size} not sold in ${snap.slowMovingDays}d+",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                    }
                    SpBadge(
                        text = if (ui.alertSettings.notificationsEnabled) "ON" else "OFF",
                        tone = if (ui.alertSettings.notificationsEnabled) BadgeTone.OK else BadgeTone.MUTED,
                    )
                }
                Spacer(Modifier.height(8.dp))
                SpActionButton(
                    text = "Manage Alerts & Reminders",
                    icon = Icons.Filled.NotificationsActive,
                    outlined = true,
                    onClick = { viewModel.openInventoryAlerts() },
                    modifier = Modifier.fillMaxWidth().testTag("settings_open_alerts_btn"),
                )
            }
            errorMsg?.let { Text(it, color = ext.danger, style = MaterialTheme.typography.bodyMedium) }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = shopName, onValueChange = { shopName = it }, label = { Text("Shop Name") }, singleLine = true, modifier = Modifier.weight(1f))
                SpDropdownField(
                    label = "Language",
                    selectedText = AppLang.fromCode(lang).label,
                    options = AppLang.entries.map { it.code to it.label },
                    onSelect = { lang = it },
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(value = ownerPhone, onValueChange = { ownerPhone = it }, label = { Text("Oga WhatsApp (9 PM Summary)") }, placeholder = { Text("080...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = bankInfo, onValueChange = { bankInfo = it }, label = { Text("Shop Bank / Transfer Details") }, placeholder = { Text("Moniepoint • 8012345678") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = bridgeUrl, onValueChange = { bridgeUrl = it }, label = { Text("POS Bridge URL (Optional)") }, placeholder = { Text("https://your-pos-bridge.onrender.com") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            SpCard(containerColor = ext.surfaceAlt, contentPadding = PaddingValues(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = enableVat, onCheckedChange = { enableVat = it })
                    Text("Enable VAT / Tax at Checkout", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
                }
                if (enableVat) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(value = vatRate, onValueChange = { vatRate = it }, label = { Text("Tax Rate (%)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SpDropdownField(
                    label = "Print Mode",
                    selectedText = when (printMode) {
                        "RAWBT" -> "RawBT (Smart POS)"
                        "BLUETOOTH" -> "Bluetooth"
                        else -> "System Print"
                    },
                    options = listOf("BROWSER" to "System Print", "RAWBT" to "RawBT (Smart POS)", "BLUETOOTH" to "Bluetooth"),
                    onSelect = { printMode = it },
                    modifier = Modifier.weight(1.2f),
                )
                SpDropdownField(
                    label = "Currency",
                    selectedText = currency,
                    options = listOf("₦" to "₦", "$" to "$"),
                    onSelect = { currency = it },
                    modifier = Modifier.weight(0.6f),
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 4 && it.all { ch -> ch.isDigit() }) pin = it },
                    label = { Text("PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.weight(0.8f),
                )
            }

            OutlinedTextField(
                value = staffNamesRaw,
                onValueChange = { staffNamesRaw = it },
                label = { Text("Staff / Cashier Names (comma-separated)") },
                placeholder = { Text("Ada, Musa, Blessing") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("settings_staff_input"),
            )

            SpActionButton(
                text = "Save Settings",
                onClick = {
                    errorMsg = viewModel.saveSettings(
                        shopName, lang, ownerPhone, bankInfo, bridgeUrl, enableVat, vatRate, printMode, currency, pin, staffNamesRaw
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("settings_save_btn"),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SpActionButton(text = "Backup JSON", outlined = true, onClick = { viewModel.exportBackupJson() }, modifier = Modifier.weight(1f))
                SpActionButton(text = "Sales CSV", outlined = true, onClick = { viewModel.exportTaxCsv() }, modifier = Modifier.weight(1f))
            }
            SpActionButton(text = "Restore JSON Backup", outlined = true, onClick = onPickRestoreJson, modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SpActionButton(text = "Reset All Data", containerColor = ext.danger, onClick = { viewModel.requestWipeAll() }, modifier = Modifier.weight(1f))
                SpActionButton(text = "Close", outlined = true, onClick = { viewModel.dismissModal() }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun PinPromptDialog(
    actionDescription: String,
    viewModel: StockPulseViewModel,
    onSuccess: () -> Unit,
) {
    var pinInput by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { viewModel.dismissModal() },
        title = { Text("Owner PIN Required") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter 4-digit Owner PIN to $actionDescription:")
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { if (it.length <= 4 && it.all { c -> c.isDigit() }) pinInput = it },
                    label = { Text("4-digit PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth().testTag("pin_dialog_input"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.verifyPinAndProceed(pinInput, onSuccess) }) {
                Text("Unlock", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.dismissModal() }) { Text("Cancel") }
        },
    )
}

@Composable
fun ReturnEmptyDialog(
    ui: MainUiState,
    customerId: Int,
    viewModel: StockPulseViewModel,
) {
    val c = ui.appState.customers.firstOrNull { it.id == customerId } ?: return
    var qty by remember { mutableStateOf(c.emptiesOwed.toString()) }
    AlertDialog(
        onDismissRequest = { viewModel.dismissModal() },
        title = { Text("Return Empties") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${c.name} owes ${c.emptiesOwed} empty crate(s)/cylinder(s). How many returned today?")
                OutlinedTextField(
                    value = qty,
                    onValueChange = { if (it.all { ch -> ch.isDigit() }) qty = it },
                    label = { Text("Returned Qty") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { viewModel.returnCustomerEmpty(customerId, qty.toIntOrNull() ?: 0) }) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.dismissModal() }) { Text("Cancel") }
        },
    )
}

@Composable
fun VoicePhraseDialog(viewModel: StockPulseViewModel) {
    var phrase by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { viewModel.dismissModal() },
        title = { Text("Voice Sell Phrase") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Type what the customer asked for (supports EN/Pidgin/IG/HA/YO numbers, cartons, and payment words):")
                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    placeholder = { Text("e.g. 2 cartons peak milk and 3 malta transfer") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("voice_phrase_input"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                viewModel.dismissModal()
                if (phrase.isNotBlank()) viewModel.processVoiceText(phrase)
            }) {
                Text("Add to Cart", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.dismissModal() }) { Text("Cancel") }
        },
    )
}

@Composable
fun ConfirmActionDialog(
    modal: ActiveModal.ConfirmAction,
    viewModel: StockPulseViewModel,
) {
    AlertDialog(
        onDismissRequest = { viewModel.dismissModal() },
        title = { Text(modal.title) },
        text = { Text(modal.message) },
        confirmButton = {
            TextButton(onClick = modal.onConfirm) {
                Text(modal.confirmLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = { viewModel.dismissModal() }) { Text("Cancel") }
        },
    )
}
