package com.wealthorbit.android.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.FundSummary
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.market.PricedQuote
import com.wealthorbit.android.market.SparklineCatalog
import com.wealthorbit.android.ui.components.ChangePill
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.OrbitRefresh
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.ScreenHeader
import com.wealthorbit.android.ui.components.SearchPill
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.Segmented
import com.wealthorbit.android.ui.components.SkeletonScreen
import com.wealthorbit.android.ui.components.StatusBanner
import com.wealthorbit.android.ui.components.TonalAction
import com.wealthorbit.android.ui.components.pressScale
import com.wealthorbit.android.ui.formatFractionPercent
import com.wealthorbit.android.ui.formatIndexLevel
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.ui.friendlyMarketError
import com.wealthorbit.android.vault.HoldingView
import com.wealthorbit.android.vault.VaultRepository
import com.wealthorbit.android.ui.theme.LocalNumberStyles
import com.wealthorbit.android.ui.theme.LocalOrbitColors
import com.wealthorbit.android.ui.theme.OrbitShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExploreScreen(
    onOpenStock: (String) -> Unit,
    onOpenFund: (String) -> Unit,
    onOpenScreener: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenIndexes: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    val sparks = remember { SparklineCatalog() }
    val vault = remember { VaultRepository() }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("Stocks") }
    var query by remember { mutableStateOf("") }
    var chip by remember { mutableStateOf("All") }
    var collection by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var stocks by remember { mutableStateOf<List<PricedQuote>>(emptyList()) }
    var funds by remember { mutableStateOf<List<FundSummary>>(emptyList()) }
    var indexes by remember { mutableStateOf<List<PricedQuote>>(emptyList()) }
    var gainer by remember { mutableStateOf<PricedQuote?>(null) }
    var loser by remember { mutableStateOf<PricedQuote?>(null) }
    var stockSparks by remember { mutableStateOf<Map<String, List<Float>>>(emptyMap()) }
    var fundSparks by remember { mutableStateOf<Map<String, List<Float>>>(emptyMap()) }
    var indexSparks by remember { mutableStateOf<Map<String, List<Float>>>(emptyMap()) }
    var fundsError by remember { mutableStateOf<String?>(null) }
    var heldFunds by remember { mutableStateOf<List<HoldingView>>(emptyList()) }
    var heldFundsReady by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            fundsError = null
            heldFundsReady = false
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                    val cfg = store.load()
                    Triple(
                        catalog.stockQuotes(cfg, query, 60),
                        runCatching { catalog.funds(cfg, query, collection, 40) },
                        catalog.indexQuotes(cfg, 20) to runCatching { catalog.topMovers(cfg, 1) }.getOrDefault(emptyList<PricedQuote>() to emptyList()),
                    )
                }
            }
            loading = false
            result.fold(
                onSuccess = { (s, fundResult, idxMovers) ->
                    stocks = s
                    funds = fundResult.getOrDefault(emptyList())
                    fundsError = fundResult.exceptionOrNull()?.let { friendlyMarketError(PostgresPooler.formatThrowable(it)) }
                    indexes = idxMovers.first
                    gainer = idxMovers.second?.first?.firstOrNull()
                    loser = idxMovers.second?.second?.firstOrNull()
                    val cfg = withContext(Dispatchers.IO) { store.load() }
                    heldFunds = if (fundsError != null) {
                        withContext(Dispatchers.IO) {
                            runCatching { com.wealthorbit.android.vault.PortfolioBook.load(context, cfg, vault).holdings }
                                .getOrDefault(emptyList())
                                .filter { it.assetType == "MUTUAL_FUND" }
                        }
                    } else {
                        emptyList()
                    }
                    heldFundsReady = true
                    stockSparks = withContext(Dispatchers.IO) {
                        runCatching { sparks.stocks(cfg, (s.map { it.id } + listOfNotNull(gainer?.id, loser?.id)).distinct()) }.getOrDefault(emptyMap())
                    }
                    indexSparks = withContext(Dispatchers.IO) {
                        runCatching { sparks.indexes(cfg, idxMovers.first.map { it.id }) }.getOrDefault(emptyMap())
                    }
                    fundSparks = if (fundsError == null) {
                        withContext(Dispatchers.IO) {
                            runCatching { sparks.funds(cfg, fundResult.getOrDefault(emptyList()).map { it.schemeCode }) }.getOrDefault(emptyMap())
                        }
                    } else {
                        emptyMap()
                    }
                },
                onFailure = { error = friendlyMarketError(PostgresPooler.formatThrowable(it)) },
            )
        }
    }

    LaunchedEffect(query, collection) { refresh() }

    val filteredStocks = stocks.filter { row ->
        when (chip) {
            "Large cap" -> row.subtitle.contains("Large", true) || row.subtitle.contains("LARGE", true)
            "IT" -> row.subtitle.contains("IT", true) || row.subtitle.contains("Information", true) || row.subtitle.contains("Technolog", true)
            "Banks" -> row.subtitle.contains("Bank", true) || row.subtitle.contains("Financial", true)
            else -> true
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ScreenHeader(title = "Explore", subtitle = "Stocks, funds, and indexes") {
            if (tab != "Funds" || fundsError == null) {
                TonalAction(if (tab == "Funds") "Compare" else "Screener") {
                    if (tab == "Funds") onOpenCompare() else onOpenScreener()
                }
            }
        }
        Segmented(listOf("Stocks", "Funds", "Indexes"), tab) {
            tab = it
            chip = "All"
            collection = ""
        }
        if (tab != "Indexes" && !(tab == "Funds" && fundsError != null)) {
            SearchPill(
                value = query,
                onValueChange = { query = it },
                placeholder = if (tab == "Funds") "Fund name or scheme code" else "Symbol or company",
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        when {
            loading && stocks.isEmpty() && funds.isEmpty() -> SkeletonScreen(includeHero = false)
            error != null && stocks.isEmpty() && funds.isEmpty() -> StatusBanner(error!!, warning = true)
            tab == "Stocks" -> OrbitRefresh(refreshing = loading, onRefresh = { refresh() }) {
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    item { SectionTitle("Top movers", "Today") }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOfNotNull(gainer, loser).forEach { mover ->
                                Column(
                                    Modifier
                                        .weight(1f)
                                        .clip(OrbitShapes.large)
                                        .background(LocalOrbitColors.current.groupedSurface)
                                        .pressScale { onOpenStock(mover.id) }
                                        .padding(12.dp),
                                ) {
                                    Text(mover.id, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatStockPrice(mover.price), style = LocalNumberStyles.current.medium, modifier = Modifier.padding(top = 6.dp))
                                    Box(Modifier.padding(top = 6.dp)) {
                                        ChangePill(mover.changePercent)
                                    }
                                }
                            }
                        }
                    }
                    item { Box(Modifier.padding(top = 12.dp)) { ChipRow(listOf("All", "Large cap", "IT", "Banks"), chip) { chip = it } } }
                    itemsIndexed(filteredStocks, key = { _, it -> it.id }) { index, row ->
                        QuoteCard(
                            row.id,
                            row.subtitle.ifBlank { row.name },
                            formatStockPrice(row.price),
                            row.changePercent,
                            onClick = { onOpenStock(row.id) },
                            sparkline = stockSparks[row.id.uppercase()].orEmpty(),
                            groupIndex = index,
                            groupCount = filteredStocks.size,
                            sharedSymbol = row.id,
                        )
                        if (index < filteredStocks.lastIndex) Box(Modifier.padding(top = 2.dp))
                    }
                }
            }
            tab == "Funds" -> OrbitRefresh(refreshing = loading, onRefresh = { refresh() }) {
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    if (fundsError == null) {
                    item { SectionTitle("Collections") }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CollectionTile("Index funds", "Low cost · Nifty trackers", listOf(Color(0xFF0C6B52), Color(0xFF1AA978)), Modifier.weight(1f)) {
                                    collection = "Index"; chip = "Index funds"
                                }
                                CollectionTile("Flexi cap", "One fund, many caps", listOf(Color(0xFF1D4E89), Color(0xFF3D7EC4)), Modifier.weight(1f)) {
                                    collection = "Flexi"; chip = "Flexi cap"
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CollectionTile("Small cap", "Higher risk, longer view", listOf(Color(0xFF8A4B12), Color(0xFFD0893A)), Modifier.weight(1f)) {
                                    collection = "Small"; chip = "Small cap"
                                }
                                CollectionTile("Debt", "Steadier, lower return", listOf(Color(0xFF3D3558), Color(0xFF6B5B95)), Modifier.weight(1f)) {
                                    collection = "Debt"; chip = "Debt"
                                }
                            }
                        }
                    }
                    item { SectionTitle(if (collection.isBlank()) "Popular funds" else chip) }
                    }
                    if (fundsError != null && funds.isEmpty()) {
                        item {
                            Text(
                                "Fund prices are not on this market connection. Your imported funds are listed below.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
                            )
                        }
                        item { SectionTitle("Your funds") }
                        if (!heldFundsReady) {
                            item { Text("Loading your funds…", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)) }
                        } else if (heldFunds.isEmpty()) {
                            item { Text("No imported funds yet. Add them from Portfolio.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)) }
                        }
                        itemsIndexed(heldFunds, key = { _, it -> it.assetName + it.externalId + it.folio }) { index, holding ->
                            QuoteCard(
                                holding.assetName,
                                "Fund",
                                "••••",
                                onClick = {
                                    onOpenFund(holding.externalId.ifBlank { holding.assetName })
                                },
                                groupIndex = index,
                                groupCount = heldFunds.size,
                                titleMaxLines = 2,
                            )
                            if (index < heldFunds.lastIndex) Box(Modifier.padding(top = 2.dp))
                        }
                    } else if (loading && funds.isEmpty()) {
                        item { Text("Loading funds…", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)) }
                    } else if (funds.isEmpty()) {
                        item { Text("No funds matched this view.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp)) }
                    }
                    itemsIndexed(funds, key = { _, it -> it.schemeCode }) { index, fund ->
                        QuoteCard(
                            fund.name,
                            "${fund.plan} · ${fund.category}",
                            formatStockPrice(fund.nav),
                            meta = "1Y ${formatFractionPercent(fund.return1y)}",
                            onClick = { onOpenFund(fund.schemeCode) },
                            sparkline = fundSparks[fund.schemeCode].orEmpty(),
                            groupIndex = index,
                            groupCount = funds.size,
                            titleMaxLines = 2,
                        )
                        if (index < funds.lastIndex) Box(Modifier.padding(top = 2.dp))
                    }
                }
            }
            else -> OrbitRefresh(refreshing = loading, onRefresh = { refresh() }) {
                LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
                    item { SectionTitle("Indexes", "Open", onOpenIndexes) }
                    itemsIndexed(indexes, key = { _, it -> it.id }) { index, row ->
                        QuoteCard(
                            row.name,
                            row.asOf,
                            formatIndexLevel(row.price),
                            row.changePercent,
                            onClick = onOpenIndexes,
                            sparkline = indexSparks[row.id].orEmpty(),
                            groupIndex = index,
                            groupCount = indexes.size,
                        )
                        if (index < indexes.lastIndex) Box(Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionTile(title: String, subtitle: String, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(OrbitShapes.large)
            .background(Brush.linearGradient(colors))
            .pressScale(onClick)
            .padding(12.dp),
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
        Text(subtitle, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
    }
}
