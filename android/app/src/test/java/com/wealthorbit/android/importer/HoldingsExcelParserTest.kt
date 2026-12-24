package com.wealthorbit.android.importer

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldingsExcelParserTest {
    @Test
    fun parsesStockHoldingsStatement() {
        val parsed = resource("holdings/stocks.xlsx").use { HoldingsExcelParser.parse(it, "stocks.xlsx") }
        assertEquals(2, parsed.holdings.size)
        assertEquals("STOCK", parsed.holdings[0].kind)
        assertEquals("HDFC BANK LTD", parsed.holdings[0].name)
        assertEquals("INE040A01034", parsed.holdings[0].isin)
        assertEquals("10", parsed.holdings[0].quantity)
        assertEquals("6852.5", parsed.holdings[0].investedAmount)
        assertEquals("8650", parsed.holdings[0].currentValue)
    }

    @Test
    fun parsesMutualFundHoldingsAndKeepsSeparateFolios() {
        val parsed = resource("holdings/funds.xlsx").use { HoldingsExcelParser.parse(it, "funds.xlsx") }
        assertEquals(2, parsed.holdings.size)
        assertEquals("MUTUAL_FUND", parsed.holdings[0].kind)
        assertEquals("111", parsed.holdings[0].folio)
        assertEquals("222", parsed.holdings[1].folio)
        assertEquals("15799.91", parsed.holdings[0].investedAmount)
        assertEquals("17196.91", parsed.holdings[0].currentValue)
    }

    @Test
    fun parsesBrokerStatementsWhenPresent() {
        val stocks = File("/home/prasad/Downloads/Stocks_Holdings_Statement_5989623533_23-12-2026.xlsx")
        val funds = File("/home/prasad/Downloads/Mutual_Funds_5989623533_24-12-2026_24-12-2026.xlsx")
        if (!stocks.isFile || !funds.isFile) return
        val stockHoldings = stocks.inputStream().use { HoldingsExcelParser.parse(it, stocks.name) }
        val fundHoldings = funds.inputStream().use { HoldingsExcelParser.parse(it, funds.name) }
        assertEquals(11, stockHoldings.holdings.size)
        assertEquals(17, fundHoldings.holdings.size)
        assertTrue(stockHoldings.holdings.any { it.isin == "INE040A01034" })
        assertTrue(fundHoldings.holdings.any { it.name.contains("Parag Parikh") })
        assertEquals(2, fundHoldings.holdings.count { it.name.startsWith("Parag Parikh") })
        assertEquals("5902174.66", fundHoldings.holdings.fold(java.math.BigDecimal.ZERO) { acc, holding ->
            acc + (holding.currentValue.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO)
        }.stripTrailingZeros().toPlainString())
    }

    private fun resource(path: String) =
        checkNotNull(javaClass.classLoader?.getResourceAsStream(path)) { "Missing $path" }
}
