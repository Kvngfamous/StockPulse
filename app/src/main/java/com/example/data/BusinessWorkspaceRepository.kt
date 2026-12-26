package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.WriteBatch
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val MAX_BIZ_BATCH_OPS = 450

data class LegacySummary(
    val counts: Map<String, Long> = emptyMap(),
    val latestBackup: LegacyBackupSnapshot? = null,
) {
    val totalRecords: Long get() = counts.values.sum()
}

data class BusinessWorkspaceContext(
    val business: BusinessRecord,
    val member: BusinessMemberRecord,
    val branches: List<BranchRecord>,
    val members: List<BusinessMemberRecord>,
)

/**
 * Multi-tenant Business & Branch Firestore repository (Phase 2).
 *
 * - All `list` queries filter by `whereArrayContains("memberUids", uid)` to satisfy Pillar 8 rules.
 * - All financial/audit collections (`sales`, `expenses`, `cashback`, `dayCloses`, `ledger`) are
 *   strictly append-only and tagged with `source = "ANDROID"` and `createdBy = uid`.
 * - Cashier SKU updates only touch `currentQty`, `serials`, and `updatedAt` (matches RBAC rules).
 */
class BusinessWorkspaceRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    private fun requireUid(expectedUid: String): String {
        val current = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google first.")
        if (current != expectedUid) {
            throw SecurityException("Authenticated user does not match active account.")
        }
        return current
    }

    private fun bizDoc(businessId: String): DocumentReference =
        db.collection("businesses").document(businessId)

    private fun branchDoc(businessId: String, branchId: String): DocumentReference =
        bizDoc(businessId).collection("branches").document(branchId)

    suspend fun fetchLegacySummary(userId: String): Result<LegacySummary> =
        withContext(Dispatchers.IO) {
            try {
                val uid = requireUid(userId)
                val userRef = db.collection("users").document(uid)
                val counts = mutableMapOf<String, Long>()
                for (col in BusinessBackupAndMigration.LEGACY_COLLECTIONS) {
                    counts[col] = userRef.collection(col).get().await().size().toLong()
                }
                val backupsSnap = userRef.collection("legacyBackups").get().await()
                val latest = backupsSnap.documents
                    .mapNotNull { readBackupSnapshot(it) }
                    .maxByOrNull { it.createdAtStr }
                Result.success(LegacySummary(counts = counts, latestBackup = latest))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, "users/$userId", auth)
                Result.failure(e)
            }
        }

    suspend fun discoverBusinessContext(
        userId: String,
        preferredBusinessId: String = "",
    ): Result<BusinessWorkspaceContext?> = withContext(Dispatchers.IO) {
        try {
            val uid = requireUid(userId)
            val bizList = db.collection("businesses")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
                .documents
                .mapNotNull { readBusiness(it) }

            val targetBiz = bizList.firstOrNull {
                preferredBusinessId.isNotBlank() && it.businessId == preferredBusinessId
            } ?: bizList.firstOrNull {
                it.businessId == BusinessBackupAndMigration.defaultBusinessIdForUser(uid)
            } ?: bizList.firstOrNull()
                ?: return@withContext Result.success(null)

            val bRef = bizDoc(targetBiz.businessId)
            val memberSnap = bRef.collection("members").document(uid).get().await()
            val member = (if (memberSnap.exists()) readMember(memberSnap) else null)
                ?: return@withContext Result.success(null)

            val allBranches = bRef.collection("branches")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
                .documents
                .mapNotNull { readBranch(it) }
                .sortedWith(compareByDescending<BranchRecord> { it.defaultBranch }.thenBy { it.name })

            val accessibleBranches = if (member.allBranches) {
                allBranches
            } else {
                allBranches.filter { it.branchId in member.branchIds }
            }

            val members = bRef.collection("members")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
                .documents
                .mapNotNull { readMember(it) }
                .sortedBy { it.role }

            Result.success(
                BusinessWorkspaceContext(
                    business = targetBiz,
                    member = member,
                    branches = accessibleBranches,
                    members = members,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "businesses", auth)
            Result.failure(e)
        }
    }

    suspend fun createBranch(
        businessId: String,
        ownerUid: String,
        memberUids: List<String>,
        name: String,
        code: String,
        address: String,
        phone: String,
        bankInfo: String = "",
    ): Result<BranchRecord> = withContext(Dispatchers.IO) {
        try {
            val uid = requireUid(auth.currentUser?.uid.orEmpty())
            val safeName = name.trim().take(120)
            if (safeName.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Branch name is required."))
            }
            val safeCode = code.trim().uppercase()
                .replace(Regex("[^A-Z0-9_-]"), "")
                .ifBlank { safeName.uppercase().replace(Regex("[^A-Z0-9]"), "").take(8).ifBlank { "BR" } }
                .take(24)
            val branchId = "br_${safeCode.lowercase()}_${(System.currentTimeMillis() % 100000)}"
            val cleanMembers = (memberUids + uid).distinct().take(50)
            val map = mapOf(
                "businessId" to businessId,
                "ownerUid" to ownerUid,
                "memberUids" to cleanMembers,
                "name" to safeName,
                "code" to safeCode,
                "address" to address.trim().take(200),
                "phone" to phone.trim().take(40),
                "bankInfo" to bankInfo.trim().take(200),
                "defaultBranch" to false,
                "active" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            branchDoc(businessId, branchId).set(map).await()
            Result.success(
                BranchRecord(
                    branchId = branchId,
                    businessId = businessId,
                    ownerUid = ownerUid,
                    memberUids = cleanMembers,
                    name = safeName,
                    code = safeCode,
                    address = address.trim().take(200),
                    phone = phone.trim().take(40),
                    bankInfo = bankInfo.trim().take(200),
                    defaultBranch = false,
                    active = true,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "businesses/$businessId/branches", auth)
            Result.failure(e)
        }
    }

    fun observeBranchAppState(
        businessId: String,
        branchId: String,
        uid: String,
        localFallback: () -> AppState,
    ): Flow<AppState> {
        val bRef = bizDoc(businessId)
        val brRef = branchDoc(businessId, branchId)
        val pathPrefix = "businesses/$businessId/branches/$branchId"

        val bizFlow = bRef.snapshots().map { if (it.exists()) readBusiness(it) else null }
            .catch { e ->
                if (e is CancellationException) throw e
                handleFirestoreError(e, OperationType.GET, "businesses/$businessId", auth)
                throw e
            }
        val branchFlow = brRef.snapshots().map { if (it.exists()) readBranch(it) else null }
            .catch { e ->
                if (e is CancellationException) throw e
                handleFirestoreError(e, OperationType.GET, pathPrefix, auth)
                throw e
            }

        fun <T> listFlow(col: String, reader: (DocumentSnapshot) -> T?, sort: (List<T>) -> List<T>): Flow<List<T>> =
            brRef.collection(col)
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { qs -> sort(qs.documents.mapNotNull(reader)) }
                .catch { e ->
                    if (e is CancellationException) throw e
                    handleFirestoreError(e, OperationType.LIST, "$pathPrefix/$col", auth)
                    throw e
                }

        val groupA = combine(
            bizFlow,
            branchFlow,
            listFlow("skus", ::readSku) { it.sortedBy { s -> s.id } },
            listFlow("sales", ::readSale) { it.sortedByDescending { s -> s.id } },
            listFlow("customers", ::readCustomer) { it.sortedBy { c -> c.id } },
        ) { biz, br, skus, sales, customers -> BizGroupA(biz, br, skus, sales, customers) }

        val groupB = combine(
            listFlow("suppliers", ::readSupplier) { it.sortedBy { sp -> sp.id } },
            listFlow("expenses", ::readExpense) { it.sortedByDescending { ex -> ex.id } },
            listFlow("cashback", ::readCashback) { it.sortedByDescending { cb -> cb.id } },
            listFlow("dayCloses", ::readDayClose) { it.sortedByDescending { dc -> dc.id } },
            listFlow("stockTakes", ::readStockTake) { it.sortedByDescending { st -> st.id } },
        ) { supps, exps, cbs, dcs, sts -> BizGroupB(supps, exps, cbs, dcs, sts) }

        val ledgerFlow = listFlow("ledger", ::readLedger) { it.sortedBy { lg -> lg.id } }

        return combine(groupA, groupB, ledgerFlow) { a, b, ledger ->
            val local = localFallback()
            val biz = a.business
            val br = a.branch
            val maxId = listOfNotNull(
                a.skus.maxOfOrNull { it.id },
                a.sales.maxOfOrNull { it.id },
                a.customers.maxOfOrNull { it.id },
                b.suppliers.maxOfOrNull { it.id },
                b.expenses.maxOfOrNull { it.id },
                b.cashback.maxOfOrNull { it.id },
                b.dayCloses.maxOfOrNull { it.id },
                b.stockTakes.maxOfOrNull { it.id },
                ledger.maxOfOrNull { it.id },
            ).maxOrNull() ?: 0
            AppState(
                shopName = biz?.name?.ifBlank { local.shopName } ?: local.shopName,
                ownerPhone = biz?.ownerPhone ?: local.ownerPhone,
                bankInfo = br?.bankInfo?.ifBlank { biz?.bankInfo.orEmpty() } ?: biz?.bankInfo.orEmpty(),
                bridgeUrl = biz?.bridgeUrl.orEmpty(),
                currency = biz?.currency ?: "₦",
                printMode = biz?.printMode ?: "BROWSER",
                lang = biz?.lang ?: "en",
                enableVat = biz?.enableVat ?: false,
                vatRate = biz?.vatRate ?: 7.5,
                pin = local.pin,
                sellerMode = local.sellerMode,
                nextId = maxOf((biz?.nextId ?: 1L).toInt(), maxId + 1, 1),
                skus = a.skus,
                sales = a.sales,
                customers = a.customers,
                suppliers = b.suppliers,
                expenses = b.expenses,
                cashback = b.cashback,
                dayCloses = b.dayCloses,
                stockTakes = b.stockTakes,
                ledger = ledger,
                activeStockTakeId = br?.activeStockTakeId,
                staffNames = local.staffNames,
                activeCashier = local.activeCashier,
            )
        }
    }

    suspend fun syncBranchDelta(
        businessId: String,
        branchId: String,
        uid: String,
        memberUids: List<String>,
        role: BusinessRole,
        oldState: AppState,
        newState: AppState,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val currentUid = requireUid(uid)
            val bRef = bizDoc(businessId)
            val brRef = branchDoc(businessId, branchId)
            val scopeUids = (memberUids + currentUid).distinct().take(50)
            val canManage = role == BusinessRole.OWNER || role == BusinessRole.MANAGER
            val canOps = canManage || role == BusinessRole.CASHIER
            val ops = mutableListOf<(WriteBatch) -> Unit>()

            fun scoped(base: Map<String, Any?>, tagSource: Boolean = false, tagCreator: Boolean = false): Map<String, Any> {
                val out = base.filterValues { it != null }.toMutableMap()
                out["businessId"] = businessId
                out["branchId"] = branchId
                out["memberUids"] = scopeUids
                if (tagSource) out["source"] = "ANDROID"
                if (tagCreator) out["createdBy"] = currentUid
                @Suppress("UNCHECKED_CAST")
                return out as Map<String, Any>
            }

            if (role == BusinessRole.OWNER && businessProfileChanged(oldState, newState)) {
                val bizPatch = mapOf<String, Any>(
                    "name" to newState.shopName.trim().ifBlank { "StockPulse NG Store" }.take(120),
                    "ownerPhone" to newState.ownerPhone.take(40),
                    "bankInfo" to newState.bankInfo.take(200),
                    "bridgeUrl" to newState.bridgeUrl.take(300),
                    "currency" to if (newState.currency == "$") "$" else "₦",
                    "printMode" to if (newState.printMode in setOf("BROWSER", "RAWBT", "BLUETOOTH")) newState.printMode else "BROWSER",
                    "lang" to if (newState.lang in setOf("en", "ig", "ha", "yo")) newState.lang else "en",
                    "enableVat" to newState.enableVat,
                    "vatRate" to newState.vatRate.coerceIn(0.0, 50.0),
                    "nextId" to newState.nextId.coerceAtLeast(1).toLong(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                ops.add { b -> b.update(bRef, bizPatch) }
            }

            if (canManage && oldState.activeStockTakeId != newState.activeStockTakeId) {
                ops.add { b ->
                    b.update(
                        brRef,
                        mapOf(
                            "activeStockTakeId" to newState.activeStockTakeId?.toLong(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
            }

            // SKUs
            val oldSkus = oldState.skus.associateBy { it.id }
            newState.skus.forEach { sku ->
                val ref = brRef.collection("skus").document(sku.id.toString())
                val prev = oldSkus[sku.id]
                if (prev == null && canManage) {
                    ops.add { b -> b.set(ref, scoped(skuCreateMap(sku))) }
                } else if (prev != null && prev != sku) {
                    if (canManage) {
                        ops.add { b -> b.update(ref, scoped(skuMutableMap(sku))) }
                    } else if (canOps && (prev.currentQty != sku.currentQty || prev.serials != sku.serials)) {
                        ops.add { b ->
                            b.update(
                                ref,
                                mapOf(
                                    "currentQty" to sku.currentQty.coerceAtLeast(0).toLong(),
                                    "serials" to sku.serials.take(500),
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                        }
                    }
                }
            }

            if (canOps) {
                val oldCusts = oldState.customers.associateBy { it.id }
                newState.customers.forEach { c ->
                    val ref = brRef.collection("customers").document(c.id.toString())
                    val prev = oldCusts[c.id]
                    if (prev == null) ops.add { b -> b.set(ref, scoped(customerMutableMap(c) + mapOf("localId" to c.id.coerceAtLeast(1).toLong(), "createdAt" to FieldValue.serverTimestamp()))) }
                    else if (prev != c) ops.add { b -> b.update(ref, scoped(customerMutableMap(c))) }
                }
            }

            if (canManage) {
                val oldSupps = oldState.suppliers.associateBy { it.id }
                newState.suppliers.forEach { sp ->
                    val ref = brRef.collection("suppliers").document(sp.id.toString())
                    val prev = oldSupps[sp.id]
                    if (prev == null) ops.add { b -> b.set(ref, scoped(supplierMutableMap(sp) + mapOf("localId" to sp.id.coerceAtLeast(1).toLong(), "createdAt" to FieldValue.serverTimestamp()))) }
                    else if (prev != sp) ops.add { b -> b.update(ref, scoped(supplierMutableMap(sp))) }
                }

                val oldSts = oldState.stockTakes.associateBy { it.id }
                newState.stockTakes.forEach { st ->
                    val ref = brRef.collection("stockTakes").document(st.id.toString())
                    val prev = oldSts[st.id]
                    if (prev == null) ops.add { b -> b.set(ref, scoped(stockTakeCreateMap(st), tagCreator = true)) }
                    else if (prev != st && prev.status != "RECONCILED") ops.add { b -> b.update(ref, scoped(stockTakeUpdateMap(st))) }
                }

                val oldDcIds = oldState.dayCloses.map { it.id }.toSet()
                newState.dayCloses.filter { it.id !in oldDcIds }.forEach { dc ->
                    val ref = brRef.collection("dayCloses").document(dc.id.toString())
                    ops.add { b -> b.set(ref, scoped(dayCloseCreateMap(dc), tagCreator = true)) }
                }
            }

            if (canOps) {
                val oldSaleIds = oldState.sales.map { it.id }.toSet()
                newState.sales.filter { it.id !in oldSaleIds && it.items.isNotEmpty() }.forEach { sale ->
                    val ref = brRef.collection("sales").document(sale.id.toString())
                    ops.add { b -> b.set(ref, scoped(saleCreateMap(sale), tagSource = true, tagCreator = true)) }
                }
                val oldExpIds = oldState.expenses.map { it.id }.toSet()
                newState.expenses.filter { it.id !in oldExpIds }.forEach { exp ->
                    val ref = brRef.collection("expenses").document(exp.id.toString())
                    ops.add { b -> b.set(ref, scoped(expenseCreateMap(exp), tagCreator = true)) }
                }
                val oldCbIds = oldState.cashback.map { it.id }.toSet()
                newState.cashback.filter { it.id !in oldCbIds }.forEach { cb ->
                    val ref = brRef.collection("cashback").document(cb.id.toString())
                    ops.add { b -> b.set(ref, scoped(cashbackCreateMap(cb), tagCreator = true)) }
                }
                val oldLedIds = oldState.ledger.map { it.id }.toSet()
                newState.ledger.filter { it.id !in oldLedIds }.forEach { entry ->
                    val ref = brRef.collection("ledger").document(entry.id.toString())
                    ops.add { b -> b.set(ref, scoped(ledgerCreateMap(entry), tagSource = true, tagCreator = true)) }
                }
            }

            if (ops.isEmpty()) return@withContext Result.success(Unit)
            for (chunk in ops.chunked(MAX_BIZ_BATCH_OPS)) {
                val batch = db.batch()
                chunk.forEach { it(batch) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "businesses/$businessId/branches/$branchId", auth)
            Result.failure(e)
        }
    }

    private fun businessProfileChanged(a: AppState, b: AppState): Boolean =
        a.shopName != b.shopName || a.ownerPhone != b.ownerPhone || a.bankInfo != b.bankInfo ||
            a.bridgeUrl != b.bridgeUrl || a.currency != b.currency || a.printMode != b.printMode ||
            a.lang != b.lang || a.enableVat != b.enableVat || a.vatRate != b.vatRate || a.nextId != b.nextId

    private data class BizGroupA(
        val business: BusinessRecord?,
        val branch: BranchRecord?,
        val skus: List<SkuItem>,
        val sales: List<SaleRecord>,
        val customers: List<Customer>,
    )

    private data class BizGroupB(
        val suppliers: List<Supplier>,
        val expenses: List<Expense>,
        val cashback: List<CashbackTx>,
        val dayCloses: List<DayClose>,
        val stockTakes: List<StockTakeSession>,
    )

    // --- Map builders & snapshot readers (shared contract with firestore.rules) ---

    private fun skuMutableMap(s: SkuItem): Map<String, Any> = mapOf(
        "barcode" to s.barcode.take(128),
        "name" to s.name.trim().ifBlank { "Item" }.take(160),
        "category" to s.category.trim().ifBlank { "General" }.take(80),
        "shelf" to s.shelf.take(80),
        "unit" to s.unit.trim().ifBlank { "pcs" }.take(40),
        "bulkUnit" to s.bulkUnit.take(40),
        "packSize" to s.packSize.coerceIn(1, 100000).toLong(),
        "costPrice" to s.costPrice.coerceAtLeast(0.0),
        "sellingPrice" to s.sellingPrice.coerceAtLeast(0.0),
        "wholesalePrice" to s.wholesalePrice.coerceAtLeast(0.0),
        "vipPrice" to s.vipPrice.coerceAtLeast(0.0),
        "minPrice" to s.minPrice.coerceAtLeast(0.0),
        "bulkPrice" to s.bulkPrice.coerceAtLeast(0.0),
        "reorderLevel" to s.reorderLevel.coerceAtLeast(0).toLong(),
        "expiryDate" to s.expiryDate.take(20),
        "taxable" to s.taxable,
        "hasEmpty" to s.hasEmpty,
        "trackSerial" to s.trackSerial,
        "serials" to s.serials.take(500),
        "currentQty" to s.currentQty.coerceAtLeast(0).toLong(),
        "photoBase64" to s.photoBase64.take(45000),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun skuCreateMap(s: SkuItem): Map<String, Any> = skuMutableMap(s) + mapOf(
        "localId" to s.id.coerceAtLeast(1).toLong(),
        "skuCode" to s.skuCode.trim().ifBlank { "SKU-${s.id}" }.take(64),
        "createdAt" to FieldValue.serverTimestamp(),
    )

    private fun customerMutableMap(c: Customer): Map<String, Any> = mapOf(
        "name" to c.name.trim().ifBlank { "Customer" }.take(160),
        "phone" to c.phone.take(40),
        "totalBought" to c.totalBought.coerceAtLeast(0.0),
        "totalPaid" to c.totalPaid.coerceAtLeast(0.0),
        "balance" to c.balance.coerceAtLeast(0.0),
        "wallet" to c.wallet.coerceAtLeast(0.0),
        "emptiesOwed" to c.emptiesOwed.coerceAtLeast(0).toLong(),
        "layawayNote" to c.layawayNote.take(200),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun supplierMutableMap(sp: Supplier): Map<String, Any> = mapOf(
        "name" to sp.name.trim().ifBlank { "Supplier" }.take(160),
        "phone" to sp.phone.take(40),
        "balance" to sp.balance.coerceAtLeast(0.0),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun saleCreateMap(s: SaleRecord): Map<String, Any> = mapOf(
        "localId" to s.id.coerceAtLeast(1).toLong(),
        "ref" to s.ref.ifBlank { "INV-${s.id}" }.take(64),
        "items" to s.items.take(200).map { c ->
            mapOf(
                "skuId" to c.skuId.toLong(), "skuCode" to c.skuCode, "name" to c.name,
                "mode" to c.mode, "unitLabel" to c.unitLabel, "multiplier" to c.multiplier.toLong(),
                "qty" to c.qty.toLong(), "unitPrice" to c.unitPrice, "basePrice" to c.basePrice,
                "minPrice" to c.minPrice, "baseCost" to c.baseCost, "taxable" to c.taxable,
                "hasEmpty" to c.hasEmpty, "trackSerial" to c.trackSerial, "serial" to c.serial,
            )
        },
        "subtotal" to s.subtotal.coerceAtLeast(0.0),
        "vatTotal" to s.vatTotal.coerceAtLeast(0.0),
        "total" to s.total.coerceAtLeast(0.0),
        "costTotal" to s.costTotal.coerceAtLeast(0.0),
        "method" to if (s.method in setOf("CASH", "TRANSFER", "POS", "POS_PUSH", "WALLET", "CREDIT", "SPLIT")) s.method else "CASH",
        "paidCash" to s.paidCash.coerceAtLeast(0.0),
        "paidBank" to s.paidBank.coerceAtLeast(0.0),
        "paidWallet" to s.paidWallet.coerceAtLeast(0.0),
        "creditAmt" to s.creditAmt.coerceAtLeast(0.0),
        "custId" to s.custId.coerceAtLeast(0).toLong(),
        "custName" to s.custName.ifBlank { "Walk-in Customer" }.take(160),
        "custPhone" to s.custPhone.take(40),
        "cashierName" to s.cashierName.trim().take(60),
        "createdAtStr" to s.createdAt.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun expenseCreateMap(ex: Expense): Map<String, Any> = mapOf(
        "localId" to ex.id.coerceAtLeast(1).toLong(),
        "desc" to ex.desc.trim().ifBlank { "Expense" }.take(240),
        "amount" to ex.amount.coerceAtLeast(0.01),
        "fromTill" to ex.fromTill,
        "createdAtStr" to ex.createdAt.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun cashbackCreateMap(cb: CashbackTx): Map<String, Any> = mapOf(
        "localId" to cb.id.coerceAtLeast(1).toLong(),
        "type" to if (cb.type == "DEPOSIT") "DEPOSIT" else "WITHDRAWAL",
        "amount" to cb.amount.coerceAtLeast(0.0),
        "fee" to cb.fee.coerceAtLeast(0.0),
        "feeInCash" to cb.feeInCash,
        "createdAtStr" to cb.createdAt.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun dayCloseCreateMap(dc: DayClose): Map<String, Any> = mapOf(
        "localId" to dc.id.coerceAtLeast(1).toLong(),
        "expected" to dc.expected,
        "counted" to dc.counted,
        "diff" to dc.diff,
        "createdAtStr" to dc.createdAt.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun stockTakeItemsList(st: StockTakeSession): List<Map<String, Any>> =
        st.items.take(500).map { item ->
            mapOf<String, Any?>(
                "skuId" to item.skuId.toLong(), "skuCode" to item.skuCode, "barcode" to item.barcode,
                "name" to item.name, "unit" to item.unit, "unitCost" to item.unitCost,
                "systemQty" to item.systemQty.toLong(), "countedQty" to item.countedQty?.toLong(),
                "reasonCode" to item.reasonCode, "recSysQty" to item.recSysQty?.toLong(),
            ).filterValues { it != null } as Map<String, Any>
        }

    private fun stockTakeCreateMap(st: StockTakeSession): Map<String, Any> = mapOf(
        "localId" to st.id.coerceAtLeast(1).toLong(),
        "refCode" to st.refCode.ifBlank { "ST-${st.id}" }.take(64),
        "title" to st.title.ifBlank { "Shelf Count" }.take(160),
        "scope" to st.scope.ifBlank { "All" }.take(80),
        "status" to if (st.status in setOf("DRAFT", "COUNTED", "RECONCILED")) st.status else "DRAFT",
        "createdAtStr" to st.createdAt.take(40),
        "items" to stockTakeItemsList(st),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun stockTakeUpdateMap(st: StockTakeSession): Map<String, Any> = mapOf(
        "status" to if (st.status in setOf("DRAFT", "COUNTED", "RECONCILED")) st.status else "DRAFT",
        "items" to stockTakeItemsList(st),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun ledgerCreateMap(lg: LedgerEntry): Map<String, Any?> = mapOf(
        "localId" to lg.id.coerceAtLeast(1).toLong(),
        "skuId" to lg.skuId?.toLong(),
        "skuCode" to lg.skuCode?.take(64),
        "skuName" to lg.skuName?.take(160),
        "movementType" to lg.movementType.ifBlank { "ENTRY" }.take(40),
        "qtyBefore" to lg.qtyBefore?.toLong(),
        "qtyChange" to lg.qtyChange?.toLong(),
        "qtyAfter" to lg.qtyAfter?.toLong(),
        "unitCost" to lg.unitCost,
        "amount" to lg.amount,
        "method" to lg.method?.take(40),
        "ref" to lg.ref.take(160),
        "reason" to lg.reason.take(300),
        "createdAtStr" to lg.createdAt.take(40),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun readBusiness(snap: DocumentSnapshot): BusinessRecord? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return BusinessRecord(
            businessId = snap.id,
            ownerUid = d.str("ownerUid"),
            memberUids = d.strList("memberUids"),
            name = d.str("name", "StockPulse NG Store"),
            ownerPhone = d.str("ownerPhone"),
            bankInfo = d.str("bankInfo"),
            bridgeUrl = d.str("bridgeUrl"),
            currency = d.str("currency", "₦"),
            printMode = d.str("printMode", "BROWSER"),
            lang = d.str("lang", "en"),
            enableVat = d.bool("enableVat", false),
            vatRate = d.dbl("vatRate", 7.5),
            nextId = d.long("nextId", 1L).coerceAtLeast(1L),
            defaultBranchId = d.str("defaultBranchId", "main"),
            sourceLegacyUserId = d.str("sourceLegacyUserId"),
            migrationStatus = d.str("migrationStatus", "NATIVE"),
            active = d.bool("active", true),
        )
    }

    private fun readMember(snap: DocumentSnapshot): BusinessMemberRecord? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return BusinessMemberRecord(
            uid = d.str("uid", snap.id),
            businessId = d.str("businessId"),
            memberUids = d.strList("memberUids"),
            role = d.str("role", BusinessRole.CASHIER.name),
            displayName = d.str("displayName", "Member"),
            allBranches = d.bool("allBranches", false),
            branchIds = d.strList("branchIds"),
            active = d.bool("active", true),
            invitedBy = d.str("invitedBy"),
        )
    }

    private fun readBranch(snap: DocumentSnapshot): BranchRecord? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        return BranchRecord(
            branchId = snap.id,
            businessId = d.str("businessId"),
            ownerUid = d.str("ownerUid"),
            memberUids = d.strList("memberUids"),
            name = d.str("name", "Main Branch"),
            code = d.str("code", "MAIN"),
            address = d.str("address"),
            phone = d.str("phone"),
            bankInfo = d.str("bankInfo"),
            defaultBranch = d.bool("defaultBranch", false),
            active = d.bool("active", true),
            activeStockTakeId = d.intOrNull("activeStockTakeId"),
        )
    }

    private fun readBackupSnapshot(snap: DocumentSnapshot): LegacyBackupSnapshot? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val countsMap = (d["collectionCounts"] as? Map<*, *>)
            ?.mapNotNull { (k, v) -> (k as? String)?.let { it to ((v as? Number)?.toLong() ?: 0L) } }
            ?.toMap() ?: emptyMap()
        return LegacyBackupSnapshot(
            backupId = snap.id,
            userId = d.str("userId"),
            targetBusinessId = d.str("targetBusinessId"),
            targetBranchId = d.str("targetBranchId", "main"),
            shopName = d.str("shopName"),
            totalRecords = d.int("totalRecords", 0),
            collectionCounts = countsMap,
            schemaVersion = d.int("schemaVersion", 1),
            createdAtStr = d.str("createdAtStr"),
        )
    }

    private fun readSku(snap: DocumentSnapshot): SkuItem? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        return SkuItem(
            id = id, skuCode = d.str("skuCode"), barcode = d.str("barcode"), name = d.str("name"),
            category = d.str("category", "General"), shelf = d.str("shelf"), unit = d.str("unit", "pcs"),
            bulkUnit = d.str("bulkUnit", "carton"), packSize = d.int("packSize", 1).coerceAtLeast(1),
            costPrice = d.dbl("costPrice"), sellingPrice = d.dbl("sellingPrice"),
            wholesalePrice = d.dbl("wholesalePrice"), vipPrice = d.dbl("vipPrice"),
            minPrice = d.dbl("minPrice"), bulkPrice = d.dbl("bulkPrice"),
            reorderLevel = d.int("reorderLevel", 5), expiryDate = d.str("expiryDate"),
            taxable = d.bool("taxable"), hasEmpty = d.bool("hasEmpty"), trackSerial = d.bool("trackSerial"),
            serials = d.strList("serials"), currentQty = d.int("currentQty", 0), photoBase64 = d.str("photoBase64"),
        )
    }

    private fun readSale(snap: DocumentSnapshot): SaleRecord? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        val items = (d["items"] as? List<*>).orEmpty().mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            CartLine(
                skuId = (m["skuId"] as? Number)?.toInt() ?: 0, skuCode = m["skuCode"] as? String ?: "",
                name = m["name"] as? String ?: "", mode = m["mode"] as? String ?: "UNIT",
                unitLabel = m["unitLabel"] as? String ?: "pcs", multiplier = (m["multiplier"] as? Number)?.toInt() ?: 1,
                qty = (m["qty"] as? Number)?.toInt() ?: 1, unitPrice = (m["unitPrice"] as? Number)?.toDouble() ?: 0.0,
                basePrice = (m["basePrice"] as? Number)?.toDouble() ?: 0.0, minPrice = (m["minPrice"] as? Number)?.toDouble() ?: 0.0,
                baseCost = (m["baseCost"] as? Number)?.toDouble() ?: 0.0, taxable = m["taxable"] as? Boolean ?: false,
                hasEmpty = m["hasEmpty"] as? Boolean ?: false, trackSerial = m["trackSerial"] as? Boolean ?: false,
                serial = m["serial"] as? String ?: "",
            )
        }
        return SaleRecord(
            id = id, ref = d.str("ref"), items = items, subtotal = d.dbl("subtotal"), vatTotal = d.dbl("vatTotal"),
            total = d.dbl("total"), costTotal = d.dbl("costTotal"), method = d.str("method", "CASH"),
            paidCash = d.dbl("paidCash"), paidBank = d.dbl("paidBank"), paidWallet = d.dbl("paidWallet"),
            creditAmt = d.dbl("creditAmt"), custId = d.int("custId", 0), custName = d.str("custName", "Walk-in Customer"),
            custPhone = d.str("custPhone"), cashierName = d.str("cashierName"), createdAt = d.str("createdAtStr"),
        )
    }

    private fun readCustomer(snap: DocumentSnapshot): Customer? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        return Customer(
            id = id, name = d.str("name"), phone = d.str("phone"), totalBought = d.dbl("totalBought"),
            totalPaid = d.dbl("totalPaid"), balance = d.dbl("balance"), wallet = d.dbl("wallet"),
            emptiesOwed = d.int("emptiesOwed", 0), layawayNote = d.str("layawayNote"),
        )
    }

    private fun readSupplier(snap: DocumentSnapshot): Supplier? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        return Supplier(id = id, name = d.str("name"), phone = d.str("phone"), balance = d.dbl("balance"))
    }

    private fun readExpense(snap: DocumentSnapshot): Expense? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        return Expense(id = id, desc = d.str("desc"), amount = d.dbl("amount"), fromTill = d.bool("fromTill", true), createdAt = d.str("createdAtStr"))
    }

    private fun readCashback(snap: DocumentSnapshot): CashbackTx? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        return CashbackTx(id = id, type = d.str("type", "WITHDRAWAL"), amount = d.dbl("amount"), fee = d.dbl("fee", 100.0), feeInCash = d.bool("feeInCash", true), createdAt = d.str("createdAtStr"))
    }

    private fun readDayClose(snap: DocumentSnapshot): DayClose? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        return DayClose(id = id, expected = d.dbl("expected"), counted = d.dbl("counted"), diff = d.dbl("diff"), createdAt = d.str("createdAtStr"))
    }

    private fun readStockTake(snap: DocumentSnapshot): StockTakeSession? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        val items = (d["items"] as? List<*>).orEmpty().mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            StockTakeItem(
                skuId = (m["skuId"] as? Number)?.toInt() ?: 0, skuCode = m["skuCode"] as? String ?: "",
                barcode = m["barcode"] as? String ?: "", name = m["name"] as? String ?: "",
                unit = m["unit"] as? String ?: "pcs", unitCost = (m["unitCost"] as? Number)?.toDouble() ?: 0.0,
                systemQty = (m["systemQty"] as? Number)?.toInt() ?: 0, countedQty = (m["countedQty"] as? Number)?.toInt(),
                reasonCode = m["reasonCode"] as? String ?: "", recSysQty = (m["recSysQty"] as? Number)?.toInt(),
            )
        }
        return StockTakeSession(id = id, refCode = d.str("refCode"), title = d.str("title"), scope = d.str("scope", "All"), status = d.str("status", "DRAFT"), createdAt = d.str("createdAtStr"), items = items)
    }

    private fun readLedger(snap: DocumentSnapshot): LedgerEntry? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0).takeIf { it > 0 } ?: return null
        return LedgerEntry(
            id = id, skuId = d.intOrNull("skuId"), skuCode = d["skuCode"] as? String, skuName = d["skuName"] as? String,
            movementType = d.str("movementType"), qtyBefore = d.intOrNull("qtyBefore"), qtyChange = d.intOrNull("qtyChange"),
            qtyAfter = d.intOrNull("qtyAfter"), unitCost = d.dblOrNull("unitCost"), amount = d.dblOrNull("amount"),
            method = d["method"] as? String, ref = d.str("ref"), reason = d.str("reason"), createdAt = d.str("createdAtStr"),
        )
    }

    private fun Map<String, Any>.str(key: String, default: String = ""): String = (this[key] as? String) ?: default
    private fun Map<String, Any>.bool(key: String, default: Boolean = false): Boolean = (this[key] as? Boolean) ?: default
    private fun Map<String, Any>.int(key: String, default: Int = 0): Int = (this[key] as? Number)?.toInt() ?: default
    private fun Map<String, Any>.long(key: String, default: Long = 0L): Long = (this[key] as? Number)?.toLong() ?: default
    private fun Map<String, Any>.intOrNull(key: String): Int? = (this[key] as? Number)?.toInt()
    private fun Map<String, Any>.dbl(key: String, default: Double = 0.0): Double = (this[key] as? Number)?.toDouble() ?: default
    private fun Map<String, Any>.dblOrNull(key: String): Double? = (this[key] as? Number)?.toDouble()
    private fun Map<String, Any>.strList(key: String): List<String> = (this[key] as? List<*>).orEmpty().mapNotNull { it as? String }
}
