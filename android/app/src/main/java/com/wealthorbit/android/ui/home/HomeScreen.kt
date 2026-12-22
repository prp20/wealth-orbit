package com.wealthorbit.android.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.data.CachedQuote
import com.wealthorbit.android.data.HomeSnapshot
import com.wealthorbit.android.data.ScreenCache
import com.wealthorbit.android.data.WatchlistStore
import com.wealthorbit.android.data.decodeHome
import com.wealthorbit.android.data.encodeHome
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.ui.components.HeroCard
import com.wealthorbit.android.ui.components.PulseCard
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.StatusBanner
import com.wealthorbit.android.ui.formatFractionPercent
import com.wealthorbit.android.ui.formatIndexLevel
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.vault.VaultRepository
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onOpenStock: (String) -> Unit = {},
    onOpenFund: (String) -> Unit = {},
    onOpenIndexes: () -> Unit = {},
    onOpenWatchlist: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    val vault = remember { VaultRepository() }
    val watch = remember { WatchlistStore(context) }
    val cache = remember { ScreenCache(context) }
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var offline by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var snapshot by remember { mutableStateOf(decodeHome(cache.read("home").orEmpty())) }
    var query by remember { mutableStateOf("") }
    var stockHits by remember { mutableStateOf(emptyList<com.wealthorbit.android.market.PricedQuote>()) }
    var fundHits by remember { mutableStateOf(emptyList<com.wealthorbit.android.market.FundSummary>()) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                    val cfg = store.load()
                    val items = watch.load()
                    val indexes = catalog.indexQuotes(cfg, limit = 6)
                    val stocks = catalog.stockQuotesForSymbols(cfg, items.filter { it.kind == "STOCK" }.map { it.id })
                    val funds = catalog.fundsByCodes(cfg, items.filter { it.kind == "FUND" }.map { it.id })
                    val portfolio = runCatching { vault.loadDecrypted(cfg) }.getOrNull()
                    val invested = portfolio?.holdings
                        ?.mapNotNull { runCatching { BigDecimal(it.investedAmount) }.getOrNull() }
                        ?.fold(BigDecimal.ZERO, BigDecimal::add)
                    val fundInvested = portfolio?.holdings
                        ?.filter { it.assetType == "MUTUAL_FUND" }
                        ?.mapNotNull { runCatching { BigDecimal(it.investedAmount) }.getOrNull() }
                        ?.fold(BigDecimal.ZERO, BigDecimal::add) ?: BigDecimal.ZERO
                    val stockInvested = portfolio?.holdings
                        ?.filter { it.assetType == "STOCK" }
                        ?.mapNotNull { runCatching { BigDecimal(it.investedAmount) }.getOrNull() }
                        ?.fold(BigDecimal.ZERO, BigDecimal::add) ?: BigDecimal.ZERO
                    val total = invested ?: BigDecimal.ZERO
                    val chips = if (total > BigDecimal.ZERO) {
                        val fundPct = fundInvested.multiply(BigDecimal(100)).divide(total, 0, java.math.RoundingMode.HALF_UP)
                        val stockPct = stockInvested.multiply(BigDecimal(100)).divide(total, 0, java.math.RoundingMode.HALF_UP)
                        listOf("Funds $fundPct%", "Stocks $stockPct%")
                    } else emptyList()
                    HomeSnapshot(
                        invested = formatStockPrice(invested),
                        holdingsLabel = "${portfolio?.holdings?.size ?: 0} holdings · cost basis · market value not available yet",
                        chips = chips,
                        indexes = indexes.map {
                            CachedQuote(it.id, it.name, it.asOf.orEmpty(), formatIndexLevel(it.price), it.changePercent?.toPlainString(), "INDEX")
                        },
                        watchlist = stocks.map {
                            CachedQuote(it.id, it.id, it.name, formatStockPrice(it.price), it.changePercent?.toPlainString(), "STOCK")
                        } + funds.map {
                            CachedQuote(it.schemeCode, it.name, "Fund · NAV ${it.asOf ?: "—"}", formatStockPrice(it.nav), it.return1y?.toPlainString(), "FUND")
                        },
                    )
                }
            }
            loading = false
            result.fold(
                onSuccess = {
                    snapshot = it
                    cache.write("home", encodeHome(it))
                    offline = null
                },
                onFailure = {
                    val cached = decodeHome(cache.read("home").orEmpty())
                    if (cached != null) {
                        snapshot = cached
                        offline = "Offline · showing data saved ${cache.updatedLabel() ?: "earlier"}"
                    } else {
                        error = PostgresPooler.formatThrowable(it)
                    }
                },
            )
        }
    }

    fun runSearch(text: String) {
        searchJob?.cancel()
        if (text.isBlank()) {
            stockHits = emptyList()
            fundHits = emptyList()
            return
        }
        searchJob = scope.launch {
            delay(280)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!store.isConfigured()) emptyList<com.wealthorbit.android.market.PricedQuote>() to emptyList()
                    else {
                        val cfg = store.load()
                        catalog.stockQuotes(cfg, text, 8) to catalog.funds(cfg, text, limit = 8)
                    }
                }
            }
            result.fold(
                onSuccess = { (stocks, funds) ->
                    stockHits = stocks
                    fundHits = funds
                },
                onFailure = { offline = PostgresPooler.formatThrowable(it) },
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }

    val day = LocalDate.now().dayOfWeek.getDisplayName(TextStyle.FULL, Locale.US)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("$day · stored market data", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Home", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, contentDescription = "Settings") }
        }
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                runSearch(it)
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("Search stocks or mutual funds") },
        )
        when {
            loading && snapshot == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null && snapshot == null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 16.dp))
            else -> {
                val data = snapshot
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (offline != null) item { StatusBanner(offline!!, warning = true) }
                    else cache.updatedLabel()?.let { item { StatusBanner("Saved on phone · $it") } }
                    if (stockHits.isNotEmpty() || fundHits.isNotEmpty()) {
                        item { SectionTitle("Search results") }
                        items(stockHits, key = { "s-${it.id}" }) { hit ->
                            QuoteCard(hit.id, hit.name, formatStockPrice(hit.price), hit.changePercent, onClick = { onOpenStock(hit.id) })
                        }
                        items(fundHits, key = { "f-${it.schemeCode}" }) { hit ->
                            QuoteCard(hit.name, hit.category, formatStockPrice(hit.nav), meta = formatFractionPercent(hit.return1y), onClick = { onOpenFund(hit.schemeCode) })
                        }
                    }
                    if (data != null) {
                        item {
                            HeroCard("Invested", data.invested, data.holdingsLabel, data.chips)
                        }
                        item { SectionTitle("Market pulse", "See all", onOpenIndexes) }
                        item {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                data.indexes.take(4).forEach { idx ->
                                    Box(Modifier.width(120.dp)) {
                                        PulseCard(idx.title, idx.value, idx.change?.toBigDecimalOrNull(), onClick = onOpenIndexes)
                                    }
                                }
                            }
                        }
                        item { SectionTitle("Watchlist", "Edit", onOpenWatchlist) }
                        items(data.watchlist, key = { it.kind + it.id }) { row ->
                            val change = row.change?.toBigDecimalOrNull()
                            QuoteCard(
                                title = row.title,
                                subtitle = row.subtitle,
                                value = row.value,
                                change = if (row.kind == "STOCK") change else null,
                                meta = if (row.kind == "FUND") "1Y ${formatFractionPercent(change)}" else null,
                                onClick = {
                                    if (row.kind == "FUND") onOpenFund(row.id) else onOpenStock(row.id)
                                },
                            )
                        }
                    }
                    item {
                        Text("Refresh", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { refresh() }.padding(vertical = 8.dp))
                    }
                }
            }
        }
    }
}
