package com.wealthorbit.android.money

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendRecallTest {
    private val recognized = MoneyTxn(
        id = "posted-1",
        date = "2026-11-02",
        amount = "320.00",
        direction = "DEBIT",
        category = "food",
        source = "sms",
        status = "POSTED",
        account = "4480",
        merchant = "SWIGGY",
    )

    @Test
    fun reusesRecognizedMerchantAndCategoryForSameAmount() {
        val incoming = MoneyTxn(
            id = "pending-1",
            date = "2026-12-02",
            amount = "320.00",
            direction = "DEBIT",
            category = "other",
            source = "sms",
            status = "PENDING",
            needsDetails = true,
        )
        val recalled = SpendRecall.apply(incoming, listOf(recognized))
        assertEquals("SWIGGY", recalled.merchant)
        assertEquals("food", recalled.category)
        assertEquals("4480", recalled.account)
        assertFalse(recalled.needsDetails)
        assertEquals("PENDING", recalled.status)
        assertEquals("320.00", recalled.amount)
    }

    @Test
    fun prefersSameMerchantWhenSeveralRecognizedSpendsShareAnAmount() {
        val other = recognized.copy(id = "posted-2", merchant = "UBER", category = "transport", account = "1122")
        val incoming = recognized.copy(
            id = "pending-2",
            date = "2026-12-03",
            status = "PENDING",
            category = "other",
            merchant = "SWIGGY",
            account = "",
        )
        val recalled = SpendRecall.apply(incoming, listOf(other, recognized))
        assertEquals("SWIGGY", recalled.merchant)
        assertEquals("food", recalled.category)
        assertEquals("4480", recalled.account)
    }

    @Test
    fun doesNotReusePendingOrDifferentDirectionRows() {
        val pendingTwin = recognized.copy(id = "pending-old", status = "PENDING")
        val credit = recognized.copy(id = "credit-1", direction = "CREDIT", category = "income")
        val incoming = recognized.copy(id = "pending-3", status = "PENDING", merchant = "", category = "other", needsDetails = true)
        val recalled = SpendRecall.apply(incoming, listOf(pendingTwin, credit))
        assertEquals("", recalled.merchant)
        assertEquals("other", recalled.category)
        assertTrue(recalled.needsDetails)
    }

    @Test
    fun treatsSameAmountWithDifferentFormattingAsSimilarValue() {
        val incoming = recognized.copy(
            id = "pending-5",
            date = "2026-12-04",
            amount = "320",
            status = "PENDING",
            merchant = "",
            category = "other",
            account = "",
            needsDetails = true,
        )
        val recalled = SpendRecall.apply(incoming, listOf(recognized))
        assertEquals("SWIGGY", recalled.merchant)
        assertEquals("food", recalled.category)
        assertEquals("4480", recalled.account)
        assertEquals("320", recalled.amount)
    }

    @Test
    fun applyPendingCopiesRecognizedDetailsOntoWaitingRows() {
        val pending = recognized.copy(
            id = "pending-6",
            date = "2026-12-05",
            status = "PENDING",
            merchant = "",
            category = "other",
            account = "",
            needsDetails = true,
        )
        val recalled = SpendRecall.applyPending(listOf(recognized, pending))
        val updated = recalled.first { it.id == "pending-6" }
        assertEquals("SWIGGY", updated.merchant)
        assertEquals("food", updated.category)
        assertEquals("POSTED", recalled.first { it.id == "posted-1" }.status)
        assertEquals("PENDING", updated.status)
    }

    @Test
    fun reusesRecognizedPayeeWhenSimilarValueMatchIsUnique() {
        val incoming = recognized.copy(
            id = "pending-4",
            status = "PENDING",
            merchant = "UPI SWIGGY BLR",
            category = "other",
            account = "",
            needsDetails = false,
        )
        val recalled = SpendRecall.apply(incoming, listOf(recognized))
        assertEquals("SWIGGY", recalled.merchant)
        assertEquals("food", recalled.category)
        assertEquals("4480", recalled.account)
        assertEquals("PENDING", recalled.status)
    }

    @Test
    fun doesNotGuessWhenSeveralRecognizedPayeesShareASimilarValue() {
        val other = recognized.copy(id = "posted-2", merchant = "UBER", category = "transport", account = "1122")
        val incoming = recognized.copy(
            id = "pending-7",
            status = "PENDING",
            merchant = "UNKNOWN SHOP",
            category = "other",
            account = "",
        )
        val recalled = SpendRecall.apply(incoming, listOf(recognized, other))
        assertEquals("UNKNOWN SHOP", recalled.merchant)
        assertEquals("other", recalled.category)
    }

    @Test
    fun doesNotReuseRecognizedSpendFromADifferentAccount() {
        val incoming = recognized.copy(
            id = "pending-8",
            status = "PENDING",
            merchant = "",
            category = "other",
            account = "9999",
            needsDetails = true,
        )
        val recalled = SpendRecall.apply(incoming, listOf(recognized))
        assertEquals("", recalled.merchant)
        assertEquals("other", recalled.category)
        assertEquals("9999", recalled.account)
        assertTrue(recalled.needsDetails)
    }
}
