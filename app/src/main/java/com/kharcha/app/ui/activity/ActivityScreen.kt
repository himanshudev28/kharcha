package com.kharcha.app.ui.activity

import com.kharcha.app.ui.components.ChipRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kharcha.app.AppContainer
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.CategoryKind
import com.kharcha.app.domain.Money
import com.kharcha.app.domain.TxnType
import com.kharcha.app.ui.components.CategorySwatch
import com.kharcha.app.ui.components.EmptyState
import com.kharcha.app.ui.components.KChip
import com.kharcha.app.ui.components.NoticeRow
import com.kharcha.app.ui.components.TxnRow
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.util.Months
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.YearMonth

enum class TxnFilter(val label: String) { ALL("All"), SPENT("Spent"), RECEIVED("Received"), TRANSFERS("Transfers"), UNNAMED("Unnamed") }

sealed interface ActivityItem {
    val key: String
    @Immutable data class Header(val day: LocalDate, val net: Long) : ActivityItem { override val key = "h$day" }
    @Immutable data class Row(val t: TxnEntity) : ActivityItem { override val key = "t${t.id}" }
}

@Immutable
data class ActivityState(val items: List<ActivityItem>, val count: Int, val spent: Long, val received: Long, val month: YearMonth)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ActivityViewModel(private val c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val filter = MutableStateFlow(TxnFilter.ALL)
    val category = MutableStateFlow<Category?>(null)
    val month get() = c.selectedMonth

    val reviewCount = c.db.review().observeCount().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val state: StateFlow<ActivityState?> = c.selectedMonth.flatMapLatest { ym ->
        combine(c.db.txn().observeRange(Months.startOf(ym), Months.endOf(ym)), query.debounce(150), filter, category) { list, q, f, cat ->
            build(ym, list, q.trim().lowercase(), f, cat)
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun shiftMonth(by: Long) {
        val next = c.selectedMonth.value.plusMonths(by)
        if (next <= YearMonth.now(Months.zone)) c.selectedMonth.value = next
    }

    private fun build(ym: YearMonth, list: List<TxnEntity>, q: String, f: TxnFilter, cat: Category?): ActivityState {
        val qPaise = q.replace(",", "").removePrefix("₹").toBigDecimalOrNull()?.movePointRight(2)?.toLong()
        val filtered = list.filter { t ->
            val passFilter = when (f) {
                TxnFilter.ALL -> true
                TxnFilter.SPENT -> t.type == TxnType.DEBIT && t.counted
                TxnFilter.RECEIVED -> t.type == TxnType.CREDIT && t.counted
                TxnFilter.TRANSFERS -> !t.counted
                TxnFilter.UNNAMED -> t.type == TxnType.DEBIT && t.counted &&
                    (t.categoryEnum == Category.OTHER || (t.categoryEnum == Category.PEOPLE && t.merchant?.startsWith("UPI ••") == true))
            }
            passFilter && (cat == null || t.categoryEnum == cat) && (q.isEmpty() || matches(t, q, qPaise))
        }
        val items = ArrayList<ActivityItem>(filtered.size + 40)
        var spent = 0L; var received = 0L
        filtered.groupBy { Months.date(it.timestamp) }.forEach { (day, rows) ->
            val net = rows.filter { it.counted }.sumOf { if (it.type == TxnType.DEBIT) -it.amountPaise else it.amountPaise }
            items.add(ActivityItem.Header(day, net))
            rows.forEach { items.add(ActivityItem.Row(it)) }
            rows.forEach { if (it.counted) { if (it.type == TxnType.DEBIT) spent += it.amountPaise else received += it.amountPaise } }
        }
        return ActivityState(items, filtered.size, spent, received, ym)
    }

    private fun matches(t: TxnEntity, q: String, qPaise: Long?): Boolean =
        (qPaise != null && t.amountPaise == qPaise) ||
            t.merchant?.lowercase()?.contains(q) == true ||
            t.vpa?.contains(q) == true ||
            t.note?.lowercase()?.contains(q) == true ||
            t.categoryEnum.label.lowercase().contains(q) ||
            t.bank?.lowercase()?.contains(q) == true ||
            t.sourceApp?.lowercase()?.contains(q) == true
}

@Composable
fun ActivityScreen(
    vm: ActivityViewModel,
    contentPadding: PaddingValues,
    focusSearch: Boolean,
    onOpenTxn: (Long) -> Unit,
    onReview: () -> Unit,
) {
    val k = K.c
    val s = vm.state.collectAsStateWithLifecycle().value
    val q by vm.query.collectAsStateWithLifecycle()
    val f by vm.filter.collectAsStateWithLifecycle()
    val cat by vm.category.collectAsStateWithLifecycle()
    val review by vm.reviewCount.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(focusSearch) { if (focusSearch) runCatching { focus.requestFocus() } }

    LazyColumn(Modifier.fillMaxSize().background(k.bg), contentPadding = contentPadding) {
        item(key = "title") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Activity", style = KType.title, color = k.ink, modifier = Modifier.weight(1f))
                IconButton(onClick = { vm.shiftMonth(-1) }) { Icon(Icons.Rounded.ChevronLeft, "Previous month", tint = k.ink) }
                Text(Months.short(month) + " " + month.year.toString().takeLast(2).let { "’$it" }, style = KType.smallM, color = k.ink)
                val isNow = month == YearMonth.now(Months.zone)
                IconButton(onClick = { vm.shiftMonth(1) }, enabled = !isNow) { Icon(Icons.Rounded.ChevronRight, "Next month", tint = if (isNow) k.track else k.ink) }
            }
        }
        item(key = "search") {
            Row(
                Modifier.padding(horizontal = 20.dp).padding(top = 12.dp).fillMaxWidth().height(48.dp)
                    .clip(RoundedCornerShape(24.dp)).background(k.surface).border(1.dp, k.line, RoundedCornerShape(24.dp)).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = k.muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text("Search merchant, amount or note", style = KType.body, color = k.faint)
                    BasicTextField(
                        value = q, onValueChange = { vm.query.value = it }, singleLine = true,
                        textStyle = KType.body.copy(color = k.ink), cursorBrush = SolidColor(k.ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                if (q.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Rounded.Close, "Clear search", tint = k.muted) }
            }
        }
        item(key = "chips") {
            ChipRow(
                TxnFilter.entries.map { it.label }, f.ordinal, onSelect = { vm.filter.value = TxnFilter.entries[it] }, modifier = Modifier.padding(top = 12.dp),
                lead = cat?.let { c -> { KChip(c.label, true, onClick = { vm.category.value = null }, leading = { CategorySwatch(c) }) } },
            )
        }
        if (review > 0) {
            item(key = "review") {
                NoticeRow(
                    "Bank messages need a look", "We couldn't read the amount or direction",
                    badge = review.coerceAtMost(99).toString(), onClick = onReview, modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp),
                )
            }
        }
        if (s != null && s.count > 0) {
            item(key = "summary") {
                Text(
                    "${s.count} transaction${if (s.count == 1) "" else "s"} · spent ${Money.format(s.spent)} · received ${Money.format(s.received)}",
                    style = KType.tiny, color = k.muted, modifier = Modifier.padding(horizontal = 20.dp).padding(top = 14.dp),
                )
            }
        }
        if (s != null && s.items.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    if (q.isNotEmpty() || cat != null || f != TxnFilter.ALL) "No matches" else "Nothing here yet",
                    if (q.isNotEmpty()) "Try a different name or amount." else "Transactions for ${Months.label(month)} will show up here.",
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
        }
        items(s?.items.orEmpty(), key = { it.key }, contentType = { if (it is ActivityItem.Header) 0 else 1 }) { item ->
            when (item) {
                is ActivityItem.Header -> Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 2.dp)) {
                    Text(Months.dayHeader(item.day), style = KType.smallM, color = k.muted, modifier = Modifier.weight(1f))
                    if (item.net != 0L) Text(if (item.net < 0) "−" + Money.format(-item.net) else "+" + Money.format(item.net), style = KType.smallM, color = k.muted)
                }
                is ActivityItem.Row -> TxnRow(item.t, onClick = { onOpenTxn(item.t.id) }, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
        item(key = "end") { Spacer(Modifier.height(88.dp)) }
    }
}

/** Expense categories first for debits, income ones for credits. */
fun categoriesFor(type: TxnType): List<Category> =
    if (type == TxnType.DEBIT) Category.entries.filter { it.kind == CategoryKind.EXPENSE } + Category.TRANSFER
    else Category.entries.filter { it.kind == CategoryKind.INCOME } + Category.TRANSFER
