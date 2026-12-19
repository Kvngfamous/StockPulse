package com.example.data

enum class AppLang(val code: String, val label: String) {
    EN("en", "English / Pidgin"),
    IG("ig", "Igbo"),
    HA("ha", "Hausa"),
    YO("yo", "Yoruba");

    val pillCode: String get() = name

    fun next(): AppLang {
        val values = entries
        return values[(values.indexOf(this) + 1) % values.size]
    }

    companion object {
        fun fromCode(code: String?): AppLang =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: EN
    }
}

enum class MainTab { HOME, SELL, STOCK, COUNT, CASH }
enum class CountSubTab { COUNT, RECONCILIATION, LEDGER }
enum class CashSubTab { TILL, CASHBACK, CUSTOMERS, SUPPLIERS, EXPENSES, TAX }
enum class PriceTier { RETAIL, WHOLESALE, VIP }
enum class PaymentMethod(val code: String, val label: String) {
    CASH("CASH", "Cash"),
    TRANSFER("TRANSFER", "Bank Transfer"),
    POS("POS", "POS Card (Manual)"),
    POS_PUSH("POS_PUSH", "Counter POS (Auto Push Card)"),
    WALLET("WALLET", "Customer Advance Wallet (Layaway)"),
    CREDIT("CREDIT", "Credit (Pay Later)"),
    SPLIT("SPLIT", "Split Payment");

    companion object {
        fun fromCode(code: String): PaymentMethod =
            entries.firstOrNull { it.code == code } ?: CASH
    }
}

object ReconciliationReasons {
    val ALL = listOf(
        "",
        "Miscount Correction",
        "Damaged / Broken",
        "Expired Goods",
        "Shrinkage / Missing",
        "Unrecorded Sale",
        "Unrecorded Delivery",
    )
}

data class SkuItem(
    val id: Int = 0,
    val skuCode: String = "",
    val barcode: String = "",
    val name: String = "",
    val category: String = "General",
    val shelf: String = "",
    val unit: String = "pcs",
    val bulkUnit: String = "carton",
    val packSize: Int = 1,
    val costPrice: Double = 0.0,
    val sellingPrice: Double = 0.0,
    val wholesalePrice: Double = 0.0,
    val vipPrice: Double = 0.0,
    val minPrice: Double = 0.0,
    val bulkPrice: Double = 0.0,
    val reorderLevel: Int = 5,
    val expiryDate: String = "",
    val taxable: Boolean = false,
    val hasEmpty: Boolean = false,
    val trackSerial: Boolean = false,
    val serials: List<String> = emptyList(),
    val currentQty: Int = 0,
    val photoBase64: String = "",
)

data class CartLine(
    val skuId: Int,
    val skuCode: String,
    val name: String,
    val mode: String = "UNIT", // UNIT or BULK
    val unitLabel: String = "pcs",
    val multiplier: Int = 1,
    val qty: Int = 1,
    val unitPrice: Double = 0.0,
    val basePrice: Double = 0.0,
    val minPrice: Double = 0.0,
    val baseCost: Double = 0.0,
    val taxable: Boolean = false,
    val hasEmpty: Boolean = false,
    val trackSerial: Boolean = false,
    val serial: String = "",
)

data class SaleRecord(
    val id: Int = 0,
    val ref: String = "",
    val items: List<CartLine> = emptyList(),
    val subtotal: Double = 0.0,
    val vatTotal: Double = 0.0,
    val total: Double = 0.0,
    val costTotal: Double = 0.0,
    val method: String = "CASH",
    val paidCash: Double = 0.0,
    val paidBank: Double = 0.0,
    val paidWallet: Double = 0.0,
    val creditAmt: Double = 0.0,
    val custId: Int = 0,
    val custName: String = "Walk-in Customer",
    val custPhone: String = "",
    val cashierName: String = "",
    val createdAt: String = "",
)

