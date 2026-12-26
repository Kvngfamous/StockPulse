package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddBusiness
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BusinessBackupAndMigration
import com.example.data.BusinessRole
import com.example.data.WorkspaceMode
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessMigrationSheet(
    ui: MainUiState,
    viewModel: StockPulseViewModel,
) {
    val ws = ui.workspace
    val ext = StockPulseColors.extended
    val isBizMode = ws.mode == WorkspaceMode.BUSINESS
    val isOwner = ws.activeRole == BusinessRole.OWNER
    var defaultBranchName by remember { mutableStateOf(ws.activeBranch?.name ?: "Main Branch") }
    var showAddBranch by remember { mutableStateOf(false) }
    var newBranchName by remember { mutableStateOf("") }
    var newBranchCode by remember { mutableStateOf("") }
    var newBranchAddress by remember { mutableStateOf("") }
    var newBranchPhone by remember { mutableStateOf("") }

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
                    Text("Business & Branch Migration", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Phase 2 • Safe multi-branch workspace",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshMigrationStatus() },
                    enabled = !ws.isCheckingStatus && !ws.isMigrating,
                    modifier = Modifier.testTag("biz_refresh_btn"),
                ) {
                    if (ws.isCheckingStatus) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh status")
                    }
                }
            }

            // Safety guarantee banner
            SpCard(
                containerColor = ext.brandSoft,
                borderColor = MaterialTheme.colorScheme.primary,
                contentPadding = PaddingValues(12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Shield,
                        contentDescription = "Protected backup",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Non-Destructive Guarantee",
                            style = MaterialTheme.typography.titleMedium,
                            color = ext.brandBadgeText,
                        )
                        Text(
                            text = "Your original shop data is NEVER modified or deleted. Migration copies and verifies every record first, and you can switch back anytime.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = ext.brandBadgeText,
                        )
                    }
                }
            }

            ws.migrationError?.let { err ->
                SpCard(
                    containerColor = ext.dangerSoft,
                    borderColor = ext.dangerBorder,
                    contentPadding = PaddingValues(10.dp),
                ) {
                    Text(err, color = ext.dangerBadgeText, style = MaterialTheme.typography.bodyMedium)
                }
            }

            // Active Workspace Card
            SpCard(containerColor = ext.surfaceAlt, contentPadding = PaddingValues(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("ACTIVE WORKSPACE", style = MaterialTheme.typography.labelSmall, color = ext.mutedText)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (isBizMode) {
                                "${ws.business?.name ?: ui.appState.shopName} • ${ws.activeBranch?.name ?: "Main Branch"}"
                            } else {
                                "Legacy Single-Shop Mode"
                            },
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                    SpBadge(
                        text = when {
                            isBizMode -> "BUSINESS"
                            ws.isVerifiedBusinessReady -> "READY"
                            else -> "LEGACY"
                        },
                        tone = if (isBizMode || ws.isVerifiedBusinessReady) BadgeTone.OK else BadgeTone.MUTED,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (ws.isVerifiedBusinessReady && !isBizMode) {
                        SpActionButton(
                            text = "Switch to Business Mode",
                            icon = Icons.Filled.SwapHoriz,
                            onClick = { viewModel.switchWorkspaceMode(WorkspaceMode.BUSINESS) },
                            modifier = Modifier.weight(1f).testTag("biz_switch_to_business_btn"),
                        )
                    }
                    if (isBizMode) {
                        SpActionButton(
                            text = "Switch Back to Legacy",
                            icon = Icons.Filled.SwapHoriz,
                            outlined = true,
                            onClick = { viewModel.switchWorkspaceMode(WorkspaceMode.LEGACY) },
                            modifier = Modifier.weight(1f).testTag("biz_switch_to_legacy_btn"),
                        )
                    }
                }
            }

            // Step 1: Backup & Safety Snapshot
            SectionHeader("Step 1 • Back Up Current Shop")
            SpCard(contentPadding = PaddingValues(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${ws.totalLegacyRecords} records in original shop",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val bkpText = ws.latestBackup?.let {
                            "Last cloud backup: ${it.createdAtStr} (${it.totalRecords} items)"
                        } ?: "No cloud backup snapshot recorded yet."
                        Text(
                            text = bkpText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                            color = ext.mutedText,
                        )
                    }
                    ws.latestBackup?.let {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Backed up",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpActionButton(
                        text = "Export JSON",
                        icon = Icons.Filled.Download,
                        outlined = true,
                        onClick = { viewModel.exportBackupJson() },
                        modifier = Modifier.weight(1f).testTag("biz_export_json_btn"),
                    )
                    SpActionButton(
                        text = "Save Cloud Backup",
                        icon = Icons.Filled.Backup,
                        outlined = true,
                        enabled = !ws.isMigrating,
                        onClick = { viewModel.runCloudBackupOnly() },
                        modifier = Modifier.weight(1f).testTag("biz_cloud_backup_btn"),
                    )
                }
            }

            // Step 2: Copy & Verify into Business + Main Branch
            SectionHeader(
                title = "Step 2 • Migrate & Verify",
                trailing = ws.business?.migrationStatus ?: "NOT STARTED",
            )
            SpCard(contentPadding = PaddingValues(12.dp)) {
                if (ws.isVerifiedBusinessReady) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.VerifiedUser,
                            contentDescription = "Migration verified",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Business copy verified! You can re-run anytime to sync any new legacy records without duplicating.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                            color = ext.brandBadgeText,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                } else {
                    Text(
                        text = "Creates your Business workspace + default branch, snapshots a backup, copies all 9 record collections, and checks exact count parity.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                        color = ext.mutedText,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = defaultBranchName,
                        onValueChange = { defaultBranchName = it },
                        label = { Text("Main Branch Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("biz_default_branch_input"),
                    )
                    Spacer(Modifier.height(8.dp))
                }

                SpActionButton(
                    text = when {
                        ws.isMigrating -> "Backing up & migrating..."
                        ws.isVerifiedBusinessReady -> "Re-Sync Legacy Copy"
                        else -> "Backup & Migrate Now"
                    },
                    icon = Icons.Filled.CloudUpload,
                    enabled = !ws.isMigrating,
                    onClick = { viewModel.runBackupAndMigrate(defaultBranchName) },
                    modifier = Modifier.fillMaxWidth().testTag("biz_migrate_now_btn"),
                )

                // Per-collection parity table
                val sourceMap = ws.lastReport?.sourceCounts ?: ws.legacyCounts
                val copiedMap = ws.lastReport?.copiedCounts
                if (sourceMap.isNotEmpty() || copiedMap != null) {
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = ext.cardBorder)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (copiedMap != null) "PARITY CHECK (ORIGINAL vs BUSINESS)" else "ORIGINAL RECORD COUNTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = ext.mutedText,
                    )
                    Spacer(Modifier.height(4.dp))
                    BusinessBackupAndMigration.LEGACY_COLLECTIONS.forEach { col ->
                        val src = sourceMap[col] ?: 0L
                        val dst = copiedMap?.get(col)
                        val match = dst != null && src == dst
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = col.replaceFirstChar { it.uppercase() },
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                            )
                            if (dst != null) {
                                SpBadge(
                                    text = "$src → $dst ${if (match) "✓" else "!"}",
                                    tone = if (match) BadgeTone.OK else BadgeTone.WARN,
                                )
                            } else {
                                Text(
                                    text = src.toString(),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = ext.mutedText,
                                )
                            }
                        }
                    }
                }
            }

            // Step 3: Branches & Switcher (shown once Business exists)
            if (ws.business != null) {
                SectionHeader("Branches", "${ws.branches.size}")
                SpCard(contentPadding = PaddingValues(12.dp)) {
                    ws.branches.forEach { br ->
                        val isActive = isBizMode && br.branchId == ws.activeBranchId
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isActive) ext.brandSoft else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, if (isActive) MaterialTheme.colorScheme.primary else ext.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.switchBranch(br.branchId) }
                                .testTag("biz_branch_row_${br.branchId}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        Icons.Filled.Store,
                                        contentDescription = null,
                                        tint = if (isActive) MaterialTheme.colorScheme.primary else ext.mutedText,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Column {
                                        Text(br.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp))
                                        Text(
                                            text = buildString {
                                                append(br.code)
                                                if (br.address.isNotBlank()) append(" • ${br.address}")
                                            },
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                            color = ext.mutedText,
                                        )
                                    }
                                }
                                SpBadge(
                                    text = if (isActive) "ACTIVE" else if (br.defaultBranch) "MAIN" else "OPEN",
                                    tone = if (isActive) BadgeTone.OK else BadgeTone.MUTED,
                                )
                            }
                        }
                    }

                    if (isOwner) {
                        Spacer(Modifier.height(6.dp))
                        if (!showAddBranch) {
                            SpActionButton(
                                text = "Add Another Branch",
                                icon = Icons.Filled.AddBusiness,
                                outlined = true,
                                onClick = { showAddBranch = true },
                                modifier = Modifier.fillMaxWidth().testTag("biz_show_add_branch_btn"),
                            )
                        } else {
                            Spacer(Modifier.height(4.dp))
                            OutlinedTextField(
                                value = newBranchName,
                                onValueChange = { newBranchName = it },
                                label = { Text("Branch Name *") },
                                placeholder = { Text("e.g. Wuse Market Branch") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedTextField(
                                    value = newBranchCode,
                                    onValueChange = { newBranchCode = it },
                                    label = { Text("Code") },
                                    placeholder = { Text("WUSE") },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.45f),
                                )
                                OutlinedTextField(
                                    value = newBranchPhone,
                                    onValueChange = { newBranchPhone = it },
                                    label = { Text("Phone") },
                                    singleLine = true,
                                    modifier = Modifier.weight(0.55f),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = newBranchAddress,
                                onValueChange = { newBranchAddress = it },
                                label = { Text("Address (Optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SpActionButton(
                                    text = "Cancel",
                                    outlined = true,
                                    onClick = { showAddBranch = false },
                                    modifier = Modifier.weight(1f),
                                )
                                SpActionButton(
                                    text = if (ws.isCreatingBranch) "Saving..." else "Create Branch",
                                    enabled = !ws.isCreatingBranch && newBranchName.isNotBlank(),
                                    onClick = {
                                        viewModel.createBranch(newBranchName, newBranchCode, newBranchAddress, newBranchPhone)
                                        newBranchName = ""
                                        newBranchCode = ""
                                        newBranchAddress = ""
                                        newBranchPhone = ""
                                        showAddBranch = false
                                    },
                                    modifier = Modifier.weight(1.2f).testTag("biz_create_branch_btn"),
                                )
                            }
                        }
                    }
                }

                // Team access summary
                SectionHeader("Team Access & Role", ws.activeRole.name)
                SpCard(contentPadding = PaddingValues(12.dp)) {
                    if (ws.members.isEmpty()) {
                        Text("Your role: ${ws.activeRole.name}", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        ws.members.forEach { m ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(m.displayName, style = MaterialTheme.typography.bodyMedium)
                                SpBadge(
                                    text = if (m.allBranches) "${m.role} • ALL" else "${m.role} • ${m.branchIds.size}",
                                    tone = if (m.role == BusinessRole.OWNER.name) BadgeTone.OK else BadgeTone.BLUE,
                                )
                            }
                        }
                    }
                    if (isOwner) {
                        Spacer(Modifier.height(8.dp))
                        SpActionButton(
                            text = "Manage Staff & Invites",
                            outlined = true,
                            onClick = { viewModel.openStaffManagement() },
                            modifier = Modifier.fillMaxWidth().testTag("biz_open_staff_btn"),
                        )
                        Spacer(Modifier.height(6.dp))
                        SpActionButton(
                            text = "WhatsApp Assistant Pairing",
                            outlined = true,
                            onClick = { viewModel.openWhatsappAssistant() },
                            modifier = Modifier.fillMaxWidth().testTag("biz_open_whatsapp_btn"),
                        )
                    }
                }
            }

            SpActionButton(
                text = "Done",
                outlined = true,
                onClick = { viewModel.dismissModal() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
