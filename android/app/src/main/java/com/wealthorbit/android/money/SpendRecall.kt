package com.wealthorbit.android.money

import java.math.BigDecimal
import java.math.RoundingMode

object SpendRecall {
    fun apply(incoming: MoneyTxn, history: List<MoneyTxn>): MoneyTxn {
        if (incoming.status != "PENDING") return incoming
        val recognized = history.filter { row ->
            row.status == "POSTED" &&
                row.id != incoming.id &&
                row.direction == incoming.direction &&
                similarValue(row.amount, incoming.amount) &&
                accountsCompatible(incoming.account, row.account)
        }
        if (recognized.isEmpty()) return incoming

        val merchantKey = normalize(incoming.merchant)
        val sameMerchant = recognized.filter { merchantKey.isNotBlank() && normalize(it.merchant) == merchantKey }
        val match = when {
            sameMerchant.isNotEmpty() -> sameMerchant.maxByOrNull { it.date }
            uniqueRecognizedPayee(recognized) -> recognized.maxByOrNull { it.date }
            else -> null
        } ?: return incoming

        val merchant = match.merchant.ifBlank { incoming.merchant }
        val account = incoming.account.ifBlank { match.account }
        val category = match.category.ifBlank { incoming.category }
        return incoming.copy(
            merchant = merchant,
            account = account,
            category = category,
            transfer = incoming.transfer || match.transfer || category == "transfer",
            needsDetails = merchant.isBlank() || incoming.isInvestment,
        )
    }

    fun applyPending(rows: List<MoneyTxn>): List<MoneyTxn> {
        val posted = rows.filter { it.status == "POSTED" }
        return rows.map { row -> if (row.status == "PENDING") apply(row, posted) else row }
    }

    private fun uniqueRecognizedPayee(rows: List<MoneyTxn>): Boolean {
        val merchants = rows.map { normalize(it.merchant) }.filter { it.isNotBlank() }.toSet()
        return merchants.size == 1
    }

    private fun accountsCompatible(incoming: String, recognized: String): Boolean {
        if (incoming.isBlank() || recognized.isBlank()) return true
        return incoming == recognized
    }

    private fun similarValue(left: String, right: String): Boolean {
        val a = money(left) ?: return false
        val b = money(right) ?: return false
        return a.compareTo(b) == 0
    }

    private fun money(raw: String): BigDecimal? =
        raw.replace(",", "").toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP)

    private fun normalize(value: String): String =
        value.uppercase().replace(Regex("[^A-Z0-9]"), "")
}
