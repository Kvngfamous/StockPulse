package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.FormatUtils
import com.example.data.LocalizedLabels
import com.example.data.MainTab
import com.example.data.StockPulseStrings
import com.example.data.WorkspaceMode
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.ActiveModal
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel
import com.example.viewmodel.SyncStatus

private data class NavItemSpec(
    val tab: MainTab,
    val label: String,
    val activeIcon: ImageVector,
    val inactiveIcon: ImageVector,
)

@Composable
fun MainScreen(
    ui: MainUiState,
    viewModel: StockPulseViewModel,
    hasNotificationPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onVoiceClick: () -> Unit,
    onPickRestoreJson: () -> Unit,
    onSignOut: () -> Unit,
) {
    val st = ui.appState
    val ext = StockPulseColors.extended
    val labels = StockPulseStrings.forLang(st.lang)
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(ui.toastMessage) {
        val msg = ui.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearToast()
    }

    val navItems = listOf(
        NavItemSpec(MainTab.HOME, labels.home, Icons.Filled.Home, Icons.Outlined.Home),
        NavItemSpec(MainTab.SELL, labels.sell, Icons.Filled.ShoppingCart, Icons.Outlined.ShoppingCart),
        NavItemSpec(MainTab.STOCK, labels.stock, Icons.Filled.Inventory2, Icons.Outlined.Inventory2),
        NavItemSpec(MainTab.COUNT, labels.count, Icons.Filled.Checklist, Icons.Outlined.Checklist),
        NavItemSpec(MainTab.CASH, labels.cash, Icons.Filled.CreditCard, Icons.Outlined.CreditCard),
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val isExpanded = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (isExpanded) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight().statusBarsPadding(),
                ) {
                    Spacer(Modifier.height(12.dp))
                    navItems.forEach { item ->
                        val active = ui.currentTab == item.tab
                        NavigationRailItem(
                            selected = active,
                            onClick = { viewModel.selectTab(item.tab) },
                            icon = {
                                Icon(
                                    if (active) item.activeIcon else item.inactiveIcon,
                                    contentDescription = item.label,
                                )
                            },
                            label = { Text(item.label, maxLines = 1) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = ext.brandSoft,
                            ),
                            modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}"),
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppHeader(
                        shopName = st.shopName,
                        branchLabel = if (ui.workspace.mode == WorkspaceMode.BUSINESS) {
                            val bName = ui.workspace.activeBranch?.name ?: "Main Branch"
                            if (ui.workspace.activeRole != com.example.data.BusinessRole.OWNER) {
                                "$bName • ${ui.workspace.activeRole.name}"
                            } else bName
                        } else null,
                        langCode = labels.code,
                        sellerMode = st.sellerMode,
                        syncStatus = ui.syncStatus,
                        lastSyncedAt = ui.lastSyncedAt,
                        alertCount = ui.alertsSnapshot.totalAlertCount,
                        onBranchClick = { viewModel.openBusinessMigration() },
                        onCycleLang = { viewModel.cycleLang() },
                        onToggleMode = { viewModel.toggleOwnerSellerMode() },
                        onSeedDemo = { viewModel.requestSeedDemo() },
                        onOpenAlerts = { viewModel.openInventoryAlerts() },
                        onOpenSettings = { viewModel.requestOpenSettings() },
                    )
                },
                bottomBar = {
                    if (!isExpanded) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            windowInsets = WindowInsets.navigationBars,
                        ) {
                            navItems.forEach { item ->
                                val active = ui.currentTab == item.tab
                                NavigationBarItem(
                                    selected = active,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        Icon(
                                            if (active) item.activeIcon else item.inactiveIcon,
                                            contentDescription = item.label,
                                        )
                                    },
                                    label = {
                                        Text(
                                            item.label,
                                            maxLines = 1,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = ext.brandSoft,
                                        unselectedIconColor = ext.mutedText,
                                        unselectedTextColor = ext.mutedText,
                                    ),
                                    modifier = Modifier.testTag("nav_${item.tab.name.lowercase()}"),
                                )
                            }
                        }
                    }
                },
                snackbarHost = {
                    SnackbarHost(snackbarHostState) { data ->
                        Snackbar(
                            snackbarData = data,
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.padding(bottom = if (ui.cart.isNotEmpty() && ui.currentTab == MainTab.SELL) 72.dp else 8.dp),
                        )
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    if (!ui.isLoaded) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = if (isExpanded) 860.dp else 600.dp),
                        ) {
                            ui.syncError?.let { err ->
                                Surface(
                                    color = ext.dangerSoft,
                                    border = BorderStroke(1.dp, ext.dangerBorder),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .clickable { viewModel.clearSyncError() }
                                        .testTag("sync_error_banner"),
                                ) {
                                    Text(
                                        text = "$err (Tap to dismiss)",
                                        color = ext.dangerBadgeText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                when (ui.currentTab) {
                                    MainTab.HOME -> HomeTab(
                                        ui = ui,
                                        labels = labels,
                                        hasNotificationPermission = hasNotificationPermission,
                                        onRequestNotificationPermission = onRequestNotificationPermission,
                                        viewModel = viewModel,
                                    )
                                    MainTab.SELL -> SellTab(ui, labels, viewModel, onVoiceClick)
                                    MainTab.STOCK -> StockTab(ui, viewModel)
                                    MainTab.COUNT -> CountTab(ui, labels, viewModel)
                                    MainTab.CASH -> CashTab(ui, labels, viewModel)
                                }
                            }
                        }
                    }

                    // Persistent floating Checkout Bar when cart has items on Sell tab
                    val cartCount = ui.cart.sumOf { it.qty }
                    val (_, _, cartTotal) = viewModel.cartTotals()
                    androidx.compose.animation.AnimatedVisibility(
                        visible = ui.currentTab == MainTab.SELL && cartCount > 0,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .widthIn(max = 560.dp)
                            .then(if (isExpanded) Modifier.windowInsetsPadding(WindowInsets.navigationBars) else Modifier),
                    ) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { viewModel.openCheckout() }
                                .testTag("floating_cart_bar"),
                            shape = RoundedCornerShape(14.dp),
                            color = ext.headerBg,
                            shadowElevation = 8.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        "$cartCount item(s)",
                                        color = Color.White,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        "Tap to checkout",
                                        color = ext.headerAccentText,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                    )
                                }
                                Text(
                                    FormatUtils.money(cartTotal, st.currency),
                                    color = Color.White,
                                    fontFamily = DisplayFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Active Modals & Dialogs
    when (val modal = ui.activeModal) {
        is ActiveModal.Checkout -> CheckoutSheet(ui, labels, viewModel)
        is ActiveModal.Receipt -> ReceiptSheet(modal.data, viewModel)
        is ActiveModal.SkuForm -> SkuFormSheet(ui, modal.skuId, modal.prefillBarcode, viewModel)
        is ActiveModal.Restock -> RestockSheet(ui, modal.skuId, viewModel)
        is ActiveModal.MarketRun -> MarketRunSheet(ui, viewModel)
        is ActiveModal.BulkPaste -> BulkPasteSheet(viewModel)
        is ActiveModal.NewStockTake -> NewStockTakeSheet(ui, viewModel)
        is ActiveModal.DebtPay -> DebtPaySheet(ui, modal.kind, modal.partyId, viewModel)
        is ActiveModal.AddParty -> AddPartySheet(modal.kind, viewModel)
        is ActiveModal.Settings -> SettingsSheet(ui, viewModel, onPickRestoreJson, onSignOut)
        is ActiveModal.BusinessMigration -> BusinessMigrationSheet(ui, viewModel)
        is ActiveModal.StaffManagement -> StaffManagementSheet(ui, viewModel)
        is ActiveModal.JoinBusiness -> JoinBusinessSheet(ui, viewModel)
        is ActiveModal.WhatsAppAssistant -> WhatsAppAssistantSheet(ui, viewModel)
        is ActiveModal.InventoryAlerts -> InventoryAlertsSheet(
            ui = ui,
            initialFilter = modal.initialFilter,
            hasNotificationPermission = hasNotificationPermission,
            onRequestNotificationPermission = onRequestNotificationPermission,
            onSendAlertsNow = { viewModel.requestSendAlertsNow() },
            viewModel = viewModel,
        )
        is ActiveModal.PinPrompt -> PinPromptDialog(modal.actionDescription, viewModel, modal.onSuccess)
        is ActiveModal.ReturnEmpty -> ReturnEmptyDialog(ui, modal.customerId, viewModel)
        is ActiveModal.VoicePhraseInput -> VoicePhraseDialog(viewModel)
        is ActiveModal.ConfirmAction -> ConfirmActionDialog(modal, viewModel)
        null -> Unit
    }
}

