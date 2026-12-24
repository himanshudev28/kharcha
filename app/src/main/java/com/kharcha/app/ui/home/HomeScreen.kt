package com.kharcha.app.ui.home

import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import com.kharcha.app.AppContainer
import com.kharcha.app.analytics.Analytics
import com.kharcha.app.capture.PaymentNotificationListener
import com.kharcha.app.data.BudgetEntity
import com.kharcha.app.data.PayeeSummary
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Money
import com.kharcha.app.domain.TxnType
import com.kharcha.app.ui.components.DailyBars
import com.kharcha.app.ui.components.dailyCap
import com.kharcha.app.ui.components.EmptyState
import com.kharcha.app.ui.components.KCard
import com.kharcha.app.ui.components.KProgress
import com.kharcha.app.ui.components.NoticeRow
import com.kharcha.app.ui.components.SectionHeader
import com.kharcha.app.ui.components.StackedBar
import com.kharcha.app.ui.components.StatTile
import com.kharcha.app.ui.components.TxnRow
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.ui.theme.catColor
import com.kharcha.app.update.UpdateInfo
import com.kharcha.app.util.Months
import com.kharcha.app.util.settle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

@Immutable
data class CatSlice(val category: Category, val total: Long, val count: Int, val fraction: Float)

@Immutable
data class HomeState(
    val month: YearMonth,
    val isCurrent: Boolean,
    val spent: Long,
    val income: Long,
    val prevSameDay: Long,
    val budget: Long?,
    val dayNow: Int,
    val daysInMonth: Int,
    val projected: Long?,
    val daily: LongArray,
    val avgDaily: Long,
    val categories: List<CatSlice>,
    val recent: List<TxnEntity>,
    val reviewCount: Int,
    val txnCount: Int,
    val unnamedCount: Int,
    val unnamedPaise: Long,
    /** Safe-to-spend per day for the rest of the month; null unless this month has a total budget. */
    val safePerDay: Long?,
    val daysLeft: Int,
)

