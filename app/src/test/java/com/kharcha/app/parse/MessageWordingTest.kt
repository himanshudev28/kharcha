package com.kharcha.app.parse

import com.kharcha.app.domain.ParseResult
import com.kharcha.app.domain.ParsedTxn
import com.kharcha.app.domain.TxnType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wording that used to be dropped or read in the wrong direction. Messages follow common bank formats; all details are made up. */
class MessageWordingTest {
    private fun txn(sender: String, body: String): ParsedTxn {
        val r = SmsParser.parse(sender, body)
        assertTrue("$r for: $body", r is ParseResult.Txn)
        return (r as ParseResult.Txn).txn
    }
    private fun ignored(sender: String, body: String) = SmsParser.parse(sender, body).let { assertTrue("$it for: $body", it is ParseResult.Ignored) }

    @Test fun safetyFooterIsNotAnOtp() {
        val union = txn("AX-UNIONB-S", "A/c *1234 Debited for Rs:236.00 on 21-12-2026 09:22:16 by Mob Bk ref no 123456789012 Avl Bal Rs:1000.00.Never Share OTP/PIN/CVV-Union Bank of India")
        assertEquals(TxnType.DEBIT, union.type); assertEquals(23600L, union.amountPaise)
        txn("AX-CANBNK-S", "An amount of INR 500.00 has been DEBITED to your account XXX123 on 12/12/2026. Total Avail.bal INR 1,000.00. Do not share OTP/PIN with anyone.- Canara Bank")
    }

    @Test fun realOtpsStayIgnored() {
        ignored("AX-HDFCBK-S", "482913 is the OTP for txn of Rs.500.00 at AMAZON on your card ending 1234. Do not share OTP with anyone.")
        ignored("AX-HDFCBK-S", "Do not share OTP 482913 for Rs.500.00 to be spent on card ending 1234 with anyone.")
        ignored("AX-SBIUPI-S", "Never share OTP. 482913 is your one time password for Rs.500 debited from A/c X1234.")
    }

    @Test fun confirmationsOfMoneyAlreadySentAreNotCountedAgain() {
        ignored("VM-HDFCBK-S", "Dear Customer, your NEFT transaction with reference number N300222233445 for Rs. 5,000.00 has been credited to the beneficiary account on 12-12-2026 at 10:11:12.")
        ignored("AX-ICICIT-S", "Your IMPS txn of Rs 2,000.00 to A/c XX4321 is successful and credited to beneficiary. IMPS Ref no 512345678901")
        ignored("JD-BAJAJF-S", "Dear Customer, we have received your payment of Rs.4500.00 towards your loan account no. XXXX1234 on 05-12-2026. Thank you.")
        ignored("VM-HDFCBK-S", "Dear Customer, EMI payment of Rs. 5,000.00 for Loan A/c XX1234 has been received on 05-12-2026. HDFC Bank")
        ignored("JD-AIRTEL-S", "Payment of Rs.1180.00 received for your Airtel Broadband account 02012345678 on 12-12-2026. Thank you")
        ignored("VM-MSEDCL-S", "Thank you. Payment of Rs. 1230.00 received via UPI for consumer no. 170012345678 on 12-12-2026.")
    }

    @Test fun loanMessages() {
        ignored("VM-HDFCBK-S", "Dear Customer, Rs. 5,000.00 has been credited to your loan account XX9876 on 05-12-2026. HDFC Bank")
        ignored("JD-BAJAJF-S", "We have received Rs.4500.00 in your personal loan a/c XX1234 on 05-12-2026. Thank you.")
        assertEquals(TxnType.DEBIT, txn("VM-HDFCBK-S", "Rs. 5,000.00 debited from A/c XX1234 on 05-12-2026 and credited to your loan account XX9876. HDFC Bank").type)
        assertEquals(TxnType.CREDIT, txn("VM-HDFCBK-S", "Rs. 90,000.00 credited to your A/c XX1234 on 05-12-2026 towards disbursal of loan XX9876. HDFC Bank").type)
    }

    @Test fun ownDebitThatMentionsTheBeneficiaryStillCounts() {
        val t = txn("AX-ICICIT-S", "Rs 2,000.00 debited from your A/c XX1234 on 12-Dec-26 and credited to beneficiary RAHUL SHARMA. IMPS Ref no 512345678901")
        assertEquals(TxnType.DEBIT, t.type)
    }

    @Test fun moneyReceivedForABillIsStillIncome() {
        val t = txn("JD-KOTAKB-S", "Received Rs.500.00 in your Kotak Bank AC X3333 from rahul.verma@oksbi for electricity bill on 24-12-26.UPI Ref 635299999999.")
        assertEquals(TxnType.CREDIT, t.type)
    }

    @Test fun cardBillPaymentIsStillRecognised() {
        val t = txn("AX-HDFCBK-S", "Payment of Rs 5,000.00 has been received towards your credit card ending 1234 on 12-12-26.")
        assertEquals(TxnType.CREDIT, t.type); assertTrue(t.isCardBillPayment)
    }

    @Test fun moneyThatCameBackIsACredit() {
        listOf(
            "AX-ICICIT-S" to "Dear Customer, transaction of INR 999.00 on your ICICI Bank Credit Card XX1234 at AMAZON has been reversed on 12-Dec-26.",
            "VM-SBICRD-S" to "Your purchase of Rs.999.00 at AMAZON on SBI Credit Card ending 1234 has been refunded on 12/12/26.",
            "VM-SBIUPI-S" to "Dear UPI user, A/c X1234 debited by Rs.150.0 on 12Dec26 for failed txn has been reversed. Ref 400112233445 -SBI",
            "VM-HDFCBK-S" to "Rs.500.00 sent by RAHUL SHARMA on 12-12-26 has been credited to your A/c XX1234. UPI Ref 512345678901",
        ).forEach { (sender, body) -> assertEquals(body, TxnType.CREDIT, txn(sender, body).type) }
    }

    @Test fun drFromIsACompletedDebitEvenWhenThePayeeSaysEmi() {
        val t = txn("JK-BOBSMS-S", "Rs.1200.00 Dr. from A/C XXXXXX1234 and Cr. to bajaj.emi@icici. Ref:100020003000. AvlBal:Rs5000.00(2026:01:01 10:00:00). Not you? Call 18005700/5000-BOB")
        assertEquals(TxnType.DEBIT, t.type); assertEquals("bajaj.emi@icici", t.vpa)
    }
}
