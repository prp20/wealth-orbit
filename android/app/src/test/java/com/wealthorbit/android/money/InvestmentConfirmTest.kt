package com.wealthorbit.android.money

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InvestmentConfirmTest {
    @Test
    fun staysIncompleteUntilQtyAndPriceExist() {
        assertFalse(InvestmentConfirm.complete("INFY", "", "1500"))
        assertFalse(InvestmentConfirm.complete("", "2", "1500"))
        assertTrue(InvestmentConfirm.complete("INFY", "2", "1500"))
    }
}
