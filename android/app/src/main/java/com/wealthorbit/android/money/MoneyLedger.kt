package com.wealthorbit.android.money

data class MoneyTxn(
    val id: String,
    val date: String,
    val amount: String,
    val direction: String,
    val category: String,
    val source: String,
    val status: String,
    val transfer: Boolean = false,
    val account: String = "",
    val merchant: String = "",
    val note: String = "",
    val smsHash: String = "",
    val vaultTransactionId: String = "",
    val pendingBody: String = "",
    val needsDetails: Boolean = false,
    val isBill: Boolean = false,
    val isInvestment: Boolean = false,
    val dueDate: String = "",
)

data class MonthTotals(val spend: String, val income: String)

object MoneyLedger {
    fun monthTotals(rows: List<MoneyTxn>, month: String): MonthTotals {
        var spend = java.math.BigDecimal.ZERO
        var income = java.math.BigDecimal.ZERO
        rows.filter { it.status == "POSTED" && it.date.startsWith(month) && !it.transfer && it.category != "transfer" }.forEach { row ->
            val amount = row.amount.toBigDecimalOrNull() ?: return@forEach
            if (row.direction == "CREDIT") income += amount else spend += amount
        }
        return MonthTotals(money(spend), money(income))
    }

    fun months(rows: List<MoneyTxn>, current: String): List<String> {
        return (rows.mapNotNull { row -> row.date.take(7).takeIf { it.length == 7 } } + current)
            .distinct()
            .sortedDescending()
    }

    fun inMonth(rows: List<MoneyTxn>, month: String): List<MoneyTxn> = rows.filter { it.date.startsWith(month) }

    fun categorySpend(rows: List<MoneyTxn>, month: String): List<Pair<String, String>> {
        return rows.filter {
            it.status == "POSTED" && it.date.startsWith(month) && it.direction == "DEBIT" && !it.transfer && it.category != "transfer"
        }.groupBy { it.category.ifBlank { "other" } }
            .map { (category, items) ->
                category to money(items.fold(java.math.BigDecimal.ZERO) { acc, row -> acc + (row.amount.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) })
            }
            .sortedByDescending { it.second.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO }
    }

    fun budgetRemaining(budget: String, rows: List<MoneyTxn>, month: String, category: String): String {
        val spent = rows.filter {
            it.status == "POSTED" && it.date.startsWith(month) && it.category == category && it.direction == "DEBIT" && !it.transfer
        }.fold(java.math.BigDecimal.ZERO) { acc, row -> acc + (row.amount.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) }
        return money((budget.toBigDecimalOrNull() ?: java.math.BigDecimal.ZERO) - spent)
    }

    private fun money(value: java.math.BigDecimal): String = value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
}
