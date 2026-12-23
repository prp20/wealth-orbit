package com.wealthorbit.android.money

import org.junit.Assert.assertEquals
import org.junit.Test

class MoneyLedgerTest {
    @Test
    fun monthlyTotalsIgnoreTransfersAndPendingRows() {
        val rows = listOf(
            MoneyTxn("1", "2026-12-02", "100.00", "DEBIT", "food", "sms", "POSTED", transfer = false),
            MoneyTxn("2", "2026-12-03", "40.00", "DEBIT", "transport", "manual", "POSTED", transfer = false),
            MoneyTxn("3", "2026-12-04", "500.00", "CREDIT", "income", "sms", "POSTED", transfer = false),
            MoneyTxn("4", "2026-12-05", "200.00", "DEBIT", "transfer", "sms", "POSTED", transfer = true),
            MoneyTxn("5", "2026-12-06", "90.00", "DEBIT", "shopping", "sms", "PENDING", transfer = false),
            MoneyTxn("6", "2026-11-30", "10.00", "DEBIT", "food", "sms", "POSTED", transfer = false),
        )
        val totals = MoneyLedger.monthTotals(rows, "2026-12")
        assertEquals("140.00", totals.spend)
        assertEquals("500.00", totals.income)
    }

    @Test
    fun budgetRemainingSubtractsPostedCategorySpend() {
        val remaining = MoneyLedger.budgetRemaining(
            budget = "1000.00",
            rows = listOf(
                MoneyTxn("1", "2026-12-02", "250.00", "DEBIT", "food", "sms", "POSTED", transfer = false),
                MoneyTxn("2", "2026-12-03", "50.00", "DEBIT", "food", "sms", "PENDING", transfer = false),
            ),
            month = "2026-12",
            category = "food",
        )
        assertEquals("750.00", remaining)
    }

    @Test
    fun monthsKeepHistoricalRowsAndStayMonthWise() {
        val rows = listOf(
            MoneyTxn("1", "2026-12-02", "100.00", "DEBIT", "food", "sms", "POSTED"),
            MoneyTxn("2", "2026-11-30", "40.00", "DEBIT", "transport", "sms", "POSTED"),
            MoneyTxn("3", "2026-10-04", "500.00", "CREDIT", "income", "sms", "POSTED"),
            MoneyTxn("4", "2026-12-06", "90.00", "DEBIT", "shopping", "sms", "PENDING"),
        )
        assertEquals(listOf("2026-12", "2026-11", "2026-10"), MoneyLedger.months(rows, current = "2026-12"))
        assertEquals(listOf("1", "4"), MoneyLedger.inMonth(rows, "2026-12").map { it.id })
        assertEquals("100.00", MoneyLedger.monthTotals(rows, "2026-12").spend)
        assertEquals("40.00", MoneyLedger.monthTotals(rows, "2026-11").spend)
        assertEquals("500.00", MoneyLedger.monthTotals(rows, "2026-10").income)
        assertEquals(listOf("food" to "100.00"), MoneyLedger.categorySpend(rows, "2026-12"))
        assertEquals(listOf("transport" to "40.00"), MoneyLedger.categorySpend(rows, "2026-11"))
    }
}
