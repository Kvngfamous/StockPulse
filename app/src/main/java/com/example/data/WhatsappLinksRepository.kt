package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom

private const val WA_PAIR_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

data class CreatedWhatsappPairing(
    val link: WhatsappLinkRecord,
    val pairingCode: String, // Shown once to owner for WhatsApp pairing; never stored in plaintext
)

/**
 * Phase 4 WhatsApp Business Platform pairing repository.
 *
 * - Stores ONLY SHA-256 hashed pairing codes (`PAIR:<code>`) while PENDING; the webhook
 *   bridge replaces `phoneHash` with a server-peppered phone hash once verified.
 * - All list queries filter by `whereArrayContains("memberUids", uid)` (Pillar 8 compliant).
 */
class WhatsappLinksRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private val rng = SecureRandom()

    private fun requireCurrentUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Please sign in with Google first.")

    private fun linksCol(businessId: String) =
        db.collection("businesses").document(businessId).collection("whatsappLinks")

    fun generatePairingCode(): String {
        val sb = StringBuilder("WA")
        repeat(10) {
            sb.append(WA_PAIR_ALPHABET[rng.nextInt(WA_PAIR_ALPHABET.length)])
        }
        return sb.toString()
    }

    private fun hashPairingCode(code: String): String {
        val clean = code.trim().uppercase().replace(Regex("[^A-Z0-9_-]"), "")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("PAIR:$clean".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    suspend fun fetchLinks(businessId: String, uid: String): Result<List<WhatsappLinkRecord>> =
        withContext(Dispatchers.IO) {
            try {
                val currentUid = requireCurrentUid()
                if (currentUid != uid) throw SecurityException("Active account mismatch.")
                val snap = linksCol(businessId)
                    .whereArrayContains("memberUids", currentUid)
                    .get()
                    .await()
                val links = snap.documents
                    .mapNotNull { readLink(it) }
                    .sortedWith(compareBy<WhatsappLinkRecord> {
                        when (it.pairingStatus) {
                            "ACTIVE" -> 0
                            "PENDING" -> 1
                            else -> 2
                        }
                    }.thenBy { it.displayLabel })
                Result.success(links)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, "businesses/$businessId/whatsappLinks", auth)
                Result.failure(e)
            }
        }

    suspend fun createPendingLink(
        businessId: String,
        branchId: String,
        memberUids: List<String>,
        displayLabel: String,
        role: BusinessRole,
    ): Result<CreatedWhatsappPairing> = withContext(Dispatchers.IO) {
        try {
            val uid = requireCurrentUid()
            val safeLabel = displayLabel.trim().take(80)
            if (safeLabel.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Enter a label for this WhatsApp line (e.g. Main Counter Phone)."))
            }
            val code = generatePairingCode()
            val phoneHash = hashPairingCode(code)
            val linkId = "wa_${System.currentTimeMillis()}_${(1000..9999).random()}"
            val scopeUids = (memberUids + uid).distinct().take(50)

            val docData = mapOf<String, Any>(
                "businessId" to businessId,
                "branchId" to branchId,
                "memberUids" to scopeUids,
                "phoneHash" to phoneHash,
                "displayLabel" to safeLabel,
                "role" to role.name,
                "pairingStatus" to "PENDING",
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            linksCol(businessId).document(linkId).set(docData).await()
            val record = WhatsappLinkRecord(
                linkId = linkId,
                businessId = businessId,
                branchId = branchId,
                memberUids = scopeUids,
                phoneHash = phoneHash,
                displayLabel = safeLabel,
                role = role.name,
                pairingStatus = "PENDING",
                createdBy = uid,
            )
            Result.success(CreatedWhatsappPairing(link = record, pairingCode = code))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "businesses/$businessId/whatsappLinks", auth)
            Result.failure(e)
        }
    }

    suspend fun revokeLink(businessId: String, linkId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                requireCurrentUid()
                linksCol(businessId).document(linkId).update(
                    mapOf(
                        "pairingStatus" to "REVOKED",
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.UPDATE, "businesses/$businessId/whatsappLinks/$linkId", auth)
                Result.failure(e)
            }
        }

    suspend fun deleteLink(businessId: String, linkId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                requireCurrentUid()
                linksCol(businessId).document(linkId).delete().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, "businesses/$businessId/whatsappLinks/$linkId", auth)
                Result.failure(e)
            }
        }

    private fun readLink(snap: DocumentSnapshot): WhatsappLinkRecord? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return WhatsappLinkRecord(
            linkId = snap.id,
            businessId = (d["businessId"] as? String).orEmpty(),
            branchId = (d["branchId"] as? String).orEmpty(),
            memberUids = (d["memberUids"] as? List<*>).orEmpty().mapNotNull { it as? String },
            phoneHash = (d["phoneHash"] as? String).orEmpty(),
            displayLabel = (d["displayLabel"] as? String).orEmpty(),
            role = (d["role"] as? String) ?: BusinessRole.CASHIER.name,
            pairingStatus = (d["pairingStatus"] as? String) ?: "PENDING",
            createdBy = (d["createdBy"] as? String).orEmpty(),
        )
    }
}
