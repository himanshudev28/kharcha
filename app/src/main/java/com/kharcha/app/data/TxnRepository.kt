package com.kharcha.app.data

import androidx.room.withTransaction
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.CategoryKind
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.ParseResult
import com.kharcha.app.domain.ParsedTxn
import com.kharcha.app.domain.Source
import com.kharcha.app.domain.TxnType
import com.kharcha.app.parse.Categorizer
import com.kharcha.app.parse.MerchantModel
import com.kharcha.app.parse.MerchantCleaner
import com.kharcha.app.parse.NotificationParser
import com.kharcha.app.parse.SmsParser
import com.kharcha.app.parse.UpiId
import com.kharcha.app.util.Months
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest

/** A raw incoming message, from the SMS inbox, the SMS broadcast, or a payment-app notification. */
/**
 * A raw SMS. [timestamp] is when the phone received it (used for display); [sentAt] is the
 * service-centre time, which is identical in the live broadcast and the inbox, so it keys dedup.
 */
data class IncomingSms(val sender: String, val body: String, val timestamp: Long, val sentAt: Long = 0L, val demo: Boolean = false)

class TxnRepository(
    private val db: AppDatabase,
    private val prefs: Prefs,
    private val alerts: Alerts,
    /** Offline merchant classifier; loaded on first use, off the main thread. */
    private val merchantModel: Lazy<MerchantModel?> = lazyOf(null),
) {
    private val txn = db.txn()
    private val review = db.review()
    private val rules = db.rules()
    private val budgets = db.budgets()
    private val ignored = db.ignored()

    /** Serialises writes so the SMS broadcast, notification listener and sync never race on dedup. */
    private val writeLock = Mutex()

    @Volatile private var ruleCache: Map<String, MerchantRuleEntity>? = null
    private suspend fun rules(): Map<String, MerchantRuleEntity> =
        ruleCache ?: rules.all().associateBy { it.merchantKey }.also { ruleCache = it }

    /** Learned rule for a payee: VPA-based key first, then the older name-based key (rules saved before keys used VPAs). */
    private suspend fun ruleFor(key: String?, merchant: String?): MerchantRuleEntity? {
        val all = rules()
        return key?.let { all[it] } ?: MerchantCleaner.key(merchant, null)?.takeIf { !MerchantCleaner.isSynthetic(merchant, null) }?.let { all[it] }
    }

    @Volatile private var modelPrimed = false

    /** The classifier, with the user's own corrections folded in (they teach it local shop names). */
    private suspend fun model(): MerchantModel? {
        val m = merchantModel.value ?: return null
        if (!modelPrimed) {
            modelPrimed = true
            rules.all().forEach { r ->
                val name = r.displayName ?: r.merchantKey.takeIf { '@' !in it }
                if (name != null) m.learn(name, null, Category.of(r.category))
            }
        }
        return m
    }

    /** Re-check "Other" debits after the model learned something new. Cheap: a few hundred rows at most. */
    private suspend fun rescoreOther() {
        val m = model() ?: return
        db.withTransaction { for (t in txn.uncategorizedDebits()) {
            val c = Categorizer.categorize(
                com.kharcha.app.domain.ParsedTxn(
                    amountPaise = t.amountPaise, type = t.type, merchant = t.merchant, vpa = t.vpa, bank = t.bank, last4 = t.last4,
                    channel = t.channel, balancePaise = null, refNo = t.refNo, isCardBillPayment = false, hint = null,
                ),
                t.rawText.orEmpty(), m,
            )
            if (c != Category.OTHER) txn.setCategory(t.id, c.name)
        } }
    }

    /**
     * Re-reads stored SMS with the current parser when it has improved ([PARSER_VERSION] bumped),
     * so old rows get the better names, payee keys and categories too. Rows the user edited keep
     * their category; transfers stay transfers; names learned from payment-app notifications win.
     */
    suspend fun reprocessIfNeeded() {
        if (prefs.parserVersion() >= PARSER_VERSION) return
        val m = model()
        var after = 0L
        while (true) {
            // Small chunks, lock released between them, so a live SMS never waits long.
            val done = writeLock.withLock {
                if (prefs.parserVersion() >= PARSER_VERSION) return
                val page = txn.page(after, 300)
                db.withTransaction { page.forEach { t -> runCatching { reprocessRow(t, m) } } }
                page.lastOrNull()?.let { after = it.id }
                page.size < 300
            }
            if (done) break
        }
        prefs.setParserVersion(PARSER_VERSION)
    }

    private suspend fun reprocessRow(t: TxnEntity, m: MerchantModel?) {
        if (t.source != Source.SMS && t.source != Source.DEMO) return
        val raw = t.rawText ?: return
        val p = (SmsParser.parse(t.sender, raw) as? ParseResult.Txn)?.txn ?: return
        val vpa = p.vpa ?: t.vpa
        // Keep any real name already there: it may have been typed by the user, and nothing records that.
        // Only placeholders and names an older parser spelled out from the UPI ID itself are replaced.
        val keepName = t.merchant != null && !MerchantCleaner.isSynthetic(t.merchant, vpa) &&
            !t.merchant.equals(UpiId.spelledOut(vpa), ignoreCase = true)
        var merchant = if (keepName) t.merchant else p.merchant
        val key = MerchantCleaner.key(merchant, vpa)
        val rule = ruleFor(key, merchant)
        rule?.displayName?.let { merchant = it }
        val ruleCat = rule?.category?.takeIf { it != Category.OTHER.name }
            ?.takeIf { p.type == TxnType.DEBIT || Category.of(it).kind != CategoryKind.EXPENSE }
        val category = when {
            t.userCategory || t.categoryEnum == Category.TRANSFER -> t.category
            ruleCat != null -> ruleCat
            else -> Categorizer.categorize(p.copy(merchant = merchant, vpa = vpa), raw, m).name
        }
        if (merchant != t.merchant || vpa != t.vpa || key != t.merchantKey || category != t.category) {
            txn.update(t.copy(merchant = merchant, vpa = vpa, merchantKey = key, category = category))
        }
    }

    // ---------------------------------------------------------------- ingest

    sealed interface Outcome {
        data class Added(val t: TxnEntity) : Outcome
        data class Merged(val t: TxnEntity) : Outcome
        data object Review : Outcome
        data object Skipped : Outcome
    }

    suspend fun ingestSms(sms: IncomingSms, live: Boolean): Outcome = writeLock.withLock { ingestSmsLocked(sms, live) }

    /**
     * Bulk import (inbox sync). One lock and one SQLite transaction per chunk keeps thousands of
     * messages fast and battery-cheap. Returns how many transactions were added.
     */
    suspend fun importSms(list: List<IncomingSms>, onProgress: (Int) -> Unit = {}): Int = writeLock.withLock {
        var added = 0
        var done = 0
        list.chunked(250).forEach { chunk ->
            db.withTransaction {
                chunk.forEach { if (ingestSmsLocked(it, live = false) is Outcome.Added) added++ }
            }
            done += chunk.size
            onProgress(done)
        }
        added
    }

    private suspend fun ingestSmsLocked(sms: IncomingSms, live: Boolean): Outcome {
        val key = smsKey(sms)
        if (ignored.exists(key)) return Outcome.Skipped
        return when (val r = SmsParser.parse(sms.sender, sms.body)) {
            is ParseResult.Ignored -> Outcome.Skipped
            is ParseResult.NeedsReview -> {
                val id = review.insert(ReviewEntity(sender = sms.sender, body = sms.body, timestamp = sms.timestamp, reason = r.reason, amountPaise = r.amountPaise, smsKey = key))
                if (id > 0) Outcome.Review else Outcome.Skipped
            }
            is ParseResult.Txn -> store(r.txn, if (sms.demo) Source.DEMO else Source.SMS, sms.timestamp, sender = sms.sender, raw = sms.body, smsKey = key, notifKey = null, app = null, live = live)
        }
    }

    suspend fun ingestNotification(pkg: String, title: String?, text: String?, postTime: Long): Outcome {
        val r = NotificationParser.parse(pkg, title, text)
        if (r !is ParseResult.Txn) return Outcome.Skipped
        val app = NotificationParser.apps[pkg]
        val key = hash("$pkg|$title|$text|${postTime / 60_000}")
        val raw = listOfNotNull(title, text).joinToString("\n")
        return writeLock.withLock {
            store(r.txn, Source.NOTIFICATION, postTime, sender = app, raw = raw, smsKey = null, notifKey = key, app = app, live = true)
        }
    }

    /**
     * Inserts the parsed transaction, or merges it into the same payment already captured from the
     * other source (SMS vs app notification), so nothing is counted twice.
     */
    private suspend fun store(
        p: ParsedTxn, source: Source, at: Long, sender: String?, raw: String,
        smsKey: String?, notifKey: String?, app: String?, live: Boolean,
    ): Outcome {
        // Already imported (possibly merged into a row earlier) or deliberately deleted/dismissed.
        if (smsKey != null && (ignored.exists(smsKey) || txn.existsSmsKey(smsKey))) return Outcome.Skipped
        if (notifKey != null && (ignored.exists(notifKey) || txn.existsNotifKey(notifKey))) return Outcome.Skipped
        if (isLookalike(p, source, at, sender, raw, app)) return Outcome.Skipped

        if (source == Source.SMS && smsKey != null && alreadyTexted(p, at)) {
            ignored.insert(IgnoredKeyEntity(smsKey, "DUP"))
            return Outcome.Skipped
        }

        val match = findDuplicate(p, source, at, raw, app)
        if (match != null) {
            val dup = match.row
            val vpa = dup.vpa ?: p.vpa
            val merchant = MerchantCleaner.betterMerchant(dup.merchant, dup.vpa, p.merchant, p.vpa)
            var merged = if (source == Source.SMS) {
                dup.copy(
                    smsKey = smsKey, sender = sender, rawText = raw, source = Source.SMS,
                    bank = p.bank ?: dup.bank, last4 = p.last4 ?: dup.last4, channel = p.channel,
                    balancePaise = p.balancePaise ?: dup.balancePaise, refNo = p.refNo ?: dup.refNo,
                    merchant = merchant, vpa = vpa,
                )
            } else {
                // Second alert for one payment (UPI app + bank app): remember its key, and show the app that paid.
                if (dup.notifKey != null && notifKey != null) ignored.insert(IgnoredKeyEntity(notifKey, "DUP"))
                dup.copy(
                    notifKey = dup.notifKey ?: notifKey, sourceApp = if (dup.sourceApp != null && NotificationParser.isBankApp(app)) dup.sourceApp else app,
                    merchant = merchant, vpa = vpa, refNo = dup.refNo ?: p.refNo,
                )
            }
            if (!merged.userCategory) merged = merged.copy(merchantKey = MerchantCleaner.key(merged.merchant, merged.vpa))
            val mKey = merged.merchantKey
            val rule = mKey?.let { rules()[it] }
            if (rule?.displayName != null) merged = merged.copy(merchant = rule.displayName)
            if (!merged.userCategory && merged.categoryEnum != Category.TRANSFER) {
                val asParsed = p.copy(
                    merchant = merged.merchant, vpa = merged.vpa, channel = merged.channel, type = merged.type,
                    isCardBillPayment = false,
                )
                merged = merged.copy(category = categoryFor(asParsed, mKey, merged.rawText ?: raw).name)
            }
            txn.update(merged)
            merged = linkSelfTransfer(merged) ?: merged
            if (match.certain) learnFromMerge(merged)
            return Outcome.Merged(merged)
        }

        val merchantKey = MerchantCleaner.key(p.merchant, p.vpa)
        val named = ruleFor(merchantKey, p.merchant)?.displayName?.let { p.copy(merchant = it) } ?: p
        val category = if (p.isCardBillPayment) Category.TRANSFER else categoryFor(named, merchantKey, raw)
        val entity = TxnEntity(
            amountPaise = p.amountPaise, type = p.type, category = category.name, merchant = named.merchant, merchantKey = merchantKey,
            vpa = p.vpa, bank = p.bank, last4 = p.last4, channel = p.channel, balancePaise = p.balancePaise, refNo = p.refNo,
            timestamp = at, source = source, sourceApp = app, sender = sender, rawText = raw, smsKey = smsKey, notifKey = notifKey,
        )
        val id = txn.insert(entity)
        if (id <= 0) return Outcome.Skipped // already imported
        var saved = entity.copy(id = id)
        saved = linkSelfTransfer(saved) ?: saved
        if (live) {
            alerts.newTransaction(saved)
            if (saved.type == TxnType.DEBIT && saved.counted) checkBudgets(saved)
        }
        return Outcome.Added(saved)
    }

    /** A learned rule wins for debits (and for non-expense credits); otherwise rules, model, person heuristic. */
    private suspend fun categoryFor(p: ParsedTxn, key: String?, raw: String): Category {
        if (p.isCardBillPayment) return Category.TRANSFER
        val learned = ruleFor(key, p.merchant)?.category?.takeIf { it != Category.OTHER.name }
            ?.takeIf { p.type == TxnType.DEBIT || Category.of(it).kind != CategoryKind.EXPENSE }
        return learned?.let { Category.of(it) } ?: Categorizer.categorize(p, raw, model())
    }

    /** A payment app told us who a UPI ID belongs to: remember it so SMS-only payments get the name later. */
    private suspend fun learnFromMerge(t: TxnEntity) {
        if (t.type != TxnType.DEBIT) return // a "received from Rahul" must not label future payments to Rahul as income
        if (t.categoryEnum == Category.TRANSFER) return // one transfer must not hide every later payment; only the user decides that
        val key = t.merchantKey ?: return
        if ('@' !in key || MerchantCleaner.isSynthetic(t.merchant, t.vpa) || rules()[key] != null) return
        rules.upsert(MerchantRuleEntity(key, t.category, displayName = t.merchant))
        ruleCache = null
        model()?.learn(t.merchant, null, t.categoryEnum.takeIf { it != Category.OTHER } ?: return)
    }

    /** Fallback dedup when the live and inbox keys of the same message don't line up, or a notification is re-posted. */
    private suspend fun isLookalike(p: ParsedTxn, source: Source, at: Long, sender: String?, raw: String, app: String?): Boolean {
        val w = 3 * 60_000L
        when (source) {
            Source.NOTIFICATION -> {
                if (app == null) return false
                return txn.notifLookalikes(p.amountPaise, p.type.name, app, at - w, at + w).any { samePayee(it, p) }
            }
            Source.SMS -> {
                val s = sender ?: return false
                val core = senderCore(s)
                val norm = normText(raw)
                return txn.smsLookalikes(p.amountPaise, p.type.name, at - w, at + w).any {
                    val os = it.sender
                    os != null && senderCore(os) == core && normText(it.rawText.orEmpty()) == norm
                }
            }
            else -> return false
        }
    }

    private fun senderCore(s: String) = s.uppercase().filter { it.isLetterOrDigit() }.takeLast(6)
    private fun normText(s: String) = s.lowercase().replace(Regex("\\s+"), " ").trim()

    private suspend fun byRef(p: ParsedTxn, at: Long): List<TxnEntity> =
        p.refNo?.let { txn.byRef(it, p.amountPaise, p.type.name, at - REF_WINDOW, at + REF_WINDOW) }.orEmpty()

    /** Some banks text one payment twice in different words. The 12-digit UPI/IMPS reference gives it away. */
    private suspend fun alreadyTexted(p: ParsedTxn, at: Long): Boolean =
        RRN.matches(p.refNo.orEmpty()) && byRef(p, at).any { it.smsKey != null && (it.last4 == null || p.last4 == null || it.last4 == p.last4) }

    /** [certain] is false when another payment of the same amount was close by, so the two may be swapped. */
    private class Match(val row: TxnEntity, val certain: Boolean)

    private suspend fun findDuplicate(p: ParsedTxn, source: Source, at: Long, raw: String, app: String?): Match? {
        if (source != Source.SMS && source != Source.NOTIFICATION) return null
        byRef(p, at).firstOrNull { if (source == Source.SMS) it.smsKey == null else it.notifKey == null || it.sourceApp != app }
            ?.let { return Match(it, certain = true) }
        val window = if (source == Source.NOTIFICATION) 20 * 60_000L else 30 * 60_000L
        val near = txn.nearby(p.amountPaise, p.type.name, at, at - window, at + window)
        val row = near.firstOrNull { canAbsorb(it, source, app, at) && channelsFit(it, p, source, raw, app) && samePayee(it, p) } ?: return null
        return Match(row, certain = near.none { it.id != row.id && it.source != Source.MANUAL })
    }

    /**
     * UPI apps never announce a card or ATM payment, unless the card is a credit card used over UPI (RuPay).
     * A bank's own app announces all of them.
     */
    private fun channelsFit(row: TxnEntity, p: ParsedTxn, source: Source, raw: String, app: String?): Boolean {
        val sms = source == Source.SMS
        val channel = if (sms) p.channel else row.channel
        if (channel != Channel.CARD && channel != Channel.CREDIT_CARD && channel != Channel.ATM) return true
        if (NotificationParser.isBankApp(if (sms) row.sourceApp else app)) return true
        return channel == Channel.CREDIT_CARD && UPI_HINT.containsMatchIn((if (sms) raw else row.rawText).orEmpty())
    }

    /** False only when both sides clearly name someone different. Labels made up from a UPI ID never conflict. */
    private fun samePayee(row: TxnEntity, p: ParsedTxn): Boolean {
        val v1 = row.vpa; val v2 = p.vpa
        if (v1 != null && v2 != null && !v1.equals(v2, ignoreCase = true)) return false
        return row.merchant == null || p.merchant == null || !MerchantCleaner.namesClearlyDiffer(row.merchant, row.vpa, p.merchant, p.vpa)
    }

    /** A row can absorb this message only if it hasn't already been matched to one from the same source. */
    private fun canAbsorb(t: TxnEntity, incoming: Source, app: String?, at: Long) = when (incoming) {
        Source.SMS -> t.smsKey == null && t.notifKey != null
        // The UPI app and the bank's app both announce one payment; two UPI apps mean two payments.
        Source.NOTIFICATION -> if (t.notifKey == null) t.smsKey != null else {
            NotificationParser.isBankApp(app) != NotificationParser.isBankApp(t.sourceApp) && kotlin.math.abs(t.timestamp - at) <= 5 * 60_000L
        }
        else -> false
    }

    /**
     * Same amount out of one account and into another within 30 min. Conservative, because a wrong match hides
     * real spending: only both-SMS rows with known, different accounts that pass [isSelfTransfer].
     */
    private suspend fun linkSelfTransfer(t: TxnEntity): TxnEntity? {
        val last4 = t.last4 ?: return null
        if ((t.source != Source.SMS && t.source != Source.DEMO) || t.categoryEnum == Category.TRANSFER || t.userCategory) return null
        val other = if (t.type == TxnType.DEBIT) TxnType.CREDIT else TxnType.DEBIT
        val match = txn.counterparts(t.amountPaise, other.name, t.id, last4, t.timestamp - 30 * 60_000, t.timestamp + 30 * 60_000)
            .firstOrNull { m ->
                if (m.userCategory || m.last4 == null || m.last4 == last4) return@firstOrNull false
                val debit = if (t.type == TxnType.DEBIT) t else m
                val credit = if (t.type == TxnType.CREDIT) t else m
                isSelfTransfer(debit, credit)
            } ?: return null
        txn.setCategory(match.id, Category.TRANSFER.name)
        txn.setCategory(t.id, Category.TRANSFER.name)
        return t.copy(category = Category.TRANSFER.name)
    }

    private fun isSelfTransfer(debit: TxnEntity, credit: TxnEntity): Boolean {
        val out = debit.refNo?.takeIf(RRN::matches)
        val into = credit.refNo?.takeIf(RRN::matches)
        // UPI and IMPS give both sides the same 12-digit reference, which settles it either way.
        if (out != null && into != null) return out == into
        if (debit.categoryEnum != Category.PEOPLE && debit.categoryEnum != Category.OTHER) return false // paid a shop
        if (UpiId.parse(debit.vpa)?.kind.let { it == UpiId.Kind.SHOP_QR || it == UpiId.Kind.BUSINESS }) return false
        val creditText = credit.rawText.orEmpty()
        if (debit.channel == Channel.UPI && NEFT_WORDS.containsMatchIn(creditText)) return false // left by one route, arrived by another
        val bothNamed = !MerchantCleaner.isSynthetic(debit.merchant, debit.vpa) && !MerchantCleaner.isSynthetic(credit.merchant, credit.vpa)
        if (bothNamed && MerchantCleaner.namesClearlyDiffer(debit.merchant, debit.vpa, credit.merchant, credit.vpa)) return false
        return TRANSFER_WORDS.containsMatchIn(creditText) || (bothNamed && looksLikePerson(debit))
    }

    private fun looksLikePerson(t: TxnEntity): Boolean {
        val vpa = t.vpa
        if (vpa != null && Regex("^\\d{10}(?:-\\d)?@").containsMatchIn(vpa)) return true
        val name = t.merchant?.trim() ?: return false
        if (name.any { it.isDigit() }) return false
        val words = name.split(Regex("\\s+"))
        if (words.size !in 1..3 || words.any { w -> w.length < 2 || !w.all { it.isLetter() || it == '.' } }) return false
        return !BUSINESS_WORDS.containsMatchIn(name)
    }

    // ---------------------------------------------------------------- user edits

    suspend fun save(t: TxnEntity, applyToMerchant: Boolean) = writeLock.withLock {
        // Partial updates by id: never overwrite smsKey/notifKey/etc. that a merge may have changed meanwhile.
        val before = txn.get(t.id) ?: return@withLock
        val categoryChanged = before.category != t.category
        txn.updateEditable(t.id, t.category, before.userCategory || categoryChanged, t.note, t.merchant, t.excluded)
        if (t.merchant != before.merchant && !before.userCategory && !categoryChanged) {
            txn.setMerchantKey(t.id, MerchantCleaner.key(t.merchant, before.vpa))
        }
        val key = before.merchantKey ?: t.merchantKey
        if (applyToMerchant && categoryChanged && key != null && before.type == TxnType.DEBIT) {
            val old = rules()[key]
            rules.upsert(MerchantRuleEntity(key, t.category, displayName = old?.displayName))
            ruleCache = null
            fileUnder(key, t.category, previous = old?.category)
            model()?.learn(before.merchant ?: key, before.vpa, Category.of(t.category))
            rescoreOther()
        }
    }

    /** Re-files a payee's payments after the user picked a category for all of them. */
    private suspend fun fileUnder(key: String, category: String, previous: String?) {
        val before = previous?.takeIf { it != Category.OTHER.name }
        txn.setCategoryForPayee(key, category, before)
        // No longer "my own account": money received from them counts again.
        if (before == Category.TRANSFER.name && category != before) {
            txn.transferCredits(key).forEach { txn.setCategory(it.id, Category.INCOME.name) }
        }
    }

    /** How many other payments change if [category] is applied to everything from the payee of payment [id]. */
    suspend fun otherPaymentsToUpdate(id: Long, key: String, category: String): Int =
        txn.countForPayee(key, category, rules()[key]?.category?.takeIf { it != Category.OTHER.name }, id)

    /** Payees still in "Other", or known only by a phone-number UPI ID, that the user hasn't named. Biggest spend first. */
    fun observeUnnamedPayees(): kotlinx.coroutines.flow.Flow<List<PayeeSummary>> = txn.observeUnnamedPayees()

    /**
     * Name a payee once: every past and future payment with [merchantKey] shows [name] and (unless
     * [category] is Other) goes to [category]. The offline model learns the name too.
     */
    suspend fun namePayee(merchantKey: String, name: String?, category: Category) = writeLock.withLock {
        val clean = name?.trim()?.ifBlank { null }
        // Category OTHER means "just the name": keep any category already learned for this payee.
        val existing = rules()[merchantKey]
        val ruleCategory = if (category == Category.OTHER) existing?.category ?: Category.OTHER.name else category.name
        rules.upsert(MerchantRuleEntity(merchantKey, ruleCategory, displayName = clean ?: existing?.displayName))
        ruleCache = null
        if (clean != null) txn.renameMerchant(merchantKey, clean)
        if (category != Category.OTHER) {
            fileUnder(merchantKey, category.name, previous = existing?.category)
            (clean ?: merchantKey.takeIf { '@' !in it })?.let { model()?.learn(it, null, category) }
        }
        rescoreOther()
    }

    suspend fun addManual(
        amountPaise: Long, type: TxnType, category: Category, merchant: String?, at: Long, note: String?,
    ): Long = writeLock.withLock {
        val clean = merchant?.trim()?.ifBlank { null }
        txn.insert(
            TxnEntity(
                amountPaise = amountPaise, type = type, category = category.name, merchant = clean,
                merchantKey = MerchantCleaner.key(clean, null), vpa = null, bank = null, last4 = null,
                channel = com.kharcha.app.domain.Channel.CASH, balancePaise = null, refNo = null, timestamp = at,
                source = Source.MANUAL, note = note?.ifBlank { null }, userCategory = true,
            ),
        ).also { id -> txn.get(id)?.let { if (it.type == TxnType.DEBIT && it.counted) checkBudgets(it) } }
    }

    suspend fun delete(t: TxnEntity) = writeLock.withLock {
        // Re-read: a merge may have attached a second key since the caller loaded this row.
        val row = txn.get(t.id) ?: t
        listOfNotNull(row.smsKey, row.notifKey, t.smsKey, t.notifKey).distinct().forEach { ignored.insert(IgnoredKeyEntity(it, "TXN")) }
        txn.delete(row)
    }

    suspend fun dismissReview(id: Long) {
        review.keyOf(id)?.let { ignored.insert(IgnoredKeyEntity(it, "REVIEW")) }
        review.delete(id)
    }

    suspend fun loadDemo(): Int {
        val added = importSms(DemoData.generate())
        if (budgets.all().isEmpty()) {
            setBudget(BudgetEntity.TOTAL, 75_000_00)
            setBudget(Category.FOOD.name, 8_000_00)
            setBudget(Category.SHOPPING.name, 6_000_00)
            setBudget(Category.GROCERIES.name, 7_000_00)
        }
        return added
    }

    suspend fun removeDemo() = writeLock.withLock { txn.deleteDemo() }

    suspend fun wipeAll() = writeLock.withLock {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { db.clearAllTables() }
        ruleCache = null
        prefs.clearHistory()
        // Don't re-import the whole inbox on next start; the user can rescan explicitly from Settings.
        prefs.setLastSmsSync(System.currentTimeMillis())
    }

    // ---------------------------------------------------------------- budgets

    suspend fun setBudget(key: String, limitPaise: Long?) {
        if (limitPaise == null || limitPaise <= 0) budgets.delete(key) else budgets.upsert(BudgetEntity(key, limitPaise))
    }

    private suspend fun checkBudgets(t: TxnEntity) {
        if (!prefs.current().budgetAlerts) return
        val (from, to) = Months.rangeOf(t.timestamp)
        val month = Months.idOf(t.timestamp)
        val all = budgets.all().associateBy { it.key }
        all[BudgetEntity.TOTAL]?.let { b ->
            val spent = txn.sum(from, to, TxnType.DEBIT.name)
            crossed(spent, t.amountPaise, b.limitPaise)?.let { pct ->
                if (prefs.markAlerted("$month:TOTAL:$pct")) alerts.budget(null, pct, spent, b.limitPaise)
            }
        }
        all[t.category]?.let { b ->
            val spent = txn.sumCategory(from, to, t.category)
            crossed(spent, t.amountPaise, b.limitPaise)?.let { pct ->
                if (prefs.markAlerted("$month:${t.category}:$pct")) alerts.budget(t.categoryEnum, pct, spent, b.limitPaise)
            }
        }
    }

    /** 100 or 80 if this payment pushed spending across that threshold. */
    private fun crossed(spent: Long, just: Long, limit: Long): Int? {
        val before = spent - just
        return when {
            spent >= limit && before < limit -> 100
            spent * 100 >= limit * 80 && before * 100 < limit * 80 -> 80
            else -> null
        }
    }

    companion object {
        // Not "upi": nearly every credit says that, including a friend paying you back.
        private val TRANSFER_WORDS = Regex("(?i)\\b(?:neft|imps|transfer|trf|self)\\b")
        private val NEFT_WORDS = Regex("(?i)\\b(?:neft|rtgs)\\b")
        private val UPI_HINT = Regex("(?i)\\bupi\\b|\\bvpa\\b|@[a-z]")
        /** The reference UPI and IMPS share between both banks. Shorter numbers could be a helpline. */
        private val RRN = Regex("\\d{12}")
        private const val REF_WINDOW = 3 * 24 * 3600_000L
        private val BUSINESS_WORDS = Regex("(?i)\\b(?:ltd|pvt|llp|inc|store|stores|mart|foods?|bank|pay|payments?|enterprises?|traders?|services?|mobile|recharge|restaurant|cafe|hotel|shop|market|super|retail|tech|solutions?|india|cards?)\\b")
        fun smsKey(s: IncomingSms): String {
            val sender = s.sender.uppercase().filter { it.isLetterOrDigit() }.takeLast(6)
            if (s.demo) return hash("demo|${s.timestamp}|${s.body}")
            val time = if (s.sentAt > 0) "s${s.sentAt / 1000}" else "r${s.timestamp / 600_000}"
            return hash("$sender|$time|${s.body.trim()}")
        }
        private fun hash(s: String): String =
            MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
    }
}

/** Side effects the repository triggers; implemented with Android notifications. */
interface Alerts {
    suspend fun newTransaction(t: TxnEntity)
    fun budget(category: Category?, percent: Int, spentPaise: Long, limitPaise: Long)
}

/** Bump when SMS parsing/categorising improves; stored SMS are re-read once on next start. */
const val PARSER_VERSION = 4
