@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kharcha.app.ui.payees

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kharcha.app.AppContainer
import com.kharcha.app.data.PayeeSummary
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.TxnType
import com.kharcha.app.domain.Money
import com.kharcha.app.parse.MerchantCleaner
import com.kharcha.app.parse.UpiId
import com.kharcha.app.ui.activity.categoriesFor
import com.kharcha.app.ui.components.CategorySwatch
import com.kharcha.app.ui.components.EmptyState
import com.kharcha.app.ui.components.KChip
import com.kharcha.app.ui.components.PrimaryButton
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.util.Months
import kotlinx.coroutines.launch

@Composable
fun PayeesScreen(c: AppContainer, onBack: () -> Unit) {
    val k = K.c
    val list by remember { c.repository.observeUnnamedPayees() }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf<String?>(null) }
    // Keep the sheet's payee even if it leaves the list meanwhile (saved, or re-categorised by a background sync),
    // so the sheet closes with its animation and a half-typed name isn't lost.
    var target by remember { mutableStateOf<PayeeSummary?>(null) }
    val live = list.firstOrNull { it.merchantKey == editing }
    if (editing == null) target = null else if (live != null) target = live

    LazyColumn(Modifier.fillMaxSize().background(k.bg), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "top") {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = k.ink) }
                Text("Name your payees", style = KType.title, color = k.ink)
            }
            Text(
                "Your bank's SMS only shows a UPI ID for these. Name each one once, and its past and future payments update.",
                style = KType.small, color = k.muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
        if (list.isEmpty()) {
            item(key = "empty") { EmptyState("Every payee has a name.", "New unnamed payees will show up here.", Modifier.padding(horizontal = 20.dp)) }
        } else {
            item(key = "summary") {
                Text(
                    "${list.size} payee${if (list.size > 1) "s" else ""} · ${Money.format(list.sumOf { it.totalPaise })} of your spending",
                    style = KType.smallM, color = k.ink, modifier = Modifier.padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 6.dp),
                )
            }
        }
        items(list, key = { it.merchantKey }) { p ->
            PayeeRow(p, onClick = { editing = p.merchantKey }, modifier = Modifier.padding(horizontal = 20.dp))
        }
    }
    target?.let { p -> NameSheet(c, p, onDismiss = { editing = null }) }
}

@Composable
private fun PayeeRow(p: PayeeSummary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val k = K.c
    val info = remember(p.vpa) { UpiId.parse(p.vpa) }
    val sub = remember(p) {
        listOfNotNull(
            info?.platform?.label?.let { if (p.label?.contains(" QR ") == true) "$it QR" else it },
            "${p.count} payment${if (p.count > 1) "s" else ""}",
            "last " + Months.date(p.lastTimestamp).let { "${it.dayOfMonth} ${Months.short(java.time.YearMonth.from(it))}" },
        ).joinToString(" · ")
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "Name this payee", onClick = onClick)
            .heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(k.surface2), contentAlignment = Alignment.Center) {
            Icon(kindIcon(info?.kind), null, tint = k.muted, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.label ?: "Unknown payee", style = KType.bodyM, color = k.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = KType.tiny, color = k.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(Money.format(p.totalPaise), style = KType.amount, color = k.ink)
    }
}

private fun kindIcon(kind: UpiId.Kind?): ImageVector = when (kind) {
    UpiId.Kind.SHOP_QR -> Icons.Rounded.QrCode2
    UpiId.Kind.PERSON -> Icons.Rounded.Person
    else -> Icons.Rounded.Storefront
}

@Composable
private fun NameSheet(c: AppContainer, p: PayeeSummary, onDismiss: () -> Unit) {
    val k = K.c
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val info = remember(p.vpa) { UpiId.parse(p.vpa) }
    val real = info?.hasName == true || !MerchantCleaner.isSynthetic(p.label, p.vpa)
    var name by rememberSaveable(p.merchantKey) { mutableStateOf(if (real) p.label.orEmpty() else "") }
    var category by rememberSaveable(p.merchantKey) { mutableStateOf(if (info?.kind == UpiId.Kind.PERSON) Category.PEOPLE.name else null) }

    fun close() = scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = k.surface) {
        // The category list is long, so it scrolls on its own and Save stays in reach.
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(p.label ?: "Unknown payee", style = KType.section, color = k.ink)
            Text(
                listOfNotNull(p.vpa, Money.format(p.totalPaise)).joinToString(" · "),
                style = KType.small, color = k.muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp, bottom = 16.dp),
            )
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(60) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text("Who is this?") },
                placeholder = { Text("e.g. Sharma Kirana, Raju Chai") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = k.ink, unfocusedBorderColor = k.line, focusedLabelColor = k.ink, unfocusedLabelColor = k.muted,
                    cursorColor = k.ink, focusedTextColor = k.ink, unfocusedTextColor = k.ink,
                ),
            )
            Text("Category", style = KType.section, color = k.ink, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
            // A phone-number ID is most likely a person or yourself, so those two come first.
            // Money moved to your own wallet/account (e.g. your Paytm number) isn't spending.
            val options = remember(info) {
                val all = categoriesFor(TxnType.DEBIT).filter { it != Category.OTHER }
                if (info?.kind == UpiId.Kind.PERSON) listOf(Category.PEOPLE, Category.TRANSFER).let { top -> top + (all - top.toSet()) } else all
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.animateContentSize()) {
                options.forEach { cat ->
                    KChip(
                        if (cat == Category.TRANSFER) "My own account" else cat.label, category == cat.name,
                        onClick = { category = cat.name }, leading = { CategorySwatch(cat) },
                    )
                }
            }
            if (category == Category.TRANSFER.name) {
                Text("Moving money to yourself won't count as spending.", style = KType.small, color = k.muted, modifier = Modifier.padding(top = 8.dp))
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text(
                if (p.count > 1) "Applies to all ${p.count} payments so far, and future ones" else "Applies to this payment and future ones",
                style = KType.small, color = k.muted, modifier = Modifier.padding(top = 12.dp),
            )
            PrimaryButton(
                "Save", enabled = category != null, modifier = Modifier.padding(top = 10.dp),
                onClick = {
                    val cat = category?.let { Category.of(it) } ?: return@PrimaryButton
                    scope.launch {
                        c.repository.namePayee(p.merchantKey, name.trim().ifBlank { null }, cat)
                        close()
                    }
                },
            )
            TextButton(onClick = { close() }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp)) {
                Text("Skip", style = KType.smallM, color = k.muted)
            }
        }
        }
    }
}
