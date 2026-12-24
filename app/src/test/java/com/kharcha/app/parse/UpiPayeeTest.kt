package com.kharcha.app.parse

import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.ParseResult
import com.kharcha.app.domain.ParsedTxn
import com.kharcha.app.domain.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpiPayeeTest {
    private fun parse(body: String): ParsedTxn {
        val r = SmsParser.parse("VM-BOBSMS-S", body)
        assertTrue("Expected txn but got $r", r is ParseResult.Txn)
        return (r as ParseResult.Txn).txn
    }

    @Test fun bobQrDebit() {
        val t = parse("Rs.150.00 Dr. from A/C XXXXXX4821 and Cr. to paytmqr28100512345678wxyzq19k27@paytm. Ref:111122223333. AvlBal:Rs18420.75(2026:01:01 10:00:00). Not you? Call 18005700/5000-BOB")
        assertEquals(TxnType.DEBIT, t.type)
        assertEquals(15_000L, t.amountPaise)
        assertEquals("4821", t.last4)
        assertEquals(1_842_075L, t.balancePaise)
        assertEquals("paytmqr28100512345678wxyzq19k27@paytm", t.vpa)
        assertEquals("Paytm QR shop ••9k27", t.merchant)
        assertEquals(Category.OTHER, Categorizer.categorize(t))
    }

    @Test fun bobUpiIdDebit() {
        val t = parse("Rs.1.00 Dr. from A/C XXXXXX4821 and Cr. to rk4412836@oksbi. Ref:444455556666. AvlBal:Rs18940.75(2026:01:01 10:00:00). Not you? Call 18005700/5000-BOB")
        assertEquals(TxnType.DEBIT, t.type)
        assertEquals(100L, t.amountPaise)
        assertEquals("4821", t.last4)
        assertEquals(1_894_075L, t.balancePaise)
        assertEquals("rk4412836@oksbi", t.vpa)
        assertEquals("UPI ••2836", t.merchant)
        assertEquals("444455556666", t.refNo)
        assertEquals(Category.PEOPLE, Categorizer.categorize(t))
    }

    @Test fun bobCredit() {
        val t = parse("Rs.500.00 Cr. to A/C XXXXXX4821 from vpa 9876543210@ybl (UPI Ref:123456789012). AvlBal:Rs18920.75(2026:01:01 10:00:00). Not you? Call 18005700/5000-BOB")
        assertEquals(TxnType.CREDIT, t.type)
        assertEquals(50_000L, t.amountPaise)
        assertEquals("4821", t.last4)
        assertEquals(1_892_075L, t.balancePaise)
        assertEquals("9876543210@ybl", t.vpa)
        assertEquals("UPI ••3210", t.merchant)
    }

    @Test fun fromVpaDelegatesToUpiId() {
        assertEquals("Rahul Sharma", MerchantCleaner.fromVpa("rahul.sharma@okaxis"))
        assertEquals("UPI ••2836", MerchantCleaner.fromVpa("rk4412836@oksbi"))
        assertEquals("Swiggy", MerchantCleaner.fromVpa("swiggy@icici"))
    }

    @Test fun keyPrefersVpaAndIsStable() {
        val vpa = "Paytmqr281@paytm"
        assertEquals("paytmqr281@paytm", MerchantCleaner.key("Raj Kirana", vpa))
        assertEquals(MerchantCleaner.key("Paytm QR shop ••9k27", vpa), MerchantCleaner.key("Raj Kirana Store", vpa))
        assertEquals("raj kirana", MerchantCleaner.key("Raj Kirana", null))
        assertNull(MerchantCleaner.key(null, null))
    }

    @Test fun syntheticDetection() {
        assertTrue(MerchantCleaner.isSynthetic(null, null))
        assertTrue(MerchantCleaner.isSynthetic("UPI ••2836", "rk4412836@oksbi"))
        assertTrue(MerchantCleaner.isSynthetic("Paytm QR shop ••9k27", null))
        assertTrue(MerchantCleaner.isSynthetic("Swiggy", "swiggy@icici"))
        assertFalse(MerchantCleaner.isSynthetic("Raj Kirana Store", "paytmqr281@paytm"))
    }

    @Test fun betterMerchantPrefersHumanName() {
        val v = "paytmqr281@paytm"
        assertEquals("Raj Kirana Store", MerchantCleaner.betterMerchant("Paytm QR shop ••1281", v, "Raj Kirana Store", null))
        assertEquals("Raj Kirana Store", MerchantCleaner.betterMerchant(null, v, "Raj Kirana Store", null))
        assertEquals("Raj Kirana Store", MerchantCleaner.betterMerchant("Raj Kirana Store", v, "Other Name", null))
        assertEquals("Paytm QR shop ••1281", MerchantCleaner.betterMerchant("Paytm QR shop ••1281", v, null, null))
    }

    @Test fun namesDifferOnlyWhenBothReal() {
        assertFalse(MerchantCleaner.namesClearlyDiffer("UPI ••2836", "rk4412836@oksbi", "Raj Kirana", null))
        assertFalse(MerchantCleaner.namesClearlyDiffer("Raj Kirana", null, "Raj Kirana Store", null))
        assertTrue(MerchantCleaner.namesClearlyDiffer("Raj Kirana", null, "Swiggy", null))
    }

    private fun p(merchant: String?, vpa: String?) =
        ParsedTxn(10_000, TxnType.DEBIT, merchant, vpa, null, null, Channel.UPI, null, null)

    @Test fun personVpaIsPeople() {
        assertEquals(Category.PEOPLE, Categorizer.categorize(p("Rahul Sharma", "rahul.sharma@okaxis")))
        assertEquals(Category.PEOPLE, Categorizer.categorize(p("UPI ••3210", "9876543210@ybl")))
    }

    @Test fun shopQrWithoutNameIsOther() {
        assertEquals(Category.OTHER, Categorizer.categorize(p("Paytm QR shop ••9k27", "paytmqr28100512345678wxyzq19k27@paytm")))
        // The synthetic platform name must not trigger keyword rules ("Amazon Pay QR shop" is not shopping).
        assertEquals(Category.OTHER, Categorizer.categorize(p("Amazon Pay QR shop ••1234", "q1234567@apl")))
    }

    @Test fun shopQrWithRealNameUsesRules() {
        assertEquals(Category.GROCERIES, Categorizer.categorize(p("Raj Kirana Store", "paytmqr281@paytm")))
    }
}
