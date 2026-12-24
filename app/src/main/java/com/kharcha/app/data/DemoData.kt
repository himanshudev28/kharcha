package com.kharcha.app.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

/**
 * Six months of realistic bank SMS in real Indian formats. They go through the same parser as
 * real messages, so the sample doubles as an end-to-end check. Marked DEMO and removable.
 */
object DemoData {
    private data class M(val name: String, val vpa: String, val min: Int, val max: Int, val weight: Int)

    private val daily = listOf(
        M("SWIGGY", "swiggy@icici", 180, 720, 9), M("ZOMATO", "zomato@hdfcbank", 200, 650, 6),
        M("BLINKIT", "blinkit@hdfcbank", 220, 1400, 6), M("ZEPTO", "zepto@ybl", 150, 900, 4),
        M("UBER INDIA", "uber@axisbank", 140, 480, 5), M("RAPIDO", "rapido@ybl", 45, 160, 4),
        M("CHAI POINT", "chaipoint@ybl", 40, 180, 3), M("AMAZON", "amazon@apl", 299, 3400, 3),
        M("MYNTRA", "myntra@icici", 699, 2600, 1), M("APOLLO PHARMACY", "apollo247@icici", 160, 950, 1),
        M("INDIAN OIL", "iocl.fuel@sbi", 500, 2000, 2), M("BOOKMYSHOW", "bookmyshow@icici", 300, 900, 1),
        M("RAMESH KUMAR", "9876501234@ybl", 50, 400, 2), M("DMART", "dmart@axisbank", 600, 2800, 2),
    )

