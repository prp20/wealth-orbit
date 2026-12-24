package com.wealthorbit.android.ui.stock

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.data.WatchItem
import com.wealthorbit.android.data.WatchlistStore
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.FundamentalsView
import com.wealthorbit.android.market.HistoryPoint
import com.wealthorbit.android.market.ShareholdingView
import com.wealthorbit.android.market.StockDetail
import com.wealthorbit.android.market.StockDetailData
import com.wealthorbit.android.market.TechnicalsView
import com.wealthorbit.android.ui.components.ChangePill
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.LineChart
import com.wealthorbit.android.ui.components.OrbitCard
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.Segmented
import com.wealthorbit.android.ui.components.SkeletonScreen
import com.wealthorbit.android.ui.components.StatGrid
import com.wealthorbit.android.ui.components.TonalAction
import com.wealthorbit.android.ui.components.sharedStockSymbol
import com.wealthorbit.android.ui.theme.LocalNumberStyles
import com.wealthorbit.android.ui.dayChangePercent
import com.wealthorbit.android.ui.formatAsOf
import com.wealthorbit.android.ui.formatLargeMoney
import com.wealthorbit.android.ui.formatPercentPoints
import com.wealthorbit.android.ui.formatRatio
import com.wealthorbit.android.ui.formatStockPrice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StockDetailScreen(symbol: String, onBack: () -> Unit, onOpenStock: (String) -> Unit = {}) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val data = remember { StockDetailData() }
    val watch = remember { WatchlistStore(context) }
    var loading by remember(symbol) { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var detail by remember(symbol) { mutableStateOf<StockDetail?>(null) }
    var prev by remember(symbol) { mutableStateOf<java.math.BigDecimal?>(null) }
    var tab by remember(symbol) { mutableStateOf("Overview") }
    var range by remember { mutableStateOf("1Y") }
    var basis by remember { mutableStateOf("CONSOLIDATED") }
    var annual by remember { mutableStateOf(true) }
    var history by remember(symbol) { mutableStateOf<List<HistoryPoint>>(emptyList()) }
    var fundamentals by remember(symbol) { mutableStateOf<FundamentalsView?>(null) }
    var holding by remember(symbol) { mutableStateOf<ShareholdingView?>(null) }
    var technicals by remember(symbol) { mutableStateOf<TechnicalsView?>(null) }
    var fundamentalsKey by remember(symbol) { mutableStateOf<String?>(null) }
    var fundamentalsError by remember(symbol) { mutableStateOf<String?>(null) }
    var technicalsError by remember(symbol) { mutableStateOf<String?>(null) }
    var loadedFundamentals by remember(symbol) { mutableStateOf(mapOf<String, Pair<FundamentalsView, ShareholdingView>>()) }
    var watched by remember { mutableStateOf(watch.contains("STOCK", symbol)) }
    var aboutExpanded by remember { mutableStateOf(false) }

    val days = when (range) {
        "1M" -> 31
        "6M" -> 186
        "5Y" -> 365 * 5
        "10Y" -> 365 * 10
        else -> 365
    }

    LaunchedEffect(symbol, range) {
        loading = detail == null
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                data.overviewWithHistory(store.load(), symbol, days)
            }
        }
        loading = false
        result.fold(
            onSuccess = {
                detail = it.detail
                prev = it.previous
                history = it.history
                if (it.detail == null) error = "No market data for $symbol"
            },
            onFailure = { error = PostgresPooler.formatThrowable(it) },
        )
    }

    LaunchedEffect(symbol, basis, annual, tab, detail != null) {
        if (tab != "Fundamentals" || detail == null) return@LaunchedEffect
        val key = "$symbol|$basis|$annual"
        val cached = loadedFundamentals[key]
        if (cached != null) {
            fundamentals = cached.first
            holding = cached.second
            fundamentalsKey = key
            fundamentalsError = null
            return@LaunchedEffect
        }
        fundamentalsError = null
        if (fundamentalsKey != key) {
            fundamentals = null
            holding = null
        }
        val result = withContext(Dispatchers.IO) {
            runCatching { data.fundamentals(store.load(), symbol, basis, annual) }
        }
        result.fold(
            onSuccess = {
                loadedFundamentals = loadedFundamentals + (key to it)
                fundamentals = it.first
                holding = it.second
                fundamentalsKey = key
            },
            onFailure = { fundamentalsError = PostgresPooler.formatThrowable(it) },
        )
    }

    LaunchedEffect(symbol, tab, detail != null) {
        if (tab != "Technicals" || detail == null || technicals != null) return@LaunchedEffect
        technicalsError = null
        val result = withContext(Dispatchers.IO) {
            runCatching { data.technicals(store.load(), symbol) }
        }
        result.fold(
            onSuccess = { technicals = it },
            onFailure = { technicalsError = PostgresPooler.formatThrowable(it) },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text(symbol.uppercase(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).sharedStockSymbol(symbol))
            TonalAction(
                if (watched) "★ Watching" else "☆ Watch",
                modifier = Modifier.padding(end = 12.dp),
            ) {
                watch.toggle(WatchItem("STOCK", symbol.uppercase(), symbol.uppercase()))
                watched = watch.contains("STOCK", symbol)
            }
        }
        when {
            loading && detail == null -> SkeletonScreen(includeHero = true)
            error != null && detail == null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            detail != null -> {
                val d = detail!!
                val change = dayChangePercent(d.close, prev)
                LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        OrbitCard {
                            Text(d.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(listOfNotNull(d.exchange, d.sector, d.industry).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                Text(formatStockPrice(d.close), style = LocalNumberStyles.current.hero)
                                ChangePill(change)
                            }
                            Text("Price as of ${formatAsOf(d.asOf).ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (tab == "Overview") {
                                Box(Modifier.padding(top = 10.dp)) {
                                    LineChart(history.map { it.value.toFloat() }, height = 196.dp, emphasized = true)
                                }
                                Box(Modifier.padding(top = 8.dp)) {
                                    ChipRow(listOf("1M", "6M", "1Y", "5Y", "10Y"), range) { range = it }
                                }
                            }
                        }
                    }
                    item { Segmented(listOf("Overview", "Fundamentals", "Technicals"), tab) { tab = it } }
                    if (tab == "Overview") {
                        item {
                            StatGrid(
                                listOf(
                                    "52W high" to formatStockPrice(d.high52w),
                                    "52W low" to formatStockPrice(d.low52w),
                                    "Market cap" to formatLargeMoney(d.marketCap),
                                    "P/E" to formatRatio(d.pe),
                                    "P/B" to formatRatio(d.pb),
                                    "Div yield" to formatPercentPoints(d.dividendYield),
                                ),
                            )
                        }
                        if (!d.summary.isNullOrBlank()) {
                            item { SectionTitle("About") }
                            item {
                                Text(d.summary.trim(), maxLines = if (aboutExpanded) Int.MAX_VALUE else 4)
                                Text(if (aboutExpanded) "Show less" else "Read more", color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { aboutExpanded = !aboutExpanded })
                            }
                        }
                    }
                    if (tab == "Fundamentals") {
                        item {
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Segmented(
                                    listOf("Consolidated", "Standalone"),
                                    if (basis == "STANDALONE") "Standalone" else "Consolidated",
                                ) { basis = if (it == "Standalone") "STANDALONE" else "CONSOLIDATED" }
                                Segmented(listOf("Annual", "Quarterly"), if (annual) "Annual" else "Quarterly") {
                                    annual = it == "Annual"
                                }
                            }
                        }
                        item {
                            FundamentalsContent(
                                detail = d,
                                fundamentals = fundamentals,
                                holding = holding,
                                annual = annual,
                                basisLabel = if (basis == "STANDALONE") "Standalone" else "Consolidated",
                                error = fundamentalsError,
                            )
                        }
                    }
                    if (tab == "Technicals") {
                        item {
                            TechnicalsContent(
                                detail = d,
                                technicals = technicals,
                                error = technicalsError,
                                onOpenStock = onOpenStock,
                            )
                        }
                    }
                }
            }
        }
    }
}
