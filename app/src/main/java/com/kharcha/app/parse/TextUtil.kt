package com.kharcha.app.parse

import com.kharcha.app.domain.Money
import java.text.Normalizer

internal object TextUtil {

    private val ws = Regex("\\s+")

    /** NFKC (turns "𝗌𝗉𝖾𝗇𝗍" styled text into "spent"), no-break spaces, and single-spaced lines. */
    fun normalize(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKC)
            .replace('\u00A0', ' ')
            .replace('\u2013', '-').replace('\u2014', '-')
            .replace(ws, " ")
            .trim()

    private const val CUR = "(?:rs\\.?|inr|₹|usd|eur|gbp|aed|sgd|aud|cad|jpy)"
    private val amountRe = Regex("(?i)(?<![a-z])($CUR)\\s*:?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)")
    private val balanceBefore = Regex(
        "(?i)(?:bal|balance|limit|lmt|avl|avbl|avb|avail|available|due|outstanding|o/s|credit limit)[\\s.:\\-]*(?:is|of)?[\\s.:\\-]*$",
    )
    private val bareVerbAmount = Regex(
        "(?i)\\b(?:debited|credited|debit|credit)\\s+(?:by|with|for|of)\\s+([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\b",
    )

    data class Amount(val paise: Long, val currency: String, val index: Int)

    /** The transaction amount: the first currency amount not labelled as a balance or limit. */
    fun findAmount(text: String): Amount? {
        for (m in amountRe.findAll(text)) {
            val before = text.substring(maxOf(0, m.range.first - 28), m.range.first)
            if (balanceBefore.containsMatchIn(before)) continue
            val paise = Money.parseToPaise(m.groupValues[2]) ?: continue
            if (paise <= 0) continue
            val cur = m.groupValues[1].lowercase().let { if (it.startsWith("rs") || it == "₹") "inr" else it }
            return Amount(paise, cur, m.range.first)
        }
        bareVerbAmount.find(text)?.let { m ->
            val paise = Money.parseToPaise(m.groupValues[1]) ?: return null
            if (paise > 0) return Amount(paise, "inr", m.range.first)
        }
        return null
    }

    fun titleCase(s: String): String {
        val letters = s.filter { it.isLetter() }
        val allCaps = letters.isNotEmpty() && letters.all { it.isUpperCase() }
        val allLower = letters.isNotEmpty() && letters.all { it.isLowerCase() }
        if (!allCaps && !allLower) return s
        return s.lowercase().split(' ').joinToString(" ") { w ->
            if (w.length <= 3 && w in setOf("atm", "upi", "emi", "neft", "imps", "lic", "kfc", "pvr", "sbi", "hdfc", "icici", "irctc", "bsnl", "acko")) w.uppercase()
            else w.replaceFirstChar { it.uppercase() }
        }
    }
}
