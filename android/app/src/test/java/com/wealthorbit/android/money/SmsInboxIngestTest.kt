package com.wealthorbit.android.money

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsInboxIngestTest {
    @Test
    fun ingestAddsPendingDebitAndSkipsOtp() {
        val file = File.createTempFile("money-ledger", ".json")
        file.delete()
        val store = MoneyStore(file)
        val added = SmsInbox.ingest(
            store,
            listOf(
                InboxSms("VM-HDFCBK", "Rs.1,250.00 debited from A/c XX4480 on 23-12-26 to SWIGGY. Avl Bal Rs.18,200.50", 1_764_633_600_000),
                InboxSms("VM-HDFCBK", "123456 is your OTP for login. Do not share.", 1_764_633_700_000),
            ),
        )
        assertEquals(1, added)
        val row = store.load().transactions.single()
        assertEquals("PENDING", row.status)
        assertEquals("sms", row.source)
        assertTrue(row.smsHash.isNotBlank())
        assertEquals(0, SmsInbox.ingest(store, listOf(InboxSms("VM-HDFCBK", "Rs.1,250.00 debited from A/c XX4480 on 23-12-26 to SWIGGY. Avl Bal Rs.18,200.50", 1_764_633_600_000))))
    }
}
