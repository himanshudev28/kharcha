package com.kharcha.app.ui.insights

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kharcha.app.AppContainer
import com.kharcha.app.analytics.Analytics
import com.kharcha.app.analytics.Commitments
import com.kharcha.app.analytics.MoneyFlow
import com.kharcha.app.analytics.PaidVia
import com.kharcha.app.analytics.PersonBalance
import com.kharcha.app.analytics.UpiHabits
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Money
import com.kharcha.app.domain.TxnType
import com.kharcha.app.util.Months
import com.kharcha.app.util.settle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

enum class InsightsTab(val label: String) { OVERVIEW("Overview"), PAID_VIA("Paid via"), HABITS("Habits"), MONEY_FLOW("Money flow"), PEOPLE("People & bills") }

enum class Period(val label: String, val months: Int) {
    ONE("This month", 1), THREE("3 months", 3), SIX("6 months", 6), TWELVE("12 months", 12)
}

@Immutable data class MonthBar(val ym: YearMonth, val out: Long, val inn: Long)
@Immutable data class Change(val category: Category, val now: Long, val before: Long)
@Immutable data class TopMerchant(val name: String, val total: Long, val count: Int, val category: Category)

@Immutable
data class OverviewState(
    val anchor: YearMonth,
    val months: List<MonthBar>,
    val avgOut: Long,
    val avgSaved: Long,
    val savingsRate: Int?,
    val changes: List<Change>,
    val merchants: List<TopMerchant>,
    val weekday: List<Long>,
    val peakWeekday: Int,
    val hasData: Boolean,
)

@Immutable
data class InsightsState(
    val overview: OverviewState,
    val period: Period,
    val paidVia: PaidVia,
    val habits: UpiHabits,
    val heatDescription: String,
    val flow: MoneyFlow,
    val people: List<PersonBalance>,
    val commitments: Commitments,
    val today: LocalDate,
) {
    val hasData: Boolean get() = overview.hasData
}

@OptIn(ExperimentalCoroutinesApi::class)
class InsightsViewModel(private val c: AppContainer) : ViewModel() {
    private val selectedPeriod = MutableStateFlow<Period?>(null)

    fun setPeriod(p: Period) { selectedPeriod.value = p }

    /** Emits the current month now and again whenever it changes (checked every few minutes). */
    private val currentMonth = kotlinx.coroutines.flow.flow {
        while (true) { emit(YearMonth.now(Months.zone)); kotlinx.coroutines.delay(10 * 60_000L) }
    }.distinctUntilChanged()

    // Window follows the real current month (and re-derives on selection change); rows exclude the SMS body.
    @OptIn(FlowPreview::class)
    private val raw = combine(currentMonth, c.selectedMonth) { now, _ -> now }
        .distinctUntilChanged()
        .flatMapLatest { now -> c.db.txn().observeRangeLite(Months.startOf(now.minusMonths(12)), Months.endOf(now)) }
        .settle()

