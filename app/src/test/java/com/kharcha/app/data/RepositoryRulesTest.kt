package com.kharcha.app.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kharcha.app.AppContainer
import com.kharcha.app.domain.Category
import com.kharcha.app.domain.TxnType
import com.kharcha.app.parse.MerchantModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.YearMonth

/** Totals must be right: one payment counted once, real spending never hidden. All messages here are made up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoryRulesTest {
    private lateinit var db: AppDatabase
    private lateinit var prefs: Prefs
    private lateinit var repo: TxnRepository
    private val gpay = "com.google.android.apps.nbu.paisa.user"
    private val phonepe = "com.phonepe.app"
    private val bobWorld = "com.bankofbaroda.mconnect"
    private val hdfcApp = "com.snapwork.hdfc"
    private val min = 60_000L
    private val t0 = System.currentTimeMillis() - 12 * 60 * min

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = Prefs(ctx)
        val alerts = object : Alerts {
            override suspend fun newTransaction(t: TxnEntity) {}
            override fun budget(category: Category?, percent: Int, spentPaise: Long, limitPaise: Long) {}
        }
        repo = TxnRepository(db, prefs, alerts, lazy { MerchantModel.load(File("src/main/assets/merchant_model.bin").inputStream()) })
    }

    @After fun tearDown() = db.close()

    private suspend fun rows() = db.txn().allSince(0)
    private suspend fun spent() = rows().filter { it.counted && it.type == TxnType.DEBIT }.sumOf { it.amountPaise } / 100
    private suspend fun income() = rows().filter { it.counted && it.type == TxnType.CREDIT }.sumOf { it.amountPaise } / 100
    private suspend fun sms(sender: String, body: String, at: Long) = repo.ingestSms(IncomingSms(sender, body, at, at), live = true)
    private suspend fun bobOut(rs: String, to: String, ref: String, at: Long) = sms(
        "JK-BOBSMS-S", "Rs.$rs Dr. from A/C XXXXXX1234 and Cr. to $to. Ref:$ref. AvlBal:Rs5000.00(2026:01:01 10:00:00). Not you? Call 18005700/5000-BOB", at,
    )
    private suspend fun kotakIn(rs: String, from: String, ref: String, at: Long) =
        sms("JD-KOTAKB-S", "Received Rs.$rs in your Kotak Bank AC X3333 from $from on 24-12-26.UPI Ref $ref.", at)

    // ---- one payment, counted once

    @Test fun upiAppAndBankSms() = runBlocking {
        repo.ingestNotification(gpay, "₹70 paid to Raj Kirana", "Paid via Bank of Baroda", t0)
        bobOut("70.00", "paytmqr1abcd2@ptys", "100020003000", t0 + min)
        assertEquals(1, rows().size); assertEquals(70, spent())
    }

    @Test fun upiAppAndBankAppAndBankSms() = runBlocking {
        repo.ingestNotification(gpay, "₹70 paid to Raj Kirana", "Paid via Bank of Baroda", t0)
        repo.ingestNotification(bobWorld, "bob World", "Rs.70.00 debited from A/c XX1234", t0 + 5_000)
        bobOut("70.00", "paytmqr1abcd2@ptys", "100020003000", t0 + min)
        repo.ingestNotification(bobWorld, "bob World", "Rs.70.00 debited from A/c XX1234", t0 + 5_000) // re-posted
        assertEquals(1, rows().size); assertEquals(70, spent())
        assertEquals("Google Pay", rows().single().sourceApp)
    }

    @Test fun bankAppFirstThenUpiApp() = runBlocking {
        repo.ingestNotification(bobWorld, "bob World", "Rs.70.00 debited from A/c XX1234", t0)
        repo.ingestNotification(gpay, "₹70 paid to Raj Kirana", "Paid via Bank of Baroda", t0 + 5_000)
        assertEquals(1, rows().size); assertEquals("Google Pay", rows().single().sourceApp)
    }

    @Test fun twoUpiAppsAreTwoPayments() = runBlocking {
        repo.ingestNotification(gpay, "₹70 paid to Raj Kirana", "Paid via Bank of Baroda", t0)
        repo.ingestNotification(phonepe, "₹70 paid to Raj Kirana", "Paid via Bank of Baroda", t0 + min)
        assertEquals(2, rows().size)
    }

    @Test fun rupayCreditCardOverUpi() = runBlocking {
        repo.ingestNotification(gpay, "₹250 paid to Swiggy", "Paid via HDFC Bank RuPay credit card", t0)
        sms("AX-HDFCBK-S", "A transaction of Rs. 250.00 was made using your HDFC Bank Pixel Play Credit Card at swiggy@icici via UPI 400112233445 on 16/11/26 at 21:37.", t0 + min)
        assertEquals(1, rows().size); assertEquals(250, spent())
    }

    @Test fun cardSwipeIsNotTheUpiPayment() = runBlocking {
        repo.ingestNotification(gpay, "₹250 paid to Raj Kirana", "Paid via HDFC Bank", t0)
        sms("AX-HDFCBK-S", "Spent Rs.250 On HDFC Bank Card 5678 At AMAZON On 2026-12-22:08:26:20.Not you? Call 1800", t0 + min)
        assertEquals(500, spent())
    }

    @Test fun bankAppCardAlertAndSms() = runBlocking {
        repo.ingestNotification(hdfcApp, "HDFC Bank", "Rs.499 spent on your Card XX5678 at AMAZON", t0)
        sms("AX-HDFCBK-S", "Spent Rs.499 On HDFC Bank Card 5678 At AMAZON On 2026-12-22:08:26:20.Not you? Call 1800", t0 + min)
        assertEquals(499, spent())
    }

    @Test fun bankTextsTheSamePaymentTwice() = runBlocking {
        sms("VM-SBIUPI", "Dear UPI user A/C X1234 debited by 150.0 on date 12Jan24 trf to ZOMATO Refno 400112233445. If not u? call 1800111109. -SBI", t0)
        val second = "Your A/C XXXXX1234 debited INR 150.00 on 12/01/24 -Transferred to ZOMATO. UPI Ref No 400112233445. Avl Bal INR 4,000.00-SBI"
        sms("VM-CBSSBI", second, t0 + min)
        assertEquals(150, spent())
        repo.delete(rows().single())
        sms("VM-CBSSBI", second, t0 + min) // rescan after deleting it
        assertEquals(0, rows().size)
    }

    @Test fun sameAmountDifferentReferenceIsTwoPayments() = runBlocking {
        bobOut("20.00", "q123456789@ybl", "100020003001", t0)
        bobOut("20.00", "q123456789@ybl", "100020003002", t0 + min)
        assertEquals(40, spent())
    }

    // ---- two payments close together

    @Test fun sameAmountToTwoShopsWithinMinutes() = runBlocking {
        repo.ingestNotification(gpay, "₹20 paid to Raju Chai", "Paid via Bank of Baroda", t0)
        repo.ingestNotification(gpay, "₹20 paid to Metro Parking", "Paid via Bank of Baroda", t0 + min)
        repo.ingestNotification(gpay, "₹20 paid to Metro Parking", "Paid via Bank of Baroda", t0 + min + 90_000) // re-posted
        assertEquals(40, spent())
    }

    @Test fun noNameIsLearnedWhenTwoPaymentsCouldBeSwapped() = runBlocking {
        repo.ingestNotification(gpay, "₹20 paid to Raju Chai", "Paid via Bank of Baroda", t0)
        repo.ingestNotification(gpay, "₹20 paid to Metro Parking", "Paid via Bank of Baroda", t0 + 4 * min)
        bobOut("20.00", "q123456789@ybl", "100020003001", t0 + 5 * min)
        bobOut("20.00", "paytmqr1abcd2@ptys", "100020003002", t0 + 5 * min + 1000)
        assertEquals(40, spent()); assertTrue(db.rules().all().isEmpty())
    }

    @Test fun nameIsLearnedWhenTheMatchIsClear() = runBlocking {
        repo.ingestNotification(gpay, "₹20 paid to Raju Chai", "Paid via Bank of Baroda", t0)
        bobOut("20.00", "q123456789@ybl", "100020003001", t0 + min)
        assertEquals("Raju Chai", db.rules().all().single().displayName)
    }

    // ---- transfers between own accounts

    @Test fun friendPayingBackDoesNotHideSpending() = runBlocking {
        sms("VM-HDFCBK-S", "Sent Rs.500.00 From HDFC Bank A/C *4821 To SWIGGY On 24/12/26 Ref 635212345679 Not You? Call 18002586161", t0)
        kotakIn("500.00", "rahul.verma@oksbi", "635299999999", t0 + 10 * min)
        assertEquals(500, spent()); assertEquals(500, income())
    }

    @Test fun shopPaymentIsNotATransferEvenWithoutReferences() = runBlocking {
        sms("VM-HDFCBK-S", "Sent Rs.500.00 From HDFC Bank A/C *4821 To SWIGGY On 24/12/26. Not You? Call 18002586161", t0)
        sms("JD-KOTAKB-S", "Rs.500.00 credited to your Kotak Bank AC X3333 by IMPS from RAHUL VERMA on 24-12-26.", t0 + 10 * min)
        assertEquals(500, spent())
    }

    @Test fun oneCoincidenceNeverMarksAFriendAsTransfer() = runBlocking {
        bobOut("500.00", "9000056789@ybl", "100020003000", t0)
        kotakIn("500.00", "priya.n@oksbi", "635299999999", t0 + min)
        repo.ingestNotification(gpay, "₹500 paid to Rahul Verma", "Paid via Bank of Baroda", t0 + 2 * min)
        bobOut("9000.00", "9000056789@ybl", "100020003111", t0 + 200 * min)
        assertEquals(9500, spent())
        assertTrue(db.rules().all().none { it.category == Category.TRANSFER.name })
    }

    @Test fun ownTransferIsFoundInAnyOrder() = runBlocking {
        val out = "Sent Rs.5000.00 From HDFC Bank A/C *4821 To ASHA RAO On 24/12/26 Ref 635299999999 Not You? Call 18002586161"
        repo.ingestNotification(gpay, "₹5,000 paid to Asha Rao", "Paid via HDFC Bank", t0)
        kotakIn("5000.00", "asha.rao@oksbi", "635299999999", t0 + 10_000)
        sms("VM-HDFCBK-S", out, t0 + 20_000)
        assertEquals(0, spent()); assertEquals(0, income())
    }

    @Test fun ownTransferByImpsWithoutReferences() = runBlocking {
        sms("VM-HDFCBK-S", "Sent Rs.5000.00 From HDFC Bank A/C *4821 To ASHA RAO On 24/12/26. Not You? Call 18002586161", t0)
        sms("JD-KOTAKB-S", "Rs.5000.00 credited to your Kotak Bank AC X3333 by IMPS from ASHA RAO on 24-12-26.", t0 + min)
        assertEquals(0, spent()); assertEquals(0, income())
    }

    // ---- "apply to all payments from this payee"

    @Test fun payeeWideChangeReachesNamedPaymentsAndTheCountIsTrue() = runBlocking {
        (1..4).forEach { bobOut("${it}00.00", "paytmqr1abcd2@ptys", "10002000300$it", t0 + it * 10 * min) }
        val key = repo.observeUnnamedPayees().first().single().merchantKey
        repo.namePayee(key, "Corner shop", Category.SHOPPING)
        val row = rows().first()
        assertEquals(3, repo.otherPaymentsToUpdate(row.id, key, Category.GROCERIES.name))
        repo.save(row.copy(category = Category.GROCERIES.name), applyToMerchant = true)
        assertTrue(rows().all { it.category == Category.GROCERIES.name })
    }

    @Test fun handPickedCategorySurvivesPayeeWideChange() = runBlocking {
        (1..3).forEach { bobOut("${it}00.00", "paytmqr1abcd2@ptys", "10002000300$it", t0 + it * 10 * min) }
        val (a, b) = rows()
        repo.save(a.copy(category = Category.GIFTS.name), applyToMerchant = false)
        repo.save(b.copy(category = Category.GROCERIES.name), applyToMerchant = true)
        assertEquals(listOf("GIFTS", "GROCERIES", "GROCERIES"), rows().map { it.category })
    }

    @Test fun myOwnAccountCoversMoneyBothWaysAndCanBeUndone() = runBlocking {
        val vpa = "mywallet77@ptys"
        suspend fun back(ref: String, at: Long) = sms("JK-BOBSMS-S", "Rs.500.00 Cr. to A/C XXXXXX1234 from vpa $vpa (UPI Ref:$ref). AvlBal:Rs900.00(2026:01:01 10:00:00). Not you? Call 18005700/5000-BOB", at)
        bobOut("2000.00", vpa, "100020003009", t0)
        back("200020003001", t0 + 60 * min)
        repo.namePayee(vpa, "My wallet", Category.TRANSFER)
        back("200020003002", t0 + 120 * min)
        assertEquals(0, spent()); assertEquals(0, income())
        val row = rows().first { it.type == TxnType.DEBIT }
        repo.save(row.copy(category = Category.SHOPPING.name), applyToMerchant = true)
        assertEquals(2000, spent()); assertEquals(1000, income())
    }

    // ---- nothing the user typed or chose is lost

    @Test fun typedNameSurvivesTheNextParserVersion() = runBlocking {
        sms("AD-SBINB-S", "Rs.500.00 debited from A/c X0000 on 13Sep25. Avl Bal Rs.1000. If not done by you, contact customer care.", t0)
        repo.save(rows().single().copy(merchant = "Milk man"), applyToMerchant = true)
        prefs.setParserVersion(PARSER_VERSION - 1)
        repo.reprocessIfNeeded()
        assertEquals("Milk man", rows().single().merchant)
    }

    @Test fun deleteEverythingKeepsAppLockAndSettings() = runBlocking {
        prefs.setAppLock(true); prefs.setTheme(ThemeMode.DARK); prefs.setBudgetAlerts(false)
        bobOut("70.00", "paytmqr1abcd2@ptys", "100020003000", t0)
        repo.wipeAll()
        val s = prefs.current()
        assertTrue(rows().isEmpty()); assertTrue(s.appLock); assertEquals(ThemeMode.DARK, s.theme); assertEquals(false, s.budgetAlerts)
    }

    @Test fun newMonthMovesOnUnlessAnOlderOneIsOpen() {
        val c = AppContainer(ApplicationProvider.getApplicationContext())
        val now = c.currentMonth.value
        c.refreshMonth(now.plusMonths(1))
        assertEquals(now.plusMonths(1), c.selectedMonth.value)
        c.selectedMonth.value = YearMonth.of(2025, 1)
        c.refreshMonth(now.plusMonths(2))
        assertEquals(YearMonth.of(2025, 1), c.selectedMonth.value); assertEquals(now.plusMonths(2), c.currentMonth.value)
    }
}
