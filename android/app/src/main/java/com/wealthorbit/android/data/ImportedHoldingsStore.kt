package com.wealthorbit.android.data

import android.content.Context
import com.wealthorbit.android.importer.ImportedHolding
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class StoredImportedHolding(
    val name: String,
    val kind: String,
    val quantity: String,
    val investedAmount: String,
    val currentValue: String = "",
    val externalId: String = "",
    val isin: String = "",
    val folio: String = "",
)

@Serializable
data class ImportedHoldingsSnapshot(
    val stocks: List<StoredImportedHolding> = emptyList(),
    val funds: List<StoredImportedHolding> = emptyList(),
    val stocksFile: String = "",
    val fundsFile: String = "",
)

class ImportedHoldingsStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "imported-holdings.json")
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): ImportedHoldingsSnapshot {
        if (!file.isFile) return ImportedHoldingsSnapshot()
        return runCatching { json.decodeFromString<ImportedHoldingsSnapshot>(file.readText()) }.getOrDefault(ImportedHoldingsSnapshot())
    }

    fun save(snapshot: ImportedHoldingsSnapshot) {
        file.writeText(json.encodeToString(snapshot))
    }

    fun replaceStocks(holdings: List<ImportedHolding>, fileName: String): ImportedHoldingsSnapshot {
        val next = load().copy(stocks = holdings.map { it.toStored() }, stocksFile = fileName)
        save(next)
        return next
    }

    fun replaceFunds(holdings: List<ImportedHolding>, fileName: String): ImportedHoldingsSnapshot {
        val next = load().copy(funds = holdings.map { it.toStored() }, fundsFile = fileName)
        save(next)
        return next
    }
}

fun ImportedHolding.toStored() = StoredImportedHolding(
    name = name,
    kind = kind,
    quantity = quantity,
    investedAmount = investedAmount,
    currentValue = currentValue,
    externalId = externalId,
    isin = isin,
    folio = folio,
)

fun StoredImportedHolding.toImported() = ImportedHolding(
    name = name,
    kind = kind,
    quantity = quantity,
    investedAmount = investedAmount,
    currentValue = currentValue,
    externalId = externalId,
    isin = isin,
    folio = folio,
)

fun ImportedHoldingsSnapshot.allHoldings(): List<StoredImportedHolding> = stocks + funds
