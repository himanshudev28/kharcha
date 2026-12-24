package com.kharcha.app.parse

import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.Money
import com.kharcha.app.domain.ParseResult
import com.kharcha.app.domain.ParsedTxn
import com.kharcha.app.domain.TxnType

internal object SmsPatterns {
    private const val I = "(?i)"
    val vpa = Regex("$I\\b[a-z0-9][a-z0-9.\\-_]{1,}@[a-z][a-z0-9]{1,}(?![\\w@]|\\.(?!ref|rrn|upi|avl)[a-z0-9])")

    // Always ignored, even next to a transaction verb: OTPs, explicit future debits, requests, offers.
    val hardIgnore = Regex(
        I + listOf(
            "\\botp\\b", "one[ -]?time[ -]?pass", "verification code", "passcode", "\\bcvv\\b",
            "will (?:be |get )(?:auto[- ]?)?(?:debited|credited|deducted|charged|processed)", "to be debited", "would be debited",
            "payment request", "collect request", "has requested", "requested (?:money|rs|inr|₹)", "request(?:ed)? .{0,20}from you",
            "mandate (?:is )?(?:created|registered|registration|set ?up)", "successfully created a mandate",
            "refund (?:has been )?initiated", "refund initiated", "\\breversal initiated",
            "convert .{0,40}(?:emi|easy)", "smartemi", "loan offer",
            "block your .{0,40}card for transactions above", "explore possibility of retention",
        ).joinToString("|"),
    )

    /**
     * "Never share OTP/PIN/CVV" is a safety footer on real alerts, not an OTP message. Stops at a digit,
     * so a sentence that carries an actual code is never removed.
     */
    val safetyFooter = Regex("$I\\b(?:never|do not|don'?t|donot) (?:ever )?(?:share|disclose|reveal|tell)\\b[^.\\d]{0,80}(?=[.!]|$)|\\bnever (?:asks?|calls?)\\b[^.\\d]{0,80}(?=[.!]|$)")

    // Confirmations of money that already left: the bank texts the debit itself, so counting these would double it.
    val beneficiaryPaid = Regex("$I\\bcredited to (?:the |your )?(?:beneficiary|payee)")
    val intoLoan = Regex("$I\\b(?:received|credited|paid)\\b.{0,40}\\b(?:in|to|into) (?:your |the )?(?:\\w+ ){0,2}loan (?:a/c|ac|acct|account)\\b")
    val ownDebit = Regex("$I\\b(?:debited|deducted|withdrawn)\\b|\\bdr\\.? from\\b|\\b(?:sent|paid|transferred)\\b.{0,30}\\bfrom\\b")
    private const val BILL = "(?:loan|emi|bill|premium|policy|postpaid|prepaid|recharge|electricity|broadband|fib(?:er|re)|dth|mobile|consumer|connection|invoice|order|airtel|jio|bsnl)"
    val billerReceipt = Regex("$I\\breceived\\b.{0,60}\\b(?:towards|for|against)\\b.{0,40}\\b$BILL\\b|\\b(?:payment|emi|premium)\\b.{0,80}\\b(?:towards|for|against)\\b.{0,60}\\b$BILL\\b.{0,60}\\breceived\\b")
    val intoOwnAccount = Regex("$I\\b(?:in|to|into|with) (?:your|ur|my)?.{0,30}(?:a/c|\\bac\\b|\\bacct\\b|\\baccount\\b)")

    // Money that came back, or came in, in messages whose first verb says the opposite.
    val undone = Regex("$I\\b(?:been|is|was|stands) (?:successfully )?(?:reversed|refunded)\\b")
    val sentToMe = Regex("$I\\b(?:sent|paid|transferred) by (?!you\\b).{2,80}\\bcredited\\b")

    // Reminder / failure / eligibility wording: only decisive when there is no completed-transaction pattern.
    val softIgnore = Regex(
        I + listOf(
            "is due\\b", "due by\\b", "due on\\b", "due date", "min(?:imum)?\\.? (?:amt|amount)? ?due", "total (?:amt |amount )?due",
            "\\boverdue\\b", "\\boutstanding\\b", "ignore if (?:already )?paid", "maintain (?:sufficient )?(?:balance|rs|inr)", "\\bscheduled\\b",
            "statement (?:is |has been )?(?:generated|ready)", "bill (?:is )?generated",
            "\\bumrn\\b", "\\bfailed\\b", "\\bdeclined\\b", "unsuccessful", "insufficient (?:funds|balance)", "could not be (?:processed|completed)",
            "not (?:been )?processed", "\\bemi\\b", "eligible", "pre-?approved", "apply now",
        ).joinToString("|"),
    )

