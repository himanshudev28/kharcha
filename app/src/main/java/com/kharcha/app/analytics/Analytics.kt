package com.kharcha.app.analytics

import com.kharcha.app.data.TxnEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.TxnType
import com.kharcha.app.parse.UpiId
import com.kharcha.app.util.Months
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/** Pure, on-device analytics over plain transaction lists. Single pass, safe for ~20k rows. */
object Analytics {

    private class Acc(var paise: Long = 0, var count: Int = 0)

    private fun MutableMap<String, Acc>.add(key: String, paise: Long) {
        val a = getOrPut(key) { Acc() }
        a.paise += paise
        a.count++
    }

    private fun Map<String, Acc>.toSlices(limit: Int = Int.MAX_VALUE): List<Slice> =
        entries.map { Slice(it.key, it.value.paise, it.value.count) }
            .sortedWith(compareByDescending<Slice> { it.paise }.thenBy { it.label })
            .take(limit)

    private fun zoned(ts: Long) = Instant.ofEpochMilli(ts).atZone(Months.zone)

    // ---------------------------------------------------------------- 1. Paid via

    fun paidVia(txns: List<TxnEntity>): PaidVia {
        val byApp = HashMap<String, Acc>()
        val byMethod = HashMap<String, Acc>()
        val byPlatform = HashMap<String, Acc>()
        var upiTotal = 0L
        var upiKnown = 0L
        val vpaCache = HashMap<String?, UpiId.Info?>()
        for (t in txns) {
            if (!t.counted || t.type != TxnType.DEBIT) continue
            val isUpi = t.channel == Channel.UPI
            val app = t.sourceApp?.takeIf { it.isNotBlank() }
            byApp.add(app ?: if (isUpi) "UPI · app not known" else t.channel.label, t.amountPaise)
            byMethod.add(t.channel.label, t.amountPaise)
            if (isUpi) {
                upiTotal += t.amountPaise
                if (app != null) upiKnown += t.amountPaise
                val info = vpaCache.getOrPut(t.vpa) { UpiId.parse(t.vpa) }
                if (info != null) {
                    val label = when (info.kind) {
                        UpiId.Kind.SHOP_QR -> "${info.platform.label} QR shops"
                        UpiId.Kind.PERSON -> "People"
                        UpiId.Kind.BUSINESS -> "Businesses"
                        UpiId.Kind.UNKNOWN -> "Other UPI IDs"
                    }
                    byPlatform.add(label, t.amountPaise)
                }
            }
        }
        return PaidVia(
            byApp.toSlices(), byMethod.toSlices(), byPlatform.toSlices(),
            if (upiTotal > 0) upiKnown.toFloat() / upiTotal else 0f,
        )
    }

    // ---------------------------------------------------------------- 2. UPI habits

    private class PayeeAcc(var label: String?, var fallback: String?) {
        var count = 0
        var total = 0L
        var last = Long.MIN_VALUE
    }

