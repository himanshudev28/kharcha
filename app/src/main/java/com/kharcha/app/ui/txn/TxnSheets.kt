@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.kharcha.app.ui.txn

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kharcha.app.AppContainer
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Money
import com.kharcha.app.domain.Source
import com.kharcha.app.domain.TxnType
import com.kharcha.app.parse.MerchantCleaner
import com.kharcha.app.parse.UpiId
import com.kharcha.app.ui.activity.categoriesFor
import com.kharcha.app.ui.components.CategorySwatch
import com.kharcha.app.ui.components.KChip
import com.kharcha.app.ui.components.MerchantTile
import com.kharcha.app.ui.components.PrimaryButton
import com.kharcha.app.ui.components.txnSignedAmount
import com.kharcha.app.ui.components.txnTitle
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.util.Months
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Keyed by payment: a notification can switch the open sheet to another one, and nothing typed for the first may carry over. */
@Composable
fun TxnSheet(c: AppContainer, id: Long, onDismiss: () -> Unit) = key(id) { TxnSheetContent(c, id, onDismiss) }

@Composable
private fun TxnSheetContent(c: AppContainer, id: Long, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var t by remember { mutableStateOf<TxnEntity?>(null) }
    LaunchedEffect(id) { t = c.db.txn().get(id) ?: run { onDismiss(); null } }
    val current = t ?: return
    val k = K.c

    var category by rememberSaveable(id) { mutableStateOf(current.category) }
    var excluded by rememberSaveable(id) { mutableStateOf(current.excluded) }
    var note by rememberSaveable(id) { mutableStateOf(current.note.orEmpty()) }
    var name by rememberSaveable(id) { mutableStateOf(current.merchant.orEmpty()) }
    val isPayee = current.type == TxnType.DEBIT && current.merchantKey != null
    val payeePrefill = remember(id) {
        val placeholder = MerchantCleaner.isSynthetic(current.merchant, current.vpa) && UpiId.parse(current.vpa)?.hasName != true
        if (placeholder) "" else current.merchant.orEmpty()
    }
    var payee by rememberSaveable(id) { mutableStateOf(payeePrefill) }
    var applyAll by rememberSaveable(id) { mutableStateOf(true) }
    var alsoUpdates by remember { mutableIntStateOf(0) }
    var showRaw by rememberSaveable(id) { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(current.merchantKey, category) { alsoUpdates = current.merchantKey?.let { c.repository.otherPaymentsToUpdate(id, it, category) } ?: 0 }

    fun close() = scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = k.surface, dragHandle = null) {
        // The details scroll on their own; Delete and Save stay in reach at the bottom.
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding()) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(top = 12.dp)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(k.line))
            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                MerchantTile(current.merchant, Category.of(category), size = 52.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(txnTitle(current), style = KType.section.copy(fontSize = 18.sp), color = k.ink)
                    Text(Months.full(current.timestamp), style = KType.small, color = k.muted, modifier = Modifier.padding(top = 2.dp))
                }
                Text(txnSignedAmount(current), style = KType.amountL, color = if (current.type == TxnType.CREDIT) k.green else k.ink)
            }

            Row(Modifier.padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoTile(if (current.type == TxnType.DEBIT) "Paid from" else "Received in", listOfNotNull(current.accountLabel, current.channel.label).joinToString(" · ").ifBlank { "—" }, Modifier.weight(1f))
                InfoTile(
                    if (current.balancePaise != null) "Balance after" else "Captured from",
                    current.balancePaise?.let { Money.format(it, decimals = true) } ?: sourceLabel(current),
                    Modifier.weight(1f),
                )
            }

            if (current.type == TxnType.DEBIT && current.sourceApp != null) {
                DetailLine("Paid via ${current.sourceApp}")
            }
            upiDescription(current.vpa)?.let { DetailLine("UPI ID · $it") }

            if (isPayee) {
                Label("Payee name")
                Field(payee, { payee = it.take(60) }, "Name this payee", keyboard = KeyboardOptions(capitalization = KeyboardCapitalization.Words))
            } else if (current.source == Source.MANUAL || current.merchant == null) {
                Label("Name")
                Field(name, { name = it }, "Who was it paid to?")
            }

            Label("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.animateContentSize()) {
                categoriesFor(current.type).forEach { cat ->
                    KChip(cat.label, category == cat.name, onClick = { category = cat.name }, leading = { CategorySwatch(cat) })
                }
            }

            val key = current.merchantKey
            if (key != null && current.type == TxnType.DEBIT && category != current.category) {
                CheckRow(
                    "Always use this for ${current.merchant ?: "this payee"}",
                    if (alsoUpdates > 0) "Updates $alsoUpdates other payment${if (alsoUpdates > 1) "s" else ""} too" else "Future payments will use it",
                    applyAll,
                ) { applyAll = it }
            }
            CheckRow("Don't count in spending", "For transfers to yourself or costs paid back", excluded) { excluded = it }

            Label("Note")
            Field(note, { note = it }, "e.g. Dinner with Priya, split 2 ways")

            current.rawText?.let { raw ->
                Column(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(k.surface2)) {
                    Row(
                        Modifier.fillMaxWidth().clickable { showRaw = !showRaw }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            (if (current.source == Source.NOTIFICATION) "Original notification" else "Original SMS") + (current.sender?.let { " · $it" } ?: ""),
                            style = KType.smallM, color = k.ink, modifier = Modifier.weight(1f),
                        )
                        Icon(if (showRaw) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = k.muted)
                    }
                    if (showRaw) {
                        Text(raw, style = KType.tiny.copy(fontFamily = FontFamily.Monospace, lineHeight = 18.sp), color = k.muted, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
            Row(Modifier.padding(horizontal = 20.dp).padding(top = 10.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(28.dp)).border(1.dp, k.line, RoundedCornerShape(28.dp))
                        .clickable(role = Role.Button, onClickLabel = "Delete transaction") { confirmDelete = true },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.DeleteOutline, "Delete transaction", tint = k.muted) }
                Spacer(Modifier.width(10.dp))
                PrimaryButton("Save", onClick = {
                    scope.launch {
                        c.repository.save(
                            current.copy(
                                category = category, excluded = excluded, note = note.trim().ifBlank { null },
                                merchant = if (!isPayee && (current.source == Source.MANUAL || current.merchant == null)) name.trim().ifBlank { null } else current.merchant,
                            ),
                            applyToMerchant = applyAll,
                        )
                        val key = current.merchantKey
                        val newName = payee.trim().ifBlank { null }
                        val nameChanged = isPayee && newName != null && newName != payeePrefill
                        if (key != null && nameChanged) {
                            // Renames every payment to this payee, past and future. The category is applied to all
                            // of them only if the user asked ("Always use this"); save() above already did that part.
                            val applied = applyAll && category != current.category
                            c.repository.namePayee(key, newName, if (applied) Category.of(category) else Category.OTHER)
                        }
                        close()
                    }
                }, modifier = Modifier.weight(1f))
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this transaction?", style = KType.section) },
            text = { Text("This removes it from Kharcha. To keep it but leave it out of your totals, use “Don't count in spending” instead.", style = KType.small) },
            confirmButton = { TextButton(onClick = { scope.launch { c.repository.delete(current); confirmDelete = false; close() } }) { Text("Delete", color = k.warn) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = k.ink) } },
            containerColor = k.surface,
        )
    }
}

