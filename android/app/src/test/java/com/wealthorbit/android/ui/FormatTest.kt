package com.wealthorbit.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class FormatTest {
    @Test
    fun missingNumbersRenderAsDash() {
        assertEquals("—", formatStockPrice(null))
        assertEquals("—", formatFractionPercent(null))
        assertEquals("—", formatStoredPercent(null))
    }

    @Test
    fun fundReturnFractionBecomesSignedPercent() {
        assertEquals("+18.40%", formatFractionPercent(BigDecimal("0.184")))
        assertEquals("-2.50%", formatFractionPercent(BigDecimal("-0.025")))
    }

    @Test
    fun storedRoeFractionBecomesPercent() {
        assertEquals("15.00%", formatStoredPercent(BigDecimal("0.15")))
        assertEquals("28.60%", formatStoredPercent(BigDecimal("28.60")))
    }

    @Test
    fun dayChangeUsesPreviousClose() {
        val change = dayChangePercent(BigDecimal("110"), BigDecimal("100"))
        assertEquals(0, change!!.compareTo(BigDecimal("10.0000")))
        assertNull(dayChangePercent(BigDecimal("110"), BigDecimal.ZERO))
        assertNull(dayChangePercent(null, BigDecimal("100")))
    }
}
