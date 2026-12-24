package com.kharcha.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kharcha.app.domain.Money
import com.kharcha.app.ui.theme.K
import com.kharcha.app.ui.theme.KType

/** Donut with small gaps between slices. [values] are any positive weights. */
@Composable
fun DonutChart(
    values: List<Float>, colors: List<Color>, description: String, modifier: Modifier = Modifier.size(150.dp),
    stroke: Dp = 22.dp, center: (@Composable () -> Unit)? = null,
) {
    val k = K.c
    val total = remember(values) { values.sum() }
    Box(modifier.semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val s = stroke.toPx()
            val d = size.minDimension - s
            val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
            if (total <= 0f) {
                drawArc(k.track, 0f, 360f, false, tl, Size(d, d), style = Stroke(s))
                return@Canvas
            }
            val gap = if (values.count { it > 0f } > 1) 2.5f else 0f
            var start = -90f
            values.forEachIndexed { i, v ->
                if (v <= 0f) return@forEachIndexed
                val sweep = v / total * 360f
                drawArc(colors[i % colors.size], start + gap / 2, maxOf(sweep - gap, 0.5f), false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Butt))
                start += sweep
            }
        }
        center?.invoke()
    }
}

private val dayLetters = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val bucketLabels = listOf("12a", "4a", "8a", "12p", "4p", "8p")

/** 7 days x 6 four-hour buckets. Green intensity = spend; empty cells use the track colour. */
@Composable
fun SpendHeatmap(heat: List<LongArray>, description: String, modifier: Modifier = Modifier) {
    val k = K.c
    val max = remember(heat) { maxOf(heat.maxOfOrNull { it.maxOrNull() ?: 0L } ?: 0L, 1L).toFloat() }
    val rowH = 30.dp
    val gapDp = 4.dp
    Column(modifier.fillMaxWidth().semantics { contentDescription = description }) {
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(36.dp))
            Row(Modifier.weight(1f)) {
                bucketLabels.forEach { Text(it, style = KType.tiny, color = k.muted, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f)) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Column(Modifier.width(36.dp), verticalArrangement = Arrangement.spacedBy(gapDp)) {
                dayLetters.forEach { Box(Modifier.height(rowH), contentAlignment = Alignment.CenterStart) { Text(it, style = KType.tiny, color = k.muted, maxLines = 1) } }
            }
            Canvas(Modifier.weight(1f).height(rowH * 7 + gapDp * 6)) {
                val gap = gapDp.toPx()
                val cw = (size.width - gap * 5) / 6
                val ch = rowH.toPx()
                for (r in 0 until 7) for (c in 0 until 6) {
                    val v = heat.getOrNull(r)?.getOrNull(c) ?: 0L
                    val color = if (v <= 0L) k.track else k.green.copy(alpha = (0.18f + 0.82f * Math.pow((v / max).toDouble(), 0.6).toFloat()).coerceIn(0f, 1f))
                    drawRoundRect(color, Offset(c * (cw + gap), r * (ch + gap)), Size(cw, ch), CornerRadius(7.dp.toPx()))
                }
            }
        }
    }
}

/** Balance line with soft area fill, spaced by [days] (epoch days) so gaps between messages show as gaps in time; min / max / latest are marked and labelled below. */
@Composable
fun BalanceLineChart(
    values: List<Long>, days: List<Long>, startLabel: String, endLabel: String, description: String,
    modifier: Modifier = Modifier, color: Color = K.c.green,
) {
    val k = K.c
    val lo = remember(values) { values.minOrNull() ?: 0L }
    val hi = remember(values) { values.maxOrNull() ?: 0L }
    Column(modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = description }) {
            val n = values.size
            if (n < 2 || days.size != n) return@Canvas
            val first = days.first()
            val range = maxOf(days.last() - first, 1L).toFloat()
            val pad = 6.dp.toPx()
            val w = size.width - pad * 2
            val h = size.height - pad * 2
            val span = maxOf(hi - lo, 1L).toFloat()
            fun px(i: Int) = pad + w * (days[i] - first) / range
            fun py(v: Long) = pad + h - (v - lo) / span * h
            val line = Path()
            var prevX = px(0); var prevY = py(values[0])
            line.moveTo(prevX, prevY)
            for (i in 1 until n) {
                val x = px(i); val y = py(values[i])
                val mx = (prevX + x) / 2
                line.cubicTo(mx, prevY, mx, y, x, y)
                prevX = x; prevY = y
            }
            val area = Path().apply {
                addPath(line)
                lineTo(px(n - 1), size.height); lineTo(px(0), size.height); close()
            }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.22f), color.copy(alpha = 0f))))
            drawPath(line, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            val iLo = values.indexOf(lo); val iHi = values.indexOf(hi)
            for (i in setOf(iLo, iHi)) drawCircle(k.surface, 5.dp.toPx(), Offset(px(i), py(values[i]))).also {
                drawCircle(k.muted, 3.dp.toPx(), Offset(px(i), py(values[i])))
            }
            drawCircle(k.surface, 6.dp.toPx(), Offset(px(n - 1), py(values[n - 1])))
            drawCircle(color, 4.dp.toPx(), Offset(px(n - 1), py(values[n - 1])))
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(startLabel, style = KType.tiny, color = k.muted, modifier = Modifier.weight(1f))
            Text(endLabel, style = KType.tiny, color = k.muted)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Low ${Money.compact(lo)}", style = KType.tiny, color = k.muted)
            Text("High ${Money.compact(hi)}", style = KType.tiny, color = k.muted)
        }
    }
}
