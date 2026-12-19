package com.example.data

data class LocalizedLabels(
    val code: String,
    val home: String,
    val sell: String,
    val stock: String,
    val count: String,
    val cash: String,
    val tSales: String,
    val tillCash: String,
    val netProf: String,
    val debtOwe: String,
    val newSale: String,
    val countShelf: String,
    val marketRun: String,
    val ogaWa: String,
    val alerts: String,
    val checkout: String,
    val completeSale: String,
    val allHealthy: String,
    val dayClose: String,
    val posCb: String,
    val cust: String,
    val supp: String,
    val exp: String,
    val salesTax: String,
    val stTake: String,
    val recon: String,
    val ledger: String,
)

object StockPulseStrings {
    private val EN = LocalizedLabels(
        code = "EN", home = "Home", sell = "Sell", stock = "Stock", count = "Count", cash = "Cash",
        tSales = "Today Sales", tillCash = "Expected Till Cash", netProf = "Today Net Profit",
        debtOwe = "Debtors Owe", newSale = "New Sale (POS)", countShelf = "Count Shelf",
        marketRun = "Market Run", ogaWa = "9PM Oga WA", alerts = "Alerts", checkout = "Checkout",
        completeSale = "Complete Sale", allHealthy = "All stock healthy.", dayClose = "Day Close",
        posCb = "POS Cashback", cust = "Customers", supp = "Suppliers", exp = "Expenses",
        salesTax = "Sales & Tax", stTake = "Stock Taking", recon = "Reconciliation",
        ledger = "Audit Ledger",
    )

    private val IG = LocalizedLabels(
        code = "IG", home = "Ụlọ", sell = "Ree", stock = "Ngwa", count = "Gụọ", cash = "Ego",
        tSales = "Ahịa Taa", tillCash = "Ego Igbe", netProf = "Uru Taa",
        debtOwe = "Ndị Ji Ụgwọ", newSale = "Ree Ahịa", countShelf = "Gụọ Ngwa",
        marketRun = "Ịzụ Ahịa", ogaWa = "Ozi Oga WA", alerts = "Ọkwa", checkout = "Kwụọ Ụgwọ",
        completeSale = "Mechaa Ahịa", allHealthy = "Ngwa niile dị mma.", dayClose = "Mechie Igbe",
        posCb = "POS Ego", cust = "Ndị Ahịa", supp = "Ndị Na-ebubata", exp = "Mmefu",
        salesTax = "Ahịa & Tax", stTake = "Ịgụ Ngwa", recon = "Ndozi Ngwa",
        ledger = "Akwụkwọ Ego",
    )

    private val HA = LocalizedLabels(
        code = "HA", home = "Gida", sell = "Sayar", stock = "Kaya", count = "Kirga", cash = "Kuɗi",
        tSales = "Cinikin Yau", tillCash = "Kuɗin Akwati", netProf = "Ribar Yau",
        debtOwe = "Masu Bashi", newSale = "Sabon Ciniki", countShelf = "Kirga Kaya",
        marketRun = "Sayen Kaya", ogaWa = "Sakon Oga WA", alerts = "Gargaɗi", checkout = "Biya Kuɗi",
        completeSale = "Kammala Ciniki", allHealthy = "Duk kaya suna da kyau.", dayClose = "Rufe Akwati",
        posCb = "POS Kuɗi", cust = "Abokan Ciniki", supp = "Masu Kaya", exp = "Kashe Kuɗi",
        salesTax = "Ciniki & Haraji", stTake = "Kirga Kaya", recon = "Daidaita Kaya",
        ledger = "Littafin Tarihi",
    )

    private val YO = LocalizedLabels(
        code = "YO", home = "Ilé", sell = "Tà", stock = "Ọjà", count = "Kà", cash = "Owó",
        tSales = "Títà Òní", tillCash = "Owó Àpótí", netProf = "Èrè Òní",
        debtOwe = "Onígbèsè", newSale = "Tà Tuntun", countShelf = "Ka Ọjà",
        marketRun = "Ríra Ọjà", ogaWa = "Ìfitónilétí WA", alerts = "Ìkìlọ̀", checkout = "Sanwó",
        completeSale = "Parí Títà", allHealthy = "Gbogbo ọjà dára.", dayClose = "Tì Àpótí",
        posCb = "POS Owó", cust = "Àwọn Oníbàárà", supp = "Olùpèsè", exp = "Ìnáwó",
        salesTax = "Títà & Owó-orí", stTake = "Kíkà Ọjà", recon = "Àtúnṣe Ọjà",
        ledger = "Ìwé Àkọsílẹ̀",
    )

    fun forLang(langCode: String): LocalizedLabels = when (AppLang.fromCode(langCode)) {
        AppLang.EN -> EN
        AppLang.IG -> IG
        AppLang.HA -> HA
        AppLang.YO -> YO
    }
}
