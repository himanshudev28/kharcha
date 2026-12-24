package com.kharcha.app.analytics

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

data class Slice(val label: String, val paise: Long, val count: Int)

data class PaidVia(
    val byApp: List<Slice>,
    val byMethod: List<Slice>,
    val byPayeePlatform: List<Slice>,
    val appKnownShare: Float,
)

data class PayeeStat(val key: String, val label: String, val count: Int, val total: Long, val lastTimestamp: Long)

data class UpiHabits(
    val smallCount: Int,
    val smallTotal: Long,
    val smallAvg: Long,
    val smallShareOfCount: Float,
    /** 7 rows Mon..Sun x 6 columns of 4-hour buckets (0-4, 4-8, ..., 20-24), spend in paise. */
    val heat: List<LongArray>,
    val lateNightCount: Int,
    val lateNightTotal: Long,
    val busiestDay: DayOfWeek?,
    val busiestBucket: Int?,
    val frequentPayees: List<PayeeStat>,
)

data class BalancePoint(val day: LocalDate, val balancePaise: Long)

data class BalanceSeries(val account: String, val points: List<BalancePoint>, val latest: Long, val change: Long)

data class MonthFlow(val month: YearMonth, val income: Long, val spend: Long) {
    val net: Long get() = income - spend
}

data class MoneyFlow(
    val balances: List<BalanceSeries>,
    val monthly: List<MonthFlow>,
    val cashCount: Int,
    val cashTotal: Long,
    val refundsTotal: Long,
    val incomeSources: List<Slice>,
)

data class PersonBalance(
    val key: String,
    val label: String,
    val sent: Long,
    val received: Long,
    val count: Int,
    val lastTimestamp: Long,
) {
    val net: Long get() = received - sent
}

enum class Cadence { WEEKLY, MONTHLY, QUARTERLY, YEARLY }

data class Recurring(
    val key: String,
    val label: String,
    val category: String,
    val typicalPaise: Long,
    val cadence: Cadence,
    val lastDate: LocalDate,
    val nextDue: LocalDate,
    val occurrences: Int,
)

data class Commitments(val items: List<Recurring>, val monthlyTotal: Long, val upcoming: List<Recurring>)
