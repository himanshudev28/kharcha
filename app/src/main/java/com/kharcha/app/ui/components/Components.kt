package com.kharcha.app.ui.components

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kharcha.app.data.TxnEntity
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Money
import com.kharcha.app.domain.Source
import com.kharcha.app.domain.TxnType
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType
import com.kharcha.app.ui.theme.catColor
import com.kharcha.app.util.Months

@Composable
fun KCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    radius: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val k = K.c
    val shape = RoundedCornerShape(radius)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(k.surface)
            .border(1.dp, k.line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = KType.section, color = K.c.ink, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Text(
                action, style = KType.smallM, color = K.c.green,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onAction).padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
fun CategorySwatch(category: Category, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(3.dp)).background(catColor(category.color, K.c.isDark)))
}

/** Rounded tile with the payee's initials, tinted with the category colour. */
@Composable
fun MerchantTile(name: String?, category: Category, size: Dp = 42.dp) {
    val k = K.c
    val color = catColor(category.color, k.isDark)
    val mono = remember(name, category) { monogram(name, category) }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(color.copy(alpha = if (k.isDark) 0.22f else 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(mono, style = KType.monogram, color = color)
    }
}

fun monogram(name: String?, category: Category): String {
    val n = name?.trim().orEmpty()
    if (n.isEmpty() || n.startsWith("UPI ••")) return category.label.take(2)
    val words = n.split(' ', '.', '-').filter { it.isNotBlank() && it[0].isLetterOrDigit() }
    return when {
        words.size >= 2 && words[0].length <= 3 && words[0].all { it.isUpperCase() } -> words[0].take(2)
        words.size >= 2 -> "${words[0][0].uppercaseChar()}${words[1][0].uppercaseChar()}"
        else -> n.take(2).replaceFirstChar { it.uppercaseChar() }.let { if (it.length == 2) it[0] + it[1].lowercase() else it }
    }
}

fun txnTitle(t: TxnEntity): String = t.merchant ?: when {
    t.categoryEnum == Category.CASH -> "Cash withdrawal"
    t.type == TxnType.CREDIT -> "Money received"
    t.vpa != null -> com.kharcha.app.parse.UpiId.parse(t.vpa)?.label ?: "UPI payment"
    else -> t.categoryEnum.label
}

fun txnSignedAmount(t: TxnEntity): String = when {
    !t.counted -> Money.format(t.amountPaise, smartDecimals = true)
    t.type == TxnType.DEBIT -> "−" + Money.format(t.amountPaise, smartDecimals = true)
    else -> "+" + Money.format(t.amountPaise, smartDecimals = true)
}

@Composable
fun TxnRow(t: TxnEntity, onClick: () -> Unit, showTime: Boolean = true, modifier: Modifier = Modifier) {
    val k = K.c
    val cat = t.categoryEnum
    val meta = remember(t) {
        buildList {
            // When comes first: long bank names push the end of this line off the screen.
            if (showTime) add(Months.time(t.timestamp)) else add(Months.date(t.timestamp).let { "${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar { c -> c.uppercase() }}" })
            add(cat.label)
            t.accountLabel?.let { add(it) } ?: t.sourceApp?.let { add(it) } ?: if (t.source == Source.MANUAL) add("Added by you") else Unit
            // The account already carries the bank; show the paying app when it adds information.
            if (t.accountLabel != null) t.sourceApp?.let { add("via $it") }
        }.joinToString(" · ")
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).heightIn(min = 64.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MerchantTile(t.merchant, cat)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(txnTitle(t), style = KType.bodyM, color = k.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(meta, style = KType.tiny, color = k.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                txnSignedAmount(t), style = KType.amount,
                color = when {
                    !t.counted -> k.muted
                    t.type == TxnType.CREDIT -> k.green
                    else -> k.ink
                },
            )
            if (!t.counted) {
                Text(if (t.excluded) "Not counted" else "Transfer · not counted", style = KType.tiny, color = k.muted, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
fun KProgress(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp, marker: Float? = null) {
    val k = K.c
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(k.track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).clip(RoundedCornerShape(height / 2)).background(color))
        if (marker != null && marker in 0f..1f) {
            Row(Modifier.fillMaxWidth()) {
                if (marker > 0f) Spacer(Modifier.weight(marker))
                Box(Modifier.width(2.dp).height(height).background(k.surface))
                if (marker < 1f) Spacer(Modifier.weight(1f - marker))
            }
        }
    }
}

@Composable
fun KChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    val k = K.c
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) k.inverse else k.surface,
        border = if (selected) null else BorderStroke(1.dp, k.line),
        modifier = modifier.heightIn(min = 38.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            leading?.invoke()
            Text(text, style = KType.label, color = if (selected) k.onInverse else k.ink)
        }
    }
}

/**
 * One scrolling row of chips. The selected chip is kept in view with a bit of its neighbour showing,
 * and the edges fade while there is more to scroll to, so no option is hidden without a hint.
 */
@Composable
fun ChipRow(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
    lead: (@Composable () -> Unit)? = null,
) {
    val bg = K.c.bg
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val side = with(density) { 20.dp.roundToPx() }
    val peek = with(density) { 56.dp.roundToPx() }
    val spans = remember { mutableStateMapOf<Int, IntRange>() }
    val span = spans[selected]
    LaunchedEffect(selected, span, scroll.viewportSize) {
        if (span == null || scroll.viewportSize == 0) return@LaunchedEffect
        val left = span.first + side - peek
        val right = span.last + side + peek
        if (left < scroll.value) scroll.animateScrollTo(left.coerceAtLeast(0))
        else if (right > scroll.value + scroll.viewportSize) scroll.animateScrollTo(right - scroll.viewportSize)
    }
    Row(
        modifier.fillMaxWidth()
            .drawWithContent {
                drawContent()
                val w = 36.dp.toPx()
                if (scroll.canScrollForward) drawRect(Brush.horizontalGradient(listOf(bg.copy(alpha = 0f), bg), size.width - w, size.width), Offset(size.width - w, 0f), Size(w, size.height))
                if (scroll.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(bg, bg.copy(alpha = 0f)), 0f, w), Offset.Zero, Size(w, size.height))
            }
            .horizontalScroll(scroll).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        lead?.invoke()
        labels.forEachIndexed { i, label ->
            KChip(
                label, selected = i == selected, onClick = { onSelect(i) },
                modifier = Modifier.onPlaced { val x = it.positionInParent().x.toInt(); spans[i] = x..(x + it.size.width) },
            )
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val k = K.c
    Surface(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(50),
        color = if (enabled) k.inverse else k.track, modifier = modifier.fillMaxWidth().height(56.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text, style = KType.bodyM.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = if (enabled) k.onInverse else k.muted)
        }
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val k = K.c
    Surface(onClick = onClick, shape = RoundedCornerShape(50), color = Color.Transparent, border = BorderStroke(1.dp, k.line), modifier = modifier.height(48.dp)) {
        Box(Modifier.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
            Text(text, style = KType.smallM, color = k.ink)
        }
    }
}

@Composable
fun NoticeRow(
    title: String, body: String, modifier: Modifier = Modifier, badge: String? = null, icon: ImageVector? = null,
    tone: Color = K.c.warn, background: Color = K.c.warnBg, onClick: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val k = K.c
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(background)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (badge != null) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(tone), contentAlignment = Alignment.Center) {
                Text(badge, style = KType.smallM, color = if (k.isDark) k.bg else Color.White, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.width(12.dp))
        } else if (icon != null) {
            Icon(icon, null, tint = tone, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = KType.smallM, color = k.ink)
            Text(body, style = KType.small, color = k.muted)
        }
        if (onDismiss != null) IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Dismiss", tint = k.muted) }
        else if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = k.ink)
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    val k = K.c
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = KType.section, color = k.ink, textAlign = TextAlign.Center)
        Text(body, style = KType.small, color = k.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        if (action != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            SecondaryButton(action, onAction)
        }
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = K.c.ink, valueStyle: TextStyle = KType.amountM) {
    KCard(modifier, padding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), radius = 18.dp) {
        Text(label, style = KType.small, color = K.c.muted)
        Text(value, style = valueStyle, color = valueColor, modifier = Modifier.padding(top = 4.dp), maxLines = 1)
    }
}
