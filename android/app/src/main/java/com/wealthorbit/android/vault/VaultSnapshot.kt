package com.wealthorbit.android.vault

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class VaultAsset(
    @SerialName("asset_id") val assetId: String,
    @SerialName("asset_type") val assetType: String,
    @SerialName("external_id") val externalId: String,
    @SerialName("asset_name") val assetName: String,
    @SerialName("investment_class") val investmentClass: String = "EQUITY",
    val status: String = "ACTIVE",
)

@Serializable
data class VaultTransaction(
    @SerialName("transaction_id") val transactionId: String,
    @SerialName("asset_id") val assetId: String,
    @SerialName("transaction_type") val transactionType: String,
    val quantity: String,
    @SerialName("price_per_unit") val pricePerUnit: String,
    @SerialName("transaction_amount") val transactionAmount: String,
    @SerialName("transaction_date") val transactionDate: String,
    @SerialName("source_file") val sourceFile: String? = null,
    @SerialName("source_row") val sourceRow: Int? = null,
)

@Serializable
data class VaultHolding(
    @SerialName("holding_id") val holdingId: String,
    @SerialName("asset_id") val assetId: String,
    @SerialName("current_quantity") val currentQuantity: String,
    @SerialName("invested_amount") val investedAmount: String,
    @SerialName("average_cost_per_unit") val averageCostPerUnit: String,
)

@Serializable
data class VaultSnapshot(
    @SerialName("schema_version") val schemaVersion: Int = 1,
    @SerialName("exported_at") val exportedAt: String,
    @SerialName("portfolio_id") val portfolioId: String,
    val assets: List<VaultAsset> = emptyList(),
    val transactions: List<VaultTransaction> = emptyList(),
    val holdings: List<VaultHolding> = emptyList(),
)

data class TradeDraft(
    val assetType: String,
    val externalId: String,
    val assetName: String,
    val type: String,
    val quantity: String,
    val price: String,
    val date: String,
    val transactionId: String? = null,
)

private val snapshotJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}

fun encodeVaultSnapshot(snapshot: VaultSnapshot): String = snapshotJson.encodeToString(snapshot)

fun decodeVaultSnapshot(raw: String): VaultSnapshot {
    val decoded = snapshotJson.decodeFromString<VaultSnapshot>(raw)
    if (decoded.schemaVersion != 1) error("unsupported schema_version: ${decoded.schemaVersion}")
    return decoded
}

fun VaultSnapshot.toDisplay(vaultGeneration: Int, version: Int): DecryptedPortfolio =
    parseVaultSnapshot(encodeVaultSnapshot(this), vaultGeneration, version)
