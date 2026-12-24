package com.kharcha.app.ui.insights

import com.kharcha.app.ui.components.ChipRow
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.analytics.Cadence
import com.kharcha.app.analytics.Recurring
import com.kharcha.app.analytics.Slice
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Money
import com.kharcha.app.ui.components.BalanceLineChart
import com.kharcha.app.ui.components.DonutChart
import com.kharcha.app.ui.components.EmptyState
import com.kharcha.app.ui.components.InOutBars
import com.kharcha.app.ui.components.KCard
import com.kharcha.app.ui.components.KChip
import com.kharcha.app.ui.components.KProgress
import com.kharcha.app.ui.components.MerchantTile
import com.kharcha.app.ui.components.MiniBars
import com.kharcha.app.ui.components.SecondaryButton
import com.kharcha.app.ui.components.SectionHeader
import com.kharcha.app.ui.components.SpendHeatmap
import com.kharcha.app.ui.components.StatTile
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KColors
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.ui.theme.catColor
import com.kharcha.app.util.Months
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs

private val H = 20.dp

@Composable
fun InsightsScreen(vm: InsightsViewModel, contentPadding: PaddingValues, onEnableCapture: () -> Unit = {}) {
    val k = K.c
    val s = vm.state.collectAsStateWithLifecycle().value
    var tabIdx by rememberSaveable { mutableIntStateOf(0) }
    val tab = InsightsTab.entries[tabIdx.coerceIn(0, InsightsTab.entries.lastIndex)]

    LazyColumn(Modifier.fillMaxSize().background(k.bg), contentPadding = contentPadding) {
        item(key = "title", contentType = "title") {
            Text("Insights", style = KType.title, color = k.ink, modifier = Modifier.padding(horizontal = H).padding(top = 24.dp))
        }
        item(key = "tabs", contentType = "tabs") {
            ChipRow(InsightsTab.entries.map { it.label }, tabIdx, onSelect = { tabIdx = it }, modifier = Modifier.padding(top = 14.dp))
        }
        if (s == null) return@LazyColumn
        if (!s.hasData) {
            item(key = "empty") { EmptyState("Not enough history yet", "Insights appear once a few weeks of transactions are in.", Modifier.padding(horizontal = H)) }
            return@LazyColumn
        }
        if (tab != InsightsTab.OVERVIEW && tab != InsightsTab.MONEY_FLOW) {
            item(key = "period", contentType = "period") {
                ChipRow(Period.entries.map { it.label }, s.period.ordinal, onSelect = { vm.setPeriod(Period.entries[it]) }, modifier = Modifier.padding(top = 10.dp))
            }
        }
        when (tab) {
            InsightsTab.OVERVIEW -> overviewItems(s.overview, s)
            InsightsTab.PAID_VIA -> paidViaItems(s, onEnableCapture)
            InsightsTab.HABITS -> habitsItems(s)
            InsightsTab.MONEY_FLOW -> moneyFlowItems(s)
            InsightsTab.PEOPLE -> peopleItems(s)
        }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

private val cardMod = Modifier.padding(horizontal = H).padding(top = 14.dp)

// ------------------------------------------------------------------ Overview

private fun LazyListScope.overviewItems(o: OverviewState, s: InsightsState) {
    item(key = "ov-sub", contentType = "text") {
        Text(
            "Last 6 months · ${Months.short(o.months.first().ym)} – ${Months.short(o.anchor)} ${o.anchor.year}",
            style = KType.small, color = K.c.muted, modifier = Modifier.padding(horizontal = H).padding(top = 12.dp),
        )
    }
    item(key = "ov-inout", contentType = "card") {
        val k = K.c
        KCard(cardMod.padding(top = 0.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("In vs out", style = KType.section, color = k.ink, modifier = Modifier.weight(1f))
                Legend(k.ink, "Spent"); Spacer(Modifier.width(12.dp)); Legend(k.green, "Received")
            }
            Spacer(Modifier.height(18.dp))
            val desc = remember(o) { o.months.joinToString("; ") { "${Months.short(it.ym)}: spent ${Money.format(it.out)}, received ${Money.format(it.inn)}" } }
            InOutBars(o.months.map { it.out }, o.months.map { it.inn }, description = desc)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                o.months.forEach { Text(Months.short(it.ym), style = KType.tiny, color = k.muted, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f)) }
            }
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = k.line)
            Row {
                Stat("Avg spend", Money.compact(o.avgOut), k.ink, Modifier.weight(1f))
                Stat("Avg saved", Money.compact(o.avgSaved), if (o.avgSaved >= 0) k.green else k.warn, Modifier.weight(1f))
                Stat("Savings rate", o.savingsRate?.let { "$it%" } ?: "—", k.ink, Modifier.weight(1f))
            }
        }
    }
    if (o.changes.isNotEmpty()) {
        item(key = "ov-ch-h", contentType = "header") { SectionHeader("Changes vs ${Months.label(o.anchor.minusMonths(1))}", Modifier.padding(horizontal = H).padding(top = 8.dp)) }
        o.changes.forEach { ch ->
            item(key = "ov-ch-" + ch.category.name, contentType = "row-card") {
                val k = K.c
                val up = ch.now > ch.before
                val pct = if (ch.before > 0) abs(ch.now - ch.before) * 100 / ch.before else null
                KCard(Modifier.padding(horizontal = H, vertical = 4.dp), padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), radius = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(catColor(ch.category.color, k.isDark)))
                        Spacer(Modifier.width(12.dp))
                        Text(ch.category.label + if (up) " is up" else " is down", style = KType.smallM, color = k.ink, maxLines = 2, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            (if (up) "↑ " else "↓ ") + (pct?.let { "$it% · " } ?: "") + Money.format(abs(ch.now - ch.before)),
                            style = KType.amount.copy(fontSize = KType.small.fontSize), color = if (up) k.warn else k.green, maxLines = 1,
                        )
                    }
                }
            }
        }
    }
    if (o.merchants.isNotEmpty()) {
        item(key = "ov-merch", contentType = "card") {
            val k = K.c
            KCard(cardMod) {
                Text("Top merchants · ${Months.short(o.anchor)}", style = KType.section, color = k.ink)
                val max = o.merchants.first().total.toFloat()
                o.merchants.forEach { m ->
                    Column(Modifier.padding(top = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(m.name, style = KType.smallM, color = k.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            Text(" · ${m.count}×", style = KType.small, color = k.muted, maxLines = 1, modifier = Modifier.weight(1f))
                            Text(Money.format(m.total), style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.ink, maxLines = 1)
                        }
                        KProgress(m.total / max, catColor(m.category.color, k.isDark), Modifier.padding(top = 6.dp), height = 6.dp)
                    }
                }
            }
        }
    }
    item(key = "ov-wk", contentType = "card") {
        val k = K.c
        KCard(cardMod) {
            Text("Your spendiest day", style = KType.section, color = k.ink)
            Text(
                "${dayName(java.time.DayOfWeek.of(o.peakWeekday + 1))}s average ${Money.format(o.weekday[o.peakWeekday])} in ${Months.short(o.anchor)} (rent and EMIs left out)",
                style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp),
            )
            MiniBars(o.weekday, o.peakWeekday)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, style = KType.tiny, color = k.muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
            }
        }
    }
    val rec = s.commitments.items
    if (rec.isNotEmpty()) {
        item(key = "ov-rec", contentType = "card") {
            val k = K.c
            KCard(cardMod) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Repeating payments", style = KType.section, color = k.ink, modifier = Modifier.weight(1f))
                    Text("${Money.format(s.commitments.monthlyTotal)}/mo", style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.ink)
                }
                rec.take(5).forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = k.line)
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(r.label, style = KType.small.copy(fontWeight = FontWeight.Medium), color = k.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text(" · next ~${r.nextDue.dayOfMonth} ${Months.short(YearMonth.from(r.nextDue))}", style = KType.small, color = k.muted, maxLines = 1, modifier = Modifier.weight(1f))
                        Text(Money.format(r.typicalPaise), style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.ink, maxLines = 1)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Paid via

private val greys = listOf(0xFF6B7370, 0xFF8A918C, 0xFFA3AAA5, 0xFF565D5A, 0xFFB9BFBB)

private fun sliceColor(label: String, idx: Int, k: KColors): Color {
    val l = label.lowercase()
    return when {
        "google pay" in l || "gpay" in l -> Color(0xFF4A86F7)
        "phonepe" in l -> Color(0xFF8B4FE8)
        "paytm" in l -> Color(0xFF14B8E6)
        "cred" in l -> if (k.isDark) Color(0xFFE6E8E5) else Color(0xFF1B1D1F)
        "amazon" in l -> Color(0xFFF59A1B)
        "bhim" in l -> Color(0xFF2FA866)
        "not known" in l -> k.faint
        else -> Color(greys[idx % greys.size])
    }
}

private fun mergeTail(slices: List<Slice>, keep: Int = 7): List<Slice> {
    if (slices.size <= keep + 1) return slices
    val tail = slices.drop(keep)
    return slices.take(keep) + Slice("Others", tail.sumOf { it.paise }, tail.sumOf { it.count })
}

private fun LazyListScope.paidViaItems(s: InsightsState, onEnableCapture: () -> Unit) {
    val pv = s.paidVia
    if (pv.byApp.isEmpty()) {
        item(key = "pv-empty") { EmptyState("No payments in this period", "Pick a longer period to see how you pay.", Modifier.padding(horizontal = H)) }
        return
    }
    item(key = "pv-donut", contentType = "card") {
        val k = K.c
        val slices = remember(pv) { mergeTail(pv.byApp) }
        val total = remember(slices) { slices.sumOf { it.paise } }
        val colors = slices.mapIndexed { i, sl -> sliceColor(sl.label, i, k) }
        KCard(cardMod) {
            Text("Paid via", style = KType.section, color = k.ink)
            Text(if (s.period == Period.ONE) "Where this month's spending went" else "Where your last ${s.period.label} of spending went", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp))
            Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                DonutChart(
                    values = slices.map { it.paise.toFloat() }, colors = colors,
                    description = "Spending by payment app: " + slices.joinToString("; ") { "${it.label} ${Money.format(it.paise)}" },
                    modifier = Modifier.size(168.dp),
                    center = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(Money.compact(total), style = KType.amountM, color = k.ink, maxLines = 1)
                            Text("spent", style = KType.tiny, color = k.muted)
                        }
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            slices.forEachIndexed { i, sl ->
                if (i > 0) HorizontalDivider(color = k.line)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(colors[i]))
                    Spacer(Modifier.width(12.dp))
                    Text(sl.label, style = KType.smallM, color = k.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        Text(Money.format(sl.paise), style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.ink, maxLines = 1)
                        Text("${share(sl.paise, total)}% · ${sl.count}×", style = KType.tiny, color = k.muted, maxLines = 1)
                    }
                }
            }
        }
    }
    val hasUpi = pv.byMethod.any { it.label == "UPI" }
    if (hasUpi && pv.appKnownShare < 0.6f) {
        item(key = "pv-nudge", contentType = "card") {
            val k = K.c
            val on = com.kharcha.app.capture.PaymentNotificationListener.isEnabled(androidx.compose.ui.platform.LocalContext.current)
            KCard(cardMod) {
                Text("Which app did you pay with?", style = KType.section, color = k.ink)
                Text(
                    if (on) "Payment-app alerts are on, so new payments will show the app you used. Older ones came from bank SMS, which doesn't say."
                    else "Turn on payment-app alerts to see Google Pay, PhonePe or Paytm for each payment, and real shop names instead of QR codes.",
                    style = KType.small, color = k.muted, modifier = Modifier.padding(top = 4.dp),
                )
                if (!on) {
                    Spacer(Modifier.height(14.dp))
                    SecondaryButton("Turn on payment-app alerts", onEnableCapture)
                }
            }
        }
    }
    item(key = "pv-method", contentType = "card") {
        val k = K.c
        KCard(cardMod) {
            Text("By method", style = KType.section, color = k.ink)
            val max = pv.byMethod.maxOf { it.paise }.coerceAtLeast(1L).toFloat()
            pv.byMethod.forEach { m ->
                Column(Modifier.padding(top = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(m.label, style = KType.smallM, color = k.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        Text(" · ${m.count}×", style = KType.small, color = k.muted, maxLines = 1, modifier = Modifier.weight(1f))
                        Text(Money.format(m.paise), style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.ink, maxLines = 1)
                    }
                    KProgress(m.paise / max, k.ink, Modifier.padding(top = 6.dp), height = 6.dp)
                }
            }
        }
    }
    if (pv.byPayeePlatform.isNotEmpty()) {
        item(key = "pv-payee", contentType = "card") {
            val k = K.c
            KCard(cardMod) {
                Text("Who you paid", style = KType.section, color = k.ink)
                Text(
                    "This is the platform of the receiver's UPI ID, not the app you paid from.",
                    style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                )
                pv.byPayeePlatform.forEachIndexed { i, sl ->
                    if (i > 0) HorizontalDivider(color = k.line)
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(sl.label, style = KType.smallM, color = k.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text("${Money.format(sl.paise)} · ${sl.count}", style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.ink, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun share(part: Long, total: Long): Int = if (total <= 0) 0 else (part * 100 / total).toInt()

// ------------------------------------------------------------------ Habits

private fun LazyListScope.habitsItems(s: InsightsState) {
    val h = s.habits
    item(key = "hb-hero", contentType = "card") {
        val k = K.c
        KCard(cardMod) {
            if (h.smallCount == 0) {
                Text("No small UPI payments", style = KType.amountM, color = k.ink)
                Text("Nothing under ₹200 in this period.", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 4.dp))
            } else {
                Text("Small payments", style = KType.small, color = k.muted)
                Text("${h.smallCount} UPI payment${if (h.smallCount == 1) "" else "s"} under ₹200", style = KType.amountL, color = k.ink, modifier = Modifier.padding(top = 4.dp))
                Text(
                    "= ${Money.format(h.smallTotal)} · avg ${Money.format(h.smallAvg)} · ${(h.smallShareOfCount * 100).toInt()}% of your payments",
                    style = KType.small, color = k.muted, modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
    item(key = "hb-heat", contentType = "card") {
        val k = K.c
        KCard(cardMod) {
            Text("When you spend", style = KType.section, color = k.ink)
            Text("Stronger green means more spent in that slot", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp))
            SpendHeatmap(h.heat, s.heatDescription)
            val day = h.busiestDay
            if (day != null) {
                val b = h.busiestBucket?.let { " " + bucketName(it) } ?: ""
                Text("Busiest: ${dayName(day)}$b", style = KType.smallM, color = k.green, modifier = Modifier.padding(top = 14.dp))
            }
        }
    }
    item(key = "hb-late", contentType = "card") {
        val k = K.c
        KCard(cardMod) {
            Text("Late-night spending", style = KType.section, color = k.ink)
            Text("UPI between 10 pm and 5 am", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp))
            if (h.lateNightCount == 0) {
                Text("None in this period", style = KType.body, color = k.ink, modifier = Modifier.padding(top = 10.dp))
            } else {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                    Text(Money.format(h.lateNightTotal), style = KType.amountM, color = k.ink, maxLines = 1)
                    Text("  ·  ${h.lateNightCount} payment${if (h.lateNightCount == 1) "" else "s"}", style = KType.small, color = k.muted, modifier = Modifier.padding(bottom = 2.dp), maxLines = 1)
                }
            }
        }
    }
    if (h.frequentPayees.isNotEmpty()) {
        item(key = "hb-freq", contentType = "card") {
            val k = K.c
            KCard(cardMod) {
                Text("Frequent payees", style = KType.section, color = k.ink)
                h.frequentPayees.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = k.line)
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MerchantTile(p.label, Category.OTHER, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(p.label, style = KType.bodyM, color = k.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text("${p.count}× · ${Money.format(p.total)}", style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.ink, maxLines = 1)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Money flow

private fun LazyListScope.moneyFlowItems(s: InsightsState) {
    val f = s.flow
    item(key = "mf-bal", contentType = "card") {
        val k = K.c
        var acct by rememberSaveable { mutableIntStateOf(0) }
        KCard(cardMod.padding(top = 10.dp)) {
            Text("Balance", style = KType.section, color = k.ink)
            if (f.balances.isEmpty()) {
                Text("Your bank SMS doesn't include balances", style = KType.body, color = k.ink, modifier = Modifier.padding(top = 10.dp))
                Text("Balance trends appear when your bank's messages mention the available balance.", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 4.dp))
            } else {
                val idx = acct.coerceIn(0, f.balances.lastIndex)
                val b = f.balances[idx]
                if (f.balances.size > 1) {
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        f.balances.forEachIndexed { i, x -> KChip(x.account, selected = i == idx, onClick = { acct = i }) }
                    }
                }
                Text(Money.format(b.latest), style = KType.amountL, color = k.ink, maxLines = 1, modifier = Modifier.padding(top = 12.dp))
                Text(
                    (if (b.change >= 0) "↑ " else "↓ ") + Money.format(abs(b.change)) + " since ${fmtDay(b.points.first().day)}",
                    style = KType.smallM, color = if (b.change >= 0) k.green else k.warn, modifier = Modifier.padding(top = 2.dp, bottom = 14.dp),
                )
                val values = remember(b) { b.points.map { it.balancePaise } }
                BalanceLineChart(
                    values, remember(b) { b.points.map { it.day.toEpochDay() } }, fmtDay(b.points.first().day), fmtDay(b.points.last().day),
                    description = "Balance of ${b.account} from ${Money.format(values.first())} to ${Money.format(b.latest)}, low ${Money.format(values.min())}, high ${Money.format(values.max())}",
                )
            }
        }
    }
    item(key = "mf-inout", contentType = "card") {
        val k = K.c
        val net = remember(f) { f.monthly.sumOf { it.net } }
        KCard(cardMod) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Income vs spend", style = KType.section, color = k.ink, modifier = Modifier.weight(1f))
                Legend(k.ink, "Spent"); Spacer(Modifier.width(12.dp)); Legend(k.green, "Income")
            }
            Text("Last 12 months", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp, bottom = 16.dp))
            InOutBars(
                f.monthly.map { it.spend }, f.monthly.map { it.income },
                description = f.monthly.joinToString("; ") { "${Months.short(it.month)}: spent ${Money.format(it.spend)}, income ${Money.format(it.income)}" },
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                f.monthly.forEach { Text(Months.short(it.month).take(1), style = KType.tiny, color = k.muted, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f)) }
            }
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = k.line)
            Text("Net saved over 12 months", style = KType.small, color = k.muted)
            Text(Money.format(net, sign = net > 0), style = KType.amountM, color = if (net >= 0) k.green else k.warn, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
        }
    }
    item(key = "mf-tiles", contentType = "tiles") {
        Row(Modifier.padding(horizontal = H).padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("Cash withdrawn", Money.format(f.cashTotal), Modifier.weight(1f))
            StatTile("Refunds & cashback", Money.format(f.refundsTotal), Modifier.weight(1f), valueColor = K.c.green)
        }
    }
    if (f.incomeSources.isNotEmpty()) {
        item(key = "mf-src", contentType = "card") {
            val k = K.c
            KCard(cardMod) {
                Text("Income sources", style = KType.section, color = k.ink)
                f.incomeSources.forEachIndexed { i, sl ->
                    if (i > 0) HorizontalDivider(color = k.line)
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(sl.label, style = KType.smallM, color = k.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(Money.format(sl.paise), style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.green, maxLines = 1)
                            Text("${sl.count}×", style = KType.tiny, color = k.muted)
                        }
                    }
                }
            }
        }
    }
}

private fun fmtDay(d: LocalDate) = "${d.dayOfMonth} ${Months.short(YearMonth.from(d))}"

// ------------------------------------------------------------------ People & bills

private fun cadenceLabel(c: Cadence) = when (c) {
    Cadence.WEEKLY -> "Weekly"; Cadence.MONTHLY -> "Monthly"; Cadence.QUARTERLY -> "Quarterly"; Cadence.YEARLY -> "Yearly"
}

private fun LazyListScope.peopleItems(s: InsightsState) {
    val people = s.people
    item(key = "pp-people", contentType = "card") {
        val k = K.c
        KCard(cardMod) {
            Text("People ledger", style = KType.section, color = k.ink)
            Text("UPI sent to and received from people", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp))
            if (people.isEmpty()) {
                Text("No payments to or from people in this period.", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 14.dp))
            } else {
                people.take(15).forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = k.line)
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        MerchantTile(p.label, Category.PEOPLE, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.label, style = KType.bodyM, color = k.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("sent ${Money.format(p.sent)} · got ${Money.format(p.received)}", style = KType.tiny, color = k.muted, maxLines = 2)
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            val up = p.net > 0
                            Text(
                                if (p.net == 0L) "Even" else Money.format(abs(p.net)),
                                style = KType.amount, color = if (up) k.green else k.ink, maxLines = 1,
                            )
                            if (p.net != 0L) Text(if (up) "you're up" else "you sent more", style = KType.tiny, color = k.muted, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    val cm = s.commitments
    item(key = "pp-commit", contentType = "card") {
        val k = K.c
        KCard(cardMod) {
            Text("Bills & subscriptions", style = KType.section, color = k.ink)
            if (cm.items.isEmpty()) {
                Text("No repeating payments found yet. They show up after three or more regular payments.", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 8.dp))
            } else {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
                    Text(Money.format(cm.monthlyTotal), style = KType.amountL, color = k.ink, maxLines = 1)
                    Text(" / month", style = KType.small, color = k.muted, modifier = Modifier.padding(bottom = 4.dp), maxLines = 1)
                }
                Text("in bills & subscriptions", style = KType.small, color = k.muted)
            }
        }
    }
    if (cm.upcoming.isNotEmpty()) {
        item(key = "pp-up-h", contentType = "header") { SectionHeader("Coming up · next 30 days", Modifier.padding(horizontal = H).padding(top = 8.dp)) }
        item(key = "pp-up", contentType = "card") {
            KCard(Modifier.padding(horizontal = H)) {
                cm.upcoming.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = K.c.line)
                    RecurringRow(r, s.today, upcoming = true)
                }
            }
        }
    }
    if (cm.items.isNotEmpty()) {
        item(key = "pp-all-h", contentType = "header") { SectionHeader("All recurring", Modifier.padding(horizontal = H).padding(top = 8.dp)) }
        item(key = "pp-all", contentType = "card") {
            KCard(Modifier.padding(horizontal = H)) {
                cm.items.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = K.c.line)
                    RecurringRow(r, s.today, upcoming = false)
                }
            }
        }
    }
}

@Composable
private fun RecurringRow(r: Recurring, today: LocalDate, upcoming: Boolean) {
    val k = K.c
    val cat = Category.of(r.category)
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(catColor(cat.color, k.isDark)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.label, style = KType.bodyM, color = k.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val sub = if (upcoming) {
                val days = ChronoUnit.DAYS.between(today, r.nextDue)
                "due ${fmtDay(r.nextDue)} · " + when (days) { 0L -> "today"; 1L -> "tomorrow"; else -> "in $days days" }
            } else "next ~${fmtDay(r.nextDue)}"
            Text(sub, style = KType.tiny, color = k.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(Money.format(r.typicalPaise), style = KType.amount, color = k.ink, maxLines = 1)
            Text(
                cadenceLabel(r.cadence), style = KType.tiny, color = k.muted, maxLines = 1,
                modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(50)).background(k.track).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

// ------------------------------------------------------------------ shared bits

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(5.dp))
        Text(label, style = KType.tiny, color = K.c.muted)
    }
}

@Composable
private fun Stat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = KType.tiny, color = K.c.muted, maxLines = 1)
        Text(value, style = KType.amount.copy(fontSize = KType.amount.fontSize * 1.13f), color = color, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
    }
}