    // Clearly promotional even when a transaction verb appears.
    val promoStrong = Regex(
        I + listOf(
            "pre-?approved", "apply now", "\\bloan of\\b", "up ?to (?:rs|inr|₹)", "cashback of up to", "\\bget\\b.{0,40}\\bcredited\\b",
            "\\bwin\\b",
        ).joinToString("|"),
    )
    // Promotional wording that only counts when the message is not a completed transaction.
    val promo = Regex("$I(?:\\boffers?\\b|\\bt&c\\b|\\bdiscount\\b|\\bvoucher\\b|reward points? (?:worth|expir)|https?://|bit\\.ly|\\bclick\\b|cashback of up to)")

    /** A verb that reports something that already happened. */
    val completedVerb = Regex(
        "$I(?:\\bdebited (?:from|for|by|with|to)\\b|\\bcredited (?:to|with|in|by|for)\\b|has been (?:debited|credited)|\\bspent\\b|\\bwithdrawn\\b|\\breceived\\b|\\breversed\\b|\\brefunded\\b|\\bsent\\b|\\bdr\\.? from\\b|\\bcr\\.? to\\b)",
    )
    val accountMention = Regex("$I(?:a/c|\\bacct?\\b|\\baccount\\b|\\bcard\\b|\\bupi\\b)")
    val strongVerb = Regex("$I\\b(?:debited|credited|spent|sent|received|withdrawn|deposited|deducted|paid|purchase)\\b")
    val balanceOnly = Regex("$I(?:balance|bal) (?:is|in your|as of|as on)|your .{0,30} balance is")

    val debit = Regex(
        "$I\\b(?:debited|debit(?!\\s*card)|dr\\.?(?=[\\s.]|$)|spent|sent|paid|withdrawn|withdrawal|deducted|purchase|charged|transferred from|transferred to|txn of|wdl|transaction of|payment successful|made using)\\b",
    )
    val credit = Regex(
        "$I\\b(?:credited|deposited|received|refunded|refund|cr\\.?(?=[\\s.]|$)|reversed|reversal|cashback|credit alert)\\b|(?<=\\d)credited",
    )

    // last digits of the account or card
    val account = Regex(
        "$I(?:a/c\\.?|\\bacct|\\baccount|\\bac|card|\\bcc)(?:\\s*no\\.?)?[^0-9a-z]{0,4}(?:ending(?:\\s+with)?|no\\.?|number)?[\\s:]*[x*.]*\\s*([0-9]{3,18})\\b",
    )
    val maskedNumber = Regex("$I(?<![a-z0-9])[x*]{2,}([0-9]{3,6})\\b")
    val ref = Regex(
        "$I(?:upi\\s*ref(?:erence)?\\.?\\s*(?:no\\.?|number|id)?|ref(?:erence)?\\.?\\s*(?:no\\.?|number|id)?|refno|rrn|utr(?:\\s*no\\.?)?|txn\\s*(?:id|no\\.?)|transaction\\s*(?:id|number)|imps\\s*ref\\s*no|upi)\\s*[:.\\-#]?\\s*([0-9]{6,})",
    )
    val balance = Regex(
        "$I(?:avl\\.?\\s*bal(?:ance)?|avlbal|avb\\.?\\s*bal|avbl\\.?\\s*bal|avail(?:able)?\\.?\\s*bal(?:ance)?|available balance is|total\\s*bal|new\\s*bal|updated (?:available )?balance(?: is)?|net\\s*bal|\\bbal(?:ance)?)\\s*[:\\-]?\\s*(?:is\\s*)?(?:rs\\.?|inr|₹)?\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
    )

