package com.wealthorbit.android.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultSnapshotCodecTest {
    @Test
    fun roundTripKeepsDecimalStringsAndIds() {
        val original = VaultSnapshot(
            schemaVersion = 1,
            exportedAt = "2026-11-23T00:00:00+00:00",
            portfolioId = "22222222-2222-2222-2222-222222222222",
            assets = listOf(
                VaultAsset("a1", "STOCK", "RELIANCE", "Reliance", "EQUITY", "ACTIVE"),
            ),
            transactions = listOf(
                VaultTransaction("t1", "a1", "BUY", "10", "1200.5", "12005", "2026-12-02", null, null),
            ),
            holdings = listOf(
                VaultHolding("h1", "a1", "10", "12005", "1200.5"),
            ),
        )
        val encoded = encodeVaultSnapshot(original)
        assertTrue(encoded.contains("\"quantity\":\"10\""))
        assertTrue(encoded.contains("\"price_per_unit\":\"1200.5\""))
        val decoded = decodeVaultSnapshot(encoded)
        assertEquals(original.portfolioId, decoded.portfolioId)
        assertEquals("RELIANCE", decoded.assets.single().externalId)
        assertEquals("1200.5", decoded.transactions.single().pricePerUnit)
        assertEquals("12005", decoded.holdings.single().investedAmount)
        val view = parseVaultSnapshot(encoded, vaultGeneration = 1, version = 4)
        assertEquals("Reliance", view.holdings.single().assetName)
        assertEquals(4, view.version)
    }
}
