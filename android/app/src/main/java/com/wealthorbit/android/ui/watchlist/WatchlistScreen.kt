package com.wealthorbit.android.ui.watchlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.data.WatchItem
import com.wealthorbit.android.data.WatchlistStore
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.FundSummary
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.market.PricedQuote
import com.wealthorbit.android.market.SparklineCatalog
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.OrbitRefresh
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.ScreenHeader
import com.wealthorbit.android.ui.components.SearchPill
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.SkeletonScreen
import com.wealthorbit.android.ui.components.StatusBanner
import com.wealthorbit.android.ui.components.TonalAction
import com.wealthorbit.android.ui.formatFractionPercent
import com.wealthorbit.android.ui.formatStockPrice
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WatchlistScreen(
    onOpenStock: (String) -> Unit,
    onOpenFund: (String) -> Unit,
) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    val sparks = remember { SparklineCatalog() }
    val watch = remember { WatchlistStore(context) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(watch.load()) }
    var filter by remember { mutableStateOf("All") }
    var sort by remember { mutableStateOf("Added") }
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var stockHits by remember { mutableStateOf<List<PricedQuote>>(emptyList()) }
    var fundHits by remember { mutableStateOf<List<FundSummary>>(emptyList()) }
    var quotes by remember { mutableStateOf<Map<String, PricedQuote>>(emptyMap()) }
    var funds by remember { mutableStateOf<Map<String, FundSummary>>(emptyMap()) }
    var stockSparks by remember { mutableStateOf<Map<String, List<Float>>>(emptyMap()) }
    var fundSparks by remember { mutableStateOf<Map<String, List<Float>>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    fun refresh() {
        scope.launch {
            loading = true
            val current = watch.load()
            items = current
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cfg = store.load()
                    val stockRows = catalog.stockQuotesForSymbols(cfg, current.filter { it.kind == "STOCK" }.map { it.id })
                    val fundRows = catalog.fundsByCodes(cfg, current.filter { it.kind == "FUND" }.map { it.id })
                    val stockSparkRows = runCatching { sparks.stocks(cfg, stockRows.map { it.id }) }.getOrDefault(emptyMap())
                    val fundSparkRows = runCatching { sparks.funds(cfg, fundRows.map { it.schemeCode }) }.getOrDefault(emptyMap())
                    WatchSnapshot(stockRows, fundRows, stockSparkRows, fundSparkRows)
                }
            }
            loading = false
            result.fold(
                onSuccess = {
                    quotes = it.stocks.associateBy { row -> row.id.uppercase() }
                    funds = it.funds.associateBy { row -> row.schemeCode }
                    stockSparks = it.stockSparks
                    fundSparks = it.fundSparks
                    error = null
                },
                onFailure = { error = PostgresPooler.formatThrowable(it) },
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }
    LaunchedEffect(query, adding) {
        if (!adding || query.isBlank()) {
            stockHits = emptyList()
            fundHits = emptyList()
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            runCatching { catalog.stockQuotes(store.load(), query, 8) }.getOrDefault(emptyList()) to
                runCatching { catalog.funds(store.load(), query, limit = 8) }.getOrDefault(emptyList())
        }
        stockHits = result.first
        fundHits = result.second
    }

    val filtered = items.filter {
        when (filter) {
            "Stocks" -> it.kind == "STOCK"
            "Funds" -> it.kind == "FUND"
            else -> true
        }
    }
    val shown = when (sort) {
        "Name" -> filtered.sortedBy { it.label.uppercase() }
        "Change" -> filtered.sortedByDescending { item ->
            if (item.kind == "FUND") funds[item.id]?.return1y ?: BigDecimal("-9999")
            else quotes[item.id.uppercase()]?.changePercent ?: BigDecimal("-9999")
        }
        else -> filtered
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ScreenHeader(title = "Watchlist", subtitle = "${items.size} watched") {
            TonalAction(if (adding) "Done" else "+ Add") { adding = !adding }
        }
        ChipRow(listOf("All", "Stocks", "Funds"), filter) { filter = it }
        ChipRow(listOf("Added", "Name", "Change"), sort) { sort = it }
        error?.let { StatusBanner(it, warning = true) }
        if (adding) {
            SearchPill(query, { query = it }, "Symbol, company, or fund", Modifier.padding(bottom = 8.dp))
        }
        if (loading && quotes.isEmpty() && funds.isEmpty() && items.isNotEmpty()) {
            SkeletonScreen(includeHero = false)
        } else {
            OrbitRefresh(refreshing = loading, onRefresh = { refresh() }) {
                LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
                    if (adding) {
                        val hits = stockHits.size + fundHits.size
                        if (hits > 0) item { SectionTitle("Add to watchlist") }
                        itemsIndexed(stockHits, key = { _, hit -> "add-s-${hit.id}" }) { index, hit ->
                            QuoteCard(
                                hit.id,
                                hit.name,
                                formatStockPrice(hit.price),
                                hit.changePercent,
                                onClick = {
                                    watch.toggle(WatchItem("STOCK", hit.id, hit.id))
                                    refresh()
                                },
                                groupIndex = index,
                                groupCount = hits,
                            )
                            if (index < hits - 1) Box(Modifier.padding(top = 2.dp))
                        }
                        itemsIndexed(fundHits, key = { _, hit -> "add-f-${hit.schemeCode}" }) { index, hit ->
                            QuoteCard(
                                hit.name,
                                hit.category,
                                formatStockPrice(hit.nav),
                                meta = formatFractionPercent(hit.return1y),
                                onClick = {
                                    watch.toggle(WatchItem("FUND", hit.schemeCode, hit.name))
                                    refresh()
                                },
                                groupIndex = stockHits.size + index,
                                groupCount = hits,
                            )
                            if (stockHits.size + index < hits - 1) Box(Modifier.padding(top = 2.dp))
                        }
                    }
                    if (shown.isNotEmpty()) item { SectionTitle("Watching") }
                    itemsIndexed(shown, key = { _, item -> item.kind + item.id }) { index, item ->
                        val remove: (@Composable () -> Unit)? = if (!adding) null else {
                            {
                                Text(
                                    "Remove",
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier
                                        .clickable {
                                            watch.toggle(item)
                                            refresh()
                                        }
                                        .padding(start = 4.dp),
                                )
                            }
                        }
                        if (item.kind == "FUND") {
                            val fund = funds[item.id]
                            QuoteCard(
                                item.label,
                                "Fund · NAV ${fund?.asOf ?: "—"}",
                                formatStockPrice(fund?.nav),
                                meta = "1Y ${formatFractionPercent(fund?.return1y)}",
                                onClick = { onOpenFund(item.id) },
                                sparkline = if (adding) emptyList() else fundSparks[item.id].orEmpty(),
                                groupIndex = index,
                                groupCount = shown.size,
                                titleMaxLines = 2,
                                trailing = remove,
                            )
                        } else {
                            val quote = quotes[item.id.uppercase()]
                            QuoteCard(
                                item.id,
                                quote?.name ?: item.label,
                                formatStockPrice(quote?.price),
                                quote?.changePercent,
                                onClick = { onOpenStock(item.id) },
                                sparkline = if (adding) emptyList() else stockSparks[item.id.uppercase()].orEmpty(),
                                groupIndex = index,
                                groupCount = shown.size,
                                sharedSymbol = item.id,
                                trailing = remove,
                            )
                        }
                        if (index < shown.lastIndex) Box(Modifier.padding(top = 2.dp))
                    }
                    if (shown.isEmpty()) {
                        item {
                            Text(
                                when (filter) {
                                    "Funds" -> "No funds on your watchlist. Tap + Add to follow a fund."
                                    "Stocks" -> "No stocks on your watchlist. Tap + Add to follow a stock."
                                    else -> "Your watchlist is empty. Add stocks or funds to follow them here."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }
                    }
                    if (adding || shown.isNotEmpty()) item {
                        Text(
                            if (adding) "Search to add. Tap Remove to drop a name."
                            else "Tap + Add to follow more stocks or funds.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }
        }
    }
}

private data class WatchSnapshot(
    val stocks: List<PricedQuote>,
    val funds: List<FundSummary>,
    val stockSparks: Map<String, List<Float>>,
    val fundSparks: Map<String, List<Float>>,
)
