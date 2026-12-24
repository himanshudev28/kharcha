package com.kharcha.app.parse

import com.kharcha.app.parse.UpiId.Kind
import com.kharcha.app.parse.UpiId.Platform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpiIdTest {
    private fun check(vpa: String, kind: Kind, platform: Platform, label: String? = null) {
        val i = UpiId.parse(vpa)!!
        assertEquals("kind of $vpa", kind, i.kind)
        assertEquals("platform of $vpa", platform, i.platform)
        if (label != null) assertEquals("label of $vpa", label, i.label)
    }

    @Test fun paytmQr() = check("paytmqr28100512345678wxyzq19k27@paytm", Kind.SHOP_QR, Platform.PAYTM, "Paytm QR shop ••9k27")
    @Test fun phonepeQr() = check("Q123456789@ybl", Kind.SHOP_QR, Platform.PHONEPE, "PhonePe QR shop ••6789")
    @Test fun bharatpeQr() = check("bharatpe90512345678@yesbankltd", Kind.SHOP_QR, Platform.BHARATPE)
    @Test fun gpayBusinessQr() = check("gpay-11223344556@okbizaxis", Kind.SHOP_QR, Platform.GOOGLE_PAY)
    @Test fun initialsAndDigitsIsPerson() = check("rk4412836@oksbi", Kind.PERSON, Platform.GOOGLE_PAY, "UPI ••2836")
    @Test fun phoneIsPerson() = check("9876543210@ybl", Kind.PERSON, Platform.PHONEPE, "UPI ••3210")
    @Test fun namedPerson() = check("rahul.sharma93@okhdfcbank", Kind.PERSON, Platform.GOOGLE_PAY, "Rahul Sharma")
    @Test fun brand() = check("swiggy@icici", Kind.BUSINESS, Platform.BANK, "Swiggy")
    @Test fun razorpayMerchant() = check("zomato.rzp@axisbank", Kind.BUSINESS, Platform.RAZORPAY)
    @Test fun bhim() = check("ramesh.k@upi", Kind.PERSON, Platform.BHIM)
    @Test fun notAVpa() = assertNull(UpiId.parse("SWIGGY"))
}