    // Merchant patterns, most specific first. Group 1 is the payee.
    private const val NAME = "([a-z0-9][a-z0-9&'.@_\\-/ ]{1,45}?)"
    val axisOnMerchant = Regex("${I}debited from a/c no\\.? \\S+ on ([a-z][a-z0-9&'. \\-]{1,40}?) \\d{1,2}-\\d{1,2}-\\d{2,4}")
    val semicolonCredited = Regex("$I;\\s*([a-z0-9][^;]{1,45}?)\\s+credited\\b")
    val neftFrom = Regex("${I}(?:neft|imps|rtgs)\\s*cr[-\\s]+[a-z0-9]{4,}[-\\s]+([a-z][a-z0-9 &.]{2,40}?)(?:-|\\.|$)")
    val upiSlash = Regex("${I}upi/(?:p2[am]|dr|cr|mob)/\\d+/([^/.]{2,40}?)(?=\\s+not\\b|\\s+avl|\\s+bal|/|\\.|$)")
    val iciciCardOn = Regex("${I}spent (?:using|on) .{3,40}? on \\d{1,2}[-/][a-z0-9]{2,3}[-/]\\d{2,4} on (.{2,40}?)(?:\\.\\s|\\.$| avl)")
    val yesAtUpi = Regex("$I@upi_([a-z0-9 ]{2,40}?)\\s+\\d")
    val sentBy = Regex("${I}(?:sent|paid) by ([a-z][a-z .]{2,40}?) on\\b")
    val linkedTo = Regex("${I}linked to (?:mobile|vpa)\\s+[x\\d*]*\\s*[-–]?\\s*([a-z][a-z .]{1,40}?)(?:\\s*\\(|\\.|,|$)")
    val unionMb = Regex("${I}by mb\\s*\\d+\\s+([a-z][a-z0-9 &.]{1,40}?)(?:,|\\.|$)")
    val towards = Regex("${I}towards\\s+$NAME(?=\\s+for\\b|\\.\\s|\\.$|,|;|\\s+rrn|\\s+ref|\\s+avl|$)")
    val at = Regex("$I\\bat\\s+(?:\\.\\.)?$NAME(?=\\s+on\\b|\\s+dt\\b|\\.\\s|\\.$|,|;|\\s+avl|\\s+ref|\\s+\\d{1,2}[-/]\\d|\\s+via\\b|\\s+not\\b|\\s+txn|$)")
    val to = Regex("$I\\bto\\s*:?\\s*(?:vpa\\s+)?$NAME(?=\\s+on\\b|\\s*\\(|\\.\\s|\\.$|\\.(?=rrn|upi|ref)|\\s+ref|\\s+refno|\\s+upi\\b|\\s+rrn|\\s+via\\b|\\s+thru\\b|,|;|\\s+not\\b|\\s+for\\b|\\s+dt\\b|\\s+a/c|$)")
    val from = Regex("$I\\bfrom\\s+(?:vpa\\s+)?$NAME(?=\\s+on\\b|\\s*\\(|\\.\\s|\\.$|,|;|\\s+upi\\b|\\s+thru\\b|\\s+ref|\\s+via\\b|\\s+to\\b|/upi|$)")
    val by = Regex("$I\\b(?:credited|deposited)(?: for [^;]{1,40}?)? (?:by|from) ([a-z][a-z0-9&'. \\-]{1,40}?)(?=\\s+thru\\b|\\s+on\\b|\\.|,|;|$)")
    val info = Regex("${I}\\binfo\\s*[:\\-]?\\s*(?:[a-z]{2,5}\\*)?(?:\\d+\\*)?([a-z][^.*;]{2,40})")
    val trfTo = Regex("${I}trf to ([a-z0-9][a-z0-9 &.]{1,40}?) ref")

    val payeeReject = Regex("$I^(?:your|you|the|a/c|ac|acct|account|card|bank|block|report|dispute|mobile|rs|inr)\\b|^\\d|\\b(?:a/c|bank a/c|card no)\\b|^.{0,6}bank\\b|\\bbank (?:a/c|ac|account)")
}

/**
 * Parses Indian bank transaction SMS on-device. Pure Kotlin so it can be unit-tested on the JVM.
 */
object SmsParser {
    private val P = SmsPatterns