@Composable
private fun TopAppHeader(
    shopName: String,
    branchLabel: String?,
    langCode: String,
    sellerMode: Boolean,
    syncStatus: SyncStatus,
    lastSyncedAt: String,
    alertCount: Int,
    onBranchClick: () -> Unit,
    onCycleLang: () -> Unit,
    onToggleMode: () -> Unit,
    onSeedDemo: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ext = StockPulseColors.extended
    val (dotColor, statusText) = when (syncStatus) {
        SyncStatus.SYNCED -> Color(0xFF34D399) to (if (lastSyncedAt.isNotBlank()) "Synced $lastSyncedAt" else "Synced")
        SyncStatus.SYNCING -> Color(0xFFFBBF24) to "Syncing..."
        SyncStatus.OFFLINE -> Color(0xFFF87171) to "Offline"
    }
    Surface(
        color = ext.headerBg,
        contentColor = Color.White,
        shadowElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp)
                    .then(if (branchLabel != null) Modifier.clickable { onBranchClick() } else Modifier),
            ) {
                Text(
                    text = shopName,
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.testTag("header_sync_badge"),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(dotColor),
                    )
                    Text(
                        text = if (branchLabel != null) "$branchLabel • $statusText" else "$statusText • Voice • Cartons",
                        fontSize = 10.sp,
                        color = ext.headerAccentText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                HeaderPill(
                    text = langCode,
                    onClick = onCycleLang,
                    tag = "header_lang_pill",
                )
                HeaderPill(
                    text = if (sellerMode) "Seller" else "Owner",
                    onClick = onToggleMode,
                    containerColor = if (sellerMode) ext.sellerBg else Color.White.copy(alpha = 0.16f),
                    borderColor = if (sellerMode) ext.warnBorder else Color.White.copy(alpha = 0.28f),
                    tag = "header_mode_pill",
                )
                HeaderPill(
                    text = "Demo",
                    onClick = onSeedDemo,
                    tag = "header_demo_pill",
                )
                IconButton(
                    onClick = onOpenAlerts,
                    modifier = Modifier.testTag("header_alerts_btn"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Notifications,
                            contentDescription = if (alertCount > 0) "$alertCount stock alerts" else "Stock alerts",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        if (alertCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xFFEF4444))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    text = if (alertCount > 99) "99+" else alertCount.toString(),
                                    color = Color.White,
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("header_settings_btn"),
                ) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "Settings",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun HeaderPill(
    text: String,
    onClick: () -> Unit,
    containerColor: Color = Color.White.copy(alpha = 0.16f),
    borderColor: Color = Color.White.copy(alpha = 0.28f),
    tag: String,
) {
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable { onClick() }
            .testTag(tag),
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}
