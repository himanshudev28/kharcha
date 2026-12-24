package com.kharcha.app.analytics

import com.kharcha.app.data.TxnEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.Source
import com.kharcha.app.domain.TxnType
import com.kharcha.app.util.Months
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime

class AnalyticsTest {

    private fun ts(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, Months.zone).toInstant().toEpochMilli()

    private fun txn(
        amount: Long = 100_00,
        type: TxnType = TxnType.DEBIT,
        category: Category = Category.OTHER,
        merchant: String? = null,
        key: String? = null,
        vpa: String? = null,
        channel: Channel = Channel.UPI,
        bank: String? = "HDFC",
        last4: String? = "1234",
        balance: Long? = null,
        at: Long = ts(2026, 3, 10),
        app: String? = null,
        excluded: Boolean = false,
    ) = TxnEntity(
        amountPaise = amount, type = type, category = category.name, merchant = merchant, merchantKey = key,
        vpa = vpa, bank = bank, last4 = last4, channel = channel, balancePaise = balance, refNo = null,
        timestamp = at, source = Source.SMS, sourceApp = app, excluded = excluded,
    )

    @Test fun emptyInputs() {
        val p = Analytics.paidVia(emptyList())
        assertTrue(p.byApp.isEmpty()); assertEquals(0f, p.appKnownShare, 0f)
        val h = Analytics.upiHabits(emptyList())
        assertEquals(7, h.heat.size); assertEquals(0, h.smallCount); assertNull(h.busiestDay); assertNull(h.busiestBucket)
        val f = Analytics.moneyFlow(emptyList(), 3, ts(2026, 3, 10))
        assertEquals(3, f.monthly.size); assertTrue(f.balances.isEmpty())
        assertTrue(Analytics.peopleLedger(emptyList()).isEmpty())
        assertTrue(Analytics.commitments(emptyList(), ts(2026, 3, 10)).items.isEmpty())
    }

    @Test fun paidViaGroupsAndShare() {
        val list = listOf(
            txn(amount = 300_00, app = "Google Pay", vpa = "rahul.sharma@okhdfcbank"),
            txn(amount = 100_00, vpa = "paytmqr1x2y3z@paytm"),
            txn(amount = 500_00, channel = Channel.CARD),
            txn(amount = 999_00, excluded = true),
            txn(amount = 700_00, category = Category.TRANSFER),
            txn(amount = 50_00, type = TxnType.CREDIT),
        )
        val p = Analytics.paidVia(list)
        assertEquals(listOf("Debit card", "Google Pay", "UPI · app not known"), p.byApp.map { it.label })
        assertEquals(900_00L, p.byApp.sumOf { it.paise })
        assertEquals(0.75f, p.appKnownShare, 0.001f)
        assertEquals(2, p.byMethod.size)
        assertEquals("UPI", p.byMethod[1].label.let { if (it == "UPI") it else p.byMethod[0].label })
        assertEquals(2, p.byPayeePlatform.size)
        assertTrue(p.byPayeePlatform.any { it.label == "People" })
        assertTrue(p.byPayeePlatform.any { it.label.endsWith("QR shops") })
        assertEquals(p.byApp.sortedByDescending { it.paise }, p.byApp)
    }

    @Test fun upiHabitsSmallAndLateNight() {
        // 2026-03-09 is a Monday.
        val list = listOf(
            txn(amount = 50_00, at = ts(2026, 3, 9, 4, 59)),   // late night, bucket 1 (4-8)
            txn(amount = 60_00, at = ts(2026, 3, 9, 5, 0)),    // not late night
            txn(amount = 70_00, at = ts(2026, 3, 9, 22, 0)),   // late night, bucket 5
            txn(amount = 21_00_00, at = ts(2026, 3, 9, 21, 59)),
            txn(amount = 200_00, at = ts(2026, 3, 15, 0, 0)),  // Sunday bucket 0, late night, small (== limit)
            txn(amount = 10_00, channel = Channel.CARD),       // not UPI
            txn(amount = 10_00, excluded = true),
        )
        val h = Analytics.upiHabits(list)
        assertEquals(4, h.smallCount)
        assertEquals(380_00L, h.smallTotal)
        assertEquals(95_00L, h.smallAvg)
        assertEquals(0.8f, h.smallShareOfCount, 0.001f)
        assertEquals(3, h.lateNightCount)
        assertEquals(320_00L, h.lateNightTotal)
        assertEquals(110_00L, h.heat[0][1])      // Monday row first
        assertEquals(200_00L, h.heat[6][0])       // Sunday last
        assertEquals(70_00L + 21_00_00L, h.heat[0][5])
        assertEquals(DayOfWeek.MONDAY, h.busiestDay)
        assertEquals(5, h.busiestBucket)
    }

