package com.kharcha.app.parse

import com.kharcha.app.domain.Category
import com.kharcha.app.domain.Channel
import com.kharcha.app.domain.ParseResult
import com.kharcha.app.domain.ParsedTxn
import com.kharcha.app.domain.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SmsParserTest {

    private fun txn(sender: String, body: String): ParsedTxn {
        val r = SmsParser.parse(sender, body)
        if (r !is ParseResult.Txn) fail("Expected a transaction but got $r for: $body")
        return (r as ParseResult.Txn).txn
    }

    private fun ignored(sender: String, body: String) {
        val r = SmsParser.parse(sender, body)
        assertTrue("Expected ignored but got $r for: $body", r is ParseResult.Ignored)
    }

    private fun check(
        sender: String, body: String, paise: Long, type: TxnType, merchant: String? = null, last4: String? = null,
        channel: Channel? = null, balance: Long? = null, ref: String? = null, category: Category? = null,
    ): ParsedTxn {
        val t = txn(sender, body)
        assertEquals("amount: $body", paise, t.amountPaise)
        assertEquals("type: $body", type, t.type)
        if (merchant != null) assertEquals("merchant: $body", merchant, t.merchant)
        if (last4 != null) assertEquals("last4: $body", last4, t.last4)
        if (channel != null) assertEquals("channel: $body", channel, t.channel)
        if (balance != null) assertEquals("balance: $body", balance, t.balancePaise)
        if (ref != null) assertEquals("ref: $body", ref, t.refNo)
        if (category != null) assertEquals("category: $body", category, Categorizer.categorize(t, body))
        return t
    }

    private fun checkU(
        sender: String, body: String, paise: Long, type: TxnType, merchant: String? = null, last4: String? = null,
        channel: Channel? = null, balance: Long? = null, ref: String? = null, category: Category? = null,
    ) { check(sender, body, paise, type, merchant, last4, channel, balance, ref, category) }

    // ---------- HDFC ----------
    @Test fun hdfcUpiSent() = check(
        "VM-HDFCBK-S",
        "Sent Rs.15000.00 From HDFC Bank A/C *1234 To TEST MERCHANT PVT LTD On 01/01/26 Ref 567890567890 Not You? Call 18005556789/SMS BLOCK UPI to 7305556789",
        1_500_000, TxnType.DEBIT, merchant = "Test Merchant", last4 = "1234", ref = "567890567890",
    ).let { assertEquals("HDFC", it.bank) }

    @Test fun hdfcUpiDebitToVpa() = checkU(
        "AD-HDFCBK", "Rs.500.00 debited from A/c XX1234 on 20-Oct-25 to swiggy@icici (UPI Ref No 123456789012)",
        50_000, TxnType.DEBIT, merchant = "Swiggy", last4 = "1234", channel = Channel.UPI, ref = "123456789012", category = Category.FOOD,
    )

    @Test fun hdfcCreditCardSpend() = checkU(
        "CP-HDFCBK-S",
        "Spent Rs.572.25 On HDFC Bank Card 0000 At ..SAMPLE CAFE HOUSE On 2026-11-22:08:26:20.Not You? To Block+Reissue Call 0000000000/SMS BLOCK CC 0000 to 0000000000",
        57_225, TxnType.DEBIT, merchant = "Sample Cafe House", last4 = "0000", category = Category.FOOD,
    )

    @Test fun hdfcCcViaUpi() = checkU(
        "AX-HDFCBK-S",
        "A transaction of Rs. 2,379.11 was made using your HDFC Bank Pixel Play Credit Card at credpay.redbus@axis via UPI 000000000000 on 16/11/26 at 21:37. Not you? Block your Card: or SMS BLOCKPCC 0000 to 1800000000",
        237_911, TxnType.DEBIT, channel = Channel.CREDIT_CARD, category = Category.TRAVEL,
    )

    @Test fun hdfcSalaryNeft() = checkU(
        "VM-HDFCBK",
        "Update! INR 85,000.00 deposited in HDFC Bank A/c XX9999 on 30-MAR-26 for NEFT Cr-CITI0100000-ACME TECHNOLOGIES-PERSON NAME-CITIN99999999999.Avl bal INR 1,08,000.00. Cheque deposits in A/C are subject to clearing",
        8_500_000, TxnType.CREDIT, merchant = "Acme Technologies", last4 = "9999", balance = 10_800_000,
    )

    @Test fun hdfcUpiReceived() = checkU(
        "JM-HDFC-BK",
        "Credit Alert! Rs.500.00 credited to HDFC Bank A/c XX1234 on 12-01-24 from VPA rahul.verma@ybl (UPI 400112233445)",
        50_000, TxnType.CREDIT, merchant = "Rahul Verma", ref = "400112233445",
    )

    @Test fun hdfcNetbanking() = checkU(
        "VM-HDFCBK", "Payment Successful! Rs. 12345.67 from A/c ****4321 to ACMEPAYMENTS via HDFC Bank NetBanking. Not you?Call 18002586161",
        1_234_567, TxnType.DEBIT, merchant = "Acmepayments", last4 = "4321",
    )

    // ---------- SBI ----------
    @Test fun sbiDebit() = checkU(
        "AD-SBINB-S", "Rs.500.00 debited from A/c X0000 on 13Sep25. Avl Bal Rs.1000. If not done by you, contact customer care.",
        50_000, TxnType.DEBIT, last4 = "0000", balance = 100_000,
    )

    @Test fun sbiUpiNoCurrency() = checkU(
        "VM-SBIUPI",
        "Dear UPI user A/C X1234 debited by 150.0 on date 12Jan24 trf to ZOMATO Refno 400112233445. If not u? call 1800111109. -SBI",
        15_000, TxnType.DEBIT, merchant = "Zomato", last4 = "1234", ref = "400112233445", category = Category.FOOD,
    )

    @Test fun sbiImpsCredit() = checkU(
        "VM-CBSSBI-S",
        "Dear Customer, Your a/c no. XXXXXXXX1234 is credited by Rs.2500.50 on 12-11-26 by a/c linked to mobile XXXXXXXXXX-SAMPLE USER (IMPS Ref no 510048508040).If not done by you, call 1800000000. -SBI",
        250_050, TxnType.CREDIT, last4 = "1234", ref = "510048508040",
    )

    @Test fun sbiCardSpendAt() = check(
        "JD-SBICRD-S",
        "Rs.499.00 spent on your SBI Credit Card ending with 1234 at JIOPOSTPAID on 15/11/26. Trxn. not done by you? Report at https://sbicard.com/Dispute",
        49_900, TxnType.DEBIT, merchant = "Jiopostpaid", last4 = "1234", channel = Channel.CREDIT_CARD,
    ).let { assertEquals("SBI Card", it.bank) }

    @Test fun sbiCardBillPaymentIsTransfer() {
        val t = check(
            "JD-SBICRD-S", "Your payment of Rs.1,644.55 has been credited to your SBI Credit Card ending with 5667. Your available limit is Rs.48,355.45.",
            164_455, TxnType.CREDIT,
        )
        assertTrue(t.isCardBillPayment)
        assertEquals(Category.TRANSFER, Categorizer.categorize(t))
    }

    @Test fun sbiMathSansNormalised() = checkU(
        "JD-SBICRD-S", "Rs.259.00 𝗌𝗉𝖾𝗇𝗍 𝗈𝗇 𝗒𝗈𝗎𝗋 𝖲𝖡𝖨 𝖢𝗋𝖾𝖽𝗂𝗍 𝖢𝖺𝗋𝖽 ending with 1234 on 15Jan26. Your available limit is Rs.1,235.00.",
        25_900, TxnType.DEBIT, last4 = "1234",
    )

    // ---------- ICICI ----------
    @Test fun iciciUpiDebit() = checkU(
        "AX-ICICIT-S",
        "ICICI Bank Acct XX051 debited for Rs 180.00 on 10-Nov-25; DINDUGAL ORIGIN credited. UPI:568069174081. Call 18002662 for dispute. SMS BLOCK 051 to 9215676766. 06:33 PM",
        18_000, TxnType.DEBIT, merchant = "Dindugal Origin", last4 = "051", ref = "568069174081",
    )

    @Test fun iciciDominos() = checkU(
        "JD-ICICIB", "ICICI Bank Acct XX280 debited for Rs 598.10 on 02-Jun-26; Dominos Pizza credited. UPI:207554339160.",
        59_810, TxnType.DEBIT, merchant = "Dominos Pizza", category = Category.FOOD,
    )

    @Test fun iciciAutoLoanInfo() = checkU(
        "AX-ICICIT-S",
        "ICICI Bank Acc XX342 debited Rs. 8,927.00 on 07-Jun-26 InfoBIL*Auto Loan.Avl Bal Rs. 1,248.78.To dispute call 18002662 or SMS BLOCK 342 to 9215676766",
        892_700, TxnType.DEBIT, merchant = "Auto Loan", balance = 124_878, category = Category.EMI,
    )

    @Test fun iciciAtmAvb() = checkU(
        "AX-ICICIT-S", "ICICI Bank Acc XX771 debited Rs. 10,000.00 on 20-Jan-26 NFS*CASH WDL*. Avb Bal Rs. 3,943.84.",
        1_000_000, TxnType.DEBIT, channel = Channel.ATM, balance = 394_384, category = Category.CASH,
    )

    @Test fun iciciSalaryInfo() = checkU(
        "AX-ICICIT-S",
        "ICICI Bank Account XX566 credited:Rs. 18,832.00 on 28-Feb-25. Info INF*000169831922*IQBO SAL FE. Available Balance is Rs. 28,076.14.",
        1_883_200, TxnType.CREDIT, balance = 2_807_614, category = Category.SALARY,
    )

    @Test fun iciciCardSpendOn() = check(
        "AX-ICICIT-S", "INR 500.00 spent using ICICI Bank Card XX5678 on 06-Sep-25 on Swiggy. Avl Limit: INR 1,50,000.00.",
        50_000, TxnType.DEBIT, merchant = "Swiggy", last4 = "5678", category = Category.FOOD,
    ).let { assertNull(it.balancePaise) }

    @Test fun iciciForeignCurrencyNeedsReview() {
        val r = SmsParser.parse("AX-ICICIT-S", "USD 11.80 spent using ICICI Bank Card XX7004 on 03-Sep-25 on 1xJetBrains AI . Avl Limit: INR 17,95,899.53")
        assertTrue(r is ParseResult.NeedsReview)
    }

    @Test fun iciciAutopayNetflix() = checkU(
        "AX-ICICIT-S",
        "Your account has been debited with Rs 649.00 towards Netflix Entertainment Ser for AutoPay MERCHANTMANDATE. RRN 421723106963. Avl Bal Rs 10,000.00-ICICI Bank",
        64_900, TxnType.DEBIT, channel = Channel.AUTOPAY, ref = "421723106963", category = Category.ENTERTAINMENT,
    )

    @Test fun iciciCardBillReceived() {
        val t = txn("AX-ICICIT-S", "Payment of Rs 26,266.00 has been received on your ICICI Bank Credit Card XX9006 through Bharat Bill Payment System on 06-DEC-25.")
        assertTrue(t.isCardBillPayment)
    }

    // ---------- Axis ----------
    @Test fun axisMerchantBeforeDate() = checkU(
        "AD-AXISBK-S",
        "INR 209.00 debited from A/c no. XX0023 on BURGRILL 04-12-2025 13:13:27 IST. Avl bal: INR 5,000.00. Not you? SMS BLOCKCARD XX0023 to +919951860002 - Axis Bank",
        20_900, TxnType.DEBIT, merchant = "Burgrill", balance = 500_000,
    )

    @Test fun axisCardMultiline() = checkU(
        "AD-AXISBK-S",
        "Spent INR 623 \nAxis Bank Card no. XX1234\n24-10-26 11:07:10 IST at \nSWIGGY FOOD. \nAvl Limit: INR 50999.49\nNot you? SMS BLOCK 1234 to +919951860002",
        62_300, TxnType.DEBIT, merchant = "Swiggy Food", last4 = "1234", category = Category.FOOD,
    )

    @Test fun axisUpiP2m() = checkU(
        "AD-AXISBK", "INR 350.00 debited A/c no. XX1234 15-03-24, 14:22:11 UPI/P2M/407512345678/UBER INDIA Not you? SMS BLOCKUPI Cust ID to 919951860002 Axis Bank",
        35_000, TxnType.DEBIT, merchant = "Uber", category = Category.TRANSPORT,
    )

    // ---------- Kotak ----------
    @Test fun kotakSentQr() = check(
        "JD-KOTAKB-S", "Sent Rs.100.00 from Kotak Bank AC X5678 to phonepeqr123456789xyz@ybl on 15-10-25.UPI Ref 9876543210. Not you, https://kotak.com/KBANKT/Fraud",
        10_000, TxnType.DEBIT, last4 = "5678", channel = Channel.UPI, ref = "9876543210",
    ).let { assertEquals("PhonePe QR shop ••9xyz", it.merchant) }

    @Test fun kotakSentPerson() = checkU(
        "VM-KOTAKD-S", "Sent Rs.51.00 from XXXXXX9722 to DINESHBHAI RAMJIBHAI on 30/04/2026. UPI ref no. 648604626824. Not you? Tap https://kotk.in/KOTAKD/x to report -Kotak",
        5_100, TxnType.DEBIT, merchant = "Dineshbhai Ramjibhai", last4 = "9722", category = Category.PEOPLE,
    )

    @Test fun kotakReceived() = checkU(
        "JD-KOTAKB-S", "Received Rs.250.00 in your Kotak Bank AC X3333 from john.doe@oksbi on 14-10-25.UPI Ref 2222222222.",
        25_000, TxnType.CREDIT, merchant = "John Doe", last4 = "3333",
    )

    @Test fun kotakAtm() = checkU(
        "TX-KOTAKB-S", "Rs.1900.00 withdrawn via Kotak Debit Card XX01111 on 15/10/2026 at S1BN000000001. Avl Bal Rs.5000.27",
        190_000, TxnType.DEBIT, channel = Channel.ATM, merchant = "ATM withdrawal", balance = 500_027,
    )

    // ---------- Others ----------
    @Test fun pnbDebit() = checkU(
        "PNBSMS", "A/c X0000 debited INR 125.00 Dt 01-01-26 12:00:00 to Swiggy thru UPI:000000000001..Bal INR 9000.00-PNB",
        12_500, TxnType.DEBIT, merchant = "Swiggy", balance = 900_000,
    )

    @Test fun pnbCredit() = checkU(
        "PNBSMS", "A/c X0000 credited for INR 125.00 on 01-01-2026 by Example Shop thru UPI.Avl INR 9000.00(UPI:000000000001).-PNB",
        12_500, TxnType.CREDIT, merchant = "Example Shop",
    )

    @Test fun bobDebit() = checkU(
        "BOBTXN", "Rs.80.00 Dr. from A/c XX123456 on 12-11-2024. AvlBal:Rs1234.56cx. Ref:52211012345 -Bank of Baroda",
        8_000, TxnType.DEBIT, last4 = "3456", balance = 123_456, ref = "52211012345",
    )

    @Test fun bobCardSpend() = checkU(
        "BOBCRD", "ALERT: INR 1,500.00 is spent on your BOBCARD ending 1234 at AMAZON on 25-11-2024 10:30:00. Available credit limit is Rs 42,981.46 -Bank of Baroda",
        150_000, TxnType.DEBIT, merchant = "Amazon", last4 = "1234", category = Category.SHOPPING,
    )

    @Test fun canaraDebit() = checkU(
        "CANBNK", "Dear Customer, Acct XXX456 Dr. Rs. 75.50 on 07/07/26 to CITY CAFE; UPI: 987654321098; Bal INR 9,876.54.Not you? SMS BLOCKUPI to XXXXXXXXXX-CanaraBank",
        7_550, TxnType.DEBIT, merchant = "City Cafe", ref = "987654321098", balance = 987_654, category = Category.FOOD,
    )

    @Test fun canaraCredit() = checkU(
        "CANBNK", "A/c XX123 Cr INR 2,500.00 on 30/11/26 from TEST EMPLOYER; NEFT: N334260123456789; Bal INR 7,500.00-CanaraBank",
        250_000, TxnType.CREDIT, merchant = "Test Employer",
    )

    @Test fun unionDebit() = checkU(
        "UNIONB", "Union Bank of India A/c*1234 Dr Rs166.00 on 15-11-26 21:26 by MB 6600000000 SAMPLE STORE, Bal Rs137.57 Not U?Call 18002333",
        16_600, TxnType.DEBIT, merchant = "Sample Store", last4 = "1234", balance = 13_757,
    )

    @Test fun idfcDebit() = checkU(
        "AX-IDFCFB-S", "Your A/c XX4614 debited by Rs. 1,172.06 on 15/01/26; REDBUS credited. RRN 060649915527. Available balance Rs. 9,134.15. Team IDFC FIRST Bank",
        117_206, TxnType.DEBIT, merchant = "Redbus", category = Category.TRAVEL,
    )

    @Test fun indusindToVpa() = checkU(
        "VM-INDUSB-S", "A/c *XX1234 debited by Rs 1234.00 towards xxxx.yyyy@icici. RRN: 510048508040. Not You? call 18602677777- IndusInd Bank.",
        123_400, TxnType.DEBIT, last4 = "1234", ref = "510048508040",
    )

    @Test fun indusindCardInstamart() = checkU(
        "VM-INDUSB-S", "INR 1,250.00 spent on IndusInd Card XX1234 on 14-06-2026 04:21:45 pm at INSTAMART. Avl Lmt: INR 48,750.00.",
        125_000, TxnType.DEBIT, merchant = "Instamart", category = Category.GROCERIES,
    )

    @Test fun federalViaUpi() = checkU(
        "AD-FEDBNK-S", "Debited Rs 123.45 from a/c X9999 on 10Jan26 12:34 via UPI to sampleshop@o. Ref 123456789012.Bal Rs 1245.46. Not you?Call 0000000000 -Federal Bank",
        12_345, TxnType.DEBIT, last4 = "9999", balance = 124_546,
    )

    @Test fun federalGluedCredited() = checkU(
        "AD-FEDBNK-S", "Hi,Rs.1100credited in your A/c XX3223 on 15JAN2026 13:03:07 using cash deposit machine at FBL-CHANGANASSERY.",
        110_000, TxnType.CREDIT, last4 = "3223",
    )

    @Test fun indianBankSent() = checkU(
        "INDBNK", "Sent Rs.440.00 from A/c *4512 on 17-07-26 to NARMADA FOODS.RRN 213416112187.Avl Bal Rs.4585.65.Not you? SMS BLOCK to 9289592895-Indian Bank",
        44_000, TxnType.DEBIT, merchant = "Narmada Foods", balance = 458_565, category = Category.FOOD,
    )

    @Test fun cardBillDebitFromBankIsTransfer() {
        val t = txn("VM-HDFCBK", "Sent Rs.8240.00 From HDFC Bank A/C *4821 To CRED Club On 16/12/26 Ref 635212345679")
        assertTrue(t.isCardBillPayment)
    }

    // ---------- Must be ignored ----------
    @Test fun ignoreOtp() = ignored("AX-ICICIT-S", "123456 is One-Time Password for INR 478.00 transaction towards SAMPLE MERCHANT using ICICI Bank Card XX1234. OTPs are SECRET.")
    @Test fun ignoreFutureDebit() = ignored("AX-ICICIT-S", "Your account will be debited with Rs 649.00 on 03-Oct-25 towards Netflix Entertainment Ser for AutoPay MERCHANTMANDATE")
    @Test fun ignoreMandate() = ignored("VM-HDFCBK", "Auto Pay HDFC Bank NACH Mandate : Rs. 100000.00 UMRN:HDFC7031703262015557 To:NationalSecuritiesClearin Freq ADHO received today for processing.")
    @Test fun ignoreFailed() = ignored("AD-FEDBNK", "Hi, txn of Rs. 1500.00 using card XX**3456 failed due to insufficient funds.")
    @Test fun ignoreDue() = ignored("AD-YESBNK", "Your Yes Bank Credit Card payment of INR 10,000 is due by 25-08-2025")
    @Test fun ignoreStatement() = ignored("AD-HDFCBK", "Your Credit Card statement is ready. Min due: INR 268. Total due: INR 51138. Pay by 15-Jun.")
    @Test fun ignoreCollect() = ignored("VM-SBIUPI", "Payment request of INR 500.00 from merchant@upi. Ignore if already paid.")
    @Test fun ignoreEmiOffer() = ignored("VM-HDFCBK", "More spends, smaller payments. Convert Rs.3619 spent on your HDFC Bank Credit Card ending xx0000 to SmartEMI: click")
    @Test fun ignorePromo() = ignored("VM-UNIONB-P", "Get 10% cashback offer on Union Bank Debit Card. Pay Rs 500 or more. T&C apply.")
    @Test fun ignorePersonalSender() = ignored("+919876543210", "Bhai Rs.500 debited kar diya, check kar")
    @Test fun ignoreRefundInitiated() = ignored("VM-HDFCBK", "Refund initiated: Amt: Rs.34274.66 on HDFC Bank Credit Card 1111")

    // ---------- Promo / reminder false positives ----------
    @Test fun ignorePromoLoanCredited() = ignored("VM-HDFCBK", "Get Rs 5,00,000 credited instantly in your account. Pre-approved personal loan. Apply now: https://bit.ly/abc")
    @Test fun ignorePromoUpToWithVerb() = ignored("VM-ICICIB", "Pay with ICICI card and get cashback of up to Rs 500 credited to your a/c. T&C apply. Spent Rs 100 recently? Click http://x.co/1")
    @Test fun ignoreLoanOf() = ignored("AD-SBIINB", "Dear customer, you are eligible for a loan of Rs 2,00,000. Rs 1,000 debit from your savings is not required. Apply now")
    @Test fun ignoreAutoDebitReminder() = ignored("AD-HDFCBK", "Rs 1,200.00 will be auto debited from your a/c XX1234 on 05-Jan towards Netflix. Maintain sufficient balance.")
    @Test fun ignoreWillGetDebited() = ignored("VM-HDFCBK", "Rs 899 will get debited from your account XX4321 tomorrow for your SIP. Ignore if already paid.")
    @Test fun ignoreOverdue() = ignored("AD-YESBNK", "Your credit card payment of Rs 5,400 is overdue. Outstanding amount Rs 5,400. Pay now to avoid late fee.")
    @Test fun ignoreScheduledNoVerb() = ignored("VM-SBIUPI", "Your standing instruction of Rs 2,000 is scheduled for 10-Jan. Maintain sufficient balance in a/c.")
    @Test fun ignoreOfferWithLink() = ignored("VM-AXISBK", "Flat 10% off on Axis Bank card. Offer ends today. Click https://axis.co/offer to claim.")

    @Test fun parseDebitWithDueDateMention() = checkU(
        "VM-HDFCBK", "Rs.2500.00 spent on HDFC Bank Card x1234 at AMAZON on 12-Dec-26. Due date for your statement is 20-Dec.",
        250_000, TxnType.DEBIT, last4 = "1234",
    )
    @Test fun parseDebitWithEmiWord() = checkU(
        "VM-ICICIB", "INR 1,200.00 debited from ICICI Bank A/c XX5678 on 10-Dec-26 for EMI loan repayment. Ref 123456789012",
        120_000, TxnType.DEBIT, last4 = "5678",
    )
    @Test fun parseRefundForFailedTxn() = checkU(
        "VM-HDFCBK", "Rs 500.00 reversed to your a/c XX1234 on 12-Dec-26 for failed UPI txn. UPI Ref 123456789012",
        50_000, TxnType.CREDIT, last4 = "1234",
    )
    @Test fun parseRefundedCreditedFailed() = checkU(
        "AD-SBIINB", "Rs 500 refunded and credited to your A/c XX9876 for failed UPI transaction.",
        50_000, TxnType.CREDIT, last4 = "9876",
    )
    @Test fun parseCreditWithUmrn() = checkU(
        "VM-HDFCBK", "Rs.1000.00 debited from a/c XX1234 on 03-Dec-26 for NACH mandate UMRN HDFC0001234. Avl bal Rs 5000.00",
        100_000, TxnType.DEBIT, last4 = "1234",
    )
}
