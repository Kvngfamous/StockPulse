package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
enum class BusinessRole {
    OWNER,
    MANAGER,
    CASHIER,
    AUDITOR;

    companion object {
        fun fromRaw(raw: String?): BusinessRole =
            entries.firstOrNull { it.name == raw } ?: CASHIER
    }
}

@Keep
@IgnoreExtraProperties
data class BusinessRecord(
    val businessId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "",
    val ownerPhone: String = "",
    val bankInfo: String = "",
    val bridgeUrl: String = "",
    val currency: String = "₦",
    val printMode: String = "BROWSER",
    val lang: String = "en",
    val enableVat: Boolean = false,
    val vatRate: Double = 7.5,
    val nextId: Long = 1L,
    val defaultBranchId: String = "main",
    val sourceLegacyUserId: String = "",
    val migrationStatus: String = "NATIVE",
    val active: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BusinessMemberRecord(
    val uid: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val role: String = BusinessRole.CASHIER.name,
    val displayName: String = "",
    val allBranches: Boolean = false,
    val branchIds: List<String> = emptyList(),
    val active: Boolean = true,
    val invitedBy: String = "",
    val inviteCode: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BusinessInviteRecord(
    val inviteCode: String = "",
    val businessId: String = "",
    val memberUids: List<String> = emptyList(),
    val displayName: String = "",
    val role: String = BusinessRole.CASHIER.name,
    val allBranches: Boolean = false,
    val branchIds: List<String> = emptyList(),
    val status: String = "PENDING",
    val createdBy: String = "",
    val claimedBy: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class BranchRecord(
    val branchId: String = "",
    val businessId: String = "",
    val ownerUid: String = "",
    val memberUids: List<String> = emptyList(),
    val name: String = "Main Branch",
    val code: String = "MAIN",
    val address: String = "",
    val phone: String = "",
    val bankInfo: String = "",
    val defaultBranch: Boolean = true,
    val active: Boolean = true,
    val activeStockTakeId: Int? = null,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LegacyBackupSnapshot(
    val backupId: String = "",
    val userId: String = "",
    val targetBusinessId: String = "",
    val targetBranchId: String = "main",
    val shopName: String = "",
    val totalRecords: Int = 0,
    val collectionCounts: Map<String, Long> = emptyMap(),
    val schemaVersion: Int = 1,
    val createdAtStr: String = "",
)

@Keep
@IgnoreExtraProperties
data class MigrationReport(
    val businessId: String = "",
    val branchId: String = "main",
    val backupId: String = "",
    val sourceCounts: Map<String, Long> = emptyMap(),
    val copiedCounts: Map<String, Long> = emptyMap(),
    val verified: Boolean = false,
)

@Keep
@IgnoreExtraProperties
data class WhatsappLinkRecord(
    val linkId: String = "",
    val businessId: String = "",
    val branchId: String = "main",
    val memberUids: List<String> = emptyList(),
    val phoneHash: String = "",
    val displayLabel: String = "",
    val role: String = BusinessRole.OWNER.name,
    val pairingStatus: String = "PENDING",
    val createdBy: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null,
)
