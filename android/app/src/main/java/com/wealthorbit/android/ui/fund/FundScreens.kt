package com.wealthorbit.android.ui.fund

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
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.wealthorbit.android.market.FundDetail
import com.wealthorbit.android.market.FundHoldingLine
import com.wealthorbit.android.market.FundSummary
import com.wealthorbit.android.market.HistoryPoint
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.LineChart
import com.wealthorbit.android.ui.components.OrbitCard
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.ScreenHeader
import com.wealthorbit.android.ui.components.SearchPill
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.Segmented
import com.wealthorbit.android.ui.components.SkeletonScreen
import com.wealthorbit.android.ui.components.StatGrid
import com.wealthorbit.android.ui.components.TonalAction
import com.wealthorbit.android.ui.theme.LocalNumberStyles
import com.wealthorbit.android.ui.formatAsOf
import com.wealthorbit.android.ui.formatFractionPercent
import com.wealthorbit.android.ui.formatLargeMoney
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.ui.friendlyMarketError
import com.wealthorbit.android.ui.formatStoredPercent
import com.wealthorbit.android.data.ImportedHoldingsStore
import com.wealthorbit.android.vault.HoldingView
import com.wealthorbit.android.vault.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FundDetailScreen(schemeCode: String, onBack: () -> Unit, onCompare: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    val watch = remember { WatchlistStore(context) }
    val vault = remember { VaultRepository() }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<FundDetail?>(null) }
    var held by remember { mutableStateOf<HoldingView?>(null) }
    var history by remember { mutableStateOf<List<HistoryPoint>>(emptyList()) }
    var holdings by remember { mutableStateOf<List<FundHoldingLine>>(emptyList()) }
    var tab by remember { mutableStateOf("Overview") }
    var range by remember { mutableStateOf("1Y") }
    var watched by remember { mutableStateOf(watch.contains("FUND", schemeCode)) }
    val days = when (range) {
        "1M" -> 31
        "3Y" -> 365 * 3
        "5Y" -> 365 * 5
        else -> 365
    }

    LaunchedEffect(schemeCode, range) {
        loading = detail == null
        val loaded = withContext(Dispatchers.IO) {
            val holding = runCatching {
                if (!store.isConfigured()) return@runCatching null
                val cfg = store.load()
                com.wealthorbit.android.vault.PortfolioBook.load(context, cfg, vault).holdings.firstOrNull {
                    it.assetType == "MUTUAL_FUND" && (
                        it.externalId.equals(schemeCode, true) || it.assetName.equals(schemeCode, true)
                    )
                } ?: ImportedHoldingsStore(context).load().funds.firstOrNull {
                    it.externalId.equals(schemeCode, true) || it.name.equals(schemeCode, true) || it.isin.equals(schemeCode, true)
                }?.let {
                    HoldingView(
                        assetName = it.name,
                        quantity = it.quantity,
                        investedAmount = it.investedAmount,
                        currentValue = it.currentValue,
                        assetType = "MUTUAL_FUND",
                        externalId = it.externalId,
                        folio = it.folio,
                    )
                }
            }.getOrNull()
            val catalogResult = runCatching {
                if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                val cfg = store.load()
                Triple(catalog.fundDetail(cfg, schemeCode), catalog.fundHistory(cfg, schemeCode, days), catalog.fundHoldings(cfg, schemeCode))
            }
            holding to catalogResult
        }
        held = loaded.first
        loading = false
        loaded.second.fold(
            onSuccess = {
                detail = it.first
                history = it.second
                holdings = it.third
                error = if (it.first == null) "No stored data for $schemeCode" else null
            },
            onFailure = { error = friendlyMarketError(PostgresPooler.formatThrowable(it)) },
        )
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "Fund", onBack = onBack) {
            TonalAction(
                if (watched) "★ Watching" else "☆ Watch",
                modifier = Modifier.padding(end = 12.dp),
            ) {
                watch.toggle(WatchItem("FUND", schemeCode, detail?.name ?: held?.assetName ?: schemeCode))
                watched = watch.contains("FUND", schemeCode)
            }
        }
        when {
            loading && detail == null -> SkeletonScreen(includeHero = true)
            error != null && detail == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OrbitCard {
                    Text(held?.assetName ?: schemeCode, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Your holding", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (held != null) {
                        Text("Current value", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
                        Text("••••", style = LocalNumberStyles.current.hero)
                        Box(Modifier.padding(top = 12.dp)) {
                            StatGrid(
                                listOf(
                                    "Quantity" to "••••",
                                    "Invested" to "••••",
                                    "Folio" to held!!.folio.ifBlank { "—" },
                                    "Type" to "Mutual fund",
                                ),
                            )
                        }
                        Text("Amounts stay hidden until you reveal them in Portfolio.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp))
                    }
                }
                Text(error!!, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            detail != null -> {
                val d = detail!!
                LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        OrbitCard {
                            Text(d.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                            Text(listOfNotNull(d.amc, d.category, d.plan, d.option).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatStockPrice(d.nav), style = LocalNumberStyles.current.hero, modifier = Modifier.padding(top = 8.dp))
                            Text("NAV as of ${formatAsOf(d.asOf).ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (tab == "Overview" || tab == "Performance") {
                                Box(Modifier.padding(top = 10.dp)) {
                                    LineChart(history.map { it.value.toFloat() }, height = 180.dp, emphasized = true)
                                }
                                Box(Modifier.padding(top = 8.dp)) {
                                    ChipRow(listOf("1M", "1Y", "3Y", "5Y"), range) { range = it }
                                }
                            }
                        }
                    }
                    item { Segmented(listOf("Overview", "Performance", "Risk", "Holdings"), tab) { tab = it } }
                    if (tab != "Holdings") {
                        item {
                            StatGrid(
                                listOf(
                                    "1Y return" to formatFractionPercent(d.return1y),
                                    "3Y return" to formatFractionPercent(d.return3y),
                                    "Expense ratio" to formatStoredPercent(d.expenseRatio),
                                    "AUM" to formatLargeMoney(d.aum),
                                    "Volatility" to formatFractionPercent(d.volatility),
                                ),
                            )
                        }
                    }
                    if (tab == "Holdings") {
                        if (holdings.isEmpty()) item { Text("No stored portfolio disclosure for this fund.") }
                        itemsIndexed(holdings, key = { _, it -> it.name }) { index, line ->
                            QuoteCard(
                                line.name,
                                line.sector,
                                formatStoredPercent(line.weightPct),
                                groupIndex = index,
                                groupCount = holdings.size,
                            )
                            if (index < holdings.lastIndex) Box(Modifier.padding(top = 2.dp))
                        }
                    }
                    item {
                        Text("Compare with another fund", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onCompare(schemeCode) }.padding(vertical = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun CompareFundsScreen(initialLeft: String?, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    var leftQuery by remember { mutableStateOf(initialLeft.orEmpty()) }
    var rightQuery by remember { mutableStateOf("") }
    var left by remember { mutableStateOf<FundDetail?>(null) }
    var right by remember { mutableStateOf<FundDetail?>(null) }
    var overlap by remember { mutableStateOf<String>("—") }
    var error by remember { mutableStateOf<String?>(null) }
    var leftHits by remember { mutableStateOf<List<FundSummary>>(emptyList()) }
    var rightHits by remember { mutableStateOf<List<FundSummary>>(emptyList()) }
    var catalogMissing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            runCatching { catalog.funds(store.load(), limit = 1) }
        }
        catalogMissing = result.isFailure
    }
    LaunchedEffect(leftQuery) {
        if (leftQuery.length >= 2 && !catalogMissing) {
            leftHits = withContext(Dispatchers.IO) {
                runCatching { catalog.funds(store.load(), leftQuery, limit = 6) }.getOrDefault(emptyList())
            }
        }
    }
    LaunchedEffect(rightQuery) {
        if (rightQuery.length >= 2 && !catalogMissing) {
            rightHits = withContext(Dispatchers.IO) {
                runCatching { catalog.funds(store.load(), rightQuery, limit = 6) }.getOrDefault(emptyList())
            }
        }
    }
    LaunchedEffect(left?.schemeCode, right?.schemeCode) {
        val a = left ?: return@LaunchedEffect
        val b = right ?: return@LaunchedEffect
        overlap = withContext(Dispatchers.IO) {
            runCatching { catalog.fundOverlapPercent(store.load(), a.schemeCode, b.schemeCode)?.let { "$it%" } ?: "—" }.getOrDefault("—")
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ScreenHeader(title = "Compare", onBack = onBack)
        Text(
            if (catalogMissing) "Fund catalog is not available on this connection, so compare cannot look up NAVs or overlap."
            else "Search two funds to compare NAV, returns, cost, and holdings overlap.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!catalogMissing) {
        SearchPill(leftQuery, { leftQuery = it; left = null }, "First fund")
        leftHits.take(3).forEach { hit ->
            Text(hit.name, modifier = Modifier.clickable {
                leftQuery = hit.schemeCode
                leftHits = emptyList()
            }.padding(4.dp))
        }
        SearchPill(rightQuery, { rightQuery = it; right = null }, "Second fund")
        rightHits.take(3).forEach { hit ->
            Text(hit.name, modifier = Modifier.clickable {
                rightQuery = hit.schemeCode
                rightHits = emptyList()
            }.padding(4.dp))
        }
        }
    LaunchedEffect(leftQuery) {
        if (leftQuery.isBlank() || catalogMissing) {
            left = null
        } else {
            left = withContext(Dispatchers.IO) { runCatching { catalog.fundDetail(store.load(), leftQuery) }.getOrNull() }
        }
    }
    LaunchedEffect(rightQuery) {
        if (rightQuery.isBlank() || catalogMissing) {
            right = null
        } else {
            right = withContext(Dispatchers.IO) { runCatching { catalog.fundDetail(store.load(), rightQuery) }.getOrNull() }
        }
    }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (left != null && right != null) {
            OrbitCard {
                CompareRow("", left!!.name.take(16), right!!.name.take(16))
                CompareRow("NAV", formatStockPrice(left!!.nav), formatStockPrice(right!!.nav))
                CompareRow("1Y return", formatFractionPercent(left!!.return1y), formatFractionPercent(right!!.return1y))
                CompareRow("3Y return", formatFractionPercent(left!!.return3y), formatFractionPercent(right!!.return3y))
                CompareRow("Expense", formatStoredPercent(left!!.expenseRatio), formatStoredPercent(right!!.expenseRatio))
                CompareRow("AUM", formatLargeMoney(left!!.aum), formatLargeMoney(right!!.aum))
                CompareRow("Volatility", formatFractionPercent(left!!.volatility), formatFractionPercent(right!!.volatility))
            }
            SectionTitle("Holdings overlap")
            OrbitCard {
                Text(overlap, style = LocalNumberStyles.current.large)
                Text("Shared holdings from the latest stored portfolio disclosures.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CompareRow(label: String, left: String, right: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1.1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(left, modifier = Modifier.weight(1f), style = LocalNumberStyles.current.medium, maxLines = 1)
        Text(right, modifier = Modifier.weight(1f), style = LocalNumberStyles.current.medium, maxLines = 1)
    }
}
