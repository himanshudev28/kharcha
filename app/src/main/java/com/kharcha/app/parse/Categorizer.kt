package com.kharcha.app.parse

import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.ParsedTxn
import com.kharcha.app.domain.TxnType

/** Keyword-based categories for Indian merchants. Learned user rules are applied before this. */
object Categorizer {

    private val table: List<Pair<Category, List<String>>> = listOf(
        Category.GROCERIES to listOf(
            "blinkit", "grofers", "zepto", "bigbasket", "big basket", "bbnow", "instamart", "dmart", "avenue supermarts", "jiomart",
            "reliance fresh", "reliance smart", "smart bazaar", "more retail", "more supermarket", "spencer", "nature's basket",
            "natures basket", "licious", "freshtohome", "milkbasket", "country delight", "dunzo", "swiggy instamart", "kirana",
            "supermarket", "grocery", "groceries", "vegetable", "fruits", "dairy", "ratnadeep", "star bazaar", "nilgiris",
        ),
        Category.FOOD to listOf(
            "swiggy", "zomato", "eatsure", "eatclub", "box8", "faasos", "behrouz", "dominos", "domino", "pizza", "mcdonald", "kfc",
            "burger king", "burger", "starbucks", "subway", "haldiram", "barbeque", "bbq", "chaayos", "chai point", "cafe coffee day",
            "ccd", "third wave", "blue tokai", "dunkin", "baskin", "naturals ice", "wow momo", "biryani", "restaurant", "resto",
            "cafe", "café", "bakery", "bakers", "sweets", "dhaba", "kitchen", "food", "foods", "eatery", "canteen", "mess", "tiffin",
            "juice", "tea", "coffee", "taco bell", "magnolia", "theobroma", "rebel foods",
        ),
        Category.TRANSPORT to listOf(
            "uber", "ola", "olacabs", "ani technologies", "rapido", "namma yatri", "blusmart", "indrive", "meru", "metro", "dmrc",
            "bmrcl", "mmrda", "bmtc", "best bus", "ksrtc", "msrtc", "fastag", "parking", "toll", "yulu", "bounce", "auto rickshaw",
            "cab", "taxi", "quick ride",
        ),
        Category.FUEL to listOf(
            "petrol", "fuel", "filling station", "service station", "indian oil", "iocl", "hpcl", "hp pay", "bharat petroleum", "bpcl",
            "shell", "nayara", "jio-bp", "jio bp", "reliance petrol", "essar oil", "petroleum",
        ),
        Category.TRAVEL to listOf(
            "irctc", "makemytrip", "make my trip", "goibibo", "cleartrip", "yatra", "ixigo", "easemytrip", "indigo", "interglobe",
            "air india", "vistara", "spicejet", "akasa", "airasia", "redbus", "abhibus", "oyo", "airbnb", "agoda", "booking.com",
            "treebo", "fabhotel", "zostel", "hotel", "resort", "airport", "lounge", "thomas cook",
        ),
        Category.MOBILE to listOf(
            "jio", "reliance jio", "airtel", "bharti", "vodafone", "vi prepaid", "vi postpaid", "vodafone idea", "bsnl", "mtnl",
            "jiofiber", "airtel xstream", "act fibernet", "hathway", "excitel", "tata play", "tatasky", "tata sky", "dish tv", "d2h",
            "sun direct", "recharge", "prepaid", "postpaid", "broadband", "dth",
        ),
        Category.BILLS to listOf(
            "electricity", "bescom", "msedcl", "mahavitaran", "tata power", "adani electricity", "bses", "tneb", "tangedco", "tsspdcl",
            "apspdcl", "cesc", "torrent power", "kseb", "uppcl", "pspcl", "wbsedcl", "jvvnl", "power", "water", "jal board",
            "municipal", "property tax", "gas", "indane", "hp gas", "bharatgas", "bharat gas", "mahanagar gas", "igl", "adani gas",
            "gujarat gas", "piped gas", "bbps", "billdesk", "bill payment", "utility",
        ),
        Category.ENTERTAINMENT to listOf(
            "netflix", "hotstar", "disney", "prime video", "primevideo", "amazon prime", "spotify", "youtube", "sonyliv", "zee5",
            "jiocinema", "jiohotstar", "bookmyshow", "district", "pvr", "inox", "cinepolis", "cinema", "gaana", "wynk",
            "apple.com", "apple services", "google play", "playstation", "steam", "xbox", "audible", "kindle", "dream11", "mpl",
        ),
        Category.HEALTH to listOf(
            "apollo", "pharmeasy", "1mg", "tata 1mg", "netmeds", "medplus", "pharmacy", "chemist", "medical", "medicals", "hospital",
            "clinic", "practo", "dr lal", "lal path", "thyrocare", "diagnostic", "diagnostics", "pathology", "dental", "dentist",
            "healthkart", "cult.fit", "cultfit", "curefit", "gym", "fitness", "max healthcare", "fortis", "manipal", "narayana",
        ),
        Category.PERSONAL_CARE to listOf(
            "urban company", "urbanclap", "salon", "spa", "lakme", "naturals salon", "jawed habib", "looks salon", "barber",
            "parlour", "parlor", "grooming", "nykaa", "purplle", "mamaearth",
        ),
        Category.SHOPPING to listOf(
            "amazon", "amzn", "flipkart", "myntra", "ajio", "meesho", "tata cliq", "tatacliq", "snapdeal", "shopsy", "croma",
            "reliance digital", "vijay sales", "decathlon", "ikea", "pepperfry", "urban ladder", "lenskart", "firstcry",
            "shoppers stop", "lifestyle", "westside", "pantaloons", "max fashion", "zara", "h&m", "uniqlo", "trends", "zudio",
            "bata", "puma", "nike", "adidas", "apple store", "samsung", "mi store", "boat", "store", "mart", "mall", "retail",
            "fashion", "electronics", "jewellers", "tanishq",
        ),
        Category.EDUCATION to listOf(
            "byju", "unacademy", "udemy", "coursera", "vedantu", "upgrad", "physics wallah", "physicswallah", "skillshare",
            "school", "college", "university", "institute", "academy", "tuition", "coaching", "fees", "exam", "books", "bookstore",
        ),
        Category.RENT to listOf(
            "rent", "nobroker", "nestaway", "housing.com", "magicbricks", "maintenance", "society", "apartment", "landlord",
            "brokerage", "mygate", "nobrokerhood", "redbrick", "pg ",
        ),
        Category.EMI to listOf(
            "emi", "loan", "bajaj finserv", "bajaj finance", "home credit", "hdb financial", "tata capital", "kreditbee", "navi",
            "moneyview", "money view", "zestmoney", "lazypay", "simpl", "fibe", "early salary", "cashe", "mandate", "nach", "ach",
        ),
        Category.INSURANCE to listOf(
            "lic", "life insurance", "insurance", "policybazaar", "acko", "go digit", "digit insurance", "hdfc life", "hdfc ergo",
            "icici prudential", "icici lombard", "star health", "care health", "niva bupa", "max life", "sbi life", "bajaj allianz",
            "tata aig", "premium",
        ),
        Category.INVESTMENT to listOf(
            "zerodha", "groww", "upstox", "kuvera", "indmoney", "angel one", "angel broking", "smallcase", "paytm money", "coin by",
            "mutual fund", "sip", "nps", "ppf", "sovereign gold", "demat", "dhan", "5paisa", "motilal", "iccl", "nsccl", "bse ltd",
            "nse clearing", "indian clearing", "fixed deposit", "recurring deposit",
        ),
        Category.GIFTS to listOf(
            "donation", "charity", "temple", "mandir", "gurudwara", "church", "masjid", "trust", "foundation", "ketto", "milaap",
            "give india", "giveindia", "cry", "gift", "giftcard", "gift card", "ferns n petals", "fnp", "igp",
        ),
    )

