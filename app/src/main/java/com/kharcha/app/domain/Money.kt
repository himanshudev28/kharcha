package com.kharcha.app.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/** Indian-style money formatting (lakh/crore grouping), independent of device locale. */
object Money {

    fun parseToPaise(raw: String): Long? {
        val clean = raw.replace(",", "").trim().trimEnd('.')
        if (clean.isEmpty()) return null
        val value = clean.toBigDecimalOrNull() ?: return null
        if (value.signum() < 0) return null
        return value.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    /** ₹1,23,456 (no decimals unless [decimals] or the value has paise and [smartDecimals]). */
    fun format(paise: Long, decimals: Boolean = false, smartDecimals: Boolean = false, sign: Boolean = false): String {
        val negative = paise < 0
        val p = abs(paise)
        val rupees = p / 100
        val rem = p % 100
        val showDec = decimals || (smartDecimals && rem != 0L)
        val body = groupIndian(if (showDec) rupees else ((p + 50) / 100)) +
            if (showDec) "." + rem.toString().padStart(2, '0') else ""
        val prefix = when {
            negative -> "−"
            sign -> "+"
            else -> ""
        }
        return "$prefix₹$body"
    }

    /** ₹950, ₹12.5K, ₹1.2L, ₹3.4Cr: for chart axes and tight tiles. */
    fun compact(paise: Long): String {
        val r = abs(paise) / 100.0
        val s = when {
            r >= 1_00_00_000 -> trim(r / 1_00_00_000) + "Cr"
            r >= 1_00_000 -> trim(r / 1_00_000) + "L"
            r >= 1_000 -> trim(r / 1_000) + "K"
            else -> r.roundToLong().toString()
        }
        return (if (paise < 0) "−₹" else "₹") + s
    }

    private fun trim(v: Double): String {
        val one = (v * 10).roundToLong() / 10.0
        return if (one >= 100 || one == one.toLong().toDouble()) one.toLong().toString() else one.toString()
    }

    fun groupIndian(n: Long): String {
        val s = n.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        var rest = s.dropLast(3)
        val parts = ArrayList<String>()
        while (rest.length > 2) {
            parts.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + last3
    }
}