/** Fixed monthly payments: counted once in the projection rather than extrapolated per day. */
private val fixedCategories = setOf(Category.RENT, Category.EMI, Category.INSURANCE, Category.INVESTMENT, Category.EDUCATION)

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val c: AppContainer) : ViewModel() {
    @OptIn(FlowPreview::class)
    val state: StateFlow<HomeState?> = c.selectedMonth.flatMapLatest { ym ->
        val prev = ym.minusMonths(1)
        val now = YearMonth.now(Months.zone)
        // Recurring-bill history (lite rows, no SMS body) is only needed for the current month and only when a total budget exists.
        val history: kotlinx.coroutines.flow.Flow<List<TxnEntity>> =
            if (ym == now) {
                c.db.budgets().observeAll()
                    .map { b -> b.any { it.key == BudgetEntity.TOTAL } }
                    .distinctUntilChanged()
                    .flatMapLatest { has ->
                        if (has) c.db.txn().observeRangeLite(Months.startOf(now.minusMonths(6)), Months.endOf(now)).settle()
                        else kotlinx.coroutines.flow.flowOf(emptyList())
                    }
            } else kotlinx.coroutines.flow.flowOf(emptyList())
        combine(
            c.db.txn().observeRange(Months.startOf(prev), Months.endOf(ym)).settle(),
            c.db.budgets().observeAll(),
            c.db.review().observeCount(),
            c.repository.observeUnnamedPayees(),
            history,
        ) { list, budgets, review, unnamed, hist -> compute(ym, list, budgets, review, unnamed, hist) }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun shiftMonth(by: Long) {
        val next = c.selectedMonth.value.plusMonths(by)
        if (next <= YearMonth.now(Months.zone)) c.selectedMonth.value = next
    }

    fun setMonth(ym: YearMonth) { c.selectedMonth.value = ym }

    private fun compute(
        ym: YearMonth, all: List<TxnEntity>, budgets: List<BudgetEntity>, review: Int,
        unnamed: List<PayeeSummary>, history: List<TxnEntity>,
    ): HomeState {
        val start = Months.startOf(ym)
        val cur = all.filter { it.timestamp >= start }
        val prev = all.filter { it.timestamp < start }
        val today = LocalDate.now(Months.zone)
        val isCurrent = ym == YearMonth.from(today)
        val days = ym.lengthOfMonth()
        val dayNow = if (isCurrent) today.dayOfMonth else days

        var spent = 0L; var income = 0L; var fixed = 0L
        val daily = LongArray(days)
        val byCat = HashMap<Category, LongArray>()
        for (t in cur) {
            if (!t.counted) continue
            if (t.type == TxnType.CREDIT) { income += t.amountPaise; continue }
            spent += t.amountPaise
            val cat = t.categoryEnum
            if (cat in fixedCategories) fixed += t.amountPaise
            val d = Months.date(t.timestamp).dayOfMonth - 1
            if (d in 0 until days) daily[d] += t.amountPaise
            byCat.getOrPut(cat) { LongArray(2) }.let { it[0] += t.amountPaise; it[1]++ }
        }
        val prevDays = ym.minusMonths(1).lengthOfMonth()
        val prevSameDay = prev.filter { it.counted && it.type == TxnType.DEBIT && Months.date(it.timestamp).dayOfMonth <= minOf(dayNow, prevDays) }
            .sumOf { it.amountPaise }
        val projected = if (isCurrent && dayNow >= 3 && spent > 0) fixed + (spent - fixed) * days / dayNow else null
        val cats = byCat.entries.sortedByDescending { it.value[0] }.map { (cat, v) ->
            CatSlice(cat, v[0], v[1].toInt(), if (spent > 0) v[0].toFloat() / spent else 0f)
        }
        val totalBudget = budgets.firstOrNull { it.key == BudgetEntity.TOTAL }?.limitPaise
        var safe: Long? = null
        if (isCurrent && totalBudget != null) {
            val thisMonth = YearMonth.from(today)
            val upcoming = Analytics.commitments(history, System.currentTimeMillis()).upcoming
                .filter { YearMonth.from(it.nextDue) == thisMonth }.sumOf { it.typicalPaise }
            safe = Analytics.safeToSpendPerDay(totalBudget, spent, upcoming, today)
        }
        return HomeState(
            month = ym, isCurrent = isCurrent, spent = spent, income = income, prevSameDay = prevSameDay,
            budget = budgets.firstOrNull { it.key == BudgetEntity.TOTAL }?.limitPaise, dayNow = dayNow, daysInMonth = days,
            projected = projected, daily = daily, avgDaily = if (dayNow > 0) spent / dayNow else 0, categories = cats,
            recent = cur.take(5), reviewCount = review, txnCount = cur.size,
            unnamedCount = unnamed.size, unnamedPaise = unnamed.sumOf { it.totalPaise },
            safePerDay = safe, daysLeft = (days - dayNow + 1).coerceAtLeast(1),
        )
    }
}

@Composable
fun HomeScreen(
    vm: HomeViewModel,
    hasSms: Boolean,
    contentPadding: PaddingValues,
    onOpenTxn: (Long) -> Unit,
    onSeeAll: (Category?) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onReview: () -> Unit,
    onBudgets: () -> Unit,
    onGrantSms: () -> Unit,
    onAdd: () -> Unit,
    onOpenPayees: () -> Unit,
    onEnableCapture: () -> Unit,
    update: UpdateInfo?,
    onOpenUpdate: () -> Unit,
    onDismissUpdate: (Int) -> Unit,
) {
    val s = vm.state.collectAsStateWithLifecycle().value
    val k = K.c
    val context = LocalContext.current
    var captureOn by remember { mutableStateOf(PaymentNotificationListener.isEnabled(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) captureOn = PaymentNotificationListener.isEnabled(context) }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LazyColumn(Modifier.fillMaxSize().background(k.bg), contentPadding = contentPadding) {
        item(key = "header") { MonthHeader(s?.month ?: YearMonth.now(), s?.isCurrent ?: true, vm, onSearch, onSettings) }
        if (update != null) {
            item(key = "update") {
                NoticeRow(
                    "Update available · ${update.version}", "Tap to see what's new",
                    icon = Icons.Rounded.SystemUpdate, onClick = onOpenUpdate, onDismiss = { onDismissUpdate(update.build) },
                    tone = k.green, background = k.surface2,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
        if (s == null) return@LazyColumn
        item(key = "hero") { Hero(s) }
        if (s.reviewCount > 0) {
            item(key = "review") {
                NoticeRow(
                    "Bank messages need a look", "We couldn't read ${s.reviewCount} message${if (s.reviewCount > 1) "s" else ""} fully",
                    badge = s.reviewCount.coerceAtMost(99).toString(), onClick = onReview,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
        if (s.txnCount == 0) {
            item(key = "empty") {
                if (!hasSms) {
                    EmptyState(
                        "Nothing tracked yet", "Allow SMS access to read your bank messages, or add an expense yourself.",
                        action = "Allow SMS access", onAction = onGrantSms, modifier = Modifier.padding(horizontal = 20.dp),
                    )
                } else {
                    EmptyState(
                        "No transactions in ${Months.label(s.month)}", "New bank messages and payment-app alerts appear here automatically.",
                        action = "Add an expense", onAction = onAdd, modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
            return@LazyColumn
        }
        item(key = "budget") { BudgetCard(s, onBudgets) }
        if (s.unnamedCount > 0) {
            item(key = "payees") {
                NoticeRow(
                    "Name your payees",
                    "${s.unnamedCount} payee${if (s.unnamedCount > 1) "s" else ""} need a name · ${Money.format(s.unnamedPaise)} spent",
                    icon = Icons.Rounded.Storefront, onClick = onOpenPayees,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
        if (!captureOn) {
            item(key = "capture") {
                NoticeRow(
                    "See real shop names", "Turn on payment-app alerts to see shop names and which app you paid with",
                    icon = Icons.Rounded.NotificationsActive, onClick = onEnableCapture,
                    tone = k.green, background = k.surface2,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
        }
        item(key = "tiles") {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Money in", Money.format(s.income), Modifier.weight(1f), valueColor = k.green)
                val saved = s.income - s.spent
                StatTile(if (saved >= 0) "Saved so far" else "Spent beyond income", Money.format(kotlin.math.abs(saved)), Modifier.weight(1f), valueColor = if (saved >= 0) k.ink else k.warn)
            }
        }
        item(key = "daily") { DailyCard(s) }
        item(key = "cats") { CategoriesCard(s, onSeeAll) }
        item(key = "recent-h") { SectionHeader("Recent", Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp), action = "See all", onAction = { onSeeAll(null) }) }
        items(s.recent, key = { "r" + it.id }) { t ->
            TxnRow(t, onClick = { onOpenTxn(t.id) }, showTime = false, modifier = Modifier.padding(horizontal = 20.dp))
        }
        item(key = "pad") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun MonthHeader(month: YearMonth, isCurrent: Boolean, vm: HomeViewModel, onSearch: () -> Unit, onSettings: () -> Unit) {
    val k = K.c
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.shiftMonth(-1) }) { Icon(Icons.Rounded.ChevronLeft, "Previous month", tint = k.ink) }
        Box {
            Text(
                Months.label(month), style = KType.section.copy(fontSize = KType.section.fontSize * 1.13f), color = k.ink,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { open = true }.padding(horizontal = 6.dp, vertical = 10.dp),
            )
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                val now = YearMonth.now(Months.zone)
                (0L until 18L).forEach { i ->
                    val ym = now.minusMonths(i)
                    DropdownMenuItem(text = { Text(Months.label(ym), style = KType.body) }, onClick = { vm.setMonth(ym); open = false })
                }
            }
        }
        IconButton(onClick = { vm.shiftMonth(1) }, enabled = !isCurrent) {
            Icon(Icons.Rounded.ChevronRight, "Next month", tint = if (isCurrent) k.track else k.ink)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSearch) { Icon(Icons.Rounded.Search, "Search", tint = k.ink) }
        IconButton(onClick = onSettings) { Icon(Icons.Rounded.Tune, "Settings", tint = k.ink) }
    }
}

@Composable
private fun Hero(s: HomeState) {
    val k = K.c
    Column(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 14.dp)) {
        Text(if (s.isCurrent) "Spent this month" else "Spent in ${Months.short(s.month)}", style = KType.small.copy(fontWeight = FontWeight.Medium), color = k.muted)
        Text(Money.format(s.spent), style = KType.hero, color = k.ink, modifier = Modifier.padding(top = 4.dp))
        if (s.prevSameDay > 0 || s.spent > 0) {
            val diff = s.spent - s.prevSameDay
            val less = diff <= 0
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (less) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward, null, tint = if (less) k.green else k.warn, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(Money.format(kotlin.math.abs(diff)), style = KType.smallM, color = if (less) k.green else k.warn)
                Spacer(Modifier.width(6.dp))
                Text(
                    (if (less) "less" else "more") + " than ${Months.short(s.month.minusMonths(1))}" + if (s.isCurrent) " by this date" else "",
                    style = KType.small, color = k.muted,
                )
            }
        }
    }
}

@Composable
private fun BudgetCard(s: HomeState, onBudgets: () -> Unit) {
    val k = K.c
    KCard(Modifier.padding(horizontal = 20.dp), onClick = onBudgets) {
        val budget = s.budget
        if (budget == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Set a monthly budget", style = KType.section, color = k.ink)
                    Text("See how much is left and get a heads-up at 80%.", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp))
                }
                Icon(Icons.Rounded.ChevronRight, null, tint = k.ink)
            }
            return@KCard
        }
        val left = budget - s.spent
        val used = s.spent.toFloat() / budget
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Monthly budget", style = KType.section, color = k.ink, modifier = Modifier.weight(1f))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = if (left >= 0) k.ink else k.warn, fontWeight = FontWeight.SemiBold)) { append(Money.format(kotlin.math.abs(left))) }
                    append(if (left >= 0) " left of " else " over ")
                    append(Money.format(budget))
                },
                style = KType.small, color = k.muted,
            )
        }
        KProgress(used, if (used > 1f) k.warn else k.ink, Modifier.padding(top = 14.dp), height = 10.dp, marker = if (s.isCurrent) s.dayNow.toFloat() / s.daysInMonth else null)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("${(used * 100).toInt()}% used", style = KType.tiny, color = k.muted, modifier = Modifier.weight(1f))
            if (s.isCurrent) Text("Day ${s.dayNow} of ${s.daysInMonth} · ${s.dayNow * 100 / s.daysInMonth}%", style = KType.tiny, color = k.muted)
        }
        val safe = s.safePerDay
        if (s.isCurrent && safe != null) {
            Text(
                buildAnnotatedString {
                    append("Safe to spend ")
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = k.ink)) { append(Money.format(safe)) }
                    append("/day for the next ${s.daysLeft} day${if (s.daysLeft > 1) "s" else ""}")
                },
                style = KType.small, color = k.muted, modifier = Modifier.padding(top = 12.dp),
            )
        }
        val proj = s.projected
        if (proj != null) {
            val over = proj - budget
            Row(
                Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(14.dp)).background(if (over > 0) k.warnBg else k.surface2).padding(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(Icons.AutoMirrored.Rounded.TrendingUp, null, tint = if (over > 0) k.warn else k.green, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    buildAnnotatedString {
                        append("On pace for ")
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(Money.format(proj)) }
                        append(" this month")
                        append(if (over > 0) " — about ${Money.format(over)} over." else " — ${Money.format(-over)} under budget.")
                        append(" Rent and EMIs are counted once.")
                    },
                    style = KType.small, color = k.ink,
                )
            }
        }
    }
}