@Composable
private fun DetailLine(text: String) =
    Text(text, style = KType.small, color = K.c.muted, modifier = Modifier.padding(top = 10.dp), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)

/** "paytmqr…k56@paytm (Paytm QR shop)" for the details section. */
private fun upiDescription(vpa: String?): String? {
    val info = UpiId.parse(vpa) ?: return null
    val short = info.vpa.substringBefore('@').let { if (it.length > 12) it.take(8) + "…" + it.takeLast(3) else it } + "@" + info.vpa.substringAfter('@')
    val kind = when (info.kind) {
        UpiId.Kind.SHOP_QR -> "${info.platform.label} QR shop"
        UpiId.Kind.PERSON -> "person · ${info.platform.label}"
        UpiId.Kind.BUSINESS -> "business · ${info.platform.label}"
        UpiId.Kind.UNKNOWN -> info.platform.label
    }
    return "$short ($kind)"
}

private fun sourceLabel(t: TxnEntity) = when (t.source) {
    Source.SMS -> if (t.sourceApp != null) "SMS + ${t.sourceApp}" else "Bank SMS"
    Source.NOTIFICATION -> t.sourceApp ?: "Payment app"
    Source.MANUAL -> "Added by you"
    Source.DEMO -> "Sample data"
}

@Composable
private fun InfoTile(label: String, value: String, modifier: Modifier) {
    val k = K.c
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(k.surface2).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(label, style = KType.tiny, color = k.muted)
        Text(value, style = KType.smallM, color = k.ink, modifier = Modifier.padding(top = 2.dp), maxLines = 2)
    }
}

