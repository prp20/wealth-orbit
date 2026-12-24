package com.wealthorbit.android.ui

import com.wealthorbit.android.market.StockDetailData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class StockDetailFormatTest {
    @Test
    fun statementAmountsUseCrore() {
        assertEquals("₹2,67,021", formatStatementAmount("REVENUE", BigDecimal("267021")))
        assertEquals("₹49,454", formatStatementAmount("NET_PROFIT", BigDecimal("49454")))
        assertEquals("-₹42,133", formatStatementAmount("CASH_FROM_FINANCING_ACTIVITIES", BigDecimal("-42133")))
    }

    @Test
    fun epsAndMarginsKeepTheirUnits() {
        assertEquals("₹136.01", formatStatementAmount("EPS", BigDecimal("136.01")))
        assertEquals("27.00%", formatStatementAmount("OPERATING_MARGIN", BigDecimal("27")))
    }

    @Test
    fun periodLabelsAreReadable() {
        assertEquals("FY26", formatPeriodLabel("2026-03-31", annual = true))
        assertEquals("FY25", formatPeriodLabel("2025-03-31", annual = true))
        assertEquals("Sep 2026", formatPeriodLabel("2026-09-30", annual = false))
        assertEquals("21 Dec 2026", formatReadableDate("2026-12-21"))
    }

    @Test
    fun indicatorLabelsArePlain() {
        assertEquals("Bollinger upper", StockDetailData.indicatorLabel("BB", 20, "UPPER"))
        assertEquals("Histogram", StockDetailData.indicatorLabel("MACD", 26, "HISTOGRAM"))
        assertEquals("Stochastic %K", StockDetailData.indicatorLabel("STOCH", 14, "K"))
        assertEquals("SMA 200", StockDetailData.indicatorLabel("SMA", 200, "VALUE"))
        assertEquals("54.37", formatIndicatorValue(BigDecimal("54.37302481"), priceLike = false))
    }

    @Test
    fun changeUsesPriorPeriod() {
        assertEquals(0, periodChangePercent(BigDecimal("100"), BigDecimal("110"))!!.compareTo(BigDecimal("10.0")))
        assertNull(periodChangePercent(BigDecimal.ZERO, BigDecimal("10")))
    }
}
