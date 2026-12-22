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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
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
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.StatGrid
import com.wealthorbit.android.ui.formatAsOf
import com.wealthorbit.android.ui.formatFractionPercent
import com.wealthorbit.android.ui.formatLargeMoney
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.ui.formatStoredPercent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FundDetailScreen(schemeCode: String, onBack: () -> Unit, onCompare: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    val watch = remember { WatchlistStore(context) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<FundDetail?>(null) }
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
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                val cfg = store.load()
                Triple(catalog.fundDetail(cfg, schemeCode), catalog.fundHistory(cfg, schemeCode, days), catalog.fundHoldings(cfg, schemeCode))
            }
        }
        loading = false
        result.fold(
            onSuccess = {
                detail = it.first
                history = it.second
                holdings = it.third
                if (it.first == null) error = "No stored data for $schemeCode"
            },
            onFailure = { error = PostgresPooler.formatThrowable(it) },
        )
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text("Fund", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                if (watched) "★ Watching" else "☆ Watch",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(end = 12.dp).clickable {
                    watch.toggle(WatchItem("FUND", schemeCode, detail?.name ?: schemeCode))
                    watched = watch.contains("FUND", schemeCode)
                },
            )
        }
        when {
            loading && detail == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null && detail == null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            detail != null -> {
                val d = detail!!
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(d.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                        Text(listOfNotNull(d.amc, d.category, d.plan, d.option).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatStockPrice(d.nav), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                        Text("NAV as of ${formatAsOf(d.asOf).ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    item { ChipRow(listOf("Overview", "Performance", "Risk", "Holdings"), tab) { tab = it } }
                    if (tab == "Overview" || tab == "Performance") {
                        item { ChipRow(listOf("1M", "1Y", "3Y", "5Y"), range) { range = it } }
                        item { LineChart(history.map { it.value.toFloat() }) }
                    }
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
                        items(holdings, key = { it.name }) { line ->
                            QuoteCard(line.name, line.sector, formatStoredPercent(line.weightPct))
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

    LaunchedEffect(leftQuery) {
        if (leftQuery.length >= 2) {
            leftHits = withContext(Dispatchers.IO) {
                runCatching { catalog.funds(store.load(), leftQuery, limit = 6) }.getOrDefault(emptyList())
            }
        }
    }
    LaunchedEffect(rightQuery) {
        if (rightQuery.length >= 2) {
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text("Compare", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(leftQuery, { leftQuery = it; left = null }, label = { Text("First fund") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        leftHits.take(3).forEach { hit ->
            Text(hit.name, modifier = Modifier.clickable {
                leftQuery = hit.schemeCode
                leftHits = emptyList()
            }.padding(4.dp))
        }
        OutlinedTextField(rightQuery, { rightQuery = it; right = null }, label = { Text("Second fund") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        rightHits.take(3).forEach { hit ->
            Text(hit.name, modifier = Modifier.clickable {
                rightQuery = hit.schemeCode
                rightHits = emptyList()
            }.padding(4.dp))
        }
    LaunchedEffect(leftQuery) {
        if (leftQuery.isBlank()) {
            left = null
        } else {
            left = withContext(Dispatchers.IO) { runCatching { catalog.fundDetail(store.load(), leftQuery) }.getOrNull() }
        }
    }
    LaunchedEffect(rightQuery) {
        if (rightQuery.isBlank()) {
            right = null
        } else {
            right = withContext(Dispatchers.IO) { runCatching { catalog.fundDetail(store.load(), rightQuery) }.getOrNull() }
        }
    }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (left != null && right != null) {
            CompareRow("", left!!.name.take(16), right!!.name.take(16))
            CompareRow("NAV", formatStockPrice(left!!.nav), formatStockPrice(right!!.nav))
            CompareRow("1Y return", formatFractionPercent(left!!.return1y), formatFractionPercent(right!!.return1y))
            CompareRow("3Y return", formatFractionPercent(left!!.return3y), formatFractionPercent(right!!.return3y))
            CompareRow("Expense", formatStoredPercent(left!!.expenseRatio), formatStoredPercent(right!!.expenseRatio))
            CompareRow("AUM", formatLargeMoney(left!!.aum), formatLargeMoney(right!!.aum))
            CompareRow("Volatility", formatFractionPercent(left!!.volatility), formatFractionPercent(right!!.volatility))
            SectionTitle("Holdings overlap")
            Text("Shared holdings $overlap")
            Text("From the latest stored portfolio disclosures.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CompareRow(label: String, left: String, right: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1.1f), fontWeight = FontWeight.Bold)
        Text(left, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Text(right, modifier = Modifier.weight(1f), fontWeight = FontWeight.Bold)
    }
}
