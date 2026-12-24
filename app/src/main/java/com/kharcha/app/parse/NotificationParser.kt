package com.kharcha.app.parse

import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.ParseResult
import com.kharcha.app.domain.ParsedTxn
import com.kharcha.app.domain.TxnType

/**
 * Reads payment confirmations posted as notifications by UPI and bank apps. Catches payments
 * that never produce an SMS (banks skip SMS for small UPI amounts) and arrives before a late SMS.
 * Only the apps listed here are ever read; every other notification is ignored at the door.
 */
object NotificationParser {

    val apps: Map<String, String> = linkedMapOf(
        "com.google.android.apps.nbu.paisa.user" to "Google Pay",
        "com.phonepe.app" to "PhonePe",
        "net.one97.paytm" to "Paytm",
        "in.org.npci.upiapp" to "BHIM",
        "com.dreamplug.androidapp" to "CRED",
        "in.amazon.mShop.android.shopping" to "Amazon Pay",
        "money.super.payments" to "super.money",
        "com.naviapp" to "Navi",
        "com.mobikwik_new" to "MobiKwik",
        "com.freecharge.android" to "Freecharge",
        "com.myairtelapp" to "Airtel Thanks",
        "com.fampay.in" to "FamPay",
        "indwin.c3.shareapp" to "slice",
        "money.jupiter" to "Jupiter",
        "com.epifi.paisa" to "Fi",
        "com.snapwork.hdfc" to "HDFC Bank",
        "com.hdfcbank.payzapp" to "PayZapp",
        "com.sbi.lotusintouch" to "YONO SBI",
        "com.sbi.upi" to "BHIM SBI Pay",
        "com.csam.icici.bank.imobile" to "ICICI iMobile",
        "com.axis.mobile" to "Axis Mobile",
        "com.msf.kbank.mobile" to "Kotak",
        "com.idfcfirstbank.optimus" to "IDFC First",
        "com.bankofbaroda.mconnect" to "bob World",
        "com.canarabank.mobility" to "Canara ai1",
        "com.pnb.pnbone" to "PNB One",
        "com.unionbankofindia.vyom" to "Union Vyom",
        "com.indusind.indie" to "IndusInd INDIE",
        "com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge" to "Kotak 811",
    )

    /** Banks' own apps announce every debit, including ones made in a UPI app, so the same payment can show up in both. */
    private val bankApps = setOf(
        "HDFC Bank", "YONO SBI", "ICICI iMobile", "Axis Mobile", "Kotak", "Kotak 811", "IDFC First", "bob World", "Canara ai1", "PNB One",
        "Union Vyom", "IndusInd INDIE",
    )
    fun isBankApp(app: String?): Boolean = app in bankApps

    private const val I = "(?i)"
    private val ignore = Regex(
        I + listOf(
            "\\bfailed\\b", "declined", "pending", "processing", "in progress", "unsuccessful", "reversed shortly",
            "request(?:ed|s)?\\b", "\\bcollect\\b", "remind", "\\bdue\\b", "expir", "offer", "cashback (?:of )?up to", "\\bwin\\b",
            "scratch card", "reward", "\\botp\\b", "recharge now", "pay now", "pay bill", "bill (?:is )?generated", "add money",
            "added to (?:your )?wallet", "balance is", "check balance", "kyc", "loan", "invest", "split",
        ).joinToString("|"),
    )
    private val creditRe = Regex("$I\\bsent you\\b|\\breceived\\b|\\bcredited\\b|\\bgot\\b.{0,10}(?:₹|rs)|\\brefund(?:ed)?\\b|\\bpaid you\\b|money (?:is )?in\\b")
    private val debitRe = Regex("$I\\bpaid\\b(?! you)|\\bsent\\b(?! you)|\\bdebited\\b|\\bpayment (?:of|to)\\b|\\bspent\\b|\\btransferred\\b|\\byou paid\\b|payment successful|\\bpaying\\b")
    private val successRe = Regex("$I\\bsuccess|\\bpaid\\b|\\bsent\\b|\\breceived\\b|\\bcredited\\b|\\bdebited\\b|\\bcomplete")
    private val toRe = Regex("$I\\bto\\s+([^₹\\n]{2,40}?)(?=\\s+(?:via|using|from|on|is|was|successful(?:ly)?|for|at|has|with)\\b|[.,!|]|\\s*$)")
    private val fromRe = Regex("$I\\bfrom\\s+([^₹\\n]{2,40}?)(?=\\s+(?:via|using|on|is|was|in|to|has)\\b|[.,!|]|\\s*$)")
    private val sentYouRe = Regex("$I^\\s*([a-z][^₹\\n]{1,40}?)\\s+(?:sent|paid) you\\b")
    private val atRe = Regex("$I\\bat\\s+([^₹\\n]{2,40}?)(?=\\s+(?:via|using|on|is|was|for)\\b|[.,!|]|\\s*$)")
    private val badPayee = Regex("$I^(?:your|you|the|a/c|account|bank|wallet|upi|my|self|xx|\\d)|\\bbank account\\b|\\ba/c\\b")

    fun isSupported(pkg: String): Boolean = pkg in apps

    fun parse(pkg: String, title: String?, text: String?): ParseResult {
        val app = apps[pkg] ?: return ParseResult.Ignored("app not supported")
        val combined = TextUtil.normalize(listOfNotNull(title, text).joinToString(". "))
        if (combined.isBlank()) return ParseResult.Ignored("empty")
        if (ignore.containsMatchIn(combined)) return ParseResult.Ignored("not a completed payment")
        val amount = TextUtil.findAmount(combined) ?: return ParseResult.Ignored("no amount")
        if (amount.currency != "inr") return ParseResult.Ignored("foreign currency")
        if (!successRe.containsMatchIn(combined)) return ParseResult.Ignored("no success signal")

        val c = creditRe.find(combined)?.range?.first ?: Int.MAX_VALUE
        val d = debitRe.find(combined)?.range?.first ?: Int.MAX_VALUE
        if (c == Int.MAX_VALUE && d == Int.MAX_VALUE) return ParseResult.Ignored("no direction")
        val type = if (c < d) TxnType.CREDIT else TxnType.DEBIT

        val rawPayee = if (type == TxnType.CREDIT) {
            sentYouRe.find(combined)?.groupValues?.get(1) ?: fromRe.find(combined)?.groupValues?.get(1)
        } else {
            toRe.find(combined)?.groupValues?.get(1) ?: atRe.find(combined)?.groupValues?.get(1)
        }?.trim()?.takeIf { !badPayee.containsMatchIn(it) && it.count { ch -> ch.isLetter() } >= 2 }

        val cleaned = MerchantCleaner.clean(rawPayee)
        val vpa = cleaned.vpa ?: SmsPatterns.vpa.find(combined)?.value?.lowercase()
        val lower = combined.lowercase()
        val cardBill = (app == "CRED" && type == TxnType.DEBIT && Regex("card|bill").containsMatchIn(lower)) ||
            Regex("credit card bill|card bill payment").containsMatchIn(lower)
        return ParseResult.Txn(
            ParsedTxn(
                amountPaise = amount.paise,
                type = type,
                merchant = cleaned.display ?: vpa?.let { MerchantCleaner.fromVpa(it) },
                vpa = vpa,
                bank = null,
                last4 = null,
                channel = if (app in setOf("PayZapp", "MobiKwik", "Freecharge")) Channel.WALLET else Channel.UPI,
                balancePaise = null,
                refNo = SmsPatterns.ref.find(combined)?.groupValues?.get(1),
                isCardBillPayment = cardBill,
            ),
        )
    }
}
