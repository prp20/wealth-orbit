package com.wealthorbit.android.money

import com.wealthorbit.android.vault.TradeDraft

object InvestmentConfirm {
    fun complete(symbol: String, quantity: String, price: String): Boolean {
        val qty = quantity.toBigDecimalOrNull()
        val nav = price.toBigDecimalOrNull()
        return symbol.isNotBlank() && qty != null && qty.signum() > 0 && nav != null && nav.signum() > 0
    }

    fun draft(
        symbol: String,
        quantity: String,
        price: String,
        merchant: String,
        date: String,
    ): TradeDraft = TradeDraft(
        assetType = if (symbol.all { it.isDigit() }) "MUTUAL_FUND" else "STOCK",
        externalId = symbol.trim(),
        assetName = merchant.ifBlank { symbol.trim() },
        type = "BUY",
        quantity = quantity.trim(),
        price = price.trim(),
        date = date,
    )
}
