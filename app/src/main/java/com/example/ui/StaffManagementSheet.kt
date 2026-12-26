package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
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
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BusinessInviteRecord
import com.example.data.BusinessMemberRecord
import com.example.data.BusinessRole
import com.example.data.FormatUtils
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

private fun roleBadgeTone(role: String): BadgeTone = when (role) {
    BusinessRole.OWNER.name -> BadgeTone.OK
    BusinessRole.MANAGER.name -> BadgeTone.BLUE
    BusinessRole.CASHIER.name -> BadgeTone.WARN
    else -> BadgeTone.MUTED
}

private fun roleSummary(role: BusinessRole): String = when (role) {
    BusinessRole.OWNER -> "Full control: branches, staff, settings, prices & reports"
    BusinessRole.MANAGER -> "Products, prices, restocks, stock takes, day close & sales"
    BusinessRole.CASHIER -> "Sales, customers, expenses & cashback (cannot edit prices)"
    BusinessRole.AUDITOR -> "Read-only access to reports, sales, stock & audit ledger"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StaffManagementSheet(
    ui: MainUiState,
    viewModel: StockPulseViewModel,
) {
    val ext = StockPulseColors.extended
    val context = LocalContext.current
    val ws = ui.workspace
    val biz = ws.business
    val isOwner = ws.activeRole == BusinessRole.OWNER
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var inviteName by remember { mutableStateOf("") }
    var inviteRole by remember { mutableStateOf(BusinessRole.CASHIER) }
    var inviteAllBranches by remember { mutableStateOf(false) }
    var selectedBranchIds by remember(ws.activeBranchId, ws.branches) {
        mutableStateOf(
            setOfNotNull(ws.activeBranch?.branchId ?: ws.branches.firstOrNull()?.branchId)
        )
    }
    var editingMember by remember { mutableStateOf<BusinessMemberRecord?>(null) }

    fun copyCode(code: String) {
        val cb = context.getSystemService(ClipboardManager::class.java)
        cb?.setPrimaryClip(ClipData.newPlainText("StockPulse Invite Code", code))
        Toast.makeText(context, "Copied invite code $code", Toast.LENGTH_SHORT).show()
    }

    fun shareInviteOnWhatsApp(inv: BusinessInviteRecord) {
        val shop = biz?.name ?: ui.appState.shopName
        val branchScope = if (inv.allBranches) {
            "All branches"
        } else {
            ws.branches.filter { it.branchId in inv.branchIds }.joinToString(", ") { it.name }
                .ifBlank { "Assigned branch" }
        }
        val msg = buildString {
            appendLine("*Join $shop on StockPulse NG*")
            appendLine("Role: ${inv.role}")
            appendLine("Branches: $branchScope")
            appendLine()
            appendLine("1. Sign in with your Google account.")
            appendLine("2. Open Settings → Staff & Roles → Join a Business.")
            appendLine("3. Enter invite code: *${inv.inviteCode}*")
        }
        viewModel.triggerWhatsApp(FormatUtils.encodeWaUrl("", msg))
    }

    editingMember?.let { member ->
        EditMemberDialog(
            member = member,
            branches = ws.branches,
            onDismiss = { editingMember = null },
            onSave = { role, name, allBr, brIds, active ->
                editingMember = null
                viewModel.updateStaffMember(member.uid, role, name, allBr, brIds, active)
            },
        )
    }

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissModal() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Staff & Roles", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "${biz?.name ?: "Business"} • Your role: ${ws.activeRole.name}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = ext.mutedText,
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshStaffAndInvites() },
                    enabled = !ws.isManagingStaff,
                    modifier = Modifier.testTag("staff_refresh_btn"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh staff list")
                }
            }

            if (ws.isManagingStaff) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            ws.staffError?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ext.dangerSoft,
                    border = BorderStroke(1.dp, ext.dangerBorder),
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.clearStaffError() },
                ) {
                    Text(
                        text = "$err (Tap to dismiss)",
                        color = ext.dangerBadgeText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            // Role Summary & Sync Access
            SpCard(containerColor = ext.surfaceAlt, contentPadding = PaddingValues(12.dp)) {
                Text(
                    text = "Each staff member signs in with their own Google account using a one-time invite code (no passwords or emails shared).",
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    color = ext.mutedText,
                )
                if (isOwner) {
                    Spacer(Modifier.height(8.dp))
                    SpActionButton(
                        text = "Sync Branch Access to All Records",
                        icon = Icons.Filled.Sync,
                        outlined = true,
                        enabled = !ws.isManagingStaff,
                        onClick = { viewModel.syncStaffAccess() },
                        modifier = Modifier.fillMaxWidth().testTag("staff_sync_access_btn"),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Run this after a new staff member joins so they can see existing sales, SKUs & reports for their branch.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                        color = ext.mutedText,
                    )
                }
            }

            // Team Members List
            SectionHeader("Team Members", "${ws.members.size}")
            SpCard(contentPadding = PaddingValues(10.dp)) {
                if (ws.members.isEmpty()) {
                    Text(
                        text = "No team members loaded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                } else {
                    ws.members.forEachIndexed { idx, m ->
                        val isFoundingOwner = m.uid == biz?.ownerUid
                        val branchSummary = if (m.allBranches) {
                            "All branches"
                        } else {
                            "${m.branchIds.size} branch${if (m.branchIds.size == 1) "" else "es"}"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .then(
                                    if (isOwner && !isFoundingOwner) {
                                        Modifier.clickable { editingMember = m }
                                    } else Modifier
                                )
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = m.displayName.ifBlank { "Member" },
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                    )
                                    if (!m.active) {
                                        SpBadge(text = "SUSPENDED", tone = BadgeTone.DANGER)
                                    }
                                }
                                Text(
                                    text = "$branchSummary${if (isFoundingOwner) " • Founding Owner" else ""}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                    color = ext.mutedText,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SpBadge(text = m.role, tone = roleBadgeTone(m.role))
                                if (isFoundingOwner) {
                                    Icon(
                                        Icons.Filled.Lock,
                                        contentDescription = "Protected founding owner",
                                        tint = ext.mutedText,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else if (isOwner) {
                                    Icon(
                                        Icons.Filled.Edit,
                                        contentDescription = "Edit staff member",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        if (idx < ws.members.lastIndex) {
                            HorizontalDivider(color = ext.cardBorder)
                        }
                    }
                }
            }

            // Invite Staff Form (Owner only)
            if (isOwner) {
                SectionHeader("Invite Staff Member", "ONE-TIME CODE")
                SpCard(contentPadding = PaddingValues(12.dp)) {
                    ws.lastCreatedInvite?.let { created ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = ext.brandSoft,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.Filled.VerifiedUser,
                                        contentDescription = "Invite ready",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Invite Ready for ${created.displayName}",
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                                        color = ext.brandBadgeText,
                                    )
                                }
                                Text(
                                    text = created.inviteCode,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp,
                                    letterSpacing = 2.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("staff_created_invite_code"),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SpActionButton(
                                        text = "Copy Code",
                                        icon = Icons.Filled.ContentCopy,
                                        outlined = true,
                                        onClick = { copyCode(created.inviteCode) },
                                        modifier = Modifier.weight(1f).testTag("staff_copy_invite_btn"),
                                    )
                                    SpActionButton(
                                        text = "WhatsApp",
                                        icon = Icons.Filled.Share,
                                        onClick = { shareInviteOnWhatsApp(created) },
                                        modifier = Modifier.weight(1f).testTag("staff_share_invite_btn"),
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = inviteName,
                        onValueChange = { inviteName = it },
                        label = { Text("Staff Name *") },
                        placeholder = { Text("e.g. Chidi or Blessing") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("staff_invite_name_input"),
                    )
                    Spacer(Modifier.height(8.dp))
                    SpDropdownField(
                        label = "Role",
                        selectedText = inviteRole.name,
                        options = listOf(
                            BusinessRole.CASHIER.name to "CASHIER (Sell & Expenses)",
                            BusinessRole.MANAGER.name to "MANAGER (Stock & Prices)",
                            BusinessRole.AUDITOR.name to "AUDITOR (Read-Only)",
                        ),
                        onSelect = { inviteRole = BusinessRole.fromRaw(it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = roleSummary(inviteRole),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                        color = ext.mutedText,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = inviteAllBranches,
                            onCheckedChange = { inviteAllBranches = it },
                        )
                        Text(
                            text = "Grant access to all branches",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (!inviteAllBranches && ws.branches.isNotEmpty()) {
                        ws.branches.forEach { br ->
                            val checked = br.branchId in selectedBranchIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedBranchIds = if (checked) {
                                            selectedBranchIds - br.branchId
                                        } else {
                                            selectedBranchIds + br.branchId
                                        }
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        selectedBranchIds = if (isChecked) {
                                            selectedBranchIds + br.branchId
                                        } else {
                                            selectedBranchIds - br.branchId
                                        }
                                    },
                                )
                                Text("${br.name} (${br.code})", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    SpActionButton(
                        text = if (ws.isManagingStaff) "Generating..." else "Generate Invite Code",
                        icon = Icons.Filled.GroupAdd,
                        enabled = !ws.isManagingStaff && inviteName.isNotBlank(),
                        onClick = {
                            val brList = if (inviteAllBranches) emptyList() else selectedBranchIds.toList()
                            viewModel.createStaffInvite(inviteName, inviteRole, inviteAllBranches, brList)
                            inviteName = ""
                        },
                        modifier = Modifier.fillMaxWidth().testTag("staff_generate_invite_btn"),
                    )
                }

                // Existing Invites List
                if (ws.invites.isNotEmpty()) {
                    SectionHeader("Invite History", "${ws.invites.size}")
                    SpCard(contentPadding = PaddingValues(10.dp)) {
                        ws.invites.forEachIndexed { idx, inv ->
                            val tone = when (inv.status) {
                                "PENDING" -> BadgeTone.WARN
                                "CLAIMED" -> BadgeTone.OK
                                else -> BadgeTone.MUTED
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${inv.displayName} • ${inv.role}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                                        )
                                        Text(
                                            text = inv.inviteCode,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            color = ext.mutedText,
                                        )
                                    }
                                    SpBadge(text = inv.status, tone = tone)
                                }
                                if (inv.status == "PENDING") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        SpActionButton(
                                            text = "Copy",
                                            icon = Icons.Filled.ContentCopy,
                                            outlined = true,
                                            onClick = { copyCode(inv.inviteCode) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        SpActionButton(
                                            text = "Share",
                                            icon = Icons.Filled.Share,
                                            outlined = true,
                                            onClick = { shareInviteOnWhatsApp(inv) },
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { viewModel.revokeStaffInvite(inv.inviteCode) },
                                            enabled = !ws.isManagingStaff,
                                            modifier = Modifier.testTag("staff_revoke_invite_${inv.inviteCode}"),
                                        ) {
                                            Icon(
                                                Icons.Filled.Block,
                                                contentDescription = "Revoke invite code",
                                                tint = ext.danger,
                                            )
                                        }
                                    }
                                }
                            }
                            if (idx < ws.invites.lastIndex) {
                                HorizontalDivider(color = ext.cardBorder)
                            }
                        }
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

@Composable
private fun EditMemberDialog(
    member: BusinessMemberRecord,
    branches: List<com.example.data.BranchRecord>,
    onDismiss: () -> Unit,
    onSave: (BusinessRole, String, Boolean, List<String>, Boolean) -> Unit,
) {
    val ext = StockPulseColors.extended
    var displayName by remember { mutableStateOf(member.displayName) }
    var role by remember { mutableStateOf(BusinessRole.fromRaw(member.role)) }
    var allBranches by remember { mutableStateOf(member.allBranches) }
    var branchIds by remember { mutableStateOf(member.branchIds.toSet()) }
    var active by remember { mutableStateOf(member.active) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Staff Access") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = displayName,
                    onValueChange = { displayName = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                SpDropdownField(
                    label = "Role",
                    selectedText = role.name,
                    options = listOf(
                        BusinessRole.CASHIER.name to "CASHIER",
                        BusinessRole.MANAGER.name to "MANAGER",
                        BusinessRole.AUDITOR.name to "AUDITOR",
                    ),
                    onSelect = { role = BusinessRole.fromRaw(it) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Account Active", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = active, onCheckedChange = { active = it })
                }
                if (!active) {
                    Text(
                        text = "Suspending removes this staff member from all branches on save.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                        color = ext.danger,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allBranches, onCheckedChange = { allBranches = it })
                    Text("All Branches", style = MaterialTheme.typography.bodyMedium)
                }
                if (!allBranches) {
                    branches.forEach { br ->
                        val checked = br.branchId in branchIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    branchIds = if (checked) branchIds - br.branchId else branchIds + br.branchId
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    branchIds = if (isChecked) branchIds + br.branchId else branchIds - br.branchId
                                },
                            )
                            Text("${br.name} (${br.code})", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val outBranches = if (allBranches) emptyList() else branchIds.toList()
                    onSave(role, displayName, allBranches, outBranches, active)
                },
            ) {
                Text("Save & Sync", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JoinBusinessSheet(
    ui: MainUiState,
    viewModel: StockPulseViewModel,
) {
    val ext = StockPulseColors.extended
    val ws = ui.workspace
    var inviteCode by remember { mutableStateOf("") }
    var displayName by remember { mutableStateOf(ui.userDisplayName) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { viewModel.dismissModal() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Join a Business", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "Enter the one-time invite code shared by your shop owner to access their assigned branch with your own Google account.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                color = ext.mutedText,
            )

            if (ws.isManagingStaff) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            ws.staffError?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ext.dangerSoft,
                    border = BorderStroke(1.dp, ext.dangerBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = err,
                        color = ext.dangerBadgeText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            OutlinedTextField(
                value = inviteCode,
                onValueChange = { inviteCode = it.uppercase().filter { ch -> ch.isLetterOrDigit() || ch == '-' || ch == '_' } },
                label = { Text("Invite Code *") },
                placeholder = { Text("e.g. SP8K4M9Q2X") },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.5.sp,
                ),
                modifier = Modifier.fillMaxWidth().testTag("join_biz_code_input"),
            )

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it },
                label = { Text("Your Display Name (Optional)") },
                placeholder = { Text("Name shown on sales & team list") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("join_biz_name_input"),
            )

            SpActionButton(
                text = if (ws.isManagingStaff) "Joining..." else "Join Business",
                icon = Icons.Filled.GroupAdd,
                enabled = !ws.isManagingStaff && inviteCode.length >= 8,
                onClick = { viewModel.claimStaffInvite(inviteCode, displayName) },
                modifier = Modifier.fillMaxWidth().testTag("join_biz_submit_btn"),
            )

            SpActionButton(
                text = "Cancel",
                outlined = true,
                onClick = { viewModel.dismissModal() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
