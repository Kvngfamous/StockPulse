package com.example.data

import java.net.URLEncoder
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

object FormatUtils {
    private val moneyFormat = DecimalFormat("#,##0.00")

    fun todayStr(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun nowStr(): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())

    fun money(amount: Double, currency: String = "₦"): String =
        "$currency${moneyFormat.format(amount)}"

    fun pMoney(amount: Double, currency: String = "₦"): String {
        val prefix = if (currency == "₦") "NGN " else currency
        return "$prefix${moneyFormat.format(amount)}"
    }

    fun secret(amount: Double, currency: String, sellerMode: Boolean): String =
        if (sellerMode) "••••" else money(amount, currency)

    fun formatQty(s: SkuItem): String {
        val ps = s.packSize.coerceAtLeast(1)
        if (ps <= 1) return "${s.currentQty} ${s.unit}"
        val bulkName = s.bulkUnit.ifBlank { "ctn" }
        return "${s.currentQty / ps} $bulkName + ${s.currentQty % ps} ${s.unit} (${s.currentQty})"
    }

    fun normalizeNaijaPhone(phone: String): String {
        val digits = phone.replace(Regex("[^0-9]"), "")
        return if (digits.startsWith("0")) "234" + digits.drop(1) else digits
    }

    fun encodeWaUrl(phone: String, message: String): String {
        val normalized = normalizeNaijaPhone(phone)
        val encoded = URLEncoder.encode(message, "UTF-8")
        return "https://wa.me/$normalized?text=$encoded"
    }

    fun isExpiring(expiryDate: String): String? {
        if (expiryDate.isBlank()) return null
        return runCatching {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val expMs = fmt.parse(expiryDate)?.time ?: return null
            val todayMs = fmt.parse(todayStr())?.time ?: return null
            val days = (expMs - todayMs) / 86_400_000L
            when {
                days < 0 -> "EXPIRED"
                days <= 30 -> "SOON"
                else -> null
            }
        }.getOrNull()
    }