    private val dfShort = DateTimeFormatter.ofPattern("dd/MM/yy", Locale.ENGLISH)
    private val dfSbi = DateTimeFormatter.ofPattern("ddMMMyy", Locale.ENGLISH)
    private val dfIcici = DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH)

    fun generate(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): List<IncomingSms> {
        val r = Random(42)
        val out = ArrayList<IncomingSms>()
        var bal = 64_000_00L
        fun ts(d: LocalDate, h: Int, m: Int) = d.atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
        fun rs(p: Long) = String.format(Locale.ENGLISH, "%.2f", p / 100.0)
        fun ref() = (100000000000L + r.nextLong(899999999999L)).toString()

        var d = today.minusMonths(6).withDayOfMonth(1)
        while (!d.isAfter(today)) {
            val dom = d.dayOfMonth
            if (dom == 1) {
                val amt = 85_000_00L; bal += amt
                out += IncomingSms("VM-HDFCBK-S", "Update! INR 85,000.00 deposited in HDFC Bank A/c XX4821 on ${d.format(dfIcici).uppercase()} for NEFT Cr-CITI0000001-ACME TECHNOLOGIES-SALARY-CITIN5203.Avl bal INR ${rs(bal)}. Cheque deposits in A/C are subject to clearing", ts(d, 9, 12), demo = true)
            }
            if (dom == 5) {
                bal -= 18_000_00L
                out += IncomingSms("VM-HDFCBK-S", "Sent Rs.18000.00 From HDFC Bank A/C *4821 To NOBROKER RENT On ${d.format(dfShort)} Ref ${ref()} Not You? Call 18002586161/SMS BLOCK UPI to 7308080808", ts(d, 10, 2), demo = true)
            }
            if (dom == 10) {
                out += IncomingSms("AX-ICICIT-S", "ICICI Bank Acc XX093 debited Rs. 5,000.00 on ${d.format(dfIcici)} InfoACH*GROWW MUTUAL FUND SIP.Avl Bal Rs. 41,210.55.To dispute call 18002662", ts(d, 7, 30), demo = true)
            }
            if (dom == 15) {
                out += IncomingSms("VM-HDFCBK-S", "Sent Rs.349.00 From HDFC Bank A/C *4821 To RELIANCE JIO On ${d.format(dfShort)} Ref ${ref()} Not You? Call 18002586161", ts(d, 20, 15), demo = true)
            }
            if (dom == 24) {
                out += IncomingSms("AX-ICICIT-S", "Your account has been debited with Rs 649.00 towards Netflix Entertainment Ser for AutoPay MERCHANTMANDATE. RRN ${ref()}. Avl Bal Rs 38,412.00-ICICI Bank", ts(d, 6, 5), demo = true)
            }
            if (dom == 12) {
                val bill = 4_000_00L + r.nextLong(6_000_00L)
                out += IncomingSms("VM-HDFCBK-S", "Sent Rs.${rs(bill)} From HDFC Bank A/C *4821 To CRED Club On ${d.format(dfShort)} Ref ${ref()}", ts(d, 21, 40), demo = true)
                out += IncomingSms("AX-ICICIT-S", "Payment of Rs ${rs(bill)} has been received on your ICICI Bank Credit Card XX0093 through Bharat Bill Payment System on ${d.format(dfIcici).uppercase()}.", ts(d, 21, 44), demo = true)
            }
            if (dom == 20 && r.nextBoolean()) {
                out += IncomingSms("VM-HDFCBK-S", "Sent Rs.10000.00 From HDFC Bank A/C *4821 To ANANYA SHARMA On ${d.format(dfShort)} Ref ${ref()}", ts(d, 19, 0), demo = true)
                out += IncomingSms("VM-SBIUPI", "Dear SBI UPI User, ur A/cX7710 credited by Rs10000 on ${d.format(dfSbi)} by (Ref no ${ref()})", ts(d, 19, 1), demo = true)
            }
            if (dom == 8 || dom == 22) {
                out += IncomingSms("VM-SBIINB", "Rs.2000.00 withdrawn at SBI ATM S1BN0001 from A/c X7710 on ${d.format(dfSbi)}. Avl Bal Rs.22,140.00", ts(d, 18, 20), demo = true)
            }
            val n = when { r.nextInt(10) < 2 -> 0; r.nextInt(10) < 6 -> 1; r.nextInt(10) < 8 -> 2; else -> 3 }
            repeat(n) {
                val m = pick(r)
                val amt = (m.min + r.nextInt(m.max - m.min + 1)) * 100L
                val h = 8 + r.nextInt(14); val min = r.nextInt(60)
                val body = when (r.nextInt(3)) {
                    0 -> "Sent Rs.${rs(amt)} From HDFC Bank A/C *4821 To ${m.name} On ${d.format(dfShort)} Ref ${ref()} Not You? Call 18002586161/SMS BLOCK UPI to 7308080808"
                    1 -> "INR ${rs(amt)} spent using ICICI Bank Card XX0093 on ${d.format(dfIcici)} on ${m.name}. Avl Limit: INR 1,48,200.00. If not you, call 1800 2662"
                    else -> "Dear UPI user A/C X7710 debited by ${amt / 100}.0 on date ${d.format(dfSbi)} trf to ${m.name} Refno ${ref()}. If not u? call 1800111109. -SBI"
                }
                val sender = when { body.startsWith("Sent") -> "VM-HDFCBK-S"; body.startsWith("INR") -> "AX-ICICIT-S"; else -> "JD-SBIUPI-S" }
                out += IncomingSms(sender, body, ts(d, h, min), demo = true)
            }
            if (r.nextInt(14) == 0) {
                out += IncomingSms("JD-KOTAKB-S", "Received Rs.${rs((300 + r.nextInt(1500)) * 100L)} in your Kotak Bank AC X3333 from rahul.verma@oksbi on ${d.format(dfShort)}.UPI Ref ${ref()}.", ts(d, 13, 10), demo = true)
            }
            d = d.plusDays(1)
        }
        val now = System.currentTimeMillis()
        return out.filter { it.timestamp <= now }.sortedBy { it.timestamp }
    }

    private fun pick(r: Random): M {
        val total = daily.sumOf { it.weight }
        var x = r.nextInt(total)
        for (m in daily) { x -= m.weight; if (x < 0) return m }
        return daily.first()
    }
}
