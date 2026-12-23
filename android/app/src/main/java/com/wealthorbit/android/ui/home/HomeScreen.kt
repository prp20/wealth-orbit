package com.wealthorbit.android.ui.home

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.wealthorbit.android.market.SparklineCatalog
import com.wealthorbit.android.money.toTxn
import com.wealthorbit.android.ui.components.OrbitRefresh
import com.wealthorbit.android.ui.components.PulseCard
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.SearchPill
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.SkeletonScreen
import com.wealthorbit.android.ui.components.QuietStatus
import com.wealthorbit.android.ui.formatFractionPercent
import com.wealthorbit.android.ui.formatIndexLevel
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.ui.theme.OrbitShapes
import com.wealthorbit.android.vault.VaultRepository
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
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
    onOpenSpend: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    val sparks = remember { SparklineCatalog() }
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
    var moverSide by remember { mutableStateOf("Gainers") }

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
                    val movers = runCatching { catalog.topMovers(cfg, 5) }.getOrNull()
                    val gainerRows = movers?.first.orEmpty()
                    val loserRows = movers?.second.orEmpty()
                    val indexSparks = runCatching { sparks.indexes(cfg, indexes.map { it.id }) }.getOrDefault(emptyMap())
                    val stockIds = (stocks.map { it.id } + gainerRows.map { it.id } + loserRows.map { it.id }).distinct()
                    val stockSparks = runCatching { sparks.stocks(cfg, stockIds) }.getOrDefault(emptyMap())
                    val fundSparks = runCatching { sparks.funds(cfg, funds.map { it.schemeCode }) }.getOrDefault(emptyMap())
                    val otherInvested = (total - fundInvested - stockInvested).max(BigDecimal.ZERO)
                    val moneyRows = com.wealthorbit.android.money.MoneyStore(context).load().transactions.map { it.toTxn() }
                    val monthTotals = com.wealthorbit.android.money.MoneyLedger.monthTotals(moneyRows, java.time.LocalDate.now().toString().take(7))
                    HomeSnapshot(
                        invested = formatStockPrice(invested),
                        holdingsLabel = "${portfolio?.holdings?.size ?: 0} holdings · cost basis · market value not available yet",
                        chips = chips,
                        monthSpend = monthTotals.spend,
                        monthIncome = monthTotals.income,
                        indexes = indexes.map {
                            CachedQuote(
                                it.id,
                                it.name,
                                it.asOf.orEmpty(),
                                formatIndexLevel(it.price),
                                it.changePercent?.toPlainString(),
                                "INDEX",
                                indexSparks[it.id].orEmpty(),
                            )
                        },
                        watchlist = stocks.map {
                            CachedQuote(
                                it.id,
                                it.id,
                                it.name,
                                formatStockPrice(it.price),
                                it.changePercent?.toPlainString(),
                                "STOCK",
                                stockSparks[it.id.uppercase()].orEmpty(),
                            )
                        } + funds.map {
                            CachedQuote(
                                it.schemeCode,
                                it.name,
                                "Fund · NAV ${it.asOf ?: "—"}",
                                formatStockPrice(it.nav),
                                it.return1y?.toPlainString(),
                                "FUND",
                                fundSparks[it.schemeCode].orEmpty(),
                            )
                        },
                        movers = gainerRows.map {
                            CachedQuote(it.id, it.id, it.name, formatStockPrice(it.price), it.changePercent?.toPlainString(), "GAINER", stockSparks[it.id.uppercase()].orEmpty())
                        } + loserRows.map {
                            CachedQuote(it.id, it.id, it.name, formatStockPrice(it.price), it.changePercent?.toPlainString(), "LOSER", stockSparks[it.id.uppercase()].orEmpty())
                        },
                        fundsInvested = fundInvested.toPlainString(),
                        stocksInvested = stockInvested.toPlainString(),
                        otherInvested = otherInvested.toPlainString(),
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
    val session = rememberMarketSession()
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Wealth Orbit",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { refresh() },
                        enabled = !loading,
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                MarketStatusChip(session)
                Text("$day · stored market data", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        SearchPill(
            value = query,
            onValueChange = {
                query = it
                runSearch(it)
            },
            placeholder = "Search stocks or mutual funds",
        )
        when {
            loading && snapshot == null -> SkeletonScreen(includeHero = false)
            error != null && snapshot == null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 16.dp))
            else -> {
                val data = snapshot
                OrbitRefresh(refreshing = false, onRefresh = { refresh() }) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
                    ) {
                        item {
                            val status = when {
                                offline != null -> offline!!
                                else -> cache.updatedLabel()?.let { "Saved on phone · $it" } ?: "Stored on this phone"
                            }
                            QuietStatus(status, warning = offline != null)
                        }
                        item {
                            val month = java.time.LocalDate.now().toString().take(7)
                            val totals = com.wealthorbit.android.money.MoneyLedger.monthTotals(
                                com.wealthorbit.android.money.MoneyStore(context).load().transactions.map { it.toTxn() },
                                month,
                            )
                            var spendHidden by remember { mutableStateOf(true) }
                            Box(Modifier.clickable(onClick = onOpenSpend)) {
                                com.wealthorbit.android.ui.components.HeroCard(
                                    "This month",
                                    totals.spend,
                                    "This month only. Open Spend for month-wise analysis.",
                                    hidden = spendHidden,
                                    onToggleHidden = { spendHidden = !spendHidden },
                                    secondaryLabel = "Income",
                                    secondaryAmount = totals.income,
                                )
                            }
                        }
                        if (stockHits.isNotEmpty() || fundHits.isNotEmpty()) {
                            item { SectionTitle("Search results") }
                            val hits = stockHits.size + fundHits.size
                            itemsIndexed(stockHits, key = { _, it -> "s-${it.id}" }) { index, hit ->
                                QuoteCard(
                                    hit.id,
                                    hit.name,
                                    formatStockPrice(hit.price),
                                    hit.changePercent,
                                    onClick = { onOpenStock(hit.id) },
                                    groupIndex = index,
                                    groupCount = hits,
                                    sharedSymbol = hit.id,
                                )
                            }
                            itemsIndexed(fundHits, key = { _, it -> "f-${it.schemeCode}" }) { index, hit ->
                                QuoteCard(
                                    hit.name,
                                    hit.category,
                                    formatStockPrice(hit.nav),
                                    meta = formatFractionPercent(hit.return1y),
                                    onClick = { onOpenFund(hit.schemeCode) },
                                    groupIndex = stockHits.size + index,
                                    groupCount = hits,
                                )
                            }
                        }
                        if (data != null) {
                            item { SectionTitle("Market pulse", "See all", onOpenIndexes) }
                            item {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    data.indexes.take(6).forEach { idx ->
                                        PulseCard(
                                            label = idx.title,
                                            value = idx.value,
                                            change = idx.change?.toBigDecimalOrNull(),
                                            onClick = onOpenIndexes,
                                            modifier = Modifier.width(112.dp),
                                        )
                                    }
                                }
                            }
                            val movers = data.movers.filter { it.kind == if (moverSide == "Losers") "LOSER" else "GAINER" }
                            if (data.movers.isNotEmpty()) {
                                item { SectionTitle("Top movers") }
                                item {
                                    com.wealthorbit.android.ui.components.Segmented(listOf("Gainers", "Losers"), moverSide) { moverSide = it }
                                }
                                item {
                                    Row(
                                        Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        movers.forEach { mover ->
                                            PulseCard(
                                                label = mover.title,
                                                value = mover.value,
                                                change = mover.change?.toBigDecimalOrNull(),
                                                onClick = { onOpenStock(mover.id) },
                                                modifier = Modifier.width(112.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            item { SectionTitle("Watchlist", "Edit", onOpenWatchlist) }
                            if (data.watchlist.isEmpty()) {
                                item {
                                    Text(
                                        "No watched instruments yet.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            itemsIndexed(data.watchlist, key = { _, row -> row.kind + row.id }) { index, row ->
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
                                    sparkline = row.spark,
                                    groupIndex = index,
                                    groupCount = data.watchlist.size,
                                    sharedSymbol = if (row.kind == "STOCK" && stockHits.none { it.id.equals(row.id, true) }) row.id else null,
                                )
                                if (index < data.watchlist.lastIndex) {
                                    Box(Modifier.heightGap())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.heightGap(): Modifier = this.padding(top = 2.dp)

private data class MarketSession(val label: String, val open: Boolean)

@Composable
private fun rememberMarketSession(): MarketSession {
    return remember {
        val now = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"))
        val weekday = now.dayOfWeek != DayOfWeek.SATURDAY && now.dayOfWeek != DayOfWeek.SUNDAY
        val time = now.toLocalTime()
        val open = weekday && !time.isBefore(LocalTime.of(9, 15)) && time.isBefore(LocalTime.of(15, 30))
        MarketSession(if (open) "Market hours" else "Market closed", open)
    }
}

@Composable
private fun MarketStatusChip(session: MarketSession) {
    val bg = if (session.open) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (session.open) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .clip(OrbitShapes.pill)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
        Text(session.label, style = MaterialTheme.typography.labelSmall, color = fg, fontWeight = FontWeight.Bold)
    }
}
