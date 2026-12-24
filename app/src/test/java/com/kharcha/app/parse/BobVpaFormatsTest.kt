package com.kharcha.app.parse

import com.kharcha.app.domain.Category
import com.kharcha.app.domain.ParseResult
import com.kharcha.app.domain.ParsedTxn
import org.junit.Assert.assertEquals
import org.junit.Test

/** Bank of Baroda "Cr. to <UPI ID>." debits, where the ID is followed by a full stop. All values are made up. */
class BobVpaFormatsTest {
    private fun bob(vpa: String): ParsedTxn {
        val body = "Rs.70.00 Dr. from A/C XXXXXX1234 and Cr. to $vpa. Ref:100020003000. AvlBal:Rs5000.00(2026:01:01 10:00:00). Not you? Call 18005700/5000-BOB"
        return (SmsParser.parse("JK-BOBSMS-S", body) as ParseResult.Txn).txn
    }

    private fun check(vpa: String, merchant: String, category: Category) {
        val t = bob(vpa)
        assertEquals(vpa, t.vpa)
        assertEquals(merchant, t.merchant)
        assertEquals(category, Categorizer.categorize(t, ""))
    }

    @Test fun phoneOnPaytm() = check("9000012345@ptyes", "UPI ••2345", Category.PEOPLE)
    @Test fun phoneWithSuffix() = check("9000056789-2@ybl", "UPI ••6789", Category.PEOPLE)
    @Test fun phoneOnFamPay() = check("9000011111@fam", "UPI ••1111", Category.PEOPLE)
    @Test fun phoneOnGpayBusinessIsShop() = check("9000022222@okbizaxis", "Google Pay shop ••2222", Category.OTHER)
    @Test fun paytmMerchantHandle() = check("paytm.s1abc2d@pty", "Paytm QR shop ••bc2d", Category.OTHER)
    @Test fun paytmQrOnPtys() = check("paytmqr1abcd2@ptys", "Paytm QR shop ••bcd2", Category.OTHER)
    @Test fun noSpaceBeforeRef() {
        val body = "Rs.70.00 Dr. from A/C XXXXXX1234 and Cr. to 9000012345@ptyes.Ref:100020003000. AvlBal:Rs5000.00(2026:01:01 10:00:00)."
        assertEquals("9000012345@ptyes", (SmsParser.parse("JK-BOBSMS-S", body) as ParseResult.Txn).txn.vpa)
    }

    @Test fun gatewayOnlyIdStillGetsALabel() = assertEquals("UPI ••cfpg", UpiId.parse("cf.pg@ybl")?.label)

    /** Names older versions spelled out from the ID are recognised, so the re-read replaces only those. */
    @Test fun spelledOutNames() {
        assertEquals("blinkit rzp", UpiId.spelledOut("blinkit.rzp@examplebank"))
        assertEquals("paytm sabcd", UpiId.spelledOut("paytm.s1abc2d@pty"))
        assertEquals(null, UpiId.spelledOut("9000012345@ptyes"))
    }

    @Test fun razorpayTagDropped() = check("bigbasket.rzp@examplebank", "Bigbasket", Category.GROCERIES)
}
