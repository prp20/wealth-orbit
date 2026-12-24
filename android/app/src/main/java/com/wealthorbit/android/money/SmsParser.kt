package com.wealthorbit.android.money

import java.security.MessageDigest
import java.util.Locale

data class ParsedSms(
    val amount: String,
    val direction: String,
    val accountHint: String = "",
    val merchant: String = "",
    val category: String = "other",
    val availableBalance: String = "",
    val date: String = "",
    val dueDate: String = "",
    val needsDetails: Boolean = false,
    val isBill: Boolean = false,
    val isInvestment: Boolean = false,
)

object SmsParser {
    private val otp = Regex("""\b(otp|one[ -]?time password|verification code|do not share)\b""", RegexOption.IGNORE_CASE)
    private val financial = Regex("""\b(debited|credited|spent|paid|withdrawn|upi|avl bal|available bal|a/c|acct|sip|folio|bill of)\b""", RegexOption.IGNORE_CASE)
    private val amountRx = Regex("""(?:rs\.?|inr|₹)\s*([0-9,]+(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
    private val accountRx = Regex("""(?:a/c|acct|account|card)\s*(?:no\.?)?\s*[xX*]*([0-9]{3,4})""", RegexOption.IGNORE_CASE)
    private val merchantRx = Regex("""\b(?:to|at|towards)\s+([A-Za-z0-9 .&'-]{2,40})""", RegexOption.IGNORE_CASE)
    private val balanceRx = Regex("""(?:avl|available)\s*bal(?:ance)?\s*(?:rs\.?|inr|₹)?\s*([0-9,]+(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
    private val dateRx = Regex("""\b(\d{2})[-/](\d{2})[-/](\d{2,4})\b""")
    private val dueRx = Regex("""due on\s+(\d{2})[-/](\d{2})[-/](\d{2,4})""", RegexOption.IGNORE_CASE)
    private val banks = listOf("HDFC", "ICICI", "SBI", "AXIS", "KOTAK", "PAYTM", "CAMS", "KFIN", "GROWW", "ZERODHA", "UPSTOX")

    fun parse(sender: String, body: String): ParsedSms? {
        val text = body.trim()
        if (text.isBlank()) return null
        if (otp.containsMatchIn(text)) return null
        val looksFinancial = financial.containsMatchIn(text) || amountRx.containsMatchIn(text) && banks.any { sender.contains(it, true) }
        if (!looksFinancial) return null
        if (isPersonalSender(sender) && !financial.containsMatchIn(text)) return null

        val amount = amountRx.find(text)?.groupValues?.get(1)?.replace(",", "")?.let { normalizeAmount(it) } ?: return null
        val lower = text.lowercase(Locale.US)
        val isBill = lower.contains("bill") && (lower.contains("due") || lower.contains("payable"))
        val isInvestment = listOf("sip", "folio", "cams", "kfin", "mutual fund", "nav").any { lower.contains(it) } ||
            banks.any { sender.contains(it, true) && it in setOf("CAMS", "KFIN", "GROWW", "ZERODHA", "UPSTOX") }
        val direction = when {
            isBill -> "DEBIT"
            lower.contains("credited") || lower.contains("received") -> "CREDIT"
            else -> "DEBIT"
        }
        val merchant = if (isBill || isInvestment) {
            ""
        } else {
            merchantRx.find(text)?.groupValues?.get(1).orEmpty()
                .substringBefore(" Avl")
                .substringBefore(" UPI")
                .trim()
                .trimEnd('.', ',')
        }
        val needsDetails = isInvestment || merchant.isBlank()
        val category = when {
            isInvestment -> "investment"
            isBill -> "bills"
            direction == "CREDIT" -> "income"
            merchant.contains("swiggy", true) || merchant.contains("zomato", true) -> "food"
            lower.contains("uber") || lower.contains("ola") -> "transport"
            else -> "other"
        }
        return ParsedSms(
            amount = amount,
            direction = direction,
            accountHint = accountRx.find(text)?.groupValues?.get(1).orEmpty(),
            merchant = merchant,
            category = category,
            availableBalance = balanceRx.find(text)?.groupValues?.get(1)?.replace(",", "")?.let { normalizeAmount(it) }.orEmpty(),
            date = dateRx.find(text)?.let { isoDate(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }.orEmpty(),
            dueDate = dueRx.find(text)?.let { isoDate(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }.orEmpty(),
            needsDetails = needsDetails,
            isBill = isBill,
            isInvestment = isInvestment,
        )
    }

    fun hash(sender: String, timestamp: Long, body: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest("$sender|$timestamp|$body".toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun isPersonalSender(sender: String): Boolean =
        sender.filter { it.isDigit() }.length >= 10 && banks.none { sender.contains(it, true) }

    private fun normalizeAmount(raw: String): String {
        val value = raw.toBigDecimal()
        return value.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString()
    }

    private fun isoDate(day: String, month: String, year: String): String {
        val yyyy = if (year.length == 2) "20$year" else year
        return "$yyyy-$month-$day"
    }
}
