package com.wealthorbit.android.vault

import org.junit.Assert.assertEquals
import org.junit.Test

class VaultParseTest {
    @Test
    fun parsesHoldingsAndTransactions() {
        val json = """
            {
              "assets": [
                {"asset_id":"a1","asset_type":"STOCK","external_id":"RELIANCE","asset_name":"Reliance"},
                {"asset_id":"a2","asset_type":"MUTUAL_FUND","external_id":"122639","asset_name":"Flexi Cap"}
              ],
              "holdings": [
                {"asset_id":"a1","current_quantity":"10","invested_amount":"12000"},
                {"asset_id":"a2","current_quantity":"5.5","invested_amount":"8000"}
              ],
              "transactions": [
                {"asset_id":"a1","transaction_type":"BUY","quantity":"10","price_per_unit":"1200","transaction_amount":"12000","transaction_date":"2026-12-02"},
                {"asset_id":"a2","transaction_type":"BUY","quantity":"5.5","price_per_unit":"80","transaction_amount":"440","transaction_date":"2026-11-05"}
              ]
            }
        """.trimIndent()
        val parsed = parseVaultSnapshot(json, vaultGeneration = 1, version = 3)
        assertEquals(2, parsed.holdings.size)
        assertEquals("STOCK", parsed.holdings[0].assetType)
        assertEquals("RELIANCE", parsed.holdings[0].externalId)
        assertEquals(2, parsed.transactions.size)
        assertEquals("2026-12-02", parsed.transactions[0].date)
        assertEquals("BUY", parsed.transactions[0].type)
        assertEquals(3, parsed.version)
    }

    @Test
    fun missingHoldingNumbersStayBlank() {
        val json = """
            {
              "assets": [{"asset_id":"a1","asset_type":"STOCK","external_id":"RELIANCE","asset_name":"Reliance"}],
              "holdings": [{"asset_id":"a1"}],
              "transactions": []
            }
        """.trimIndent()
        val parsed = parseVaultSnapshot(json, vaultGeneration = 1, version = 1)
        assertEquals("", parsed.holdings.single().quantity)
        assertEquals("", parsed.holdings.single().investedAmount)
    }
}