    fun getDeadStock(state: AppState): List<SkuItem> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cutoff = fmt.format(Date(System.currentTimeMillis() - 30L * 86_400_000L))
        val soldRecent = mutableSetOf<Int>()
        for (sale in state.sales) {
            if (sale.createdAt.take(10) >= cutoff) {
                sale.items.forEach { soldRecent.add(it.skuId) }
            }
        }
        return state.skus.filter { it.currentQty > 0 && !soldRecent.contains(it.id) }
    }

    fun getTillNumbers(state: AppState): TillSummary {
        val lastClose = state.dayCloses.firstOrNull()?.createdAt ?: ""
        val cashSales = state.sales.filter { it.createdAt > lastClose }.sumOf { it.paidCash }
        val bankSales = state.sales.filter { it.createdAt > lastClose }.sumOf { it.paidBank }
        val debtCashIn = state.ledger.filter {
            (it.movementType == "DEBT_PAY" || it.movementType == "WALLET_IN") &&
                it.method == "CASH" && it.createdAt > lastClose
        }.sumOf { it.amount ?: 0.0 }
        val suppCashOut = state.ledger.filter {
            it.movementType == "SUPP_PAY" && it.method == "CASH" && it.createdAt > lastClose
        }.sumOf { it.amount ?: 0.0 }
        val expCashOut = state.expenses.filter { it.createdAt > lastClose && it.fromTill }
            .sumOf { it.amount }
        val cbNet = state.cashback.filter { it.createdAt > lastClose }.sumOf { tx ->
            if (tx.type == "DEPOSIT") tx.amount + tx.fee
            else -tx.amount + if (tx.feeInCash) tx.fee else 0.0
        }
        return TillSummary(
            cashSales = cashSales,
            bankSales = bankSales,
            debtCashIn = debtCashIn,
            suppCashOut = suppCashOut,
            expCashOut = expCashOut,
            cbNet = cbNet,
            expectedCash = cashSales + debtCashIn + cbNet - expCashOut - suppCashOut,
        )
    }

    fun padLine(left: String, right: String, width: Int = 32): String {
        val l = if (left.length + right.length + 1 > width) {
            left.take(max(1, width - right.length - 1))
        } else {
            left
        }
        val spaces = max(1, width - l.length - right.length)
        return l + " ".repeat(spaces) + right
    }

    fun buildSaleReceiptLines(state: AppState, sale: SaleRecord, ascii: Boolean): List<ReceiptLine> {
        val fm: (Double) -> String = if (ascii) {
            { pMoney(it, state.currency) }
        } else {
            { money(it, state.currency) }
        }
        val sep = "-".repeat(32)
        val lines = mutableListOf(
            ReceiptLine(state.shopName.uppercase(), centered = true, bold = true)
        )
        if (state.bankInfo.isNotBlank()) {
            lines.add(ReceiptLine(state.bankInfo, centered = true))
        }
        lines.add(ReceiptLine(sep))
        lines.add(ReceiptLine("Receipt: ${sale.ref}"))
        lines.add(ReceiptLine("Date:    ${sale.createdAt}"))
        lines.add(ReceiptLine("Cust:    ${sale.custName}"))
        if (sale.cashierName.isNotBlank()) {
            lines.add(ReceiptLine("Sold by: ${sale.cashierName}"))
        }
        lines.add(ReceiptLine(sep))
        for (i in sale.items) {
            val serialPart = if (i.serial.isNotBlank()) " #${i.serial}" else ""
            lines.add(ReceiptLine("${i.name} (${i.unitLabel})$serialPart"))
            lines.add(ReceiptLine(padLine("  ${i.qty} x ${fm(i.unitPrice)}", fm(i.qty * i.unitPrice))))
        }
        lines.add(ReceiptLine(sep))
        if (sale.vatTotal > 0) {
            lines.add(ReceiptLine(padLine("VAT:", fm(sale.vatTotal))))
        }
        lines.add(ReceiptLine(padLine("TOTAL:", fm(sale.total)), bold = true))
        lines.add(
            ReceiptLine(
                padLine(
                    "PAID (${sale.method}):",
                    fm(sale.paidCash + sale.paidBank + sale.paidWallet),
                )
            )
        )
        if (sale.creditAmt > 0) {
            lines.add(ReceiptLine(padLine("OWED:", fm(sale.creditAmt)), bold = true))
        }
        lines.add(ReceiptLine(sep))
        lines.add(ReceiptLine("Thank you!", centered = true))
        return lines
    }

    fun buildEscPosBytes(lines: List<ReceiptLine>): ByteArray {
        val bytes = mutableListOf<Byte>(0x1B, 0x40)
        for (line in lines) {
            bytes.add(0x1B)
            bytes.add(0x61)
            bytes.add(if (line.centered) 1 else 0)
            bytes.add(0x1B)
            bytes.add(0x45)
            bytes.add(if (line.bold) 1 else 0)
            for (ch in line.text) {
                bytes.add(if (ch.code < 128) ch.code.toByte() else 0x20)
            }
            bytes.add(0x0A)
        }
        bytes.add(0x1B)
        bytes.add(0x64)
        bytes.add(4)
        return bytes.toByteArray()
    }

    fun buildOgaSummaryMessage(state: AppState): String {
        val td = todayStr()
        val ts = state.sales.filter { it.createdAt.startsWith(td) }
        val rev = ts.sumOf { it.total }
        val cogs = ts.sumOf { it.costTotal }
        val exp = state.expenses.filter { it.createdAt.startsWith(td) }.sumOf { it.amount }
        val cbFee = state.cashback.filter { it.createdAt.startsWith(td) }.sumOf { it.fee }
        val till = getTillNumbers(state)
        val low = state.skus.count { it.currentQty <= it.reorderLevel }
        return "*${state.shopName} - OGA SUMMARY ($td)*\n" +
            "- Sales (${ts.size}): ${money(rev, state.currency)}\n" +
            "- Profit: ${money(rev - cogs - exp + cbFee, state.currency)}\n" +
            "- Till Cash: ${money(till.expectedCash, state.currency)}\n" +
            "- Bank/POS: ${money(till.bankSales, state.currency)}\n" +
            "- Expenses: ${money(exp, state.currency)} | Low Stock: $low"
    }

    fun buildCatalogMessage(state: AppState): String {
        val avail = state.skus.filter { it.currentQty > 0 }
        val lines = avail.joinToString("\n") { s ->
            val ps = s.packSize.coerceAtLeast(1)
            val bulkPart = if (ps > 1) {
                val bPrice = if (s.bulkPrice > 0) s.bulkPrice else s.sellingPrice * ps
                " | ${s.bulkUnit.ifBlank { "Ctn" }}($ps): ${money(bPrice, state.currency)}"
            } else ""
            "- *${s.name}*: ${money(s.sellingPrice, state.currency)}/${s.unit}$bulkPart"
        }
        return "*${state.shopName} - PRICE LIST*\n$lines\n\nReply to order!"
    }

    fun buildTaxCsv(state: AppState): String {
        val sb = StringBuilder("Date,Receipt,Customer,SoldBy,Method,Subtotal,VAT,Total,COGS,GrossProfit\n")
        for (s in state.sales) {
            val sub = if (s.subtotal > 0) s.subtotal else s.total
            sb.append(
                "${s.createdAt},${s.ref},\"${s.custName.replace("\"", "\"\"")}\",\"${s.cashierName.replace("\"", "\"\"")}\",${s.method}," +
                    "${"%.2f".format(sub)},${"%.2f".format(s.vatTotal)},${"%.2f".format(s.total)}," +
                    "${"%.2f".format(s.costTotal)},${"%.2f".format(sub - s.costTotal)}\n"
            )
        }
        return sb.toString()
    }

    fun buildRecCsv(st: StockTakeSession): String {
        val sb = StringBuilder("Ref,SKU,Name,System,Counted,Variance,CostImpact,Reason\n")
        for (i in st.items) {
            val base = if (st.status == "RECONCILED" && i.recSysQty != null) i.recSysQty else i.systemQty
            val diff = i.countedQty?.let { it - base }
            val impact = diff?.let { "%.2f".format(it * i.unitCost) } ?: ""
            sb.append(
                "${st.refCode},${i.skuCode},\"${i.name.replace("\"", "\"\"")}\",$base," +
                    "${i.countedQty ?: ""},${diff ?: ""},$impact,\"${i.reasonCode}\"\n"
            )
        }
        return sb.toString()
    }
}