    fun parse(sender: String?, rawBody: String): ParseResult {
        val body = TextUtil.normalize(rawBody)
        if (!BankRegistry.isBusinessSender(sender)) return ParseResult.Ignored("personal sender")
        val lower = body.lowercase()

        val completed = P.completedVerb.containsMatchIn(body) && (P.accountMention.containsMatchIn(body) || findLast4(body) != null)
        if (P.hardIgnore.containsMatchIn(if (completed) P.safetyFooter.replace(body, " ") else body)) return ParseResult.Ignored("not a completed transaction")
        if (P.promoStrong.containsMatchIn(body)) return ParseResult.Ignored("promotion")
        val hasVerb = P.strongVerb.containsMatchIn(body)
        if (!completed && P.softIgnore.containsMatchIn(body)) return ParseResult.Ignored("not a completed transaction")
        if (!completed && P.promo.containsMatchIn(body)) return ParseResult.Ignored("promotion")

        if ((P.beneficiaryPaid.containsMatchIn(body) || P.intoLoan.containsMatchIn(body)) && !P.ownDebit.containsMatchIn(body)) return ParseResult.Ignored("transfer confirmation")
        if (P.billerReceipt.containsMatchIn(body) && !P.intoOwnAccount.containsMatchIn(body) && !Regex("\\bcard\\b|bobcard|onecard").containsMatchIn(lower)) {
            return ParseResult.Ignored("receipt from a biller")
        }

        val amount = TextUtil.findAmount(body)
        val debitAt = P.debit.find(body)?.range?.first ?: Int.MAX_VALUE
        val creditAt = P.credit.find(body)?.range?.first ?: Int.MAX_VALUE
        val account = findLast4(body)
        val bankish = BankRegistry.isKnownBankSender(sender) || account != null || lower.contains("upi")

        if (amount == null) {
            return if (hasVerb && account != null && !P.balanceOnly.containsMatchIn(body)) {
                ParseResult.NeedsReview("Couldn't find the amount", null)
            } else {
                ParseResult.Ignored("no amount")
            }
        }
        if (debitAt == Int.MAX_VALUE && creditAt == Int.MAX_VALUE) {
            if (P.balanceOnly.containsMatchIn(body) || !bankish || !hasVerb) return ParseResult.Ignored("no direction")
            return ParseResult.NeedsReview("Couldn't tell if money went out or came in", amount.paise)
        }
        if (!bankish) return ParseResult.Ignored("not from a bank")
        if (amount.currency != "inr") {
            return ParseResult.NeedsReview("Foreign currency (${amount.currency.uppercase()}): enter the rupee amount", null)
        }

        val type = when {
            P.undone.containsMatchIn(body) && !lower.contains("cashback") -> TxnType.CREDIT
            P.sentToMe.containsMatchIn(body) -> TxnType.CREDIT
            debitAt <= creditAt -> TxnType.DEBIT
            else -> TxnType.CREDIT
        }
        val bank = BankRegistry.bankFor(sender, body)
        val channel = channelOf(lower)
        val vpaRaw = P.vpa.findAll(body).map { it.value }.firstOrNull { !it.contains("@upi_", true) }
        val merchantRaw = findMerchant(body, type, channel)
        val cleaned = MerchantCleaner.clean(merchantRaw)
        val vpa = cleaned.vpa ?: vpaRaw?.lowercase()
        var merchant = cleaned.display ?: vpa?.let { MerchantCleaner.fromVpa(it) }
        if (channel == Channel.ATM && type == TxnType.DEBIT) merchant = "ATM withdrawal"

        val cardBill = isCardBillPayment(lower, type, merchant, vpa)
        return ParseResult.Txn(
            ParsedTxn(
                amountPaise = amount.paise,
                type = type,
                merchant = merchant,
                vpa = vpa,
                bank = bank,
                last4 = account,
                channel = channel,
                balancePaise = if (channel == Channel.CREDIT_CARD) null else findBalance(body),
                refNo = P.ref.find(body)?.groupValues?.get(1),
                isCardBillPayment = cardBill,
                hint = when {
                    lower.contains("salary") || Regex("\\bsal\\b").containsMatchIn(lower) -> "salary"
                    else -> null
                },
            ),
        )
    }

    private fun findLast4(body: String): String? {
        val m = P.account.find(body) ?: P.maskedNumber.find(body) ?: return null
        val d = m.groupValues[1]
        return if (d.length >= 4) d.takeLast(4) else d
    }

