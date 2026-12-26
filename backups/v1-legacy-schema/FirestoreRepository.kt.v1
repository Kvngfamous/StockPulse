package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val MAX_BATCH_OPS = 450

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id)),
        auth = Firebase.auth,
    )

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val stateAdapter = moshi.adapter(AppState::class.java)

    private fun userDoc(userId: String): DocumentReference =
        db.collection("users").document(userId)

    private fun requireAuthorizedUid(expectedUid: String): String {
        val current = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to sync your shop.")
        if (current != expectedUid) {
            throw SecurityException("Authenticated user does not match active shop owner.")
        }
        return current
    }

    fun observeAppState(userId: String): Flow<AppState> {
        val uRef = userDoc(userId)
        val profileFlow = uRef.snapshots().map { snap ->
            if (!snap.exists()) null else readProfile(snap)
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.GET, "users/$userId", auth)
            throw e
        }

        val skusFlow = uRef.collection("skus").snapshots().map { qs ->
            qs.documents.mapNotNull { readSku(it) }.sortedBy { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/skus", auth)
            throw e
        }

        val salesFlow = uRef.collection("sales").snapshots().map { qs ->
            qs.documents.mapNotNull { readSale(it) }.sortedByDescending { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/sales", auth)
            throw e
        }

        val customersFlow = uRef.collection("customers").snapshots().map { qs ->
            qs.documents.mapNotNull { readCustomer(it) }.sortedBy { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/customers", auth)
            throw e
        }

        val suppliersFlow = uRef.collection("suppliers").snapshots().map { qs ->
            qs.documents.mapNotNull { readSupplier(it) }.sortedBy { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/suppliers", auth)
            throw e
        }

        val expensesFlow = uRef.collection("expenses").snapshots().map { qs ->
            qs.documents.mapNotNull { readExpense(it) }.sortedByDescending { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/expenses", auth)
            throw e
        }

        val cashbackFlow = uRef.collection("cashback").snapshots().map { qs ->
            qs.documents.mapNotNull { readCashback(it) }.sortedByDescending { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/cashback", auth)
            throw e
        }

        val dayClosesFlow = uRef.collection("dayCloses").snapshots().map { qs ->
            qs.documents.mapNotNull { readDayClose(it) }.sortedByDescending { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/dayCloses", auth)
            throw e
        }

        val stockTakesFlow = uRef.collection("stockTakes").snapshots().map { qs ->
            qs.documents.mapNotNull { readStockTake(it) }.sortedByDescending { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/stockTakes", auth)
            throw e
        }

        val ledgerFlow = uRef.collection("ledger").snapshots().map { qs ->
            qs.documents.mapNotNull { readLedger(it) }.sortedBy { it.id }
        }.catch { e ->
            if (e is CancellationException) throw e
            handleFirestoreError(e, OperationType.LIST, "users/$userId/ledger", auth)
            throw e
        }

        val groupA = combine(profileFlow, skusFlow, salesFlow, customersFlow, suppliersFlow) { p, sk, sl, c, sp ->
            GroupA(p, sk, sl, c, sp)
        }
        val groupB = combine(expensesFlow, cashbackFlow, dayClosesFlow, stockTakesFlow, ledgerFlow) { ex, cb, dc, st, lg ->
            GroupB(ex, cb, dc, st, lg)
        }

        return combine(groupA, groupB) { a, b ->
            val base = a.profile ?: AppState()
            val maxExistingId = listOfNotNull(
                a.skus.maxOfOrNull { it.id },
                a.sales.maxOfOrNull { it.id },
                a.customers.maxOfOrNull { it.id },
                a.suppliers.maxOfOrNull { it.id },
                b.expenses.maxOfOrNull { it.id },
                b.cashback.maxOfOrNull { it.id },
                b.dayCloses.maxOfOrNull { it.id },
                b.stockTakes.maxOfOrNull { it.id },
                b.ledger.maxOfOrNull { it.id },
            ).maxOrNull() ?: 0
            base.copy(
                nextId = maxOf(base.nextId, maxExistingId + 1, 1),
                skus = a.skus,
                sales = a.sales,
                customers = a.customers,
                suppliers = a.suppliers,
                expenses = b.expenses,
                cashback = b.cashback,
                dayCloses = b.dayCloses,
                stockTakes = b.stockTakes,
                ledger = b.ledger,
            )
        }
    }

    suspend fun ensureProfile(userId: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = requireAuthorizedUid(userId)
            val ref = userDoc(uid)
            val snap = ref.get().await()
            if (!snap.exists()) {
                ref.set(profileCreateMap(uid, AppState())).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, "users/$userId", auth)
            Result.failure(e)
        }
    }

    suspend fun syncDelta(
        userId: String,
        oldState: AppState,
        newState: AppState,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = requireAuthorizedUid(userId)
            val uRef = userDoc(uid)
            val ops = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()

            if (profileChanged(oldState, newState)) {
                val pMap = profileUpdateMap(newState)
                ops.add { b -> b.update(uRef, pMap) }
            }

            // Mutable: skus
            val oldSkus = oldState.skus.associateBy { it.id }
            newState.skus.forEach { sku ->
                val ref = uRef.collection("skus").document(sku.id.toString())
                val prev = oldSkus[sku.id]
                if (prev == null) {
                    val m = skuCreateMap(sku)
                    ops.add { b -> b.set(ref, m) }
                } else if (prev != sku) {
                    val m = skuUpdateMap(sku)
                    ops.add { b -> b.update(ref, m) }
                }
            }

            // Mutable: customers
            val oldCusts = oldState.customers.associateBy { it.id }
            newState.customers.forEach { c ->
                val ref = uRef.collection("customers").document(c.id.toString())
                val prev = oldCusts[c.id]
                if (prev == null) {
                    val m = customerCreateMap(c)
                    ops.add { b -> b.set(ref, m) }
                } else if (prev != c) {
                    val m = customerUpdateMap(c)
                    ops.add { b -> b.update(ref, m) }
                }
            }

            // Mutable: suppliers
            val oldSupps = oldState.suppliers.associateBy { it.id }
            newState.suppliers.forEach { sp ->
                val ref = uRef.collection("suppliers").document(sp.id.toString())
                val prev = oldSupps[sp.id]
                if (prev == null) {
                    val m = supplierCreateMap(sp)
                    ops.add { b -> b.set(ref, m) }
                } else if (prev != sp) {
                    val m = supplierUpdateMap(sp)
                    ops.add { b -> b.update(ref, m) }
                }
            }

            // Mutable until RECONCILED: stockTakes
            val oldSts = oldState.stockTakes.associateBy { it.id }
            newState.stockTakes.forEach { st ->
                val ref = uRef.collection("stockTakes").document(st.id.toString())
                val prev = oldSts[st.id]
                if (prev == null) {
                    val m = stockTakeCreateMap(st)
                    ops.add { b -> b.set(ref, m) }
                } else if (prev != st && prev.status != "RECONCILED") {
                    val m = stockTakeUpdateMap(st)
                    ops.add { b -> b.update(ref, m) }
                }
            }

            // Immutable append-only collections
            val oldSaleIds = oldState.sales.map { it.id }.toSet()
            newState.sales.filter { it.id !in oldSaleIds && it.items.isNotEmpty() }.forEach { sale ->
                val ref = uRef.collection("sales").document(sale.id.toString())
                val m = saleCreateMap(sale)
                ops.add { b -> b.set(ref, m) }
            }

            val oldExpIds = oldState.expenses.map { it.id }.toSet()
            newState.expenses.filter { it.id !in oldExpIds }.forEach { exp ->
                val ref = uRef.collection("expenses").document(exp.id.toString())
                val m = expenseCreateMap(exp)
                ops.add { b -> b.set(ref, m) }
            }

            val oldCbIds = oldState.cashback.map { it.id }.toSet()
            newState.cashback.filter { it.id !in oldCbIds }.forEach { cb ->
                val ref = uRef.collection("cashback").document(cb.id.toString())
                val m = cashbackCreateMap(cb)
                ops.add { b -> b.set(ref, m) }
            }

            val oldDcIds = oldState.dayCloses.map { it.id }.toSet()
            newState.dayCloses.filter { it.id !in oldDcIds }.forEach { dc ->
                val ref = uRef.collection("dayCloses").document(dc.id.toString())
                val m = dayCloseCreateMap(dc)
                ops.add { b -> b.set(ref, m) }
            }

            val oldLedIds = oldState.ledger.map { it.id }.toSet()
            newState.ledger.filter { it.id !in oldLedIds }.forEach { entry ->
                val ref = uRef.collection("ledger").document(entry.id.toString())
                val m = ledgerCreateMap(entry)
                ops.add { b -> b.set(ref, m) }
            }

            if (ops.isEmpty()) return@withContext Result.success(Unit)

            // Ensure profile doc exists before updating it
            if (profileChanged(oldState, newState)) {
                val snap = uRef.get().await()
                if (!snap.exists()) {
                    uRef.set(profileCreateMap(uid, newState)).await()
                    ops.removeAt(0)
                }
            }

            commitOpsInChunks(ops)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId", auth)
            Result.failure(e)
        }
    }

    suspend fun replaceAllData(
        userId: String,
        targetState: AppState,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val uid = requireAuthorizedUid(userId)
            val uRef = userDoc(uid)
            val collections = listOf(
                "skus", "sales", "customers", "suppliers",
                "expenses", "cashback", "dayCloses", "stockTakes", "ledger"
            )
            val deleteOps = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()
            for (col in collections) {
                val qs = uRef.collection(col).get().await()
                qs.documents.forEach { doc ->
                    val docRef = doc.reference
                    deleteOps.add { b -> b.delete(docRef) }
                }
            }
            commitOpsInChunks(deleteOps)

            val snap = uRef.get().await()
            if (snap.exists()) {
                uRef.update(profileUpdateMap(targetState)).await()
            } else {
                uRef.set(profileCreateMap(uid, targetState)).await()
            }

            val createOps = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()
            targetState.skus.forEach { s ->
                val ref = uRef.collection("skus").document(s.id.coerceAtLeast(1).toString())
                val m = skuCreateMap(s.copy(id = s.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            targetState.customers.forEach { c ->
                val ref = uRef.collection("customers").document(c.id.coerceAtLeast(1).toString())
                val m = customerCreateMap(c.copy(id = c.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            targetState.suppliers.forEach { sp ->
                val ref = uRef.collection("suppliers").document(sp.id.coerceAtLeast(1).toString())
                val m = supplierCreateMap(sp.copy(id = sp.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            targetState.sales.filter { it.items.isNotEmpty() }.forEach { sl ->
                val ref = uRef.collection("sales").document(sl.id.coerceAtLeast(1).toString())
                val m = saleCreateMap(sl.copy(id = sl.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            targetState.expenses.forEach { ex ->
                val ref = uRef.collection("expenses").document(ex.id.coerceAtLeast(1).toString())
                val m = expenseCreateMap(ex.copy(id = ex.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            targetState.cashback.forEach { cb ->
                val ref = uRef.collection("cashback").document(cb.id.coerceAtLeast(1).toString())
                val m = cashbackCreateMap(cb.copy(id = cb.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            targetState.dayCloses.forEach { dc ->
                val ref = uRef.collection("dayCloses").document(dc.id.coerceAtLeast(1).toString())
                val m = dayCloseCreateMap(dc.copy(id = dc.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            targetState.stockTakes.forEach { st ->
                val ref = uRef.collection("stockTakes").document(st.id.coerceAtLeast(1).toString())
                val m = stockTakeCreateMap(st.copy(id = st.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            targetState.ledger.forEach { lg ->
                val ref = uRef.collection("ledger").document(lg.id.coerceAtLeast(1).toString())
                val m = ledgerCreateMap(lg.copy(id = lg.id.coerceAtLeast(1)))
                createOps.add { b -> b.set(ref, m) }
            }
            commitOpsInChunks(createOps)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId", auth)
            Result.failure(e)
        }
    }

    fun exportJson(state: AppState): String = stateAdapter.indent("  ").toJson(state)

    fun parseJsonBackup(rawJson: String): AppState? =
        runCatching { stateAdapter.fromJson(rawJson) }.getOrNull()

    private suspend fun commitOpsInChunks(ops: List<(com.google.firebase.firestore.WriteBatch) -> Unit>) {
        if (ops.isEmpty()) return
        for (chunk in ops.chunked(MAX_BATCH_OPS)) {
            val batch = db.batch()
            chunk.forEach { it(batch) }
            batch.commit().await()
        }
    }

    private fun profileChanged(a: AppState, b: AppState): Boolean =
        a.shopName != b.shopName ||
            a.ownerPhone != b.ownerPhone ||
            a.bankInfo != b.bankInfo ||
            a.bridgeUrl != b.bridgeUrl ||
            a.currency != b.currency ||
            a.printMode != b.printMode ||
            a.lang != b.lang ||
            a.enableVat != b.enableVat ||
            a.vatRate != b.vatRate ||
            a.pin != b.pin ||
            a.sellerMode != b.sellerMode ||
            a.nextId != b.nextId ||
            a.activeStockTakeId != b.activeStockTakeId ||
            a.staffNames != b.staffNames ||
            a.activeCashier != b.activeCashier

    private fun safePin(pin: String): String =
        if (pin.matches(Regex("^\\d{4}$"))) pin else "1234"

    private fun safeCurrency(c: String): String =
        if (c == "₦" || c == "$") c else "₦"

    private fun safePrintMode(m: String): String =
        if (m in setOf("BROWSER", "RAWBT", "BLUETOOTH")) m else "BROWSER"

    private fun safeLang(l: String): String =
        if (l in setOf("en", "ig", "ha", "yo")) l else "en"

    private fun safeMethod(m: String): String =
        if (m in setOf("CASH", "TRANSFER", "POS", "POS_PUSH", "WALLET", "CREDIT", "SPLIT")) m else "CASH"

    private fun profileCreateMap(userId: String, st: AppState): Map<String, Any?> = mapOf(
        "userId" to userId,
        "shopName" to st.shopName.trim().ifBlank { "StockPulse NG Store" }.take(120),
        "ownerPhone" to st.ownerPhone.take(40),
        "bankInfo" to st.bankInfo.take(200),
        "bridgeUrl" to st.bridgeUrl.take(300),
        "currency" to safeCurrency(st.currency),
        "printMode" to safePrintMode(st.printMode),
        "lang" to safeLang(st.lang),
        "enableVat" to st.enableVat,
        "vatRate" to st.vatRate.coerceIn(0.0, 50.0),
        "pin" to safePin(st.pin),
        "sellerMode" to st.sellerMode,
        "nextId" to st.nextId.coerceAtLeast(1).toLong(),
        "activeStockTakeId" to st.activeStockTakeId?.toLong(),
        "staffNames" to st.staffNames.map { it.trim().take(60) }.filter { it.isNotEmpty() }.take(30),
        "activeCashier" to st.activeCashier.trim().take(60),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun profileUpdateMap(st: AppState): Map<String, Any?> = mapOf(
        "shopName" to st.shopName.trim().ifBlank { "StockPulse NG Store" }.take(120),
        "ownerPhone" to st.ownerPhone.take(40),
        "bankInfo" to st.bankInfo.take(200),
        "bridgeUrl" to st.bridgeUrl.take(300),
        "currency" to safeCurrency(st.currency),
        "printMode" to safePrintMode(st.printMode),
        "lang" to safeLang(st.lang),
        "enableVat" to st.enableVat,
        "vatRate" to st.vatRate.coerceIn(0.0, 50.0),
        "pin" to safePin(st.pin),
        "sellerMode" to st.sellerMode,
        "nextId" to st.nextId.coerceAtLeast(1).toLong(),
        "activeStockTakeId" to st.activeStockTakeId?.toLong(),
        "staffNames" to st.staffNames.map { it.trim().take(60) }.filter { it.isNotEmpty() }.take(30),
        "activeCashier" to st.activeCashier.trim().take(60),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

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

    private fun skuCreateMap(s: SkuItem): Map<String, Any> =
        skuMutableMap(s) + mapOf(
            "localId" to s.id.coerceAtLeast(1).toLong(),
            "skuCode" to s.skuCode.trim().ifBlank { "SKU-${s.id}" }.take(64),
            "createdAt" to FieldValue.serverTimestamp(),
        )

    private fun skuUpdateMap(s: SkuItem): Map<String, Any> = skuMutableMap(s)

    private fun cartLineToMap(c: CartLine): Map<String, Any> = mapOf(
        "skuId" to c.skuId.toLong(),
        "skuCode" to c.skuCode,
        "name" to c.name,
        "mode" to c.mode,
        "unitLabel" to c.unitLabel,
        "multiplier" to c.multiplier.toLong(),
        "qty" to c.qty.toLong(),
        "unitPrice" to c.unitPrice,
        "basePrice" to c.basePrice,
        "minPrice" to c.minPrice,
        "baseCost" to c.baseCost,
        "taxable" to c.taxable,
        "hasEmpty" to c.hasEmpty,
        "trackSerial" to c.trackSerial,
        "serial" to c.serial,
    )

    private fun saleCreateMap(s: SaleRecord): Map<String, Any> = mapOf(
        "localId" to s.id.coerceAtLeast(1).toLong(),
        "ref" to s.ref.ifBlank { "INV-${s.id}" }.take(64),
        "items" to s.items.take(200).map { cartLineToMap(it) },
        "subtotal" to s.subtotal.coerceAtLeast(0.0),
        "vatTotal" to s.vatTotal.coerceAtLeast(0.0),
        "total" to s.total.coerceAtLeast(0.0),
        "costTotal" to s.costTotal.coerceAtLeast(0.0),
        "method" to safeMethod(s.method),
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

    private fun customerCreateMap(c: Customer): Map<String, Any> =
        customerMutableMap(c) + mapOf(
            "localId" to c.id.coerceAtLeast(1).toLong(),
            "createdAt" to FieldValue.serverTimestamp(),
        )

    private fun customerUpdateMap(c: Customer): Map<String, Any> = customerMutableMap(c)

    private fun supplierMutableMap(sp: Supplier): Map<String, Any> = mapOf(
        "name" to sp.name.trim().ifBlank { "Supplier" }.take(160),
        "phone" to sp.phone.take(40),
        "balance" to sp.balance.coerceAtLeast(0.0),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun supplierCreateMap(sp: Supplier): Map<String, Any> =
        supplierMutableMap(sp) + mapOf(
            "localId" to sp.id.coerceAtLeast(1).toLong(),
            "createdAt" to FieldValue.serverTimestamp(),
        )

    private fun supplierUpdateMap(sp: Supplier): Map<String, Any> = supplierMutableMap(sp)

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

    private fun stockTakeItemToMap(item: StockTakeItem): Map<String, Any?> = mapOf(
        "skuId" to item.skuId.toLong(),
        "skuCode" to item.skuCode,
        "barcode" to item.barcode,
        "name" to item.name,
        "unit" to item.unit,
        "unitCost" to item.unitCost,
        "systemQty" to item.systemQty.toLong(),
        "countedQty" to item.countedQty?.toLong(),
        "reasonCode" to item.reasonCode,
        "recSysQty" to item.recSysQty?.toLong(),
    ).filterValues { it != null }

    private fun stockTakeCreateMap(st: StockTakeSession): Map<String, Any> = mapOf(
        "localId" to st.id.coerceAtLeast(1).toLong(),
        "refCode" to st.refCode.ifBlank { "ST-${st.id}" }.take(64),
        "title" to st.title.ifBlank { "Shelf Count" }.take(160),
        "scope" to st.scope.ifBlank { "All" }.take(80),
        "status" to if (st.status in setOf("DRAFT", "COUNTED", "RECONCILED")) st.status else "DRAFT",
        "createdAtStr" to st.createdAt.take(40),
        "items" to st.items.take(500).map { stockTakeItemToMap(it) },
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun stockTakeUpdateMap(st: StockTakeSession): Map<String, Any> = mapOf(
        "status" to if (st.status in setOf("DRAFT", "COUNTED", "RECONCILED")) st.status else "DRAFT",
        "items" to st.items.take(500).map { stockTakeItemToMap(it) },
        "updatedAt" to FieldValue.serverTimestamp(),
    )

    private fun ledgerCreateMap(lg: LedgerEntry): Map<String, Any> = mapOf<String, Any?>(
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
    ).filterValues { it != null } as Map<String, Any>

    // Deserializers using ESTIMATE server timestamp behavior and safe numeric coercions
    private fun readProfile(snap: DocumentSnapshot): AppState {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return AppState()
        return AppState(
            shopName = d.str("shopName", "StockPulse NG Store"),
            ownerPhone = d.str("ownerPhone"),
            bankInfo = d.str("bankInfo"),
            bridgeUrl = d.str("bridgeUrl"),
            currency = d.str("currency", "₦"),
            printMode = d.str("printMode", "BROWSER"),
            lang = d.str("lang", "en"),
            enableVat = d.bool("enableVat", false),
            vatRate = d.dbl("vatRate", 7.5),
            pin = d.str("pin", "1234"),
            sellerMode = d.bool("sellerMode", false),
            nextId = d.int("nextId", 1).coerceAtLeast(1),
            activeStockTakeId = d.intOrNull("activeStockTakeId"),
            staffNames = (d["staffNames"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
            activeCashier = d.str("activeCashier"),
        )
    }

    private fun readSku(snap: DocumentSnapshot): SkuItem? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        val serials = (d["serials"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        return SkuItem(
            id = id,
            skuCode = d.str("skuCode"),
            barcode = d.str("barcode"),
            name = d.str("name"),
            category = d.str("category", "General"),
            shelf = d.str("shelf"),
            unit = d.str("unit", "pcs"),
            bulkUnit = d.str("bulkUnit", "carton"),
            packSize = d.int("packSize", 1).coerceAtLeast(1),
            costPrice = d.dbl("costPrice"),
            sellingPrice = d.dbl("sellingPrice"),
            wholesalePrice = d.dbl("wholesalePrice"),
            vipPrice = d.dbl("vipPrice"),
            minPrice = d.dbl("minPrice"),
            bulkPrice = d.dbl("bulkPrice"),
            reorderLevel = d.int("reorderLevel", 5),
            expiryDate = d.str("expiryDate"),
            taxable = d.bool("taxable", false),
            hasEmpty = d.bool("hasEmpty", false),
            trackSerial = d.bool("trackSerial", false),
            serials = serials,
            currentQty = d.int("currentQty", 0),
            photoBase64 = d.str("photoBase64"),
        )
    }

    private fun readSale(snap: DocumentSnapshot): SaleRecord? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        val rawItems = d["items"] as? List<*> ?: emptyList<Any>()
        val items = rawItems.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            CartLine(
                skuId = (m["skuId"] as? Number)?.toInt() ?: 0,
                skuCode = m["skuCode"] as? String ?: "",
                name = m["name"] as? String ?: "",
                mode = m["mode"] as? String ?: "UNIT",
                unitLabel = m["unitLabel"] as? String ?: "pcs",
                multiplier = (m["multiplier"] as? Number)?.toInt() ?: 1,
                qty = (m["qty"] as? Number)?.toInt() ?: 1,
                unitPrice = (m["unitPrice"] as? Number)?.toDouble() ?: 0.0,
                basePrice = (m["basePrice"] as? Number)?.toDouble() ?: 0.0,
                minPrice = (m["minPrice"] as? Number)?.toDouble() ?: 0.0,
                baseCost = (m["baseCost"] as? Number)?.toDouble() ?: 0.0,
                taxable = m["taxable"] as? Boolean ?: false,
                hasEmpty = m["hasEmpty"] as? Boolean ?: false,
                trackSerial = m["trackSerial"] as? Boolean ?: false,
                serial = m["serial"] as? String ?: "",
            )
        }
        return SaleRecord(
            id = id,
            ref = d.str("ref"),
            items = items,
            subtotal = d.dbl("subtotal"),
            vatTotal = d.dbl("vatTotal"),
            total = d.dbl("total"),
            costTotal = d.dbl("costTotal"),
            method = d.str("method", "CASH"),
            paidCash = d.dbl("paidCash"),
            paidBank = d.dbl("paidBank"),
            paidWallet = d.dbl("paidWallet"),
            creditAmt = d.dbl("creditAmt"),
            custId = d.int("custId", 0),
            custName = d.str("custName", "Walk-in Customer"),
            custPhone = d.str("custPhone"),
            cashierName = d.str("cashierName"),
            createdAt = d.str("createdAtStr"),
        )
    }

    private fun readCustomer(snap: DocumentSnapshot): Customer? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        return Customer(
            id = id,
            name = d.str("name"),
            phone = d.str("phone"),
            totalBought = d.dbl("totalBought"),
            totalPaid = d.dbl("totalPaid"),
            balance = d.dbl("balance"),
            wallet = d.dbl("wallet"),
            emptiesOwed = d.int("emptiesOwed", 0),
            layawayNote = d.str("layawayNote"),
        )
    }

    private fun readSupplier(snap: DocumentSnapshot): Supplier? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        return Supplier(
            id = id,
            name = d.str("name"),
            phone = d.str("phone"),
            balance = d.dbl("balance"),
        )
    }

    private fun readExpense(snap: DocumentSnapshot): Expense? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        return Expense(
            id = id,
            desc = d.str("desc"),
            amount = d.dbl("amount"),
            fromTill = d.bool("fromTill", true),
            createdAt = d.str("createdAtStr"),
        )
    }

    private fun readCashback(snap: DocumentSnapshot): CashbackTx? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        return CashbackTx(
            id = id,
            type = d.str("type", "WITHDRAWAL"),
            amount = d.dbl("amount"),
            fee = d.dbl("fee", 100.0),
            feeInCash = d.bool("feeInCash", true),
            createdAt = d.str("createdAtStr"),
        )
    }

    private fun readDayClose(snap: DocumentSnapshot): DayClose? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        return DayClose(
            id = id,
            expected = d.dbl("expected"),
            counted = d.dbl("counted"),
            diff = d.dbl("diff"),
            createdAt = d.str("createdAtStr"),
        )
    }

    private fun readStockTake(snap: DocumentSnapshot): StockTakeSession? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        val rawItems = d["items"] as? List<*> ?: emptyList<Any>()
        val items = rawItems.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            StockTakeItem(
                skuId = (m["skuId"] as? Number)?.toInt() ?: 0,
                skuCode = m["skuCode"] as? String ?: "",
                barcode = m["barcode"] as? String ?: "",
                name = m["name"] as? String ?: "",
                unit = m["unit"] as? String ?: "pcs",
                unitCost = (m["unitCost"] as? Number)?.toDouble() ?: 0.0,
                systemQty = (m["systemQty"] as? Number)?.toInt() ?: 0,
                countedQty = (m["countedQty"] as? Number)?.toInt(),
                reasonCode = m["reasonCode"] as? String ?: "",
                recSysQty = (m["recSysQty"] as? Number)?.toInt(),
            )
        }
        return StockTakeSession(
            id = id,
            refCode = d.str("refCode"),
            title = d.str("title"),
            scope = d.str("scope", "All"),
            status = d.str("status", "DRAFT"),
            createdAt = d.str("createdAtStr"),
            items = items,
        )
    }

    private fun readLedger(snap: DocumentSnapshot): LedgerEntry? {
        val d = snap.getData(DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) ?: return null
        val id = d.int("localId", snap.id.toIntOrNull() ?: 0)
        if (id <= 0) return null
        return LedgerEntry(
            id = id,
            skuId = d.intOrNull("skuId"),
            skuCode = d["skuCode"] as? String,
            skuName = d["skuName"] as? String,
            movementType = d.str("movementType"),
            qtyBefore = d.intOrNull("qtyBefore"),
            qtyChange = d.intOrNull("qtyChange"),
            qtyAfter = d.intOrNull("qtyAfter"),
            unitCost = d.dblOrNull("unitCost"),
            amount = d.dblOrNull("amount"),
            method = d["method"] as? String,
            ref = d.str("ref"),
            reason = d.str("reason"),
            createdAt = d.str("createdAtStr"),
        )
    }

    private data class GroupA(
        val profile: AppState?,
        val skus: List<SkuItem>,
        val sales: List<SaleRecord>,
        val customers: List<Customer>,
        val suppliers: List<Supplier>,
    )

    private data class GroupB(
        val expenses: List<Expense>,
        val cashback: List<CashbackTx>,
        val dayCloses: List<DayClose>,
        val stockTakes: List<StockTakeSession>,
        val ledger: List<LedgerEntry>,
    )

    private fun Map<String, Any>.str(key: String, default: String = ""): String =
        (this[key] as? String) ?: default

    private fun Map<String, Any>.bool(key: String, default: Boolean = false): Boolean =
        (this[key] as? Boolean) ?: default

    private fun Map<String, Any>.int(key: String, default: Int = 0): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<String, Any>.intOrNull(key: String): Int? =
        (this[key] as? Number)?.toInt()

    private fun Map<String, Any>.dbl(key: String, default: Double = 0.0): Double =
        (this[key] as? Number)?.toDouble() ?: default

    private fun Map<String, Any>.dblOrNull(key: String): Double? =
        (this[key] as? Number)?.toDouble()
}