    @Test fun frequentPayees() {
        val list = (1..4).map { txn(amount = 40_00, key = "chaiwala", merchant = "Chai Wala", at = ts(2026, 3, it)) } +
            txn(amount = 900_00, key = "bigshop", merchant = "Big Shop") +
            txn(amount = 10_00, key = null, vpa = "x@ybl", merchant = null)
        val h = Analytics.upiHabits(list)
        assertEquals("chaiwala", h.frequentPayees[0].key)
        assertEquals(4, h.frequentPayees[0].count)
        assertEquals("Chai Wala", h.frequentPayees[0].label)
        assertEquals(ts(2026, 3, 4), h.frequentPayees[0].lastTimestamp)
        assertEquals(3, h.frequentPayees.size)
        assertEquals("bigshop", h.frequentPayees[1].key)
    }

    @Test fun moneyFlowBalancesLastPerDay() {
        val list = listOf(
            txn(balance = 5000_00, at = ts(2026, 3, 1, 9)),
            txn(balance = 4000_00, at = ts(2026, 3, 1, 18)),   // later same day wins
            txn(balance = 3000_00, at = ts(2026, 3, 5), excluded = true), // excluded still a fact
            txn(balance = 100_00, at = ts(2026, 3, 2), last4 = "9999"),  // single point account dropped
            txn(balance = 70_000_00, at = ts(2026, 3, 2), channel = Channel.CREDIT_CARD, last4 = "5555"),
            txn(balance = 70_000_00, at = ts(2026, 3, 3), channel = Channel.CREDIT_CARD, last4 = "5555"),
            txn(balance = 1_00, at = ts(2026, 3, 6), last4 = null, bank = null),
        )
        val f = Analytics.moneyFlow(list, 2, ts(2026, 3, 10))
        assertEquals(1, f.balances.size)
        val s = f.balances[0]
        assertEquals("HDFC ••1234", s.account)
        assertEquals(listOf(4000_00L, 3000_00L), s.points.map { it.balancePaise })
        assertEquals(LocalDate.of(2026, 3, 1), s.points[0].day)
        assertEquals(3000_00L, s.latest)
        assertEquals(-1000_00L, s.change)
    }

    @Test fun moneyFlowMonthlyZeroFillAndIncome() {
        val now = ts(2026, 3, 10)
        val list = listOf(
            txn(amount = 100_00, at = ts(2026, 3, 2)),
            txn(amount = 50_00, at = ts(2026, 1, 20)),
            txn(amount = 90_000_00, type = TxnType.CREDIT, category = Category.SALARY, at = ts(2026, 3, 1)),
            txn(amount = 250_00, type = TxnType.CREDIT, category = Category.REFUND, at = ts(2026, 3, 3), merchant = "Amazon"),
            txn(amount = 5_00, type = TxnType.CREDIT, category = Category.INCOME, at = ts(2026, 3, 4), merchant = "Interest"),
            txn(amount = 2000_00, category = Category.CASH, channel = Channel.ATM, at = ts(2026, 3, 5)),
            txn(amount = 1000_00, type = TxnType.CREDIT, category = Category.TRANSFER, at = ts(2026, 3, 6)),
            txn(amount = 7_00, type = TxnType.CREDIT, excluded = true, at = ts(2026, 3, 6)),
            txn(amount = 1_00, at = ts(2025, 6, 1)), // outside range
        )
        val f = Analytics.moneyFlow(list, 3, now)
        assertEquals(listOf(YearMonth.of(2026, 1), YearMonth.of(2026, 2), YearMonth.of(2026, 3)), f.monthly.map { it.month })
        assertEquals(0L, f.monthly[1].income); assertEquals(0L, f.monthly[1].spend)
        assertEquals(50_00L, f.monthly[0].spend)
        assertEquals(2100_00L, f.monthly[2].spend)
        assertEquals(90_255_00L, f.monthly[2].income)
        assertEquals(90_255_00L - 2100_00L, f.monthly[2].net)
        assertEquals(1, f.cashCount); assertEquals(2000_00L, f.cashTotal)
        assertEquals(250_00L, f.refundsTotal)
        assertEquals("Salary", f.incomeSources[0].label)
        assertEquals(3, f.incomeSources.size)
    }

    @Test fun peopleLedger() {
        val list = listOf(
            txn(amount = 500_00, category = Category.PEOPLE, key = "rahul", merchant = "Rahul Sharma", at = ts(2026, 3, 1)),
            txn(amount = 200_00, type = TxnType.CREDIT, category = Category.INCOME, key = "rahul", merchant = "Rahul Sharma", vpa = "rahul.sharma@okaxis", at = ts(2026, 3, 2)),
            txn(amount = 100_00, category = Category.PEOPLE, key = "amit", merchant = "Amit", at = ts(2026, 3, 3)),
            txn(amount = 999_00, category = Category.PEOPLE, key = "gone", excluded = true),
            txn(amount = 999_00, category = Category.TRANSFER, key = "xfer"),
            txn(amount = 999_00, category = Category.FOOD, key = "zomato"),
            txn(amount = 999_00, type = TxnType.CREDIT, category = Category.SALARY, key = "acme", merchant = "Acme", vpa = "acme@icici"),
        )
        val l = Analytics.peopleLedger(list)
        assertEquals(listOf("rahul", "amit"), l.map { it.key })
        assertEquals(500_00L, l[0].sent); assertEquals(200_00L, l[0].received)
        assertEquals(-300_00L, l[0].net); assertEquals(2, l[0].count)
        assertEquals(ts(2026, 3, 2), l[0].lastTimestamp)
        assertEquals("Rahul Sharma", l[0].label)
    }

