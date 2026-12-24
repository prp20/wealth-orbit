package com.wealthorbit.android.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

private val inr = NumberFormat.getCurrencyInstance(Locale("en", "IN")).apply {
    maximumFractionDigits = 2
    minimumFractionDigits = 2
}

private val indexFmt = NumberFormat.getNumberInstance(Locale.US).apply {
    maximumFractionDigits = 2
    minimumFractionDigits = 2
    isGroupingUsed = true
}

fun formatStockPrice(value: BigDecimal?): String {
    if (value == null) return "—"
    return inr.format(value.setScale(2, RoundingMode.HALF_UP))
}

fun formatIndexLevel(value: BigDecimal?): String {
    if (value == null) return "—"
    return indexFmt.format(value.setScale(2, RoundingMode.HALF_UP))
}

fun formatAsOf(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw.take(10)
}

fun formatRatio(value: BigDecimal?): String {
    if (value == null) return "—"
    return formatIndexLevel(value)
}

/** Stored fund returns are fractions (0.184 → +18.40%). */
fun formatFractionPercent(value: BigDecimal?): String {
    if (value == null) return "—"
    val pct = value.multiply(BigDecimal(100)).setScale(2, RoundingMode.HALF_UP)
    val sign = if (pct.signum() > 0) "+" else ""
    return "$sign${formatIndexLevel(pct)}%"
}

fun formatSignedPercent(value: BigDecimal?): String {
    if (value == null) return "—"
    val pct = value.setScale(2, RoundingMode.HALF_UP)
    val sign = if (pct.signum() > 0) "+" else ""
    return "$sign${formatIndexLevel(pct)}%"
}

fun dayChangePercent(close: BigDecimal?, previous: BigDecimal?): BigDecimal? {
    if (close == null || previous == null || previous.compareTo(BigDecimal.ZERO) == 0) return null
    return close.subtract(previous)
        .multiply(BigDecimal(100))
        .divide(previous, 4, RoundingMode.HALF_UP)
}

fun formatLargeMoney(value: BigDecimal?): String {
    if (value == null) return "—"
    val abs = value.abs()
    val crore = BigDecimal("10000000")
    val lakh = BigDecimal("100000")
    return when {
        abs >= crore -> "₹${formatIndexLevel(value.divide(crore, 2, RoundingMode.HALF_UP))} Cr"
        abs >= lakh -> "₹${formatIndexLevel(value.divide(lakh, 2, RoundingMode.HALF_UP))} L"
        else -> formatStockPrice(value)
    }
}

/** Match the web helper: values with abs ≤ 1.5 are treated as fractions. */
fun formatStoredPercent(value: BigDecimal?): String {
    if (value == null) return "—"
    val amount = if (value.abs() > BigDecimal.ZERO && value.abs() <= BigDecimal("1.5")) {
        value.multiply(BigDecimal(100))
    } else {
        value
    }
    return "${formatIndexLevel(amount)}%"
}

fun formatPercentPoints(value: BigDecimal?): String {
    if (value == null) return "—"
    return "${formatIndexLevel(value)}%"
}

fun friendlyMarketError(raw: String?): String {
    val text = raw.orEmpty()
    return when {
        text.contains("mutual_fund", ignoreCase = true) || text.contains("Fund catalog", ignoreCase = true) ->
            "Fund catalog is not available on this connection."
        text.contains("does not exist", ignoreCase = true) || text.contains("ERROR:", ignoreCase = true) || text.contains("Position:") ->
            "Could not load this market data."
        text.isBlank() -> "Could not load this market data."
        else -> text
    }
}

fun initials(label: String): String {
    val parts = label.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts[0].first()}${parts[1].first()}".uppercase()
    }
}
