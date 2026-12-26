package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.WriteBatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.SecureRandom

private const val INVITE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
private const val MAX_STAFF_SYNC_BATCH_OPS = 400

data class ClaimInviteResult(
    val businessId: String,
    val role: BusinessRole,
    val branchIds: List<String>,
    val allBranches: Boolean,
)

/**
 * Phase 3 Staff Accounts, Roles & High-Entropy Invite Code Repository.
 *
 * - Zero staff emails or phone numbers are stored in `/businessInvites`.
 * - Atomic batch claim marks an invite `CLAIMED` and creates `/businesses/{bizId}/members/{uid}`.
 * - Owner-only `syncBusinessMemberUids` refreshes `memberUids` across business, branches, and
 *   branch subcollections while keeping financial fields & `updatedAt` strictly immutable.
 */
class StaffManagementRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private val rng = SecureRandom()

    private fun requireCurrentUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Please sign in with Google first.")

    private fun bizDoc(businessId: String) =
        db.collection("businesses").document(businessId)

    private fun inviteDoc(code: String) =
        db.collection("businessInvites").document(code)

    fun generateInviteCode(): String {
        val sb = StringBuilder("SP")
        repeat(10) {
            sb.append(INVITE_ALPHABET[rng.nextInt(INVITE_ALPHABET.length)])
        }
        return sb.toString()
    }

    suspend fun createInvite(
        businessId: String,
        memberUids: List<String>,
        displayName: String,
        role: BusinessRole,
        allBranches: Boolean,
        branchIds: List<String>,
    ): Result<BusinessInviteRecord> = withContext(Dispatchers.IO) {
        try {
            val uid = requireCurrentUid()
            if (role == BusinessRole.OWNER) {
                return@withContext Result.failure(IllegalArgumentException("Cannot invite another OWNER. Choose Manager, Cashier, or Auditor."))
            }
            val safeName = displayName.trim().take(80)
            if (safeName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Staff display name is required."))
            }
            val safeBranches = if (allBranches) emptyList() else branchIds.distinct().take(50)
            if (!allBranches && safeBranches.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Select at least one branch or enable All Branches."))
            }
            val code = generateInviteCode()
            val scopeUids = (memberUids + uid).distinct().take(50)
            val data = mapOf<String, Any>(
                "inviteCode" to code,
                "businessId" to businessId,
                "memberUids" to scopeUids,
                "displayName" to safeName,
                "role" to role.name,
                "allBranches" to allBranches,
                "branchIds" to safeBranches,
                "status" to "PENDING",
                "createdBy" to uid,
                "claimedBy" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            inviteDoc(code).set(data).await()
            Result.success(
                BusinessInviteRecord(
                    inviteCode = code,
                    businessId = businessId,
                    memberUids = scopeUids,
                    displayName = safeName,
                    role = role.name,
                    allBranches = allBranches,
                    branchIds = safeBranches,
                    status = "PENDING",
                    createdBy = uid,
                    claimedBy = "",
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "businessInvites", auth)
            Result.failure(e)
        }
    }

    suspend fun fetchInvites(businessId: String, uid: String): Result<List<BusinessInviteRecord>> =
        withContext(Dispatchers.IO) {
            try {
                val currentUid = requireCurrentUid()
                if (currentUid != uid) throw SecurityException("Active account mismatch.")
                val qs = db.collection("businessInvites")
                    .whereArrayContains("memberUids", currentUid)
                    .get()
                    .await()
                val invites = qs.documents
                    .mapNotNull { readInvite(it) }
                    .filter { it.businessId == businessId }
                    .sortedWith(compareBy<BusinessInviteRecord> {
                        when (it.status) {
                            "PENDING" -> 0
                            "CLAIMED" -> 1
                            else -> 2
                        }
                    }.thenBy { it.displayName })
                Result.success(invites)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, "businessInvites", auth)
                Result.failure(e)
            }
        }

    suspend fun revokeInvite(inviteCode: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            requireCurrentUid()
            val clean = inviteCode.trim().uppercase()
            inviteDoc(clean).update(
                mapOf(
                    "status" to "REVOKED",
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "businessInvites/$inviteCode", auth)
            Result.failure(e)
        }
    }

    suspend fun claimInvite(inviteCodeRaw: String, displayNameOverride: String): Result<ClaimInviteResult> =
        withContext(Dispatchers.IO) {
            try {
                val uid = requireCurrentUid()
                val code = inviteCodeRaw.trim().uppercase().replace(" ", "")
                if (code.length < 8 || code.length > 32 || !code.matches(Regex("^[A-Z0-9_-]+$"))) {
                    return@withContext Result.failure(IllegalArgumentException("Enter a valid invite code (e.g. SP8K4M9Q2X)."))
                }
                val invRef = inviteDoc(code)
                val snap = invRef.get().await()
                if (!snap.exists()) {
                    return@withContext Result.failure(IllegalArgumentException("Invite code not found. Double-check the code with the shop owner."))
                }
                val inv = readInvite(snap)
                    ?: return@withContext Result.failure(IllegalStateException("Invite record could not be read."))
                when (inv.status) {
                    "CLAIMED" -> return@withContext Result.failure(IllegalStateException("This invite code has already been used."))
                    "REVOKED" -> return@withContext Result.failure(IllegalStateException("This invite code was revoked by the owner."))
                }
                if (inv.businessId.isBlank() || inv.createdBy.isBlank()) {
                    return@withContext Result.failure(IllegalStateException("Invite is missing business details."))
                }
                val role = BusinessRole.fromRaw(inv.role)
                if (role == BusinessRole.OWNER) {
                    return@withContext Result.failure(SecurityException("Invalid invite role."))
                }

                val finalName = displayNameOverride.trim().ifBlank { inv.displayName }.ifBlank { "Staff Member" }.take(80)
                val memberUids = listOf(inv.createdBy, uid).distinct().take(50)
                val memberRef = bizDoc(inv.businessId).collection("members").document(uid)

                val batch = db.batch()
                batch.update(
                    invRef,
                    mapOf(
                        "status" to "CLAIMED",
                        "claimedBy" to uid,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.set(
                    memberRef,
                    mapOf<String, Any>(
                        "uid" to uid,
                        "businessId" to inv.businessId,
                        "memberUids" to memberUids,
                        "role" to role.name,
                        "displayName" to finalName,
                        "allBranches" to inv.allBranches,
                        "branchIds" to inv.branchIds,
                        "active" to true,
                        "invitedBy" to inv.createdBy,
                        "inviteCode" to code,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.commit().await()

                Result.success(
                    ClaimInviteResult(
                        businessId = inv.businessId,
                        role = role,
                        branchIds = inv.branchIds,
                        allBranches = inv.allBranches,
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "businessInvites/$inviteCodeRaw", auth)
                Result.failure(e)
            }
        }

    suspend fun updateMemberAccess(
        businessId: String,
        ownerUid: String,
        memberUid: String,
        role: BusinessRole,
        displayName: String,
        allBranches: Boolean,
        branchIds: List<String>,
        active: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            requireCurrentUid()
            if (memberUid == ownerUid && (role != BusinessRole.OWNER || !active || !allBranches)) {
                return@withContext Result.failure(IllegalArgumentException("The founding Owner account cannot be demoted or suspended."))
            }
            val safeName = displayName.trim().ifBlank { "Member" }.take(80)
            val safeBranches = if (allBranches) emptyList() else branchIds.distinct().take(50)
            if (memberUid != ownerUid && !allBranches && safeBranches.isEmpty() && active) {
                return@withContext Result.failure(IllegalArgumentException("Assign at least one branch or enable All Branches."))
            }
            bizDoc(businessId).collection("members").document(memberUid).update(
                mapOf(
                    "role" to role.name,
                    "displayName" to safeName,
                    "allBranches" to allBranches,
                    "branchIds" to safeBranches,
                    "active" to active,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "businesses/$businessId/members/$memberUid", auth)
            Result.failure(e)
        }
    }

    /**
     * Synchronizes bounded `memberUids` lists across the business, branches, members, invites,
     * and branch subcollections so newly joined staff can list pre-join records and suspended
     * staff immediately lose access. Financial fields and `updatedAt` on append-only records
     * are NEVER modified.
     */
    suspend fun syncBusinessMemberUids(businessId: String, ownerUid: String): Result<Int> =
        withContext(Dispatchers.IO) {
            try {
                val currentUid = requireCurrentUid()
                if (currentUid != ownerUid) {
                    return@withContext Result.failure(SecurityException("Only the founding Owner can sync business access."))
                }
                val bRef = bizDoc(businessId)
                val memberDocs = bRef.collection("members")
                    .whereArrayContains("memberUids", ownerUid)
                    .get()
                    .await()
                    .documents

                data class MemberAccess(val uid: String, val active: Boolean, val allBranches: Boolean, val branchIds: List<String>)
                val parsedMembers = memberDocs.mapNotNull { snap ->
                    val d = snap.data ?: return@mapNotNull null
                    MemberAccess(
                        uid = (d["uid"] as? String) ?: snap.id,
                        active = (d["active"] as? Boolean) ?: true,
                        allBranches = (d["allBranches"] as? Boolean) ?: false,
                        branchIds = (d["branchIds"] as? List<*>).orEmpty().mapNotNull { it as? String },
                    )
                }

                val activeBusinessUids = (listOf(ownerUid) + parsedMembers.filter { it.active }.map { it.uid })
                    .distinct()
                    .take(50)

                val ops = mutableListOf<(WriteBatch) -> Unit>()

                // Business root doc
                ops.add { b ->
                    b.update(bRef, mapOf("memberUids" to activeBusinessUids, "updatedAt" to FieldValue.serverTimestamp()))
                }

                // Member docs (keep ownerUid included so owner can always list/manage even suspended staff)
                for (snap in memberDocs) {
                    ops.add { b ->
                        b.update(snap.reference, mapOf("memberUids" to activeBusinessUids, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                }

                // Pending/claimed invites for this business
                val inviteDocs = db.collection("businessInvites")
                    .whereArrayContains("memberUids", ownerUid)
                    .get()
                    .await()
                    .documents
                    .filter { (it.getString("businessId") ?: "") == businessId }
                for (snap in inviteDocs) {
                    ops.add { b ->
                        b.update(snap.reference, mapOf("memberUids" to activeBusinessUids, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                }

                // Phase 4 WhatsApp pairing links
                val waDocs = bRef.collection("whatsappLinks")
                    .whereArrayContains("memberUids", ownerUid)
                    .get()
                    .await()
                    .documents
                for (snap in waDocs) {
                    ops.add { b ->
                        b.update(snap.reference, mapOf("memberUids" to activeBusinessUids, "updatedAt" to FieldValue.serverTimestamp()))
                    }
                }

                // Branches and all 9 branch subcollections
                val branchDocs = bRef.collection("branches")
                    .whereArrayContains("memberUids", ownerUid)
                    .get()
                    .await()
                    .documents

                val mutableCols = listOf("skus", "customers", "suppliers")
                val accessOnlyCols = listOf("sales", "expenses", "cashback", "dayCloses", "stockTakes", "ledger")

                for (brSnap in branchDocs) {
                    val branchId = brSnap.id
                    val branchUids = (listOf(ownerUid) + parsedMembers.filter {
                        it.active && (it.allBranches || branchId in it.branchIds)
                    }.map { it.uid }).distinct().take(50)

                    ops.add { b ->
                        b.update(brSnap.reference, mapOf("memberUids" to branchUids, "updatedAt" to FieldValue.serverTimestamp()))
                    }

                    for (col in mutableCols) {
                        val docs = brSnap.reference.collection(col)
                            .whereArrayContains("memberUids", ownerUid)
                            .get()
                            .await()
                            .documents
                        for (doc in docs) {
                            ops.add { b ->
                                b.update(doc.reference, mapOf("memberUids" to branchUids, "updatedAt" to FieldValue.serverTimestamp()))
                            }
                        }
                    }

                    for (col in accessOnlyCols) {
                        val docs = brSnap.reference.collection(col)
                            .whereArrayContains("memberUids", ownerUid)
                            .get()
                            .await()
                            .documents
                        for (doc in docs) {
                            // Strictly `memberUids` only — financial fields and updatedAt remain immutable
                            ops.add { b ->
                                b.update(doc.reference, mapOf("memberUids" to branchUids))
                            }
                        }
                    }
                }

                for (chunk in ops.chunked(MAX_STAFF_SYNC_BATCH_OPS)) {
                    val batch = db.batch()
                    chunk.forEach { it(batch) }
                    batch.commit().await()
                }
                Result.success(ops.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, "businesses/$businessId", auth)
                Result.failure(e)
            }
        }

    private fun readInvite(snap: DocumentSnapshot): BusinessInviteRecord? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return BusinessInviteRecord(
            inviteCode = (d["inviteCode"] as? String) ?: snap.id,
            businessId = (d["businessId"] as? String).orEmpty(),
            memberUids = (d["memberUids"] as? List<*>).orEmpty().mapNotNull { it as? String },
            displayName = (d["displayName"] as? String).orEmpty(),
            role = (d["role"] as? String) ?: BusinessRole.CASHIER.name,
            allBranches = (d["allBranches"] as? Boolean) ?: false,
            branchIds = (d["branchIds"] as? List<*>).orEmpty().mapNotNull { it as? String },
            status = (d["status"] as? String) ?: "PENDING",
            createdBy = (d["createdBy"] as? String).orEmpty(),
            claimedBy = (d["claimedBy"] as? String).orEmpty(),
        )
    }
}