    private fun monthly(key: String, amt: Long, months: List<Pair<Int, Int>>, cat: Category = Category.ENTERTAINMENT) =
        months.map { (y, m) -> txn(amount = amt, category = cat, key = key, merchant = key.uppercase(), at = ts(y, m, 5)) }

    @Test fun recurringMonthlyDetected() {
        val now = ts(2026, 3, 20)
        val list = monthly("netflix", 649_00, listOf(2025 to 12, 2026 to 1, 2026 to 2, 2026 to 3)) +
            monthly("stopped", 199_00, listOf(2025 to 1, 2025 to 2, 2025 to 3)) +
            listOf(txn(amount = 5_00, key = "noise", category = Category.PEOPLE, at = ts(2026, 3, 1)))
        val c = Analytics.commitments(list, now)
        assertEquals(listOf("netflix"), c.items.map { it.key })
        val r = c.items[0]
        assertEquals(Cadence.MONTHLY, r.cadence)
        assertEquals(4, r.occurrences)
        assertEquals(649_00L, r.typicalPaise)
        assertEquals(LocalDate.of(2026, 3, 5), r.lastDate)
        assertTrue(r.nextDue.isAfter(r.lastDate))
        assertEquals(649_00L, c.monthlyTotal)
        // next due ~ Apr 5/Apr 4, 16 days after "now" -> upcoming
        assertEquals(1, c.upcoming.size)
    }

    @Test fun recurringRejectsIrregularAndVaryingAmounts() {
        val now = ts(2026, 3, 20)
        val varying = listOf(1, 2, 3, 4).map { txn(amount = it * 500_00L, key = "v", category = Category.BILLS, at = ts(2026, it, 5)) }
        val irregular = listOf(1, 3, 20, 22).map { txn(amount = 100_00, key = "irr", category = Category.BILLS, at = ts(2026, 1, it)) }
        val twice = monthly("two", 100_00, listOf(2026 to 1, 2026 to 2))
        assertTrue(Analytics.commitments(varying + irregular + twice, now).items.isEmpty())
    }

    @Test fun recurringWeeklyAndExcluded() {
        val now = ts(2026, 3, 20)
        val weekly = (0..3).map { txn(amount = 300_00, key = "milk", category = Category.GROCERIES, at = ts(2026, 3, 2 + it * 7)) }
        val ex = (0..3).map { txn(amount = 300_00, key = "ex", at = ts(2026, 3, 2 + it * 7), excluded = true) }
        val c = Analytics.commitments(weekly + ex, now)
        assertEquals(1, c.items.size)
        assertEquals(Cadence.WEEKLY, c.items[0].cadence)
        assertEquals(300_00L * 52 / 12, c.monthlyTotal)
        assertFalse(c.upcoming.isEmpty())
    }

    @Test fun recurringFalsePositivesAvoided() {
        val now = ts(2026, 3, 20)
        val chaiAmts = listOf(20_00L, 30_00L, 25_00L, 22_00L)
        val chai = chaiAmts.mapIndexed { i, a -> txn(amount = a, key = "chai", category = Category.FOOD, at = ts(2026, 3, 2 + i * 7)) }
        val swiggy = listOf(300_00L, 450_00L, 295_00L, 380_00L).mapIndexed { i, a ->
            txn(amount = a, key = "swiggy", category = Category.FOOD, at = ts(2026, 3, 1 + i * 7))
        } + listOf(300_00L, 310_00L, 295_00L, 320_00L).mapIndexed { i, a ->
            txn(amount = a, key = "swiggy2", category = Category.FOOD, at = ts(if (i == 0) 2025 else 2026, if (i == 0) 12 else i, 5))
        }
        val netflix = monthly("netflix", 649_00, listOf(2025 to 12, 2026 to 1, 2026 to 2, 2026 to 3), Category.ENTERTAINMENT)
        val gym = monthly("gym", 1999_00, listOf(2025 to 12, 2026 to 1, 2026 to 2, 2026 to 3), Category.HEALTH)
        val c = Analytics.commitments(chai + swiggy + netflix + gym, now)
        assertEquals(setOf("netflix", "gym"), c.items.map { it.key }.toSet())
    }

    @Test fun safeToSpend() {
        val d = LocalDate.of(2026, 3, 21) // 11 days left incl. today
        assertNull(Analytics.safeToSpendPerDay(null, 0, 0, d))
        assertEquals(1000_00L, Analytics.safeToSpendPerDay(20_000_00, 5_000_00, 4_000_00, d))
        assertEquals(0L, Analytics.safeToSpendPerDay(1_000_00, 5_000_00, 0, d))
        assertEquals(100_00L, Analytics.safeToSpendPerDay(3_100_00, 0, 0, LocalDate.of(2026, 3, 1)))
        assertNotNull(Analytics.safeToSpendPerDay(0, 0, 0, d))
    }
}
