package com.kharcha.app.parse

/**
 * Reads a UPI ID (VPA) the way a person would: who is on the other side (a person, a shop's QR
 * code, a known business), which platform issued the ID, and a readable label.
 *
 * Note: the platform of the *payee's* ID says nothing about which app *you* paid with (a Paytm QR
 * can be paid from Google Pay). The paying app is only known from payment-app notifications.
 */
object UpiId {

    enum class Kind { PERSON, SHOP_QR, BUSINESS, UNKNOWN }

    enum class Platform(val label: String) {
        GOOGLE_PAY("Google Pay"), PHONEPE("PhonePe"), PAYTM("Paytm"), AMAZON_PAY("Amazon Pay"), BHIM("BHIM"),
        BHARATPE("BharatPe"), CRED("CRED"), RAZORPAY("Razorpay"), CASHFREE("Cashfree"), PAYU("PayU"),
        MOBIKWIK("MobiKwik"), FREECHARGE("Freecharge"), WHATSAPP("WhatsApp Pay"), SUPER_MONEY("super.money"),
        NAVI("Navi"), JUPITER("Jupiter"), FI("Fi"), SLICE("slice"), POP("POP"), FAMPAY("FamPay"), BANK("Bank"), OTHER("UPI"),
    }

    data class Info(
        val vpa: String,
        val kind: Kind,
        val platform: Platform,
        /** Short readable label for lists, e.g. "Paytm QR shop ••9k27", "Rahul Sharma", "UPI ••2836". */
        val label: String,
        /** A human/brand name could be read from the ID (e.g. "swiggy", "rahul.sharma"), so the classifier can use it. */
        val hasName: Boolean,
    )

    private val handlePlatform: Map<String, Platform> = buildMap {
        listOf("okaxis", "okhdfcbank", "okicici", "oksbi", "okbizaxis", "okbizicici", "okbizhdfc", "okbizsbi").forEach { put(it, Platform.GOOGLE_PAY) }
        listOf("ybl", "ibl", "axl", "yesbank").forEach { put(it, Platform.PHONEPE) }
        listOf("paytm", "pthdfc", "ptsbi", "ptyes", "ptaxis", "paytmbank", "pty", "ptys").forEach { put(it, Platform.PAYTM) }
        put("fam", Platform.FAMPAY)
        listOf("apl", "yapl", "rapl", "amazonpay", "amazon").forEach { put(it, Platform.AMAZON_PAY) }
        put("upi", Platform.BHIM)
        listOf("axisb", "cred", "credaxis").forEach { put(it, Platform.CRED) }
        listOf("ikwik", "mbk").forEach { put(it, Platform.MOBIKWIK) }
        listOf("freecharge", "fcaxis").forEach { put(it, Platform.FREECHARGE) }
        listOf("waicici", "wahdfcbank", "waaxis", "wasbi").forEach { put(it, Platform.WHATSAPP) }
        listOf("superyes", "supermoney").forEach { put(it, Platform.SUPER_MONEY) }
        listOf("naviaxis", "navi").forEach { put(it, Platform.NAVI) }
        put("jupiteraxis", Platform.JUPITER)
        put("fifederal", Platform.FI)
        listOf("sliceaxis", "slc").forEach { put(it, Platform.SLICE) }
        listOf("pop", "yespop").forEach { put(it, Platform.POP) }
        listOf("rzp", "razorpay").forEach { put(it, Platform.RAZORPAY) }
        listOf("cashfree", "cfaxis").forEach { put(it, Platform.CASHFREE) }
        put("payu", Platform.PAYU)
        listOf(
            "sbi", "hdfcbank", "icici", "axisbank", "kotak", "kmbl", "barodampay", "bob", "pnb", "unionbank", "uboi",
            "cnrb", "canarabank", "idfcbank", "idfcfirst", "indus", "federal", "fbl", "aubank", "rbl", "yesbankltd",
            "dbs", "hsbc", "sc", "citi", "boi", "mahb", "centralbank", "iob", "indianbank", "psb", "jkb", "kbl", "kvb",
            "tmb", "dcb", "equitas", "ujjivan", "esaf", "airtel", "jio", "postbank", "ippb",
        ).forEach { put(it, Platform.BANK) }
    }

    // Local parts that are a shop's QR / POS terminal rather than a name.
    private val qrLocal = Regex(
        "^(?:paytmqr|paytm\\.s|phonepeqr|paytm-\\d|ombk\\.|yespay\\.|hdfcbankqr|sbipay|q\\d{6,}|qr\\d|bharatpe|bharatpe\\.|mab[.0-9]|mer\\d|pos\\d|gpay-\\d|stq|yesbankpe|ezetap|mswipe|pinelabs|" +
            "upiqr|dynamicqr|bqr|bpe|hdfcmer|icicimer|sbimops|kmbmer|ibkpos|indqr|merchant\\d)",
        RegexOption.IGNORE_CASE,
    )
    private val razorpayLocal = Regex("\\.rzp$|^rzp", RegexOption.IGNORE_CASE)
    private val phoneLocal = Regex("^(?:\\+?91)?[6-9]\\d{9}(?:-\\d)?$")
    private val nameLike = Regex("^[a-z]{2,}(?:[._][a-z]+){0,2}\\d{0,4}$")
    private val initialsDigits = Regex("^[a-z]{1,4}\\d{4,}$")
    private val businessWords = Regex(
        "(?:store|stores|mart|shop|pay|payment|payments|merchant|foods?|cafe|hotel|medical|pharma|petro|fuel|services|" +
            "enterprise|traders|india|ltd|pvt|bill|recharge|insurance|finance|loan|online|retail|bazaar|kirana)",
        RegexOption.IGNORE_CASE,
    )

