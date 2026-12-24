@file:OptIn(ExperimentalLayoutApi::class)

package com.kharcha.app.ui.budgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kharcha.app.AppContainer
import com.kharcha.app.data.BudgetEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.CategoryKind
import com.kharcha.app.domain.Money
import com.kharcha.app.ui.components.CategorySwatch
import com.kharcha.app.ui.components.EmptyState
import com.kharcha.app.ui.components.KCard
import com.kharcha.app.ui.components.KChip
import com.kharcha.app.ui.components.KProgress
import com.kharcha.app.ui.components.Ring
import com.kharcha.app.ui.components.SecondaryButton
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.ui.theme.catColor
import com.kharcha.app.util.Months
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

@Immutable data class BudgetRow(val key: String, val category: Category?, val spent: Long, val limit: Long)
@Immutable data class BudgetsState(val total: BudgetRow?, val totalSpent: Long, val rows: List<BudgetRow>, val daysLeft: Int, val month: YearMonth)

class BudgetsViewModel(private val c: AppContainer) : ViewModel() {
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val state: StateFlow<BudgetsState?> = c.currentMonth.flatMapLatest { ym -> combine(
        c.db.budgets().observeAll(),
        c.db.txn().observeCategoryTotals(Months.startOf(ym), Months.endOf(ym)),
    ) { budgets, totals ->
        val byCat = totals.associate { it.category to it.totalPaise }
        val spent = totals.sumOf { it.totalPaise }
        val total = budgets.firstOrNull { it.key == BudgetEntity.TOTAL }?.let { BudgetRow(it.key, null, spent, it.limitPaise) }
        val rows = budgets.filter { it.key != BudgetEntity.TOTAL }.map { BudgetRow(it.key, Category.of(it.key), byCat[it.key] ?: 0, it.limitPaise) }
            .sortedByDescending { it.spent.toDouble() / it.limit }
        val today = LocalDate.now(Months.zone)
        BudgetsState(total, spent, rows, ym.lengthOfMonth() - today.dayOfMonth + 1, ym)
    } }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun set(key: String, paise: Long?) = viewModelScope.launch { c.repository.setBudget(key, paise) }
}

