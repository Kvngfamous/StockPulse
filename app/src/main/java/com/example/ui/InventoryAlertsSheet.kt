package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FormatUtils
import com.example.data.InventoryAlertEngine
import com.example.data.InventoryAlertsSnapshot
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryAlertsSheet(
    ui: MainUiState,
    initialFilter: String,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onSendAlertsNow: () -> Unit,
    viewModel: StockPulseViewModel,
) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val settings = ui.alertSettings
    val snapshot: InventoryAlertsSnapshot = ui.alertsSnapshot
    var selectedFilter by remember(initialFilter) {
        mutableStateOf(if (initialFilter in listOf("ALL", "LOW", "SLOW", "EXP")) initialFilter else "ALL")
    }
    val canEdit = viewModel.canManageCatalog()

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
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Stock & Sales Alerts", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${snapshot.allLowAndOut.size} low • ${snapshot.slowMoving.size} slow-moving • ${snapshot.expiring.size} expiring",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                }
                IconButton(
                    onClick = { viewModel.dismissModal() },
                    modifier = Modifier.testTag("alerts_sheet_close_btn"),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close alerts")
                }
            }

            // Notification controls card
            SpCard(
                containerColor = if (hasNotificationPermission && settings.notificationsEnabled) ext.brandSoft else ext.surfaceAlt,
                borderColor = if (hasNotificationPermission && settings.notificationsEnabled) MaterialTheme.colorScheme.primary else ext.cardBorder,
                contentPadding = PaddingValues(12.dp),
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
                            imageVector = if (hasNotificationPermission && settings.notificationsEnabled) {
                                Icons.Filled.NotificationsActive
                            } else {
                                Icons.Filled.NotificationsOff
                            },
                            contentDescription = "Notification status",
                            tint = if (hasNotificationPermission && settings.notificationsEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                ext.mutedText
                            },
                            modifier = Modifier.size(22.dp),
                        )
                        Column {
                            Text("Phone Notifications", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = when {
                                    !hasNotificationPermission -> "Permission needed to alert you"
                                    settings.notificationsEnabled -> "Daily check around ${formatHour(settings.dailyReminderHour)} & on low stock"
                                    else -> "Paused — turn on to get reminders"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                color = ext.mutedText,
                            )
                        }
                    }
                    Switch(
                        checked = settings.notificationsEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.updateAlertSettings(settings.copy(notificationsEnabled = enabled))
                            if (enabled && !hasNotificationPermission) {
                                onRequestNotificationPermission()
                            }
                        },
                        modifier = Modifier.testTag("alerts_master_switch"),
                    )
                }

                if (!hasNotificationPermission) {
                    Spacer(Modifier.height(8.dp))
                    SpActionButton(
                        text = "Allow Notifications",
                        icon = Icons.Filled.NotificationsActive,
                        onClick = onRequestNotificationPermission,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("alerts_allow_permission_btn"),
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Stock going low / sold out", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.lowStockEnabled,
                        onCheckedChange = {
                            viewModel.updateAlertSettings(settings.copy(lowStockEnabled = it))
                        },
                        modifier = Modifier.testTag("alerts_low_switch"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Items not sold in a while", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = settings.slowMovingEnabled,
                        onCheckedChange = {
                            viewModel.updateAlertSettings(settings.copy(slowMovingEnabled = it))
                        },
                        modifier = Modifier.testTag("alerts_slow_switch"),
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Warn if item has no sale for:",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.mutedText,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    InventoryAlertEngine.SLOW_MOVING_DAY_OPTIONS.forEach { days ->
                        val active = settings.slowMovingDays == days
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 36.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    viewModel.updateAlertSettings(settings.copy(slowMovingDays = days))
                                }
                                .testTag("alerts_days_${days}"),
                            shape = RoundedCornerShape(999.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (active) MaterialTheme.colorScheme.primary else ext.cardBorder,
                            ),
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "${days}d",
                                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpActionButton(
                        text = "Notify Now",
                        icon = Icons.Filled.NotificationsActive,
                        outlined = true,
                        onClick = onSendAlertsNow,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("alerts_send_now_btn"),
                    )
                    SpActionButton(
                        text = "WhatsApp",
                        icon = Icons.AutoMirrored.Filled.Chat,
                        containerColor = ext.whatsapp,
                        onClick = { viewModel.shareAlertsWhatsApp() },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("alerts_share_wa_btn"),
                    )
                }
            }

            // Filter bar
            SubTabBar(
                items = listOf(
                    "ALL" to "All (${snapshot.totalAlertCount})",
                    "LOW" to "Low (${snapshot.allLowAndOut.size})",
                    "SLOW" to "Not Sold (${snapshot.slowMoving.size})",
                    "EXP" to "Expiring (${snapshot.expiring.size})",
                ),
                selected = selectedFilter,
                onSelect = { selectedFilter = it },
                tagPrefix = "alerts_filter",
            )

            val showLow = selectedFilter == "ALL" || selectedFilter == "LOW"
            val showSlow = selectedFilter == "ALL" || selectedFilter == "SLOW"
            val showExp = selectedFilter == "ALL" || selectedFilter == "EXP"

            val hasVisible = (showLow && snapshot.allLowAndOut.isNotEmpty()) ||
                (showSlow && snapshot.slowMoving.isNotEmpty()) ||
                (showExp && snapshot.expiring.isNotEmpty())

            if (!hasVisible) {
                EmptyStateCard(
                    icon = Icons.Filled.CheckCircle,
                    title = "No alerts here",
                    message = if (selectedFilter == "SLOW") {
                        "Every in-stock item has sold within the last ${snapshot.slowMovingDays} days."
                    } else {
                        "Your stock levels and sales pace look healthy right now."
                    },
                )
            } else {
                if (showLow && snapshot.allLowAndOut.isNotEmpty()) {
                    SectionHeader("Stock Going Low & Sold Out", "${snapshot.allLowAndOut.size}")
                    snapshot.allLowAndOut.forEach { item ->
                        val s = item.sku
                        SpCard(
                            borderColor = if (item.isOutOfStock) ext.dangerBorder else ext.warnBorder,
                            contentPadding = PaddingValues(11.dp),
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
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = if (item.isOutOfStock) ext.danger else ext.warn,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column {
                                        Text(s.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "Reorder at ${s.reorderLevel} ${s.unit} • Buy ~${item.suggestedBuyUnits} ${s.unit}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = ext.mutedText,
                                        )
                                    }
                                }
                                SpBadge(
                                    text = if (item.isOutOfStock) "SOLD OUT" else "${s.currentQty} ${s.unit}",
                                    tone = if (item.isOutOfStock) BadgeTone.DANGER else BadgeTone.WARN,
                                )
                            }
                            if (canEdit) {
                                Spacer(Modifier.height(8.dp))
                                SpActionButton(
                                    text = "Restock Now",
                                    icon = Icons.Filled.AddShoppingCart,
                                    onClick = { viewModel.openModal(ActiveModal.Restock(s.id)) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("alert_restock_${s.id}"),
                                )
                            }
                        }
                    }
                }

                if (showSlow && snapshot.slowMoving.isNotEmpty()) {
                    val trappedText = FormatUtils.secret(
                        snapshot.totalTrappedCostValue,
                        st.currency,
                        st.sellerMode,
                    )
                    SectionHeader(
                        title = "Not Sold in ${snapshot.slowMovingDays}+ Days",
                        trailing = trappedText,
                    )
                    snapshot.slowMoving.forEach { item ->
                        val s = item.sku
                        val ageLabel = InventoryAlertEngine.formatSlowMovingLabel(item)
                        SpCard(
                            borderColor = ext.cardBorder,
                            contentPadding = PaddingValues(11.dp),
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
                                        contentDescription = null,
                                        tint = ext.bulkBlue,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column {
                                        Text(s.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = "${FormatUtils.formatQty(s)} • Value: ${FormatUtils.secret(item.trappedCostValue, st.currency, st.sellerMode)}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = ext.mutedText,
                                        )
                                        if (item.lastSoldDate != null) {
                                            Text(
                                                text = "Last sold: ${item.lastSoldDate}",
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                                                color = ext.mutedText,
                                            )
                                        }
                                    }
                                }
                                SpBadge(
                                    text = ageLabel,
                                    tone = BadgeTone.BLUE,
                                )
                            }
                            if (canEdit) {
                                Spacer(Modifier.height(8.dp))
                                SpActionButton(
                                    text = "-10% Promo to Clear",
                                    containerColor = ext.warn,
                                    onClick = { viewModel.promoDiscount(s.id, keepAlertsOpen = true) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("alert_promo_${s.id}"),
                                )
                            }
                        }
                    }
                }

                if (showExp && snapshot.expiring.isNotEmpty()) {
                    SectionHeader("Expiring / Expired", "${snapshot.expiring.size}")
                    snapshot.expiring.forEach { item ->
                        val s = item.sku
                        SpCard(
                            borderColor = if (item.status == "EXPIRED") ext.dangerBorder else ext.warnBorder,
                            contentPadding = PaddingValues(11.dp),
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
                                        imageVector = Icons.Filled.EventBusy,
                                        contentDescription = null,
                                        tint = if (item.status == "EXPIRED") ext.danger else ext.warn,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column {
                                        Text(s.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                        Text(
                                            text = "Expiry date: ${s.expiryDate}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = ext.mutedText,
                                        )
                                    }
                                }
                                SpBadge(
                                    text = item.status,
                                    tone = if (item.status == "EXPIRED") BadgeTone.DANGER else BadgeTone.WARN,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatHour(hour24: Int): String {
    val h = hour24.coerceIn(0, 23)
    return when {
        h == 0 -> "12 AM"
        h < 12 -> "$h AM"
        h == 12 -> "12 PM"
        else -> "${h - 12} PM"
    }
}