@Composable
private fun DailyCard(s: HomeState) {
    val k = K.c
    KCard(Modifier.padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Daily spend", style = KType.section, color = k.ink, modifier = Modifier.weight(1f))
            Text("avg ${Money.format(s.avgDaily)}/day", style = KType.tiny, color = k.muted)
        }
        Spacer(Modifier.height(16.dp))
        val peak = s.daily.withIndex().maxByOrNull { it.value }
        DailyBars(
            s.daily, s.daysInMonth, s.dayNow - 1, s.avgDaily,
            description = "Daily spending for ${Months.label(s.month)}, average ${Money.format(s.avgDaily)} a day",
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("1 ${Months.short(s.month)}", style = KType.tiny, color = k.muted)
            Spacer(Modifier.weight(1f))
            if (peak != null && peak.value > 0) {
                Text("Biggest: ${peak.index + 1} ${Months.short(s.month)} · ${Money.format(peak.value)}", style = KType.tiny, color = k.muted)
                Spacer(Modifier.weight(1f))
            }
            Text("${s.daysInMonth}", style = KType.tiny, color = k.muted)
        }
        val cap = remember(s.daily, s.avgDaily) { dailyCap(s.daily, s.avgDaily) }
        if (s.daily.any { it > cap }) {
            Text("Orange bars are cut short: those days were much bigger than the rest.", style = KType.tiny, color = k.muted, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun CategoriesCard(s: HomeState, onSeeAll: (Category?) -> Unit) {
    val k = K.c
    if (s.categories.isEmpty()) return
    val top = s.categories.take(5)
    val rest = s.categories.drop(5)
    KCard(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text("Where it went", style = KType.section, color = k.ink)
        Spacer(Modifier.height(16.dp))
        StackedBar(
            top.map { it.fraction to catColor(it.category.color, k.isDark) } +
                listOf(rest.sumOf { it.fraction.toDouble() }.toFloat() to k.faint),
        )
        Spacer(Modifier.height(10.dp))
        top.forEach { c -> CatRow(c.category.label, c.fraction, c.total, catColor(c.category.color, k.isDark)) { onSeeAll(c.category) } }
        if (rest.isNotEmpty()) CatRow("Everything else", rest.sumOf { it.fraction.toDouble() }.toFloat(), rest.sumOf { it.total }, k.faint) { onSeeAll(null) }
    }
}

@Composable
private fun CatRow(name: String, fraction: Float, total: Long, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val k = K.c
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(12.dp))
        Text(name, style = KType.body.copy(fontSize = KType.small.fontSize * 1.08f), color = k.ink, modifier = Modifier.weight(1f))
        Text(if (fraction < 0.01f) "<1%" else "${(fraction * 100).toInt()}%", style = KType.tiny, color = k.muted, textAlign = TextAlign.End)
        Text(Money.format(total), style = KType.amount, color = k.ink, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = 84.dp))
    }
}