data class Customer(
    val id: Int = 0,
    val name: String = "",
    val phone: String = "",
    val totalBought: Double = 0.0,
    val totalPaid: Double = 0.0,
    val balance: Double = 0.0,
    val wallet: Double = 0.0,
    val emptiesOwed: Int = 0,
    val layawayNote: String = "",
)

data class Supplier(
    val id: Int = 0,
    val name: String = "",
    val phone: String = "",
    val balance: Double = 0.0,
)

data class Expense(
    val id: Int = 0,
    val desc: String = "",
    val amount: Double = 0.0,
    val fromTill: Boolean = true,
    val createdAt: String = "",
)

data class CashbackTx(
    val id: Int = 0,
    val type: String = "WITHDRAWAL", // WITHDRAWAL or DEPOSIT
    val amount: Double = 0.0,
    val fee: Double = 100.0,
    val feeInCash: Boolean = true,
    val createdAt: String = "",
)

data class DayClose(
    val id: Int = 0,
    val expected: Double = 0.0,
    val counted: Double = 0.0,
    val diff: Double = 0.0,
    val createdAt: String = "",
)

data class StockTakeItem(
    val skuId: Int = 0,
    val skuCode: String = "",
    val barcode: String = "",
    val name: String = "",
    val unit: String = "pcs",
    val unitCost: Double = 0.0,
    val systemQty: Int = 0,
    val countedQty: Int? = null,
    val reasonCode: String = "",
    val recSysQty: Int? = null,
)

data class StockTakeSession(
    val id: Int = 0,
    val refCode: String = "",
    val title: String = "",
    val scope: String = "All",
    val status: String = "DRAFT", // DRAFT, COUNTED, RECONCILED
    val createdAt: String = "",
    val items: List<StockTakeItem> = emptyList(),
)

data class LedgerEntry(
    val id: Int = 0,
    val skuId: Int? = null,
    val skuCode: String? = null,
    val skuName: String? = null,
    val movementType: String = "",
    val qtyBefore: Int? = null,
    val qtyChange: Int? = null,
    val qtyAfter: Int? = null,
    val unitCost: Double? = null,
    val amount: Double? = null,
    val method: String? = null,
    val ref: String = "",
    val reason: String = "",
    val createdAt: String = "",
)

data class AppState(
    val shopName: String = "StockPulse NG Store",
    val ownerPhone: String = "",
    val bankInfo: String = "",
    val bridgeUrl: String = "",
    val currency: String = "₦",
    val printMode: String = "BROWSER", // BROWSER, RAWBT, BLUETOOTH
    val lang: String = "en",
    val enableVat: Boolean = false,
    val vatRate: Double = 7.5,
    val pin: String = "1234",
    val sellerMode: Boolean = false,
    val nextId: Int = 1,
    val skus: List<SkuItem> = emptyList(),
    val sales: List<SaleRecord> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val cashback: List<CashbackTx> = emptyList(),
    val dayCloses: List<DayClose> = emptyList(),
    val stockTakes: List<StockTakeSession> = emptyList(),
    val ledger: List<LedgerEntry> = emptyList(),
    val activeStockTakeId: Int? = null,
    val staffNames: List<String> = emptyList(),
    val activeCashier: String = "",
)

data class StockRemainingInfo(
    val name: String,
    val left: Int,
    val unit: String,
    val reorderLevel: Int,
)

data class ReceiptLine(
    val text: String,
    val centered: Boolean = false,
    val bold: Boolean = false,
)

data class SaleReceiptData(
    val sale: SaleRecord,
    val stockRemaining: List<StockRemainingInfo>,
    val previewText: String,
    val printLines: List<ReceiptLine>,
    val whatsappUrl: String,
)

data class TillSummary(
    val cashSales: Double,
    val bankSales: Double,
    val debtCashIn: Double,
    val suppCashOut: Double,
    val expCashOut: Double,
    val cbNet: Double,
    val expectedCash: Double,
)

data class VoiceFeedback(
    val heard: String,
    val addedItems: List<String>,
    val detectedPayment: PaymentMethod? = null,
)
