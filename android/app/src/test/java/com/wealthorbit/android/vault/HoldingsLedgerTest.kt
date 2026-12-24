package com.wealthorbit.android.vault

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldingsLedgerTest {
    @Test
    fun buyCreatesAverageCostHolding() {
        val next = HoldingsLedger.apply(
            snapshot = emptySnapshot(),
            trade = TradeDraft(
                assetType = "STOCK",
                externalId = "RELIANCE",
                assetName = "Reliance",
                type = "BUY",
                quantity = "10",
                price = "1200",
                date = "2026-12-02",
            ),
        )
        assertEquals(1, next.holdings.size)
        assertEquals("10", next.holdings[0].currentQuantity)
        assertEquals("12000", next.holdings[0].investedAmount)
        assertEquals("1200", next.holdings[0].averageCostPerUnit)
        assertEquals(1, next.transactions.size)
        assertEquals("BUY", next.transactions[0].transactionType)
    }

    @Test
    fun secondBuyUpdatesAverageCost() {
        val first = HoldingsLedger.apply(
            emptySnapshot(),
            TradeDraft("STOCK", "RELIANCE", "Reliance", "BUY", "10", "100", "2026-12-01"),
        )
        val second = HoldingsLedger.apply(
            first,
            TradeDraft("STOCK", "RELIANCE", "Reliance", "BUY", "10", "200", "2026-12-02"),
        )
        assertEquals("20", second.holdings[0].currentQuantity)
        assertEquals("3000", second.holdings[0].investedAmount)
        assertEquals("150", second.holdings[0].averageCostPerUnit)
    }

    @Test
    fun sellReducesQuantityAndInvestedAtAverageCost() {
        val bought = HoldingsLedger.apply(
            emptySnapshot(),
            TradeDraft("STOCK", "RELIANCE", "Reliance", "BUY", "10", "100", "2026-12-01"),
        )
        val sold = HoldingsLedger.apply(
            bought,
            TradeDraft("STOCK", "RELIANCE", "Reliance", "SELL", "4", "130", "2026-12-03"),
        )
        assertEquals("6", sold.holdings[0].currentQuantity)
        assertEquals("600", sold.holdings[0].investedAmount)
        assertEquals("100", sold.holdings[0].averageCostPerUnit)
    }

    @Test
    fun sellAllDeletesHolding() {
        val bought = HoldingsLedger.apply(
            emptySnapshot(),
            TradeDraft("MUTUAL_FUND", "122639", "Flexi Cap", "BUY", "5.5", "80", "2026-11-05"),
        )
        val sold = HoldingsLedger.apply(
            bought,
            TradeDraft("MUTUAL_FUND", "122639", "Flexi Cap", "SELL", "5.5", "90", "2026-12-01"),
        )
        assertTrue(sold.holdings.isEmpty())
        assertEquals(2, sold.transactions.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveQuantity() {
        HoldingsLedger.apply(
            emptySnapshot(),
            TradeDraft("STOCK", "TCS", "TCS", "BUY", "0", "100", "2026-12-01"),
        )
    }

    @Test(expected = InsufficientHoldingsException::class)
    fun sellCannotExceedQuantity() {
        val bought = HoldingsLedger.apply(
            emptySnapshot(),
            TradeDraft("STOCK", "TCS", "TCS", "BUY", "2", "100", "2026-12-01"),
        )
        HoldingsLedger.apply(
            bought,
            TradeDraft("STOCK", "TCS", "TCS", "SELL", "3", "110", "2026-12-02"),
        )
    }

    @Test
    fun sameDayBuyAppliesBeforeSell() {
        val snapshot = emptySnapshot().copy(
            assets = listOf(
                VaultAsset("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", "STOCK", "INFY", "Infosys"),
            ),
            transactions = listOf(
                VaultTransaction(
                    transactionId = "00000000-0000-0000-0000-000000000001",
                    assetId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                    transactionType = "SELL",
                    quantity = "4",
                    pricePerUnit = "110",
                    transactionAmount = "440",
                    transactionDate = "2026-12-02",
                ),
                VaultTransaction(
                    transactionId = "ffffffff-ffff-ffff-ffff-ffffffffffff",
                    assetId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
                    transactionType = "BUY",
                    quantity = "10",
                    pricePerUnit = "100",
                    transactionAmount = "1000",
                    transactionDate = "2026-12-02",
                ),
            ),
        )
        val replayed = HoldingsLedger.replay(snapshot)
        assertEquals("6", replayed.holdings.single().currentQuantity)
    }

    @Test
    fun mutualFundTradeMatchesExistingSchemeName() {
        val imported = HoldingsLedger.apply(
            emptySnapshot().copy(
                assets = listOf(
                    VaultAsset("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa", "MUTUAL_FUND", "Parag Parikh Flexi Cap", "Parag Parikh Flexi Cap"),
                ),
            ),
            TradeDraft("MUTUAL_FUND", "122639", "Parag Parikh Flexi Cap", "BUY", "2", "80", "2026-12-02"),
        )
        assertEquals(1, imported.assets.size)
        assertEquals("Parag Parikh Flexi Cap", imported.assets.single().externalId)
        assertEquals("2", imported.holdings.single().currentQuantity)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidTradeDate() {
        HoldingsLedger.apply(
            emptySnapshot(),
            TradeDraft("STOCK", "TCS", "TCS", "BUY", "1", "100", "02-12-2026"),
        )
    }

    @Test
    fun replayRebuildsHoldingsAfterDelete() {
        val first = HoldingsLedger.apply(
            emptySnapshot(),
            TradeDraft("STOCK", "INFY", "Infosys", "BUY", "10", "100", "2026-12-01"),
        )
        val second = HoldingsLedger.apply(
            first,
            TradeDraft("STOCK", "INFY", "Infosys", "BUY", "5", "130", "2026-12-02"),
        )
        val withoutFirst = HoldingsLedger.replay(
            second.copy(transactions = second.transactions.filter { it.transactionDate != "2026-12-01" }),
        )
        assertEquals("5", withoutFirst.holdings.single().currentQuantity)
        assertEquals(BigDecimal("650"), withoutFirst.holdings.single().investedAmount.toBigDecimal())
    }

    private fun emptySnapshot() = VaultSnapshot(
        schemaVersion = 1,
        exportedAt = "2026-12-24T00:00:00Z",
        portfolioId = "22222222-2222-2222-2222-222222222222",
        assets = emptyList(),
        transactions = emptyList(),
        holdings = emptyList(),
    )
}
