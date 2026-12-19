package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FormatUtils
import com.example.data.LocalizedLabels
import com.example.data.PriceTier
import com.example.data.SkuItem
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

@Composable
fun SellTab(
    ui: MainUiState,
    labels: LocalizedLabels,
    viewModel: StockPulseViewModel,
    onVoiceClick: () -> Unit,
) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val cartCount = ui.cart.sumOf { it.qty }
    val cats = listOf("" to "All") + st.skus.map { it.category }.distinct().sorted().map { it to it }
    val q = ui.posSearch.trim().lowercase()
    val filtered = st.skus.filter { s ->
        (ui.posCategory.isEmpty() || s.category == ui.posCategory) &&
            (q.isEmpty() || s.name.lowercase().contains(q) ||
                s.skuCode.lowercase().contains(q) ||
                s.barcode.lowercase().contains(q))
    }
    val rows = filtered.chunked(2)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Live voice feedback banner
        item {
            AnimatedVisibility(visible = ui.voiceFeedback != null) {
                ui.voiceFeedback?.let { fb ->
                    SpCard(
                        containerColor = ext.warnSoft,
                        borderColor = ext.warnBorder,
                        contentPadding = PaddingValues(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Heard: \"${fb.heard}\"",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ext.warnBadgeText,
                                )
                                Text(
                                    text = if (fb.addedItems.isNotEmpty()) {
                                        "Added: ${fb.addedItems.joinToString(", ")}"
                                    } else "No close match found.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (fb.addedItems.isNotEmpty()) MaterialTheme.colorScheme.primary else ext.danger,
                                )
                            }
                            TextButton(onClick = { viewModel.dismissVoiceFeedback() }) {
                                Text("OK", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Price tier segmented bar + ALWAYS-VISIBLE Checkout (X) button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, ext.cardBorder),
                ) {
                    Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        listOf(
                            PriceTier.RETAIL to "Retail",
                            PriceTier.WHOLESALE to "Whl",
                            PriceTier.VIP to "VIP",
                        ).forEach { (tier, title) ->
                            val active = ui.priceTier == tier
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) MaterialTheme.colorScheme.onBackground else Color.Transparent)
                                    .clickable { viewModel.setPriceTier(tier) }
                                    .testTag("tier_${tier.name.lowercase()}"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                    color = if (active) MaterialTheme.colorScheme.background else ext.mutedText,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Always-visible Checkout button so sellers never hunt for it
                SpActionButton(
                    text = "${labels.checkout} ($cartCount)",
                    icon = Icons.Filled.ShoppingCart,
                    containerColor = MaterialTheme.colorScheme.primary,
                    onClick = { viewModel.openCheckout() },
                    modifier = Modifier.testTag("sell_top_checkout_btn"),
                )
            }
        }

        // Search / Barcode + Voice Mic Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = ui.posSearch,
                    onValueChange = { viewModel.setPosSearch(it) },
                    placeholder = { Text("Search item / barcode...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.addBySearchOrBarcode(ui.posSearch) }),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).testTag("pos_search_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = ext.cardBorder,
                    ),
                )
                SpActionButton(
                    text = if (ui.isListeningVoice) "Listening..." else "Voice",
                    icon = Icons.Filled.Mic,
                    containerColor = if (ui.isListeningVoice) ext.danger else ext.warn,
                    onClick = onVoiceClick,
                    modifier = Modifier.testTag("pos_voice_btn"),
                )
            }
        }

        // Category pills
        item {
            SubTabBar(
                items = cats,
                selected = ui.posCategory,
                onSelect = { viewModel.setPosCategory(it) },
                tagPrefix = "pos_cat",
            )
        }

        if (filtered.isEmpty()) {
            item {
                EmptyStateCard(
                    icon = Icons.Filled.Inventory2,
                    title = "No products found",
                    message = "Tap Demo in the top bar or add products under the Stock tab.",
                    actionLabel = "Load Demo Store",
                    onAction = { viewModel.requestSeedDemo() },
                )
            }
        } else {
            items(rows) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { sku ->
                        PosProductTile(
                            sku = sku,
                            currency = st.currency,
                            inCartQty = viewModel.usedInCart(sku.id, ui.cart),
                            unitPrice = viewModel.tierUnitPrice(sku, ui.priceTier),
                            onAddUnit = { viewModel.addToCart(sku.id, "UNIT") },
                            onAddBulk = { viewModel.addToCart(sku.id, "BULK") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PosProductTile(
    sku: SkuItem,
    currency: String,
    inCartQty: Int,
    unitPrice: Double,
    onAddUnit: () -> Unit,
    onAddBulk: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = StockPulseColors.extended
    val oos = sku.currentQty <= 0
    val low = !oos && sku.currentQty <= sku.reorderLevel
    val ps = sku.packSize.coerceAtLeast(1)
    val bulkPrice = if (sku.bulkPrice > 0) sku.bulkPrice else unitPrice * ps

    val (badgeText, badgeTone) = when {
        inCartQty > 0 -> "$inCartQty in cart" to BadgeTone.OK
        oos -> "SOLD OUT" to BadgeTone.DANGER
        low -> "LOW: ${sku.currentQty}" to BadgeTone.WARN
        else -> "${sku.currentQty} ${sku.unit}" to BadgeTone.MUTED
    }

    SpCard(
        modifier = modifier
            .alpha(if (oos) 0.72f else 1f)
            .testTag("pos_tile_${sku.skuCode}"),
        containerColor = if (oos) ext.dangerTileBg else MaterialTheme.colorScheme.surface,
        borderColor = if (oos) ext.dangerBorder else ext.cardBorder,
        contentPadding = PaddingValues(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = sku.skuCode,
                fontFamily = MonoFontFamily,
                fontSize = 10.sp,
                color = ext.mutedText,
                maxLines = 1,
            )
            SpBadge(text = badgeText, tone = badgeTone)
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = sku.name,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 36.dp),
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onAddUnit() }
                    .testTag("pos_add_unit_${sku.skuCode}"),
                shape = RoundedCornerShape(8.dp),
                color = ext.brandSoft,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = sku.unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.headerBg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = FormatUtils.money(unitPrice, currency),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = ext.headerBg,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (ps > 1) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onAddBulk() }
                        .testTag("pos_add_bulk_${sku.skuCode}"),
                    shape = RoundedCornerShape(8.dp),
                    color = ext.bulkSoft,
                    border = BorderStroke(1.dp, ext.bulkBlue),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "${sku.bulkUnit.ifBlank { "Ctn" }}($ps)",
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.bulkBadgeText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = FormatUtils.money(bulkPrice, currency),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = ext.bulkBadgeText,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
