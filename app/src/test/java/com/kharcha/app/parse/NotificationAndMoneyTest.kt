package com.kharcha.app.parse

import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Money
import com.kharcha.app.domain.ParseResult
import com.kharcha.app.domain.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAndMoneyTest {

    private val gpay = "com.google.android.apps.nbu.paisa.user"
    private val phonepe = "com.phonepe.app"
    private val paytm = "net.one97.paytm"

    private fun n(pkg: String, title: String?, text: String?) = NotificationParser.parse(pkg, title, text)

    @Test fun gpayPaid() {
        val r = n(gpay, "₹250 paid to Swiggy", "Paid via HDFC Bank ••4821") as ParseResult.Txn
        assertEquals(25_000L, r.txn.amountPaise); assertEquals(TxnType.DEBIT, r.txn.type); assertEquals("Swiggy", r.txn.merchant)
        assertEquals(Category.FOOD, Categorizer.categorize(r.txn))
    }

    @Test fun gpayReceived() {
        val r = n(gpay, "Rahul Sharma sent you ₹500", "Money is in your bank account") as ParseResult.Txn
        assertEquals(TxnType.CREDIT, r.txn.type); assertEquals("Rahul Sharma", r.txn.merchant)
    }

    @Test fun phonepePaid() {
        val r = n(phonepe, "Paid ₹1,128 to Blinkit", "Payment successful") as ParseResult.Txn
        assertEquals(112_800L, r.txn.amountPaise); assertEquals("Blinkit", r.txn.merchant); assertEquals(TxnType.DEBIT, r.txn.type)
    }

    @Test fun phonepeReceived() {
        val r = n(phonepe, "Received ₹900 from Priya", null) as ParseResult.Txn
        assertEquals(TxnType.CREDIT, r.txn.type); assertEquals("Priya", r.txn.merchant)
    }

    @Test fun paytmPaid() {
        val r = n(paytm, "Paid Rs.50 to Chai Point", "From Paytm UPI. UPI Ref 123456789012") as ParseResult.Txn
        assertEquals(5_000L, r.txn.amountPaise); assertEquals("123456789012", r.txn.refNo)
    }

    @Test fun ignoresRequestsAndOffers() {
        assertTrue(n(gpay, "Rahul requested ₹500", "Tap to pay") is ParseResult.Ignored)
        assertTrue(n(phonepe, "Get ₹100 cashback offer", "On your next bill payment") is ParseResult.Ignored)
        assertTrue(n(paytm, "Payment of ₹200 failed", "Money will be refunded") is ParseResult.Ignored)
        assertTrue(n("com.whatsapp", "Rahul", "sent you ₹500") is ParseResult.Ignored)
    }

    @Test fun indianGrouping() {
        assertEquals("₹1,23,456", Money.format(12_345_600))
        assertEquals("₹12,34,567.50", Money.format(123_456_750, decimals = true))
        assertEquals("₹999", Money.format(99_900))
        assertEquals("−₹486", Money.format(-48_600))
        assertEquals("₹1.2L", Money.compact(12_000_000))
        assertEquals("₹47.9K", Money.compact(4_790_000))
        assertEquals(150_000L, Money.parseToPaise("1,500.00"))
    }
}
