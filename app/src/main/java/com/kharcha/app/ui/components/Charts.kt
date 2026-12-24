package com.kharcha.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kharcha.app.ui.theme.K

/**
 * Daily spend bars for one month. Days after today are drawn as a faint baseline.
 * Very large days (e.g. rent) are capped so they don't flatten the rest: they turn orange with a break mark,
 * and the caller explains it when [dailyCap] is exceeded.
 */
@Composable
fun DailyBars(
    values: LongArray, daysInMonth: Int, todayIndex: Int, averagePaise: Long, description: String, modifier: Modifier = Modifier,
) {
    val k = K.c
    val cap = remember(values, averagePaise) { dailyCap(values, averagePaise) }
    Canvas(modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = description }) {
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (daysInMonth - 1)) / daysInMonth
        val h = size.height
        if (averagePaise > 0) {
            val y = h - (averagePaise.toFloat() / cap).coerceAtMost(1f) * h
            drawLine(k.faint, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
        }
        for (i in 0 until daysInMonth) {
            val x = i * (w + gap)
            val v = values.getOrElse(i) { 0L }
            val future = i > todayIndex
            val barH = when {
                future -> 3.dp.toPx()
                v <= 0 -> 3.dp.toPx()
                else -> maxOf(6.dp.toPx(), (v.toFloat() / cap).coerceAtMost(1f) * h)
            }
            val color = when {
                future || v <= 0 -> k.track
                i == todayIndex -> k.green
                v > cap -> k.warn
                else -> k.ink
            }
            drawRoundRect(color, Offset(x, h - barH), Size(w, barH), CornerRadius(minOf(3.dp.toPx(), w / 2)))
            // Break mark: this bar is cut off, so its height can't be compared with the others.
            if (v > cap && !future) drawRect(k.surface, Offset(x, h * 0.16f), Size(w, 3.dp.toPx()))
        }
    }
}

/** Tallest value drawn to scale: ~1.6x the 85th percentile, so one rent payment doesn't hide every other day. */
fun dailyCap(values: LongArray, averagePaise: Long): Long {
    val positive = values.filter { it > 0 }.sorted()
    val p85 = if (positive.isEmpty()) 1L else positive[((positive.size - 1) * 0.85).toInt()]
    return maxOf(p85 * 16 / 10, averagePaise * 2, 1L).coerceAtMost(maxOf(positive.lastOrNull() ?: 1L, 1L))
}

/** One horizontal bar split into category segments. */
@Composable
fun StackedBar(parts: List<Pair<Float, Color>>, modifier: Modifier = Modifier, height: Dp = 12.dp) {
    Row(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.filter { it.first > 0f }.forEach { (w, c) ->
            Box(Modifier.weight(w).fillMaxHeight().background(c))
        }
    }
}

/** Paired bars per month: spent (ink) and received (green). */
@Composable
fun InOutBars(out: List<Long>, inn: List<Long>, description: String, modifier: Modifier = Modifier) {
    val k = K.c
    val max = maxOf((out + inn).maxOrNull() ?: 1L, 1L).toFloat()
    Canvas(modifier.fillMaxWidth().height(128.dp).semantics { contentDescription = description }) {
        val n = out.size
        if (n == 0) return@Canvas
        val slot = size.width / n
        val bar = minOf(14.dp.toPx(), slot / 3.2f)
        val gap = 4.dp.toPx()
        for (i in 0 until n) {
            val cx = slot * i + slot / 2
            val ho = (out[i] / max) * size.height
            val hi = (inn[i] / max) * size.height
            if (ho > 0) drawRoundRect(k.ink, Offset(cx - gap / 2 - bar, size.height - ho), Size(bar, ho), CornerRadius(4.dp.toPx()))
            if (hi > 0) drawRoundRect(k.green, Offset(cx + gap / 2, size.height - hi), Size(bar, hi), CornerRadius(4.dp.toPx()))
        }
    }
}

@Composable
fun Ring(fraction: Float, color: Color, track: Color, modifier: Modifier = Modifier.size(112.dp), stroke: Dp = 12.dp) {
    Canvas(modifier) {
        val s = stroke.toPx()
        val d = size.minDimension - s
        val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
        drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(s))
        val sweep = 360f * fraction.coerceIn(0f, 1f)
        if (sweep > 0f) drawArc(color, -90f, sweep, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
    }
}

/** Simple vertical bars with equal weight (weekday pattern). */
@Composable
fun MiniBars(values: List<Long>, highlight: Int, modifier: Modifier = Modifier) {
    val k = K.c
    val max = maxOf(values.maxOrNull() ?: 1L, 1L).toFloat()
    Canvas(modifier.fillMaxWidth().height(72.dp)) {
        val n = values.size
        val slot = size.width / n
        val bw = slot * 0.5f
        values.forEachIndexed { i, v ->
            val h = maxOf(3.dp.toPx(), v / max * size.height)
            drawRoundRect(
                if (i == highlight) k.green else k.ink.copy(alpha = 0.85f),
                Offset(slot * i + (slot - bw) / 2, size.height - h), Size(bw, h), CornerRadius(4.dp.toPx()),
            )
        }
    }
}
