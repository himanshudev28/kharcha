package com.kharcha.app.parse

/**
 * Maps DLT sender headers (e.g. "AX-HDFCBK-S", "VM-SBIUPI", "JM-HDFC-BK") to bank names.
 * The 2-letter operator prefix and the TRAI category suffix (-S/-T/-P/-G) are stripped first.
 */
object BankRegistry {

    private val cores: List<Pair<String, String>> = listOf(
        "HDFCBK" to "HDFC", "HDFCBANK" to "HDFC", "HDFCBN" to "HDFC", "HDFCB" to "HDFC", "HDFC" to "HDFC",
        "SBICRD" to "SBI Card", "SBICARD" to "SBI Card",
        "SBIUPI" to "SBI", "SBIINB" to "SBI", "SBINB" to "SBI", "CBSSBI" to "SBI", "ATMSBI" to "SBI", "SBIPSG" to "SBI", "SBI" to "SBI",
        "ICICIT" to "ICICI", "ICICIB" to "ICICI", "ICICI" to "ICICI",
        "AXISBK" to "Axis", "AXISMR" to "Axis", "AXISCC" to "Axis", "AXIS" to "Axis",
        "KOTAKB" to "Kotak", "KOTAKD" to "Kotak", "KOTAK" to "Kotak", "KMBANK" to "Kotak",
        "PNBSMS" to "PNB", "PNBBNK" to "PNB", "PUNBNK" to "PNB", "PNB" to "PNB",
        "BOBTXN" to "Bank of Baroda", "BOBCRD" to "BOBCARD", "BOBSMS" to "Bank of Baroda", "BOBCARD" to "BOBCARD", "BOB" to "Bank of Baroda",
        "CANBNK" to "Canara", "CANCRD" to "Canara",
        "UNIONB" to "Union Bank", "UBININ" to "Union Bank", "UBOI" to "Union Bank",
        "IDFCBK" to "IDFC First", "IDFCFB" to "IDFC First", "IDFCB" to "IDFC First",
        "INDUSB" to "IndusInd", "INDUSIND" to "IndusInd",
        "YESBNK" to "Yes Bank", "YESBK" to "Yes Bank",
        "FEDBNK" to "Federal", "FEDSMS" to "Federal", "FEDFIB" to "Federal",
        "AUBANK" to "AU Bank", "AUSFBL" to "AU Bank",
        "INDBNK" to "Indian Bank", "INDIANB" to "Indian Bank",
        "CENTBK" to "Central Bank", "CBOI" to "Central Bank",
        "BOIIND" to "Bank of India", "BOI" to "Bank of India",
        "IOBCHN" to "IOB", "IOBBNK" to "IOB",
        "UCOBNK" to "UCO Bank", "MAHABK" to "Bank of Maharashtra",
        "RBLBNK" to "RBL", "RBLBANK" to "RBL", "RBLCRD" to "RBL",
        "SCBANK" to "Standard Chartered", "CITIBK" to "Citi", "HSBCIN" to "HSBC", "AMEXIN" to "Amex",
        "DBSBNK" to "DBS", "SIBSMS" to "South Indian Bank", "KVBANK" to "KVB", "CUBANK" to "City Union", "KARBNK" to "Karnataka Bank",
        "JKBANK" to "J&K Bank", "IDBIBK" to "IDBI", "EQUTAS" to "Equitas", "UJJIVN" to "Ujjivan",
        "PAYTMB" to "Paytm Bank", "AIRBNK" to "Airtel Bank", "IPBMSG" to "IPPB", "IPPBNK" to "IPPB",
        "JUPITR" to "Jupiter", "FIBANK" to "Fi", "ONECRD" to "OneCard", "SLCEIT" to "slice", "SLICE" to "slice",
        "AMZPAY" to "Amazon Pay", "PAYZAP" to "PayZapp", "MOBIKW" to "MobiKwik",
    ).sortedByDescending { it.first.length }

    private val bodyNames: List<Pair<Regex, String>> = listOf(
        "hdfc bank" to "HDFC", "icici bank" to "ICICI", "axis bank" to "Axis", "kotak" to "Kotak",
        "sbi card" to "SBI Card", "sbi credit card" to "SBI Card", "-sbi" to "SBI", "state bank" to "SBI",
        "punjab national" to "PNB", "-pnb" to "PNB", "bank of baroda" to "Bank of Baroda", "bobcard" to "BOBCARD",
        "canara" to "Canara", "union bank" to "Union Bank", "idfc first" to "IDFC First", "indusind" to "IndusInd",
        "yes bank" to "Yes Bank", "federal bank" to "Federal", "au bank" to "AU Bank", "indian bank" to "Indian Bank",
        "central bank" to "Central Bank", "bank of india" to "Bank of India", "payzapp" to "PayZapp",
    ).map { (k, v) -> Regex(Regex.escape(k), RegexOption.IGNORE_CASE) to v }

    /** Header core, e.g. "AX-HDFCBK-S" → "HDFCBK". Returns null for phone numbers. */
    fun core(sender: String?): String? {
        if (sender.isNullOrBlank()) return null
        val s = sender.trim().uppercase()
        val digits = s.count { it.isDigit() }
        if (digits >= 6 && s.count { it.isLetter() } == 0) return null // a personal phone number
        var parts = s.split('-', '_', ' ').filter { it.isNotEmpty() }
        if (parts.size > 1 && parts.first().length == 2) parts = parts.drop(1)
        if (parts.size > 1 && parts.last().length == 1) parts = parts.dropLast(1)
        return parts.joinToString("")
    }

    fun isBusinessSender(sender: String?): Boolean = core(sender)?.any { it.isLetter() } == true

    fun bankFor(sender: String?, body: String): String? {
        val c = core(sender)
        if (c != null) cores.firstOrNull { c.contains(it.first) }?.let { return it.second }
        return bodyNames.firstOrNull { it.first.containsMatchIn(body) }?.second
    }

    fun isKnownBankSender(sender: String?): Boolean {
        val c = core(sender) ?: return false
        return cores.any { c.contains(it.first) }
    }
}