    private val compiled: List<Pair<Category, Regex>> = table.map { (cat, words) ->
        cat to Regex("(?i)(?<![a-z0-9])(?:" + words.joinToString("|") { Regex.escape(it.trim()) } + ")(?![a-z0-9])")
    }

    private val salary = Regex("(?i)\\bsalary\\b|\\bsal\\b|payroll|\\bsal for\\b|salary credit")
    private val refund = Regex("(?i)refund|reversal|reversed|cashback|cash back|chargeback")
    private val interest = Regex("(?i)\\binterest\\b|\\bint\\.? (?:pd|paid|credit)|dividend")

    /**
     * Rules first (exact brands and shop words), then the offline [model] only when it is confident,
     * then the person heuristic. Unsure → Other, so a wrong guess never hides in a real category.
     */
    fun categorize(p: ParsedTxn, body: String = "", model: MerchantModel? = null): Category {
        if (p.isCardBillPayment) return Category.TRANSFER
        val synthetic = MerchantCleaner.isSynthetic(p.merchant, p.vpa)
        // A label made up from the UPI ID ("Amazon Pay QR shop") is not evidence about the payee.
        val who = listOfNotNull(p.merchant.takeUnless { synthetic }, p.vpa).joinToString(" ")
        if (p.type == TxnType.CREDIT) {
            return when {
                salary.containsMatchIn(body) || salary.containsMatchIn(who) || p.hint == "salary" -> Category.SALARY
                refund.containsMatchIn(body) -> Category.REFUND
                interest.containsMatchIn(body) -> Category.INCOME
                else -> Category.INCOME
            }
        }
        if (p.channel == Channel.ATM) return Category.CASH
        compiled.firstOrNull { it.second.containsMatchIn(who) }?.let { return it.first }
        if (p.channel == Channel.AUTOPAY) {
            compiled.firstOrNull { it.second.containsMatchIn(body) }?.let { return it.first }
            return Category.EMI
        }
        val info = UpiId.parse(p.vpa)
        if (info?.kind == UpiId.Kind.PERSON) return Category.PEOPLE
        // Only real names go to the model: the SMS payee text, or the UPI ID's own words when it has any.
        val realName = p.merchant.takeUnless { synthetic }
        val vpaForModel = p.vpa.takeIf { info?.hasName == true }
        if (realName == null && vpaForModel == null && info != null) return Category.OTHER
        // Model: a confident shop category or PEOPLE wins; a confident "can't tell" stops the person
        // guess from labelling "Om Sai Enterprises" as a person; unsure falls through to the heuristic.
        when (val m = model?.confident(realName, vpaForModel)) {
            null -> Unit
            Category.OTHER -> return Category.OTHER
            else -> return m
        }
        if (looksLikePerson(p)) return Category.PEOPLE
        return Category.OTHER
    }

    /** A UPI payment to a phone-number handle or to a plain two- or three-word name is most likely a person. */
    fun looksLikePerson(p: ParsedTxn): Boolean {
        if (p.channel != Channel.UPI && p.channel != Channel.BANK_TRANSFER && p.channel != Channel.OTHER) return false
        val local = p.vpa?.substringBefore('@')
        if (local != null && local.count { it.isDigit() } >= 10) return true
        val m = p.merchant ?: return false
        if (m.startsWith("UPI ••")) return true
        val words = m.split(' ').filter { it.isNotBlank() }
        if (words.size !in 2..3) return false
        val business = Regex("(?i)\\b(?:store|stores|shop|mart|enterprises?|traders?|services?|solutions?|pvt|ltd|llp|agency|centre|center|medical|hotel|cafe|foods?|kitchen|bazaar|general|industries|technologies|india|retail|pay|payments|merchant)\\b")
        return !business.containsMatchIn(m) && words.all { w -> w.all { it.isLetter() || it == '.' } }
    }
}
