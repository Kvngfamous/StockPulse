package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import com.example.data.FormatUtils
import com.example.data.ImageUtils
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

@Composable
fun StockTab(
    ui: MainUiState,
    viewModel: StockPulseViewModel,
) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val cats = listOf("" to "All Categories") + st.skus.map { it.category }.distinct().sorted().map { it to it }
    val alerts = listOf(
        "" to "All Stock",
        "LOW" to "Low Stock",
        "SLOW" to "Not Sold (${ui.alertSettings.slowMovingDays}d+)",
        "EXP" to "Expiring",
    )
    val slowIds = remember(ui.alertsSnapshot) {
        ui.alertsSnapshot.slowMoving.map { it.sku.id }.toSet()
    }
    val q = ui.skuSearch.trim().lowercase()

    val filtered = st.skus.filter { s ->
        if (ui.skuCategory.isNotEmpty() && s.category != ui.skuCategory) return@filter false
        if (ui.skuAlertFilter == "LOW" && s.currentQty > s.reorderLevel) return@filter false
        if (ui.skuAlertFilter == "SLOW" && !slowIds.contains(s.id)) return@filter false
        if (ui.skuAlertFilter == "EXP" && FormatUtils.isExpiring(s.expiryDate) == null) return@filter false
        if (q.isNotEmpty() && !s.skuCode.lowercase().contains(q) &&
            !s.name.lowercase().contains(q) && !s.barcode.lowercase().contains(q)
        ) return@filter false
        true
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = ui.skuSearch,
                    onValueChange = { viewModel.setSkuSearch(it) },
                    placeholder = { Text("Search SKU, barcode...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search SKU") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).testTag("sku_search_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = ext.cardBorder,
                    ),
                )
                SpActionButton(
                    text = "Add",
                    icon = Icons.Filled.Add,
                    onClick = { viewModel.openModal(ActiveModal.SkuForm()) },
                    modifier = Modifier.testTag("stock_add_btn"),
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SpDropdownField(
                    label = "",
                    selectedText = cats.firstOrNull { it.first == ui.skuCategory }?.second ?: "All Categories",
                    options = cats,
                    onSelect = { viewModel.setSkuCategory(it) },
                    modifier = Modifier.weight(1f),
                )
                SpDropdownField(
                    label = "",
                    selectedText = alerts.firstOrNull { it.first == ui.skuAlertFilter }?.second ?: "All Stock",
                    options = alerts,
                    onSelect = { viewModel.setSkuAlertFilter(it) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SpActionButton(
                    text = "Market Run",
                    containerColor = ext.warn,
                    onClick = { viewModel.openModal(ActiveModal.MarketRun) },
                    modifier = Modifier.weight(1f).testTag("stock_market_run_btn"),
                )
                SpActionButton(
                    text = "Catalog",
                    outlined = true,
                    onClick = { viewModel.shareWaCatalog() },
                    modifier = Modifier.weight(1f).testTag("stock_catalog_btn"),
                )
                SpActionButton(
                    text = "Paste",
                    outlined = true,
                    onClick = { viewModel.openModal(ActiveModal.BulkPaste) },
                    modifier = Modifier.weight(1f).testTag("stock_paste_btn"),
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Inventory2,
                    title = "No products found",
                    message = "Tap + Add to create your first product, or use Paste for bulk CSV import.",
                    actionLabel = "Add Product",
                    onAction = { viewModel.openModal(ActiveModal.SkuForm()) },
                )
            }
        } else {
            items(filtered, key = { it.id }) { s ->
                val low = s.currentQty <= s.reorderLevel
                val ps = s.packSize.coerceAtLeast(1)
                val bulkInfo = if (ps > 1) {
                    val bPrice = if (s.bulkPrice > 0) s.bulkPrice else s.sellingPrice * ps
                    " • ${s.bulkUnit.ifBlank { "Ctn" }}($ps): ${FormatUtils.money(bPrice, st.currency)}"
                } else ""
                val whlInfo = if (s.wholesalePrice > 0) {
                    " • Whl: ${FormatUtils.money(s.wholesalePrice, st.currency)}"
                } else ""

                SpCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                s.skuCode,
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            SpBadge(s.category, BadgeTone.MUTED)
                            if (s.hasEmpty) SpBadge("Empty", BadgeTone.WARN)
                            if (s.trackSerial) SpBadge("IMEI", BadgeTone.BLUE)
                        }
                        Spacer(Modifier.width(6.dp))
                        SpBadge(
                            text = when {
                                s.currentQty <= 0 -> "SOLD OUT (0)"
                                low -> "LOW: ${s.currentQty} ${s.unit}"
                                else -> "Qty: ${s.currentQty} ${s.unit}"
                            },
                            tone = when {
                                s.currentQty <= 0 -> BadgeTone.DANGER
                                low -> BadgeTone.WARN
                                else -> BadgeTone.OK
                            },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    val thumb = remember(s.photoBase64) {
                        ImageUtils.decodeBase64ToImageBitmap(s.photoBase64)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (thumb != null) {
                            Image(
                                bitmap = thumb,
                                contentDescription = s.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(s.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Unit Price: ${FormatUtils.money(s.sellingPrice, st.currency)} / ${s.unit}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            if (whlInfo.isNotEmpty() || bulkInfo.isNotEmpty()) {
                                Text(
                                    text = listOfNotNull(
                                        if (s.wholesalePrice > 0) "Wholesale: ${FormatUtils.money(s.wholesalePrice, st.currency)}" else null,
                                        if (ps > 1) {
                                            val bPrice = if (s.bulkPrice > 0) s.bulkPrice else s.sellingPrice * ps
                                            "${s.bulkUnit.ifBlank { "Carton" }} ($ps): ${FormatUtils.money(bPrice, st.currency)}"
                                        } else null,
                                    ).joinToString(" • "),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.mutedText,
                                )
                            }
                            Text(
                                text = "Qty in stock: ${FormatUtils.formatQty(s)} • Cost: ${FormatUtils.secret(s.costPrice, st.currency, st.sellerMode)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ext.mutedText,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SpActionButton(
                            text = "Restock / Damage",
                            onClick = { viewModel.openModal(ActiveModal.Restock(s.id)) },
                            modifier = Modifier.weight(1f).testTag("sku_restock_${s.skuCode}"),
                        )
                        SpActionButton(
                            text = "Edit",
                            outlined = true,
                            onClick = { viewModel.requestEditSku(s.id) },
                            modifier = Modifier.weight(1f).testTag("sku_edit_${s.skuCode}"),
                        )
                    }
                }
            }
        }
    }
}
