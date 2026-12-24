package com.wealthorbit.android.vault

import android.content.Context
import com.wealthorbit.android.data.ImportedHoldingsStore
import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.importer.HoldingsImport

object PortfolioBook {
    fun load(context: Context, config: AppConfig?, vault: VaultRepository = VaultRepository()): DecryptedPortfolio {
        val imported = ImportedHoldingsStore(context).load()
        val decrypted = config?.let { runCatching { vault.loadDecrypted(it) }.getOrNull() }
        return HoldingsImport.merge(decrypted, imported)
    }
}
