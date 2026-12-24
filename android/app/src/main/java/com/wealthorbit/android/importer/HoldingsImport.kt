package com.wealthorbit.android.importer

import android.content.Context
import android.net.Uri
import com.wealthorbit.android.data.ImportedHoldingsSnapshot
import com.wealthorbit.android.data.ImportedHoldingsStore
import com.wealthorbit.android.data.StoredImportedHolding
import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.vault.DecryptedPortfolio
import com.wealthorbit.android.vault.HoldingView

object HoldingsImport {
    fun importUris(context: Context, uris: List<Uri>, config: AppConfig?): ImportedHoldingsSnapshot {
        val store = ImportedHoldingsStore(context)
        var snapshot = store.load()
        uris.forEach { uri ->
            val name = displayName(context, uri)
            val parsed = context.contentResolver.openInputStream(uri)?.use { HoldingsExcelParser.parse(it, name) }
                ?: error("Could not read $name")
            val resolved = resolve(parsed.holdings, config)
            snapshot = when (resolved.firstOrNull()?.kind) {
                "STOCK" -> store.replaceStocks(resolved, parsed.sourceLabel)
                "MUTUAL_FUND" -> store.replaceFunds(resolved, parsed.sourceLabel)
                else -> snapshot
            }
        }
        return snapshot
    }

    fun merge(vault: DecryptedPortfolio?, imported: ImportedHoldingsSnapshot): DecryptedPortfolio {
        val holdings = vault?.holdings.orEmpty().toMutableList()
        imported.stocks.map { it.toHoldingView() }.forEach { addIfMissing(holdings, it) }
        imported.funds.map { it.toHoldingView() }.forEach { addIfMissing(holdings, it) }
        return DecryptedPortfolio(
            vaultGeneration = vault?.vaultGeneration ?: 0,
            version = vault?.version ?: 0,
            holdings = holdings,
            transactions = vault?.transactions.orEmpty(),
            assetCount = holdings.size,
            transactionCount = vault?.transactionCount ?: 0,
        )
    }

    internal fun sameHolding(left: HoldingView, right: HoldingView): Boolean {
        if (left.assetType != right.assetType) return false
        if (left.externalId.isNotBlank() && left.externalId.equals(right.externalId, ignoreCase = true)) return true
        if (left.assetName.equals(right.assetName, ignoreCase = true)) return true
        if (left.assetType != "MUTUAL_FUND") return false
        return left.externalId.equals(right.assetName, ignoreCase = true) ||
            left.assetName.equals(right.externalId, ignoreCase = true)
    }

    private fun addIfMissing(holdings: MutableList<HoldingView>, candidate: HoldingView) {
        if (holdings.none { sameHolding(it, candidate) }) holdings += candidate
    }

    private fun resolve(holdings: List<ImportedHolding>, config: AppConfig?): List<ImportedHolding> {
        if (config == null) return holdings
        val catalog = MarketCatalog()
        val symbols = runCatching { catalog.symbolsForIsins(config, holdings.map { it.isin }) }.getOrDefault(emptyMap())
        val schemes = runCatching { catalog.schemeCodesForNames(config, holdings.filter { it.kind == "MUTUAL_FUND" }.map { it.name }) }.getOrDefault(emptyMap())
        return holdings.map { holding ->
            when (holding.kind) {
                "STOCK" -> holding.copy(externalId = symbols[holding.isin.uppercase()].orEmpty().ifBlank { holding.isin })
                "MUTUAL_FUND" -> holding.copy(externalId = schemes[holding.name].orEmpty())
                else -> holding
            }
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        val cursor = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        cursor?.use {
            if (it.moveToFirst()) return it.getString(0).orEmpty()
        }
        return uri.lastPathSegment.orEmpty()
    }
}

private fun StoredImportedHolding.toHoldingView() = HoldingView(
    assetName = name,
    quantity = quantity,
    investedAmount = investedAmount,
    currentValue = currentValue,
    assetType = kind,
    externalId = externalId.ifBlank { if (kind == "STOCK") isin else "" },
    folio = folio,
)