    private fun findBalance(body: String): Long? =
        P.balance.findAll(body).mapNotNull { Money.parseToPaise(it.groupValues[1]) }.firstOrNull()

    private fun channelOf(l: String): Channel = when {
        Regex("\\batm\\b|cash wdl|nfs\\*cash|withdrawn (?:at|via|from)|cash withdrawal").containsMatchIn(l) -> Channel.ATM
        Regex("\\b(?:nach|ach d|ach\\*|ach dr|ecs|e-?mandate|autopay|auto pay|auto-debit|standing instruction|si-)").containsMatchIn(l) -> Channel.AUTOPAY
        Regex("credit card|creditcard|\\bcc\\b|bobcard|onecard|card x\\d|amex").containsMatchIn(l) &&
            !Regex("(?:payment|paid).{0,40}(?:received|credited)").containsMatchIn(l) -> Channel.CREDIT_CARD
        Regex("credit card|bobcard").containsMatchIn(l) -> Channel.CREDIT_CARD
        Regex("\\bupi\\b|@[a-z]{2,}|vpa").containsMatchIn(l) -> Channel.UPI
        Regex("debit card|\\bcard\\b|\\bpos\\b").containsMatchIn(l) -> Channel.CARD
        Regex("\\b(?:neft|imps|rtgs|net ?banking|ib fund|ft)\\b").containsMatchIn(l) -> Channel.BANK_TRANSFER
        Regex("wallet|payzapp|paytm balance").containsMatchIn(l) -> Channel.WALLET
        else -> Channel.OTHER
    }

    private fun isCardBillPayment(l: String, type: TxnType, merchant: String?, vpa: String?): Boolean {
        if (l.contains("refund") || l.contains("reversal") || l.contains("reversed") || l.contains("cashback")) return false
        if (type == TxnType.CREDIT) {
            return Regex("(?:payment|paid|repayment).{0,80}(?:credit card|card ending|card x|bobcard|onecard|card account)").containsMatchIn(l) ||
                Regex("(?:credit card|bobcard|card ending|card x\\w+).{0,60}payment.{0,30}(?:received|credited)").containsMatchIn(l) ||
                Regex("credited to your .{0,25}(?:credit card|card)").containsMatchIn(l)
        }
        val who = ((merchant ?: "") + " " + (vpa ?: "")).lowercase()
        return Regex("\\bcred\\b|cred\\.club|credclub|cc ?bill|ccpay|cardbill|card ?payment|credit ?card ?(?:bill|payment)|bbps.{0,30}card").containsMatchIn(who) ||
            Regex("(?:credit card|cc) (?:bill )?payment|towards (?:your )?.{0,20}credit card").containsMatchIn(l)
    }

    private fun findMerchant(body: String, type: TxnType, channel: Channel): String? {
        fun Regex.grab(): String? = find(body)?.groupValues?.get(1)?.trim()?.takeIf { valid(it) }

        P.axisOnMerchant.grab()?.let { return it }
        if (type == TxnType.DEBIT) P.semicolonCredited.grab()?.let { return it }
        P.neftFrom.grab()?.let { return it }
        P.upiSlash.grab()?.let { return it }
        P.iciciCardOn.grab()?.let { return it }
        P.yesAtUpi.grab()?.let { return it }
        P.unionMb.grab()?.let { return it }
        P.trfTo.grab()?.let { return it }
        if (type == TxnType.CREDIT) {
            P.sentBy.grab()?.let { return it }
            P.linkedTo.grab()?.let { return it }
            P.by.grab()?.let { return it }
            P.from.grab()?.let { return it }
            P.info.grab()?.let { return it }
            return null
        }
        if (channel == Channel.CREDIT_CARD || channel == Channel.CARD) P.at.grab()?.let { return it }
        P.towards.grab()?.let { return it }
        P.to.grab()?.let { return it }
        P.at.grab()?.let { return it }
        P.info.grab()?.let { return it }
        return null
    }

    private fun valid(s: String): Boolean {
        if (s.count { it.isLetter() } < 2) return false
        if (P.payeeReject.containsMatchIn(s.trim())) return false
        return true
    }
}
