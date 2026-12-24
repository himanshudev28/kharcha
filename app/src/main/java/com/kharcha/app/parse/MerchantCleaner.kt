package com.kharcha.app.parse

/** Turns raw payee text and UPI handles into a display name and a stable key for learned rules. */
object MerchantCleaner {

    private val stopWords = setOf(
        "your", "you", "the", "a/c", "ac", "acct", "account", "bank", "card", "mobile", "rs", "inr", "upi", "imps",
        "neft", "rtgs", "ref", "self", "a", "an", "on", "via", "thru", "linked", "customer", "dear", "user", "beneficiary",
    )
    private val junkPrefix = Regex("(?i)^(?:\\.+|vpa\\s+|upi[-/]\\d+[-/]|upi[-_ ]|mb\\s+\\d+\\s+|pos\\s+\\d*\\s*|ecom\\s+|\\*+)")
    private val junkSuffix = Regex(
        "(?i)(?:\\s+(?:pvt\\.?|private)\\s*(?:ltd\\.?|limited)|\\s+(?:ltd|limited|llp|inc)\\.?|\\s+india|\\s+upi|\\s+ref.*|\\s+on|\\s+[0-9]{5,}.*|[\\s.,;:*_\\-/]+)$",
    )
    private val qrLocal = Regex("(?i)^(?:paytmqr|phonepeqr|bharatpe|gpay-|q\\d|upiqr|mab\\.|ombk\\.|bharatpe\\.|yespay\\.|hdfcbankqr|sbipay|\\d{6,}qr)")

    data class Clean(val display: String?, val vpa: String?)

    fun clean(raw: String?): Clean {
        if (raw.isNullOrBlank()) return Clean(null, null)
        var s = raw.trim()
        val vpaMatch = SmsPatterns.vpa.find(s)
        if (vpaMatch != null && vpaMatch.value.length >= s.length - 2) {
            return Clean(fromVpa(vpaMatch.value), vpaMatch.value.lowercase())
        }
        repeat(3) { s = s.replace(junkPrefix, "").trim() }
        repeat(4) { s = s.replace(junkSuffix, "").trim() }
        s = s.replace(Regex("\\s{2,}"), " ").trim('.', ',', ';', ':', '-', '*', ' ', '(', ')')
        if (s.length < 2) return Clean(null, null)
        if (s.count { it.isLetter() } < 2) return Clean(null, null)
        if (s.lowercase() in stopWords) return Clean(null, null)
        if (Regex("(?i)^(?:a/c|ac|acct|account|card)\\b").containsMatchIn(s)) return Clean(null, null)
        if (s.length > 36) s = s.take(36).substringBeforeLast(' ').ifBlank { s.take(36) }
        return Clean(TextUtil.titleCase(s), null)
    }

    /** Readable label for a UPI ID, via [UpiId] so every screen agrees ("UPI ••2836", "Paytm QR shop ••9k27", "Rahul Sharma"). */
    fun fromVpa(vpa: String): String? = UpiId.parse(vpa)?.label

    /**
     * True when [merchant] carries no human payee name: blank, or just the label [UpiId] derives from
     * the UPI ID (including "UPI ••1234" and "<App> QR shop ••xxxx").
     */
    fun isSynthetic(merchant: String?, vpa: String?): Boolean {
        val m = merchant?.trim()
        if (m.isNullOrEmpty()) return true
        if (m.startsWith("UPI ••") || qrShopLabel.containsMatchIn(m)) return true
        return vpa != null && UpiId.parse(vpa)?.label.equals(m, ignoreCase = true)
    }

    private val qrShopLabel = Regex(" QR shop ••[a-z0-9]{0,4}$", RegexOption.IGNORE_CASE)

    /** Keeps an existing human name; otherwise takes the incoming human name; otherwise whatever label exists. */
    fun betterMerchant(existing: String?, existingVpa: String?, incoming: String?, incomingVpa: String?): String? = when {
        !isSynthetic(existing, existingVpa) -> existing
        !isSynthetic(incoming, incomingVpa) -> incoming
        else -> existing ?: incoming
    }

    /** Both sides have a real name and the names share nothing: two different payees. Synthetic labels never conflict. */
    fun namesClearlyDiffer(aName: String?, aVpa: String?, bName: String?, bVpa: String?): Boolean {
        if (isSynthetic(aName, aVpa) || isSynthetic(bName, bVpa)) return false
        val ta = tokens(aName!!)
        val tb = tokens(bName!!)
        if (ta.isEmpty() || tb.isEmpty()) return false
        return ta.none { x -> tb.any { y -> x == y || (x.length >= 4 && y.length >= 4 && (x.startsWith(y) || y.startsWith(x))) } }
    }

    private fun tokens(s: String) = s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 3 }

    /**
     * Stable key used to remember a payee. A UPI ID wins (renaming a payee never changes it);
     * otherwise the normalised display name.
     */
    fun key(display: String?, vpa: String?): String? {
        vpa?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && '@' in it }?.let { return it }
        val base = display ?: return null
        return base.lowercase().replace(Regex("[^a-z0-9@]+"), " ").trim().ifBlank { null }
    }
}
