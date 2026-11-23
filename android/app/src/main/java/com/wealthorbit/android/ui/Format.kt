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
    // Prefer YYYY-MM-DD if present
    return raw.take(10)
}