    /** Payment-gateway tags inside merchant IDs ("blinkit.rzp"): not part of the shop's name. */
    private val gatewayWords = setOf("rzp", "razorpay", "payu", "cf", "cashfree", "pg")

    private val separators = Regex("[._]")
    private val plainBankHandles = setOf("icici", "hdfcbank", "axisbank", "sbi", "kotak", "yesbankltd")

    /** Prefix-matching fallback in the original map order, so results stay identical to a linear scan. */
    private val handleEntries: List<Map.Entry<String, Platform>> = handlePlatform.entries.toList()

    private const val CACHE_SIZE = 2000
    private val cache = object : LinkedHashMap<String, Info?>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Info?>?) = size > CACHE_SIZE
    }

    fun parse(raw: String?): Info? {
        val vpa = raw?.trim()?.lowercase()?.takeIf { '@' in it && it.length in 4..100 } ?: return null
        synchronized(cache) { if (cache.containsKey(vpa)) return cache[vpa] }
        val info = parseUncached(vpa)
        synchronized(cache) { cache[vpa] = info }
        return info
    }

    private fun parseUncached(vpa: String): Info? {
        val local = vpa.substringBefore('@')
        val handle = vpa.substringAfter('@')
        var platform = handlePlatform[handle] ?: handleEntries.firstOrNull { handle.startsWith(it.key) }?.value ?: Platform.OTHER
        if (local.startsWith("paytmqr") || local.startsWith("paytm-") || local.startsWith("paytm.")) platform = Platform.PAYTM
        if (local.startsWith("bharatpe")) platform = Platform.BHARATPE
        if (razorpayLocal.containsMatchIn(local)) platform = Platform.RAZORPAY
        val tail = local.filter { it.isLetterOrDigit() }.takeLast(4)

        return when {
            qrLocal.containsMatchIn(local) -> Info(vpa, Kind.SHOP_QR, platform, "${platform.label} QR shop ••$tail", hasName = false)
            // A number on a business handle (Google Pay for Business "okbiz…") is a shop, not a person.
            phoneLocal.matches(local) && handle.startsWith("okbiz") ->
                Info(vpa, Kind.SHOP_QR, platform, "${platform.label} shop ••${phoneTail(local)}", hasName = false)
            phoneLocal.matches(local) -> Info(vpa, Kind.PERSON, platform, "UPI ••${phoneTail(local)}", hasName = false)
            initialsDigits.matches(local) -> Info(vpa, Kind.PERSON, platform, "UPI ••$tail", hasName = false)
            nameLike.matches(local) && !businessWords.containsMatchIn(local) && platform != Platform.RAZORPAY &&
                handle !in plainBankHandles && separators.containsMatchIn(local) && titleWords(local).isNotBlank() ->
                Info(vpa, Kind.PERSON, platform, titleWords(local), hasName = true)
            local.count { it.isDigit() } > local.count { it.isLetter() } ->
                Info(vpa, Kind.UNKNOWN, platform, "UPI ••$tail", hasName = false)
            else -> {
                val words = titleWords(local)
                if (words.isBlank()) Info(vpa, Kind.UNKNOWN, platform, "UPI ••$tail", hasName = false)
                else Info(vpa, Kind.BUSINESS, platform, words, hasName = true)
            }
        }
    }

    /** The name parser versions 1 and 2 made by spelling out the ID ("Blinkit Rzp", "Paytm Sfqoo"); used to spot and replace it. */
    fun spelledOut(vpa: String?): String? = vpa?.substringBefore('@')?.split('.', '_', '-')
        ?.map { w -> w.filter { it.isLetter() } }?.filter { it.length >= 2 }?.take(3)?.joinToString(" ")?.ifBlank { null }

    /** Last four digits of the phone number, ignoring a "-2" style suffix. */
    private fun phoneTail(local: String) = local.substringBefore('-').filter { it.isDigit() }.takeLast(4)

    /** "rahul.sharma93" → "Rahul Sharma", "swiggy" → "Swiggy", "zomato-order" → "Zomato Order". */
    fun titleWords(local: String): String =
        local.split('.', '_', '-').map { w -> w.filter { it.isLetter() } }
            .filter { it.length >= 2 && it.lowercase() !in gatewayWords }.take(3)
            .joinToString(" ") { it.lowercase().replaceFirstChar { c -> c.uppercase() } }
}