    fun upiHabits(txns: List<TxnEntity>, smallLimitPaise: Long = 200_00): UpiHabits {
        val heat = List(7) { LongArray(6) }
        var upiCount = 0
        var smallCount = 0
        var smallTotal = 0L
        var lateCount = 0
        var lateTotal = 0L
        val payees = HashMap<String, PayeeAcc>()
        val vpaCache = HashMap<String?, UpiId.Info?>()
        for (t in txns) {
            if (!t.counted || t.type != TxnType.DEBIT) continue
            if (t.channel == Channel.UPI) {
                upiCount++
                val z = zoned(t.timestamp)
                val hour = z.hour
                heat[z.dayOfWeek.value - 1][hour / 4] += t.amountPaise
                if (t.amountPaise <= smallLimitPaise) {
                    smallCount++
                    smallTotal += t.amountPaise
                }
                if (hour >= 22 || hour < 5) {
                    lateCount++
                    lateTotal += t.amountPaise
                }
            }
            val key = t.merchantKey?.takeIf { it.isNotBlank() } ?: t.vpa?.takeIf { it.isNotBlank() }
                ?: t.merchant?.takeIf { it.isNotBlank() } ?: continue
            val p = payees.getOrPut(key) { PayeeAcc(null, null) }
            p.count++
            p.total += t.amountPaise
            if (t.timestamp >= p.last) {
                p.last = t.timestamp
                p.label = t.merchant?.takeIf { it.isNotBlank() }
                p.fallback = vpaCache.getOrPut(t.vpa) { UpiId.parse(t.vpa) }?.label
            }
        }
        val dayTotals = heat.map { it.sum() }
        val bucketTotals = LongArray(6) { b -> heat.sumOf { it[b] } }
        val busiestDay = dayTotals.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }
            ?.let { java.time.DayOfWeek.of(it.index + 1) }
        val busiestBucket = bucketTotals.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }?.index
        val top = payees.entries
            .map { (k, p) -> PayeeStat(k, p.label ?: p.fallback ?: "Unknown", p.count, p.total, p.last) }
            .sortedWith(compareByDescending<PayeeStat> { it.count }.thenByDescending { it.total }.thenBy { it.key })
            .take(8)
        return UpiHabits(
            smallCount = smallCount,
            smallTotal = smallTotal,
            smallAvg = if (smallCount > 0) smallTotal / smallCount else 0L,
            smallShareOfCount = if (upiCount > 0) smallCount.toFloat() / upiCount else 0f,
            heat = heat,
            lateNightCount = lateCount,
            lateNightTotal = lateTotal,
            busiestDay = busiestDay,
            busiestBucket = busiestBucket,
            frequentPayees = top,
        )
    }

    // ---------------------------------------------------------------- 3. Money flow

    fun moneyFlow(txns: List<TxnEntity>, months: Int, now: Long): MoneyFlow {
        // Balances: a fact, so counted or not. Latest row per account per day.
        val perAccount = HashMap<String, HashMap<LocalDate, TxnEntity>>()
        for (t in txns) {
            if (t.balancePaise == null) continue
            if (t.channel == Channel.CREDIT_CARD) continue
            val acct = t.accountLabel ?: continue
            val day = Months.date(t.timestamp)
            val m = perAccount.getOrPut(acct) { HashMap() }
            val cur = m[day]
            if (cur == null || t.timestamp >= cur.timestamp) m[day] = t
        }
        val balances = perAccount.entries.mapNotNull { (acct, days) ->
            if (days.size < 2) return@mapNotNull null
            val pts = days.entries.sortedBy { it.key }.map { BalancePoint(it.key, it.value.balancePaise!!) }
            BalanceSeries(acct, pts, pts.last().balancePaise, pts.last().balancePaise - pts.first().balancePaise)
        }.sortedWith(compareByDescending<BalanceSeries> { it.latest }.thenBy { it.account })

        val n = months.coerceAtLeast(1)
        val end = Months.of(now)
        val start = end.minusMonths((n - 1).toLong())
        val income = HashMap<YearMonth, Long>()
        val spend = HashMap<YearMonth, Long>()
        var cashCount = 0
        var cashTotal = 0L
        var refunds = 0L
        val sources = HashMap<String, Acc>()
        for (t in txns) {
            if (!t.counted) continue
            val ym = Months.of(t.timestamp)
            val inRange = ym >= start && ym <= end
            if (t.type == TxnType.DEBIT) {
                if (inRange) spend.merge(ym, t.amountPaise, Long::plus)
                if (t.channel == Channel.ATM) {
                    cashCount++
                    cashTotal += t.amountPaise
                }
            } else {
                if (inRange) income.merge(ym, t.amountPaise, Long::plus)
                val cat = t.categoryEnum
                if (cat == Category.REFUND) refunds += t.amountPaise
                val label = when (cat) {
                    Category.SALARY, Category.REFUND -> cat.label
                    else -> t.merchant?.takeIf { it.isNotBlank() } ?: cat.label
                }
                sources.add(label, t.amountPaise)
            }
        }
        val monthly = (0 until n).map { i ->
            val ym = start.plusMonths(i.toLong())
            MonthFlow(ym, income[ym] ?: 0L, spend[ym] ?: 0L)
        }
        return MoneyFlow(balances, monthly, cashCount, cashTotal, refunds, sources.toSlices(6))
    }

    // ---------------------------------------------------------------- 4. People ledger

    private class PersonAcc {
        var label: String? = null
        var fallback: String? = null
        var sent = 0L
        var received = 0L
        var count = 0
        var last = Long.MIN_VALUE
    }

    fun peopleLedger(txns: List<TxnEntity>): List<PersonBalance> {
        val map = HashMap<String, PersonAcc>()
        val vpaCache = HashMap<String?, UpiId.Info?>()
        for (t in txns) {
            if (!t.counted) continue
            val kind = vpaCache.getOrPut(t.vpa) { UpiId.parse(t.vpa) }?.kind
            val isPerson = if (t.type == TxnType.DEBIT) {
                t.categoryEnum == Category.PEOPLE
            } else {
                kind == UpiId.Kind.PERSON || t.categoryEnum == Category.PEOPLE
            }
            if (!isPerson) continue
            val key = t.merchantKey?.takeIf { it.isNotBlank() } ?: t.vpa?.takeIf { it.isNotBlank() }
                ?: t.merchant?.takeIf { it.isNotBlank() } ?: continue
            val p = map.getOrPut(key) { PersonAcc() }
            if (t.type == TxnType.DEBIT) p.sent += t.amountPaise else p.received += t.amountPaise
            p.count++
            if (t.timestamp >= p.last) {
                p.last = t.timestamp
                p.label = t.merchant?.takeIf { it.isNotBlank() }
                p.fallback = vpaCache.getOrPut(t.vpa) { UpiId.parse(t.vpa) }?.label
            }
        }
        return map.entries
            .map { (k, p) -> PersonBalance(k, p.label ?: p.fallback ?: "Unknown", p.sent, p.received, p.count, p.last) }
            .sortedWith(compareByDescending<PersonBalance> { it.sent + it.received }.thenBy { it.key })
    }

    // ---------------------------------------------------------------- 5. Commitments

    private val preferred = setOf(
        Category.BILLS, Category.MOBILE, Category.ENTERTAINMENT, Category.RENT, Category.EMI,
        Category.INSURANCE, Category.INVESTMENT, Category.EDUCATION,
    )

    private fun cadenceOf(gap: Long): Pair<Cadence, LongRange>? = when (gap) {
        in 6L..8L -> Cadence.WEEKLY to 6L..8L
        in 26L..35L -> Cadence.MONTHLY to 26L..35L
        in 85L..95L -> Cadence.QUARTERLY to 85L..95L
        in 350L..380L -> Cadence.YEARLY to 350L..380L
        else -> null
    }

    private fun median(v: List<Long>): Long {
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    fun commitments(txns: List<TxnEntity>, now: Long): Commitments {
        val today = Months.date(now)
        val groups = HashMap<String, MutableList<TxnEntity>>()
        for (t in txns) {
            if (!t.counted || t.type != TxnType.DEBIT) continue
            val key = t.merchantKey?.takeIf { it.isNotBlank() } ?: continue
            groups.getOrPut(key) { ArrayList() }.add(t)
        }
        val items = ArrayList<Recurring>()
        for ((key, list) in groups) {
            if (list.size < 3) continue
            val med = median(list.map { it.amountPaise })
            val lo = med * 85 / 100
            val hi = med * 115 / 100
            val inBand = list.filter { it.amountPaise in lo..hi }.sortedBy { it.timestamp }
            if (inBand.size < 3) continue
            val latest = inBand.last()
            val cat = latest.categoryEnum
            if (cat == Category.PEOPLE && med < 100_00) continue
            // Only bill-like categories may vary within +-15%; anything else (food, rides, friends,
            // shopping...) must repeat an almost identical amount (+-2%), like a gym fee or a SIP.
            if (cat !in preferred) {
                val lo2 = med * 98 / 100
                val hi2 = med * 102 / 100
                if (inBand.any { it.amountPaise !in lo2..hi2 }) continue
            }
            val dates = inBand.map { Months.date(it.timestamp) }
            val gaps = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }
            val medGap = median(gaps)
            val (cadence, range) = cadenceOf(medGap) ?: continue
            if (gaps.count { it in range } * 100 < gaps.size * 70) continue
            val last = dates.last()
            val next = last.plusDays(medGap)
            if (next.plusDays(2 * medGap).isBefore(today)) continue
            val label = latest.merchant?.takeIf { it.isNotBlank() } ?: UpiId.parse(latest.vpa)?.label ?: "Unknown"
            items += Recurring(key, label, cat.name, median(inBand.map { it.amountPaise }), cadence, last, next, inBand.size)
        }
        fun monthly(r: Recurring): Long = when (r.cadence) {
            Cadence.WEEKLY -> r.typicalPaise * 52 / 12
            Cadence.MONTHLY -> r.typicalPaise
            Cadence.QUARTERLY -> r.typicalPaise / 3
            Cadence.YEARLY -> r.typicalPaise / 12
        }
        val sorted = items.sortedWith(
            compareByDescending<Recurring> { monthly(it) }.thenBy { it.key },
        )
        val horizon = today.plusDays(30)
        val upcoming = sorted.filter { !it.nextDue.isBefore(today) && !it.nextDue.isAfter(horizon) }
            .sortedBy { it.nextDue }
        return Commitments(sorted, sorted.sumOf { monthly(it) }, upcoming)
    }

    // ---------------------------------------------------------------- 6. Safe to spend

    fun safeToSpendPerDay(monthBudgetPaise: Long?, spentThisMonth: Long, upcomingThisMonth: Long, today: LocalDate): Long? {
        if (monthBudgetPaise == null) return null
        val daysLeft = (today.lengthOfMonth() - today.dayOfMonth + 1).coerceAtLeast(1)
        return maxOf(0L, monthBudgetPaise - spentThisMonth - upcomingThisMonth) / daysLeft
    }
}