@Composable
private fun Label(text: String) = Text(text, style = KType.section.copy(fontSize = 14.sp), color = K.c.ink, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))

@Composable
private fun Field(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, keyboard: KeyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)) {
    val k = K.c
    Box(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, k.line, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, style = KType.body, color = k.faint)
        BasicTextField(value, onChange, textStyle = KType.body.copy(color = k.ink), cursorBrush = SolidColor(k.ink), keyboardOptions = keyboard, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun CheckRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val k = K.c
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(12.dp)).toggleable(checked, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = k.green, uncheckedColor = k.muted, checkmarkColor = k.surface))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = KType.smallM, color = k.ink)
            Text(body, style = KType.small, color = k.muted)
        }
    }
}

/** Manual entry for cash and anything the bank never texted about. */
@Composable
fun AddTxnSheet(
    c: AppContainer, onDismiss: () -> Unit, prefillPaise: Long? = null, prefillNote: String? = null, prefillAt: Long? = null,
    onSaved: suspend () -> Unit = {},
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val k = K.c
    var type by rememberSaveable { mutableStateOf(TxnType.DEBIT) }
    var amount by rememberSaveable { mutableStateOf(prefillPaise?.let { Money.format(it, smartDecimals = true).removePrefix("₹").replace(",", "") } ?: "") }
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(Category.FOOD.name) }
    var note by rememberSaveable { mutableStateOf(prefillNote.orEmpty()) }
    var date by rememberSaveable { mutableLongStateOf(prefillAt ?: System.currentTimeMillis()) }
    var pickDate by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val paise = Money.parseToPaise(amount)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = k.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KChip("Spent", type == TxnType.DEBIT, onClick = { type = TxnType.DEBIT; category = Category.FOOD.name })
                KChip("Received", type == TxnType.CREDIT, onClick = { type = TxnType.CREDIT; category = Category.INCOME.name })
            }
            Row(Modifier.padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("₹", style = KType.hero.copy(fontSize = 44.sp), color = k.muted)
                Spacer(Modifier.width(6.dp))
                Box(Modifier.weight(1f)) {
                    if (amount.isEmpty()) Text("0", style = KType.hero.copy(fontSize = 44.sp), color = k.track)
                    BasicTextField(
                        amount, { v -> amount = v.filter { it.isDigit() || it == '.' }.take(12) },
                        textStyle = KType.hero.copy(fontSize = 44.sp, color = k.ink), cursorBrush = SolidColor(k.ink), singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
            }
            Label(if (type == TxnType.DEBIT) "Paid to" else "Received from")
            Field(name, { name = it }, if (type == TxnType.DEBIT) "e.g. Sharma Kirana Store" else "e.g. Rahul")
            Label("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categoriesFor(type).forEach { cat -> KChip(cat.label, category == cat.name, onClick = { category = cat.name }, leading = { CategorySwatch(cat) }) }
            }
            Label("Date")
            Box(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, k.line, RoundedCornerShape(14.dp))
                    .clickable { pickDate = true }.padding(horizontal = 14.dp, vertical = 13.dp),
            ) { Text(Months.dayHeader(Months.date(date)), style = KType.body, color = k.ink) }
            Label("Note")
            Field(note, { note = it }, "Optional")
            PrimaryButton(
                "Add ${if (type == TxnType.DEBIT) "expense" else "income"}",
                enabled = paise != null && paise > 0 && !saving,
                onClick = {
                    val p = paise ?: return@PrimaryButton
                    if (saving) return@PrimaryButton // second tap of a double tap
                    saving = true
                    scope.launch {
                        // In the app's scope, so closing the sheet or locking the app can't stop it half-way.
                        c.appScope.launch { c.repository.addManual(p, type, Category.of(category), name, date, note); onSaved() }.join()
                        state.hide(); onDismiss()
                    }
                },
                modifier = Modifier.padding(top = 22.dp, bottom = 16.dp),
            )
        }
    }
    if (pickDate) {
        val ds = rememberDatePickerState(
            initialSelectedDateMillis = Months.date(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : androidx.compose.material3.SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    ds.selectedDateMillis?.let { sel ->
                        val d = Instant.ofEpochMilli(sel).atZone(ZoneOffset.UTC).toLocalDate()
                        val time = if (d == LocalDate.now(Months.zone)) LocalTime.now(Months.zone) else LocalTime.NOON
                        date = d.atTime(time).atZone(Months.zone).toInstant().toEpochMilli()
                    }
                    pickDate = false
                }) { Text("Done", color = k.ink) }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel", color = k.muted) } },
        ) { DatePicker(ds) }
    }
}
