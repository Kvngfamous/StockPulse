package com.example.data

import android.content.Context
import com.example.R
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MAX_MIGRATION_BATCH_OPS = 400
private const val DEFAULT_BRANCH_ID = "main"

/**
 * Phase 1 non-destructive backup & migration helper.
 *
 * Guarantees:
 * - Reads `/users/{userId}` and all 9 legacy subcollections WITHOUT modifying or deleting them.
 * - Saves immutable backup metadata under `/users/{userId}/legacyBackups/{backupId}`.
 * - Idempotently copies records into `/businesses/biz_{userId}/branches/main/...` and verifies
 *   exact per-collection counts before marking `migrationStatus = "VERIFIED"`.
 * - Preserves full compatibility with existing Android and iPhone/iPad PWA clients.
 */
class BusinessBackupAndMigration(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id)),
        auth = Firebase.auth,
    )

    companion object {
        val LEGACY_COLLECTIONS = listOf(
            "skus",
            "sales",
            "customers",
            "suppliers",
            "expenses",
            "cashback",
            "dayCloses",
            "stockTakes",
            "ledger",
        )

        private val IMMUTABLE_OPS_COLLECTIONS = setOf(
            "sales",
            "expenses",
            "cashback",
            "dayCloses",
            "ledger",
        )

        fun defaultBusinessIdForUser(userId: String): String =
            "biz_${userId.take(100)}"
    }

    private fun requireAuthorizedUid(expectedUid: String): String {
        val current = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google first.")
        if (current != expectedUid) {
            throw SecurityException("Authenticated user does not match active shop owner.")
        }
        return current
    }

    private fun nowStamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun backupDocId(): String =
        "bkp_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}"

    /**
     * Records an immutable metadata backup snapshot of the user's legacy `/users/{userId}` data
     * prior to migration. Does not alter or delete any legacy records.
     */
    suspend fun recordLegacyBackup(
        userId: String,
        targetBusinessId: String = defaultBusinessIdForUser(userId),
        targetBranchId: String = DEFAULT_BRANCH_ID,
    ): Result<LegacyBackupSnapshot> = withContext(Dispatchers.IO) {
        try {
            val uid = requireAuthorizedUid(userId)
            val userRef = db.collection("users").document(uid)
            val profileSnap = userRef.get().await()
            val shopName = profileSnap.getString("shopName")
                ?.trim()
                ?.ifBlank { "StockPulse NG Store" }
                ?.take(120)
                ?: "StockPulse NG Store"

            val counts = mutableMapOf<String, Long>()
            var total = 0
            for (col in LEGACY_COLLECTIONS) {
                val qs = userRef.collection(col).get().await()
                val c = qs.size().toLong()
                counts[col] = c
                total += c.toInt()
            }

            val bkpId = backupDocId()
            val stamp = nowStamp()
            val payload = mapOf(
                "userId" to uid,
                "targetBusinessId" to targetBusinessId,
                "targetBranchId" to targetBranchId,
                "shopName" to shopName,
                "totalRecords" to total.toLong(),
                "collectionCounts" to counts,
                "schemaVersion" to 1L,
                "createdAtStr" to stamp.take(40),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            userRef.collection("legacyBackups").document(bkpId).set(payload).await()

            Result.success(
                LegacyBackupSnapshot(
                    backupId = bkpId,
                    userId = uid,
                    targetBusinessId = targetBusinessId,
                    targetBranchId = targetBranchId,
                    shopName = shopName,
                    totalRecords = total,
                    collectionCounts = counts,
                    schemaVersion = 1,
                    createdAtStr = stamp,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId/legacyBackups", auth)
            Result.failure(e)
        }
    }

    /**
     * Additive, idempotent migration from `/users/{userId}` into
     * `/businesses/biz_{userId}/branches/main/...`.
     *
     * Legacy `/users/{userId}` documents are NEVER modified or deleted.
     */
    suspend fun migrateLegacyUserToBusiness(
        userId: String,
        ownerDisplayName: String = "Owner",
        branchName: String = "Main Branch",
    ): Result<MigrationReport> = withContext(Dispatchers.IO) {
        try {
            val uid = requireAuthorizedUid(userId)
            val businessId = defaultBusinessIdForUser(uid)
            val branchId = DEFAULT_BRANCH_ID
            val userRef = db.collection("users").document(uid)
            val bizRef = db.collection("businesses").document(businessId)
            val branchRef = bizRef.collection("branches").document(branchId)

            // Step 1: Always record an immutable legacy backup snapshot first
            val backupResult = recordLegacyBackup(uid, businessId, branchId)
            val backup = backupResult.getOrElse { return@withContext Result.failure(it) }

            val profileSnap = userRef.get().await()
            val shopName = profileSnap.getString("shopName")
                ?.trim()
                ?.ifBlank { "StockPulse NG Store" }
                ?.take(120)
                ?: "StockPulse NG Store"
            val ownerPhone = profileSnap.getString("ownerPhone")?.take(40) ?: ""
            val bankInfo = profileSnap.getString("bankInfo")?.take(200) ?: ""
            val bridgeUrl = profileSnap.getString("bridgeUrl")?.take(300) ?: ""
            val currency = profileSnap.getString("currency").takeIf { it == "₦" || it == "$" } ?: "₦"
            val printMode = profileSnap.getString("printMode")
                .takeIf { it in setOf("BROWSER", "RAWBT", "BLUETOOTH") } ?: "BROWSER"
            val lang = profileSnap.getString("lang")
                .takeIf { it in setOf("en", "ig", "ha", "yo") } ?: "en"
            val enableVat = profileSnap.getBoolean("enableVat") ?: false
            val vatRate = (profileSnap.getDouble("vatRate") ?: 7.5).coerceIn(0.0, 50.0)
            val nextId = (profileSnap.getLong("nextId") ?: 1L).coerceAtLeast(1L)

            // Step 2: Bootstrap business + OWNER member + default branch atomically if absent
            val existingBiz = bizRef.get().await()
            if (!existingBiz.exists()) {
                val batch = db.batch()
                val bizMap = mapOf(
                    "ownerUid" to uid,
                    "memberUids" to listOf(uid),
                    "name" to shopName,
                    "ownerPhone" to ownerPhone,
                    "bankInfo" to bankInfo,
                    "bridgeUrl" to bridgeUrl,
                    "currency" to currency,
                    "printMode" to printMode,
                    "lang" to lang,
                    "enableVat" to enableVat,
                    "vatRate" to vatRate,
                    "nextId" to nextId,
                    "defaultBranchId" to branchId,
                    "sourceLegacyUserId" to uid,
                    "migrationStatus" to "PENDING",
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                val memberMap = mapOf(
                    "uid" to uid,
                    "businessId" to businessId,
                    "memberUids" to listOf(uid),
                    "role" to BusinessRole.OWNER.name,
                    "displayName" to ownerDisplayName.trim().ifBlank { "Owner" }.take(80),
                    "allBranches" to true,
                    "branchIds" to listOf(branchId),
                    "active" to true,
                    "invitedBy" to uid,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                val branchMap = mapOf(
                    "businessId" to businessId,
                    "ownerUid" to uid,
                    "memberUids" to listOf(uid),
                    "name" to branchName.trim().ifBlank { "Main Branch" }.take(120),
                    "code" to "MAIN",
                    "address" to "",
                    "phone" to ownerPhone,
                    "bankInfo" to bankInfo,
                    "defaultBranch" to true,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                batch.set(bizRef, bizMap)
                batch.set(bizRef.collection("members").document(uid), memberMap)
                batch.set(branchRef, branchMap)
                batch.commit().await()
            }

            // Step 3: Idempotently copy all 9 legacy collections without touching source docs
            val sourceCounts = mutableMapOf<String, Long>()
            val copiedCounts = mutableMapOf<String, Long>()
            val memberUids = listOf(uid)

            for (col in LEGACY_COLLECTIONS) {
                val srcDocs = userRef.collection(col).get().await().documents
                sourceCounts[col] = srcDocs.size.toLong()

                val existingTargetIds = branchRef.collection(col)
                    .whereArrayContains("memberUids", uid)
                    .get()
                    .await()
                    .documents
                    .map { it.id }
                    .toSet()

                val ops = mutableListOf<(WriteBatch) -> Unit>()
                for (doc in srcDocs) {
                    if (doc.id in existingTargetIds) continue
                    val targetRef = branchRef.collection(col).document(doc.id)
                    val migratedMap = buildMigratedDocMap(
                        col = col,
                        doc = doc,
                        businessId = businessId,
                        branchId = branchId,
                        memberUids = memberUids,
                        performedBy = uid,
                    )
                    ops.add { b -> b.set(targetRef, migratedMap) }
                }
                commitInChunks(ops)

                val finalCount = branchRef.collection(col)
                    .whereArrayContains("memberUids", uid)
                    .get()
                    .await()
                    .size()
                    .toLong()
                copiedCounts[col] = finalCount
            }

            // Step 4: Verify exact parity per collection and log immutable migration audit
            val verified = LEGACY_COLLECTIONS.all { col ->
                (sourceCounts[col] ?: 0L) == (copiedCounts[col] ?: 0L)
            }
            val logId = "mig_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}"
            val logMap = mapOf(
                "businessId" to businessId,
                "branchId" to branchId,
                "sourceLegacyUserId" to uid,
                "memberUids" to memberUids,
                "sourceCounts" to sourceCounts,
                "copiedCounts" to copiedCounts,
                "verified" to verified,
                "performedBy" to uid,
                "createdAtStr" to nowStamp().take(40),
                "createdAt" to FieldValue.serverTimestamp(),
            )
            bizRef.collection("migrationLogs").document(logId).set(logMap).await()

            if (verified) {
                bizRef.update(
                    mapOf(
                        "migrationStatus" to "VERIFIED",
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }

            Result.success(
                MigrationReport(
                    businessId = businessId,
                    branchId = branchId,
                    backupId = backup.backupId,
                    sourceCounts = sourceCounts,
                    copiedCounts = copiedCounts,
                    verified = verified,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "businesses/biz_$userId", auth)
            Result.failure(e)
        }
    }

    private fun buildMigratedDocMap(
        col: String,
        doc: DocumentSnapshot,
        businessId: String,
        branchId: String,
        memberUids: List<String>,
        performedBy: String,
    ): Map<String, Any> {
        val raw = doc.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.filterValues { it != null }
            ?.toMutableMap()
            ?: mutableMapOf()

        // Strip legacy/unknown timestamps and re-stamp with server timestamps for rules compliance
        raw.remove("createdAt")
        raw.remove("updatedAt")
        raw.remove("id")

        raw["businessId"] = businessId
        raw["branchId"] = branchId
        raw["memberUids"] = memberUids
        raw["createdAt"] = FieldValue.serverTimestamp()
        raw["updatedAt"] = FieldValue.serverTimestamp()

        if (col == "sales" || col == "ledger") {
            raw["source"] = "MIGRATION"
        }
        if (col in IMMUTABLE_OPS_COLLECTIONS || col == "stockTakes") {
            raw["createdBy"] = performedBy
        }

        return raw
    }

    private suspend fun commitInChunks(ops: List<(WriteBatch) -> Unit>) {
        if (ops.isEmpty()) return
        for (chunk in ops.chunked(MAX_MIGRATION_BATCH_OPS)) {
            val batch = db.batch()
            chunk.forEach { it(batch) }
            batch.commit().await()
        }
    }
}
