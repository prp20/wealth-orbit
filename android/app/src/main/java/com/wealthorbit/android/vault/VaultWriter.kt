package com.wealthorbit.android.vault

import android.content.Context
import com.wealthorbit.android.db.AppConfig
import java.time.Instant
import java.util.UUID

data class TradeWriteResult(val version: Int, val transactionId: String)

class VaultWriter(private val repo: VaultRepository = VaultRepository()) {
    fun loadSnapshot(config: AppConfig): Pair<VaultSnapshot, VaultRow?> {
        val row = repo.fetchRow(config)
        if (row == null) {
            return VaultSnapshot(
                exportedAt = Instant.now().toString(),
                portfolioId = UUID.randomUUID().toString(),
            ) to null
        }
        val json = VaultCrypto.decryptSnapshot(row.ciphertext, config.encryptionSecret, config.vaultUserId, row.vaultGeneration)
        return decodeVaultSnapshot(json) to row
    }

    fun saveTrade(config: AppConfig, trade: TradeDraft): TradeWriteResult {
        val (snapshot, row) = loadSnapshot(config)
        val transactionId = trade.transactionId ?: UUID.randomUUID().toString()
        val next = HoldingsLedger.apply(snapshot, trade.copy(transactionId = transactionId))
        return TradeWriteResult(persist(config, next, row), transactionId)
    }

    fun deleteTrade(config: AppConfig, transactionId: String): Int {
        val (snapshot, row) = loadSnapshot(config)
        val next = HoldingsLedger.deleteTransaction(snapshot, transactionId)
        return persist(config, next, row)
    }

    private fun persist(config: AppConfig, snapshot: VaultSnapshot, row: VaultRow?): Int {
        val generation = row?.vaultGeneration ?: 1
        val expected = row?.version ?: 0
        val ciphertext = VaultCrypto.encryptSnapshot(
            encodeVaultSnapshot(snapshot.copy(exportedAt = Instant.now().toString())),
            secret = config.encryptionSecret,
            userId = config.vaultUserId,
            vaultGeneration = generation,
        )
        return repo.putCiphertext(config, expected, ciphertext, generation)
    }
}

class VaultWriteStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vault_writes", Context.MODE_PRIVATE)
    fun started(): Boolean = prefs.getBoolean("started", false)
    fun markStarted() { prefs.edit().putBoolean("started", true).apply() }
}
