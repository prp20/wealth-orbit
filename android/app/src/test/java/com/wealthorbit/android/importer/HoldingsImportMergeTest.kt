package com.wealthorbit.android.importer

import com.wealthorbit.android.data.ImportedHoldingsSnapshot
import com.wealthorbit.android.data.StoredImportedHolding
import com.wealthorbit.android.vault.DecryptedPortfolio
import com.wealthorbit.android.vault.HoldingView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldingsImportMergeTest {
    @Test
    fun keepsExcelHoldingsWhenVaultAlreadyHasAPhoneTrade() {
        val vault = DecryptedPortfolio(
            vaultGeneration = 1,
            version = 2,
            holdings = listOf(
                HoldingView("Reliance", "1", "1200", assetType = "STOCK", externalId = "RELIANCE"),
            ),
            assetCount = 1,
            transactionCount = 1,
        )
        val imported = ImportedHoldingsSnapshot(
            stocks = listOf(
                StoredImportedHolding("Reliance", "STOCK", "10", "12000", externalId = "RELIANCE"),
                StoredImportedHolding("Infosys", "STOCK", "3", "4500", externalId = "INFY"),
            ),
            funds = listOf(
                StoredImportedHolding("Flexi Cap", "MUTUAL_FUND", "5", "8000", externalId = "122639"),
            ),
        )
        val merged = HoldingsImport.merge(vault, imported)
        assertEquals(3, merged.holdings.size)
        assertTrue(merged.holdings.any { it.externalId == "RELIANCE" && it.quantity == "1" })
        assertTrue(merged.holdings.any { it.externalId == "INFY" })
        assertTrue(merged.holdings.any { it.assetName == "Flexi Cap" })
    }
}