    val state: StateFlow<InsightsState?> = combine(raw, c.selectedMonth, selectedPeriod) { all, sel, period ->
        compute(all, sel, period)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun compute(all: List<TxnEntity>, selected: YearMonth, picked: Period?): InsightsState {
        val nowMs = System.currentTimeMillis()
        val current = YearMonth.now(Months.zone)
        val anchor = if (selected > current || selected < current.minusMonths(12)) current else selected
        val overview = overview(anchor, all.filter { Months.of(it.timestamp) in anchor.minusMonths(5)..anchor })

        val thisMonthDebits = all.count { it.counted && it.type == TxnType.DEBIT && Months.of(it.timestamp) == current }
        val period = picked ?: if (thisMonthDebits < 5) Period.THREE else Period.ONE
        val from = Months.startOf(current.minusMonths((period.months - 1).toLong()))
        val inPeriod = all.filter { it.timestamp >= from }

        val habits = Analytics.upiHabits(inPeriod)
        return InsightsState(
            overview = overview,
            period = period,
            paidVia = Analytics.paidVia(inPeriod),
            habits = habits,
            heatDescription = heatDescription(habits),
            flow = Analytics.moneyFlow(all, 12, nowMs),
            people = Analytics.peopleLedger(inPeriod),
            commitments = Analytics.commitments(all, nowMs),
            today = Months.date(nowMs),
        )
    }

    private fun heatDescription(h: UpiHabits): String {
        val day = h.busiestDay ?: return "Spending by weekday and time of day. No UPI payments in this period."
        val bucket = h.busiestBucket?.let { bucketName(it) } ?: ""
        val peak = h.heat.getOrNull(day.value - 1)?.sum() ?: 0L
        return "Spending by weekday and time of day. Busiest: ${dayName(day)} $bucket, ${dayName(day)}s total ${Money.format(peak)}."
    }

    private fun overview(anchor: YearMonth, all: List<TxnEntity>): OverviewState {
        val counted = all.filter { it.counted }
        val byMonth = counted.groupBy { Months.of(it.timestamp) }
        val months = (5 downTo 0).map { anchor.minusMonths(it.toLong()) }.map { ym ->
            val l = byMonth[ym].orEmpty()
            MonthBar(ym, l.filter { it.type == TxnType.DEBIT }.sumOf { it.amountPaise }, l.filter { it.type == TxnType.CREDIT }.sumOf { it.amountPaise })
        }
        val full = (if (anchor == YearMonth.now(Months.zone)) months.dropLast(1) else months).filter { it.out > 0 || it.inn > 0 }.ifEmpty { months.filter { it.out > 0 || it.inn > 0 } }
        val avgOut = if (full.isEmpty()) 0 else full.sumOf { it.out } / full.size
        val avgIn = if (full.isEmpty()) 0 else full.sumOf { it.inn } / full.size
        val rate = if (avgIn > 0) (((avgIn - avgOut) * 100) / avgIn).toInt() else null

        fun catTotals(ym: YearMonth) = byMonth[ym].orEmpty().filter { it.type == TxnType.DEBIT }.groupBy { it.categoryEnum }.mapValues { e -> e.value.sumOf { it.amountPaise } }
        val now = catTotals(anchor)
        val before = catTotals(anchor.minusMonths(1))
        val changes = (now.keys + before.keys).map { Change(it, now[it] ?: 0, before[it] ?: 0) }
            .filter { abs(it.now - it.before) >= 50_000 }
            .sortedByDescending { abs(it.now - it.before) }.take(4)

        val anchorDebits = byMonth[anchor].orEmpty().filter { it.type == TxnType.DEBIT && it.merchant != null }
        val merchants = anchorDebits.groupBy { it.merchantKey ?: it.merchant!! }.map { (_, l) ->
            TopMerchant(l.first().merchant!!, l.sumOf { it.amountPaise }, l.size, l.first().categoryEnum)
        }.sortedByDescending { it.total }.take(5)

        val wk = LongArray(7)
        val wkDays = IntArray(7)
        val anchorList = byMonth[anchor].orEmpty().filter { it.type == TxnType.DEBIT && it.categoryEnum != Category.RENT && it.categoryEnum != Category.EMI }
        anchorList.forEach { wk[Months.date(it.timestamp).dayOfWeek.value - 1] += it.amountPaise }
        val days = if (anchor == YearMonth.now(Months.zone)) LocalDate.now(Months.zone).dayOfMonth else anchor.lengthOfMonth()
        for (d in 1..days) wkDays[anchor.atDay(d).dayOfWeek.value - 1]++
        val weekday = (0 until 7).map { if (wkDays[it] > 0) wk[it] / wkDays[it] else 0L }
        val peak = weekday.indices.maxByOrNull { weekday[it] } ?: 0
        return OverviewState(anchor, months, avgOut, avgIn - avgOut, rate, changes, merchants, weekday, peak, counted.isNotEmpty())
    }
}

fun dayName(d: DayOfWeek): String = d.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)

fun bucketName(b: Int): String = when (b) {
    0 -> "late nights"; 1 -> "early mornings"; 2 -> "mornings"; 3 -> "afternoons"; 4 -> "evenings"; else -> "nights"
}
