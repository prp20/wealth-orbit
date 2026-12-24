package com.wealthorbit.android.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val displayDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

private val percentCodes = setOf(
    "OPERATING_MARGIN",
    "TAX_RATE",
    "PAT_MARGIN",
    "REVENUE_GROWTH",
    "EPS_GROWTH",
)

private val ratioCodes = setOf(
    "DEBT_TO_EQUITY",
    "INTEREST_COVERAGE",
    "CURRENT_RATIO",
    "QUICK_RATIO",
    "ASSET_TURNOVER",
)

/** Screener statement amounts are stored in crore. */
fun formatCroreAmount(value: BigDecimal?): String {
    if (value == null) return "—"
    val abs = value.abs()
    val decimals = if (abs >= BigDecimal(100)) 0 else 2
    val rounded = value.abs().setScale(decimals, RoundingMode.HALF_UP)
    val plain = rounded.toPlainString()
    val integer = plain.substringBefore('.')
    val fraction = plain.substringAfter('.', "")
    val grouped = if (integer.length <= 3) {
        integer
    } else {
        val head = integer.dropLast(3)
        val tail = integer.takeLast(3)
        val groups = mutableListOf<String>()
        var rest = head
        while (rest.length > 2) {
            groups.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) groups.add(0, rest)
        groups.joinToString(",") + "," + tail
    }
    val number = if (fraction.isNotEmpty() && fraction.any { it != '0' }) "$grouped.$fraction" else grouped
    val sign = if (value.signum() < 0 && rounded.signum() != 0) "-" else ""
    return "$sign₹$number"
}

fun formatStatementAmount(code: String, value: BigDecimal?): String {
    if (value == null) return "—"
    return when {
        code == "EPS" -> formatStockPrice(value)
        code == "ROE" || code == "ROCE" -> formatStoredPercent(value)
        code in percentCodes -> formatPercentPoints(value.setScale(2, RoundingMode.HALF_UP))
        code in ratioCodes -> formatRatio(value)
        else -> formatCroreAmount(value)
    }
}

fun formatIndicatorValue(value: BigDecimal?, priceLike: Boolean): String {
    if (value == null) return "—"
    val rounded = value.setScale(2, RoundingMode.HALF_UP)
    return if (priceLike) formatStockPrice(rounded) else formatIndexLevel(rounded)
}

fun formatPeriodLabel(periodEnd: String?, annual: Boolean): String {
    val date = parseDate(periodEnd) ?: return periodEnd?.take(10) ?: "—"
    if (annual) {
        val year = if (date.monthValue <= 3) date.year else date.year + 1
        return "FY${year.toString().takeLast(2)}"
    }
    return date.format(monthYear)
}

fun formatReadableDate(raw: String?): String {
    val date = parseDate(raw) ?: return raw?.take(10).orEmpty()
    return date.format(displayDate)
}

fun periodChangePercent(previous: BigDecimal?, latest: BigDecimal?): BigDecimal? {
    if (previous == null || latest == null || previous.compareTo(BigDecimal.ZERO) == 0) return null
    return latest.subtract(previous)
        .multiply(BigDecimal(100))
        .divide(previous.abs(), 1, RoundingMode.HALF_UP)
}

private fun parseDate(raw: String?): LocalDate? {
    if (raw.isNullOrBlank() || raw.length < 10) return null
    return runCatching { LocalDate.parse(raw.take(10)) }.getOrNull()
}
