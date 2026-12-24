package com.kharcha.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object Months {
    val zone: ZoneId get() = ZoneId.systemDefault()

    fun startOf(ym: YearMonth): Long = ym.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    fun endOf(ym: YearMonth): Long = startOf(ym.plusMonths(1))
    fun rangeOf(ym: YearMonth): Pair<Long, Long> = startOf(ym) to endOf(ym)
    fun rangeOf(ts: Long): Pair<Long, Long> = rangeOf(of(ts))
    fun of(ts: Long): YearMonth = YearMonth.from(Instant.ofEpochMilli(ts).atZone(zone))
    fun idOf(ts: Long): String = of(ts).toString()
    fun date(ts: Long): LocalDate = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()

    fun label(ym: YearMonth): String = ym.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.year
    fun short(ym: YearMonth): String = ym.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

    private val dayFmt = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH)
    private val timeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
    private val fullFmt = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)

    fun dayHeader(d: LocalDate): String {
        val today = LocalDate.now(zone)
        return when (d) {
            today -> "Today, " + d.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
            today.minusDays(1) -> "Yesterday, " + d.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH))
            else -> d.format(dayFmt)
        }
    }

    fun time(ts: Long): String = Instant.ofEpochMilli(ts).atZone(zone).format(timeFmt).lowercase()
    fun full(ts: Long): String = Instant.ofEpochMilli(ts).atZone(zone).format(fullFmt).replace("AM", "am").replace("PM", "pm")
}