@Composable
fun BudgetsScreen(vm: BudgetsViewModel, contentPadding: PaddingValues) {
    val k = K.c
    val s = vm.state.collectAsStateWithLifecycle().value
    var editing by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().background(k.bg), contentPadding = contentPadding) {
        item(key = "t") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Budgets", style = KType.title, color = k.ink, modifier = Modifier.weight(1f))
                Row(
                    Modifier.clip(RoundedCornerShape(20.dp)).border(1.dp, k.line, RoundedCornerShape(20.dp)).clickable { adding = true }
                        .heightIn(min = 40.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Add, null, tint = k.ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add", style = KType.smallM, color = k.ink)
                }
            }
        }
        if (s == null) return@LazyColumn
        item(key = "total") {
            val t = s.total
            Row(
                Modifier.padding(horizontal = 20.dp).padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(k.inverse)
                    .clickable { editing = BudgetEntity.TOTAL }.padding(22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (t == null) {
                    Column(Modifier.weight(1f)) {
                        Text("No monthly budget yet", style = KType.section.copy(fontSize = 18.sp), color = k.onInverse)
                        Text("Spent so far in ${Months.short(s.month)}: ${Money.format(s.totalSpent)}. Tap to set a limit.", style = KType.small, color = k.onInverseMuted, modifier = Modifier.padding(top = 4.dp))
                    }
                } else {
                    val f = t.spent.toFloat() / t.limit
                    Box(contentAlignment = Alignment.Center) {
                        Ring(f, if (f > 1f) k.warn else androidx.compose.ui.graphics.Color(0xFF3CCB94), k.onInverseMuted.copy(alpha = 0.35f))
                        Text("${(f * 100).toInt()}%", style = KType.amountM, color = k.onInverse)
                    }
                    Spacer(Modifier.width(20.dp))
                    Column(Modifier.weight(1f)) {
                        val left = t.limit - t.spent
                        Text("${Months.label(s.month).substringBefore(' ')} budget", style = KType.small, color = k.onInverseMuted)
                        Text(if (left >= 0) "${Money.format(left)} left" else "${Money.format(-left)} over", style = KType.amountL.copy(fontSize = 28.sp), color = k.onInverse, modifier = Modifier.padding(top = 2.dp))
                        Text(
                            "of ${Money.format(t.limit)}" + if (left > 0 && s.daysLeft > 0) " · ${Money.format(left / s.daysLeft)} a day for ${s.daysLeft} day${if (s.daysLeft > 1) "s" else ""}" else "",
                            style = KType.small, color = k.onInverseMuted, modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                }
            }
        }
        item(key = "h") { Text("By category", style = KType.section, color = k.ink, modifier = Modifier.padding(horizontal = 20.dp).padding(top = 22.dp, bottom = 10.dp)) }
        if (s.rows.isEmpty()) {
            item(key = "e") {
                EmptyState("No category budgets", "Cap the categories that tend to run away, like food delivery or shopping.", Modifier.padding(horizontal = 20.dp), action = "Add a category budget", onAction = { adding = true })
            }
        }
        items(s.rows, key = { it.key }) { r ->
            val cat = r.category ?: Category.OTHER
            val f = r.spent.toFloat() / r.limit
            val over = f > 1f
            val near = f >= 0.8f && !over
            KCard(Modifier.padding(horizontal = 20.dp, vertical = 5.dp), padding = PaddingValues(16.dp), radius = 18.dp, onClick = { editing = r.key }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategorySwatch(cat)
                    Spacer(Modifier.width(10.dp))
                    Text(cat.label, style = KType.section, color = k.ink, modifier = Modifier.weight(1f))
                    Text(Money.format(r.spent), style = KType.amount.copy(fontSize = KType.small.fontSize), color = k.ink)
                    Text(" / ${Money.format(r.limit)}", style = KType.small, color = k.muted)
                }
                KProgress(f, if (over) k.warn else if (near) k.amber else catColor(cat.color, k.isDark), Modifier.padding(top = 12.dp))
                Text(
                    when {
                        over -> "Over by ${Money.format(r.spent - r.limit)}"
                        near -> "${(f * 100).toInt()}% used · ${Money.format(r.limit - r.spent)} left"
                        else -> "${Money.format(r.limit - r.spent)} left"
                    },
                    style = if (over) KType.smallM else KType.small, color = if (over) k.warn else k.muted, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        item(key = "note") {
            Row(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = 24.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.NotificationsNone, null, tint = k.muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("You'll get a notification at 80% and when a budget runs out. Transfers and card bill payments never count.", style = KType.small, color = k.muted)
            }
        }
    }

    val st = s
    if (adding && st != null) {
        val used = st.rows.map { it.key }.toSet()
        CategoryPicker(Category.entries.filter { it.kind == CategoryKind.EXPENSE && it.name !in used }, onPick = { adding = false; editing = it.name }, onDismiss = { adding = false })
    }
    editing?.let { key ->
        val current = if (key == BudgetEntity.TOTAL) st?.total?.limit else st?.rows?.firstOrNull { it.key == key }?.limit
        AmountDialog(
            title = if (key == BudgetEntity.TOTAL) "Monthly budget" else "${Category.of(key).label} budget",
            initial = current, canRemove = current != null,
            onSave = { vm.set(key, it); editing = null }, onRemove = { vm.set(key, null); editing = null }, onDismiss = { editing = null },
        )
    }
}

@Composable
private fun CategoryPicker(options: List<Category>, onPick: (Category) -> Unit, onDismiss: () -> Unit) {
    val k = K.c
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = k.surface,
        title = { Text("Budget for which category?", style = KType.section) },
        text = {
            FlowRow(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { c -> KChip(c.label, false, onClick = { onPick(c) }, leading = { CategorySwatch(c) }) }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = k.ink) } },
    )
}

@Composable
fun AmountDialog(title: String, initial: Long?, canRemove: Boolean, onSave: (Long) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val k = K.c
    var text by rememberSaveable { mutableStateOf(initial?.let { (it / 100).toString() } ?: "") }
    val paise = Money.parseToPaise(text)
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = k.surface,
        title = { Text(title, style = KType.section) },
        text = {
            Row(
                Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, k.line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("₹", style = KType.amountM, color = k.muted)
                Spacer(Modifier.width(6.dp))
                BasicTextField(
                    text, { v -> text = v.filter { it.isDigit() }.take(9) }, singleLine = true,
                    textStyle = KType.amountM.copy(color = k.ink), cursorBrush = SolidColor(k.ink),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(enabled = paise != null && paise > 0, onClick = { paise?.let(onSave) }) { Text("Save", color = k.ink) } },
        dismissButton = {
            Row {
                if (canRemove) TextButton(onClick = onRemove) { Text("Remove", color = k.warn) }
                TextButton(onClick = onDismiss) { Text("Cancel", color = k.muted) }
            }
        },
    )
}
