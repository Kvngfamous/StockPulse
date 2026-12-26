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
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.BusinessRole
import com.example.data.FormatUtils
import com.example.ui.theme.StockPulseColors
import com.example.viewmodel.MainUiState
import com.example.viewmodel.StockPulseViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsAppAssistantSheet(
    ui: MainUiState,
    viewModel: StockPulseViewModel,
) {
    val ext = StockPulseColors.extended
    val context = LocalContext.current
    val ws = ui.workspace
    val biz = ws.business
    val canManage = ws.activeRole == BusinessRole.OWNER || ws.activeRole == BusinessRole.MANAGER
    val isOwner = ws.activeRole == BusinessRole.OWNER
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var label by remember { mutableStateOf("") }
    var selectedBranchId by remember(ws.activeBranchId, ws.branches) {
        mutableStateOf(ws.activeBranch?.branchId ?: ws.branches.firstOrNull()?.branchId ?: "main")
    }
    var selectedRole by remember { mutableStateOf(BusinessRole.CASHIER) }

    fun copyPairingMessage(text: String) {
        val cb = context.getSystemService(ClipboardManager::class.java)
        cb?.setPrimaryClip(ClipData.newPlainText("StockPulse WhatsApp Pairing", text))
        Toast.makeText(context, "Copied: $text", Toast.LENGTH_SHORT).show()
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
                    Text("WhatsApp Assistant", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "${biz?.name ?: "Business"} • Live branch inventory & sales",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = ext.mutedText,
                    )
                }
                IconButton(
                    onClick = { viewModel.refreshWhatsappLinks() },
                    enabled = !ws.isManagingWhatsapp,
                    modifier = Modifier.testTag("wa_refresh_btn"),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh WhatsApp links")
                }
            }

            if (ws.isManagingWhatsapp) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            ws.whatsappError?.let { err ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ext.dangerSoft,
                    border = BorderStroke(1.dp, ext.dangerBorder),
                    modifier = Modifier.fillMaxWidth().clickable { viewModel.clearWhatsappError() },
                ) {
                    Text(
                        text = "$err (Tap to dismiss)",
                        color = ext.dangerBadgeText,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            SpCard(containerColor = ext.surfaceAlt, contentPadding = PaddingValues(12.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Chat,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Phone numbers are never stored in plain text. Pair a staff WhatsApp line using a one-time hashed code, and all WhatsApp sales stay synced with Android and iPhone/iPad.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = ext.mutedText,
                    )
                }
            }

            // Create new pairing (Owner or Manager)
            if (canManage) {
                SectionHeader("Pair a WhatsApp Line", "ONE-TIME CODE")
                SpCard(contentPadding = PaddingValues(12.dp)) {
                    ws.lastCreatedWhatsappPairing?.let { pairing ->
                        val pairCmd = "PAIR ${pairing.pairingCode}"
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
                                        contentDescription = "Pairing code ready",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Send to your WhatsApp Business bot:",
                                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp),
                                        color = ext.brandBadgeText,
                                    )
                                }
                                Text(
                                    text = pairCmd,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp,
                                    letterSpacing = 1.5.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("wa_created_pairing_code"),
                                )
                                Text(
                                    text = "Shown once only — copy it now for ${pairing.link.displayLabel} (${pairing.link.role}).",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp),
                                    color = ext.mutedText,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SpActionButton(
                                        text = "Copy Command",
                                        icon = Icons.Filled.ContentCopy,
                                        outlined = true,
                                        onClick = { copyPairingMessage(pairCmd) },
                                        modifier = Modifier.weight(1f).testTag("wa_copy_pair_btn"),
                                    )
                                    SpActionButton(
                                        text = "Open WhatsApp",
                                        icon = Icons.Filled.Share,
                                        onClick = {
                                            viewModel.triggerWhatsApp(FormatUtils.encodeWaUrl("", pairCmd))
                                        },
                                        modifier = Modifier.weight(1f).testTag("wa_open_pair_btn"),
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = label,
                        onValueChange = { label = it },
                        label = { Text("Line Label *") },
                        placeholder = { Text("e.g. Main Counter Phone or Oga Line") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("wa_label_input"),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpDropdownField(
                            label = "Branch",
                            selectedText = ws.branches.firstOrNull { it.branchId == selectedBranchId }?.name ?: "Main Branch",
                            options = ws.branches.map { it.branchId to "${it.name} (${it.code})" }
                                .ifEmpty { listOf("main" to "Main Branch") },
                            onSelect = { selectedBranchId = it },
                            modifier = Modifier.weight(1.2f),
                        )
                        SpDropdownField(
                            label = "Role",
                            selectedText = selectedRole.name,
                            options = buildList {
                                if (isOwner) add(BusinessRole.OWNER.name to "OWNER")
                                add(BusinessRole.MANAGER.name to "MANAGER")
                                add(BusinessRole.CASHIER.name to "CASHIER")
                                add(BusinessRole.AUDITOR.name to "AUDITOR")
                            },
                            onSelect = { selectedRole = BusinessRole.fromRaw(it) },
                            modifier = Modifier.weight(0.9f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SpActionButton(
                        text = if (ws.isManagingWhatsapp) "Generating..." else "Generate Pairing Code",
                        icon = Icons.Filled.Link,
                        enabled = !ws.isManagingWhatsapp && label.isNotBlank(),
                        onClick = {
                            viewModel.createWhatsappPairing(label, selectedBranchId, selectedRole)
                            label = ""
                        },
                        modifier = Modifier.fillMaxWidth().testTag("wa_generate_pair_btn"),
                    )
                }
            }

            // Linked lines list
            SectionHeader("Paired WhatsApp Lines", "${ws.whatsappLinks.size}")
            SpCard(contentPadding = PaddingValues(10.dp)) {
                if (ws.whatsappLinks.isEmpty()) {
                    Text(
                        text = "No WhatsApp lines paired yet. Generate a pairing code above to connect your shop assistant.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.mutedText,
                    )
                } else {
                    ws.whatsappLinks.forEachIndexed { idx, link ->
                        val branchName = ws.branches.firstOrNull { it.branchId == link.branchId }?.name ?: link.branchId
                        val statusTone = when (link.pairingStatus) {
                            "ACTIVE" -> BadgeTone.OK
                            "PENDING" -> BadgeTone.WARN
                            else -> BadgeTone.MUTED
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = link.displayLabel,
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                                )
                                Text(
                                    text = "$branchName • ${link.role}",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                                    color = ext.mutedText,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SpBadge(text = link.pairingStatus, tone = statusTone)
                                if (canManage && link.pairingStatus != "REVOKED") {
                                    IconButton(
                                        onClick = { viewModel.revokeWhatsappLink(link.linkId) },
                                        enabled = !ws.isManagingWhatsapp,
                                        modifier = Modifier.testTag("wa_revoke_${link.linkId}"),
                                    ) {
                                        Icon(
                                            Icons.Filled.Block,
                                            contentDescription = "Revoke WhatsApp link",
                                            tint = ext.danger,
                                        )
                                    }
                                } else if (isOwner && link.pairingStatus == "REVOKED") {
                                    IconButton(
                                        onClick = { viewModel.deleteWhatsappLink(link.linkId) },
                                        enabled = !ws.isManagingWhatsapp,
                                        modifier = Modifier.testTag("wa_delete_${link.linkId}"),
                                    ) {
                                        Icon(
                                            Icons.Filled.DeleteOutline,
                                            contentDescription = "Delete revoked link",
                                            tint = ext.mutedText,
                                        )
                                    }
                                }
                            }
                        }
                        if (idx < ws.whatsappLinks.lastIndex) {
                            HorizontalDivider(color = ext.cardBorder)
                        }
                    }
                }
            }

            // Command Cheat Sheet
            SectionHeader("WhatsApp Commands")
            SpCard(containerColor = ext.surfaceAlt, contentPadding = PaddingValues(12.dp)) {
                val commands = listOf(
                    "STOCK peak" to "Check live quantity & selling price",
                    "LOW" to "See items below reorder level",
                    "TODAY" to "Today's sales, payment split & profit",
                    "SELL 2 peak transfer" to "Record sale & update live stock",
                    "EXPENSE 3000 fuel" to "Log a till expense",
                    "UNPAIR" to "Disconnect that WhatsApp number",
                )
                commands.forEachIndexed { idx, (cmd, desc) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = cmd,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(0.46f),
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                            color = ext.mutedText,
                            modifier = Modifier.weight(0.54f),
                        )
                    }
                    if (idx < commands.lastIndex) {
                        HorizontalDivider(color = ext.cardBorder)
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
