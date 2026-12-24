package com.wealthorbit.android.money

import java.math.RoundingMode
import java.security.MessageDigest

object AxioCsvParser {
    fun parse(text: String): List<MoneyTxn> {
        val records = parseCsv(text)
        val headerIndex = records.indexOfFirst { row -> row.firstOrNull()?.equals("DATE", ignoreCase = true) == true }
        if (headerIndex < 0) return emptyList()
        val header = records[headerIndex].map { it.trim().uppercase() }
        return records.drop(headerIndex + 1).mapNotNull { row -> toTxn(header, row) }
    }

    private fun toTxn(header: List<String>, row: List<String>): MoneyTxn? {
        fun col(name: String): String {
            val index = header.indexOf(name)
            return if (index >= 0 && index < row.size) row[index].trim() else ""
        }
        val date = col("DATE")
        if (!date.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) return null
        val amount = money(col("AMOUNT")) ?: return null
        val direction = if (col("DR/CR").equals("CR", true)) "CREDIT" else "DEBIT"
        val axioCategory = col("CATEGORY")
        val expense = col("EXPENSE")
        val income = col("INCOME")
        val mapped = mapCategory(axioCategory, direction)
        val transfer = isTransfer(direction, expense, income)
        val category = if (!transfer && mapped == "transfer") "other" else mapped
        val account = accountHint(col("ACCOUNT"))
        val merchant = col("PLACE")
        val time = col("TIME")
        val id = "axio-" + hash("$date|$time|$merchant|$amount|$direction|$account")
        return MoneyTxn(
            id = id,
            date = date,
            amount = amount,
            direction = direction,
            category = category,
            source = "axio",
            status = "POSTED",
            transfer = transfer,
            account = account,
            merchant = merchant,
            note = axioCategory,
            needsDetails = false,
            isBill = category == "bills",
            isInvestment = category == "investment",
        )
    }

    private fun isTransfer(direction: String, expense: String, income: String): Boolean {
        if (direction == "CREDIT") return !income.equals("Yes", true)
        return !expense.equals("Yes", true)
    }

    private fun mapCategory(raw: String, direction: String): String {
        val key = raw.trim().uppercase()
        return when (key) {
            "FOOD & DRINKS", "GROCERIES", "FOOD" -> "food"
            "TRAVEL", "FUEL", "TRANSPORT" -> "transport"
            "BILLS" -> "bills"
            "SHOPPING" -> "shopping"
            "TRANSFER", "BILL PAYMENT" -> "transfer"
            "INVESTMENT" -> "investment"
            "CREDIT", "INCOME" -> if (direction == "CREDIT") "income" else "other"
            else -> "other"
        }
    }

    private fun accountHint(account: String): String {
        val digits = Regex("""(\d{3,4})""").findAll(account).lastOrNull()?.value
        return digits ?: account.filter { it.isLetterOrDigit() }.takeLast(4)
    }

    private fun money(raw: String): String? {
        val value = raw.replace(",", "").replace("₹", "").trim().toBigDecimalOrNull() ?: return null
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString()
    }

    private fun hash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val input = text.replace("\r\n", "\n").replace('\r', '\n')
        while (i < input.length) {
            val ch = input[i]
            when {
                quoted && ch == '"' && i + 1 < input.length && input[i + 1] == '"' -> {
                    cell.append('"')
                    i += 1
                }
                ch == '"' -> quoted = !quoted
                !quoted && ch == ',' -> {
                    row += cell.toString()
                    cell.clear()
                }
                !quoted && ch == '\n' -> {
                    row += cell.toString()
                    cell.clear()
                    if (row.any { it.isNotBlank() }) rows += row.toList()
                    row.clear()
                }
                else -> cell.append(ch)
            }
            i += 1
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row += cell.toString()
            if (row.any { it.isNotBlank() }) rows += row.toList()
        }
        return rows
    }
}

object AxioImport {
    fun merge(existing: List<MoneyTxn>, imported: List<MoneyTxn>): List<MoneyTxn> {
        val known = existing.map { it.id }.toMutableSet()
        val next = existing.toMutableList()
        val claimedSms = mutableSetOf<String>()
        imported.forEach { row ->
            if (row.id !in known) {
                next += row
                known += row.id
            }
            val matchIndex = next.indexOfFirst { current ->
                current.status != "IGNORED" &&
                    current.id !in claimedSms &&
                    current.source != "axio" &&
                    current.direction == row.direction &&
                    similarAmount(current.amount, row.amount) &&
                    accountsCompatible(current.account, row.account) &&
                    sameSpendWindow(current.date, row.date) &&
                    merchantsCompatible(current.merchant, row.merchant)
            }
            if (matchIndex >= 0) {
                val sms = next[matchIndex]
                claimedSms += sms.id
                next[matchIndex] = sms.copy(status = "IGNORED")
            }
        }
        return next
    }

    private fun similarAmount(left: String, right: String): Boolean {
        val a = left.replace(",", "").toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP) ?: return false
        val b = right.replace(",", "").toBigDecimalOrNull()?.setScale(2, RoundingMode.HALF_UP) ?: return false
        return a.compareTo(b) == 0
    }

    private fun accountsCompatible(left: String, right: String): Boolean {
        if (left.isBlank() || right.isBlank()) return true
        return left == right
    }

    private fun merchantsCompatible(left: String, right: String): Boolean {
        if (left.isBlank() || right.isBlank()) return true
        val a = left.lowercase().filter { it.isLetterOrDigit() }
        val b = right.lowercase().filter { it.isLetterOrDigit() }
        if (a.isBlank() || b.isBlank()) return true
        if (a == b || a.contains(b) || b.contains(a)) return true
        val leftTokens = left.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 4 }.toSet()
        val rightTokens = right.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 4 }.toSet()
        return leftTokens.intersect(rightTokens).isNotEmpty()
    }

    private fun sameSpendWindow(left: String, right: String): Boolean {
        if (left == right) return true
        val start = runCatching { java.time.LocalDate.parse(left) }.getOrNull() ?: return false
        val end = runCatching { java.time.LocalDate.parse(right) }.getOrNull() ?: return false
        return kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(start, end)) <= 1
    }
}
