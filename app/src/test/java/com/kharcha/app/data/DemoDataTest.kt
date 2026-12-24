package com.kharcha.app.data

import com.kharcha.app.domain.ParseResult
import com.kharcha.app.parse.SmsParser
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DemoDataTest {
    @Test fun everySampleMessageParses() {
        val msgs = DemoData.generate(LocalDate.of(2026, 12, 18), ZoneId.of("Asia/Kolkata"))
        assertTrue(msgs.size > 150)
        val bad = msgs.map { it to SmsParser.parse(it.sender, it.body) }.filter { (_, r) ->
            r !is ParseResult.Txn || (r.txn.merchant == null && !r.txn.isCardBillPayment)
        }
        assertTrue(bad.take(5).joinToString("\n") { (m, r) -> "$r <- ${m.body}" }, bad.isEmpty())
    }
}
