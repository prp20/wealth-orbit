package com.wealthorbit.android.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

@Serializable
data class CachedQuote(
    val id: String,
    val title: String,
    val subtitle: String,
    val value: String,
    val change: String? = null,
    val kind: String = "STOCK",
)

@Serializable
data class HomeSnapshot(
    val invested: String,
    val holdingsLabel: String,
    val chips: List<String> = emptyList(),
    val indexes: List<CachedQuote> = emptyList(),
    val watchlist: List<CachedQuote> = emptyList(),
)

@Serializable
data class QuoteListSnapshot(val rows: List<CachedQuote> = emptyList())

@Serializable
data class CachedHolding(
    val name: String,
    val subtitle: String,
    val invested: String,
    val kind: String,
    val externalId: String,
)

@Serializable
data class PortfolioSnapshot(
    val invested: String,
    val chips: List<String> = emptyList(),
    val holdings: List<CachedHolding> = emptyList(),
)

fun encodeHome(snapshot: HomeSnapshot): String = json.encodeToString(snapshot)
fun decodeHome(raw: String): HomeSnapshot? = runCatching { json.decodeFromString<HomeSnapshot>(raw) }.getOrNull()
fun encodeQuotes(snapshot: QuoteListSnapshot): String = json.encodeToString(snapshot)
fun decodeQuotes(raw: String): QuoteListSnapshot? = runCatching { json.decodeFromString<QuoteListSnapshot>(raw) }.getOrNull()
fun encodePortfolio(snapshot: PortfolioSnapshot): String = json.encodeToString(snapshot)
fun decodePortfolio(raw: String): PortfolioSnapshot? = runCatching { json.decodeFromString<PortfolioSnapshot>(raw) }.getOrNull()
