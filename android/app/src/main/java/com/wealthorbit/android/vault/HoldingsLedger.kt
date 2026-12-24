package com.wealthorbit.android.vault

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class InsufficientHoldingsException(message: String) : IllegalArgumentException(message)

object HoldingsLedger {
    fun apply(snapshot: VaultSnapshot, trade: TradeDraft): VaultSnapshot {
        val quantity = positive(trade.quantity, "quantity")
        val price = positive(trade.price, "price")
        val type = trade.type.uppercase()
        require(type == "BUY" || type == "SELL") { "transaction type must be BUY or SELL" }
        require(trade.assetType == "STOCK" || trade.assetType == "MUTUAL_FUND") { "asset type must be STOCK or MUTUAL_FUND" }
        require(trade.externalId.isNotBlank()) { "symbol or scheme code is required" }
        require(runCatching { LocalDate.parse(trade.date) }.isSuccess) { "date must be YYYY-MM-DD" }
        val amount = quantity.multiply(price)
        val assets = snapshot.assets.toMutableList()
        val existing = assets.firstOrNull { matches(it, trade) }
        val asset = existing ?: VaultAsset(
            assetId = UUID.randomUUID().toString(),
            assetType = trade.assetType,
            externalId = trade.externalId,
            assetName = trade.assetName.ifBlank { trade.externalId },
        ).also { assets += it }
        val tx = VaultTransaction(
            transactionId = trade.transactionId ?: UUID.randomUUID().toString(),
            assetId = asset.assetId,
            transactionType = type,
            quantity = plain(quantity),
            pricePerUnit = plain(price),
            transactionAmount = plain(amount),
            transactionDate = trade.date,
        )
        val transactions = snapshot.transactions.filterNot { it.transactionId == tx.transactionId } + tx
        return replay(snapshot.copy(assets = assets, transactions = transactions, exportedAt = Instant.now().toString()))
    }

    fun deleteTransaction(snapshot: VaultSnapshot, transactionId: String): VaultSnapshot =
        replay(snapshot.copy(transactions = snapshot.transactions.filterNot { it.transactionId == transactionId }))

    fun replay(snapshot: VaultSnapshot): VaultSnapshot {
        val holdings = linkedMapOf<String, MutableHolding>()
        snapshot.transactions.sortedWith(replayOrder()).forEach { tx ->
            val quantity = tx.quantity.toBigDecimal()
            val amount = tx.transactionAmount.toBigDecimal()
            val current = holdings[tx.assetId]
            if (tx.transactionType == "SELL") {
                if (current == null || current.quantity < quantity) {
                    throw InsufficientHoldingsException("insufficient holdings for redemption")
                }
                val nextQty = current.quantity.subtract(quantity)
                val nextInvested = current.invested.subtract(current.average.multiply(quantity))
                if (nextQty.signum() == 0) holdings.remove(tx.assetId)
                else holdings[tx.assetId] = current.copy(quantity = nextQty, invested = nextInvested.max(BigDecimal.ZERO))
            } else {
                if (current == null) {
                    holdings[tx.assetId] = MutableHolding(
                        holdingId = snapshot.holdings.firstOrNull { it.assetId == tx.assetId }?.holdingId ?: UUID.randomUUID().toString(),
                        quantity = quantity,
                        invested = amount,
                        average = amount.divide(quantity, 12, RoundingMode.HALF_UP),
                    )
                } else {
                    val nextQty = current.quantity.add(quantity)
                    val nextInvested = current.invested.add(amount)
                    holdings[tx.assetId] = current.copy(
                        quantity = nextQty,
                        invested = nextInvested,
                        average = nextInvested.divide(nextQty, 12, RoundingMode.HALF_UP),
                    )
                }
            }
        }
        return snapshot.copy(
            holdings = holdings.map { (assetId, holding) ->
                VaultHolding(
                    holdingId = holding.holdingId,
                    assetId = assetId,
                    currentQuantity = plain(holding.quantity),
                    investedAmount = plain(holding.invested),
                    averageCostPerUnit = plain(holding.average),
                )
            },
        )
    }

    internal fun matches(asset: VaultAsset, trade: TradeDraft): Boolean {
        if (asset.assetType != trade.assetType) return false
        if (asset.externalId.equals(trade.externalId, ignoreCase = true)) return true
        if (trade.assetType != "MUTUAL_FUND") return false
        val tradeName = trade.assetName.ifBlank { trade.externalId }
        return asset.assetName.equals(tradeName, ignoreCase = true) ||
            asset.externalId.equals(tradeName, ignoreCase = true) ||
            asset.assetName.equals(trade.externalId, ignoreCase = true)
    }

    private fun replayOrder() = compareBy<VaultTransaction> { it.transactionDate }
        .thenBy { if (it.transactionType.equals("SELL", ignoreCase = true)) 1 else 0 }
        .thenBy { it.transactionId }

    private data class MutableHolding(
        val holdingId: String,
        val quantity: BigDecimal,
        val invested: BigDecimal,
        val average: BigDecimal,
    )

    private fun positive(raw: String, label: String): BigDecimal {
        val value = raw.toBigDecimalOrNull() ?: throw IllegalArgumentException("$label must be positive")
        if (value.signum() <= 0) throw IllegalArgumentException("$label must be positive")
        return value
    }

    private fun plain(value: BigDecimal): String = value.stripTrailingZeros().toPlainString()
}
