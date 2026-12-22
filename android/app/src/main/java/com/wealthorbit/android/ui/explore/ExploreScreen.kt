package com.wealthorbit.android.ui.explore

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.FundSummary
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.market.PricedQuote
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.Segmented
import com.wealthorbit.android.ui.components.StatusBanner
import com.wealthorbit.android.ui.formatFractionPercent
import com.wealthorbit.android.ui.formatIndexLevel
import com.wealthorbit.android.ui.formatStockPrice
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

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                    val cfg = store.load()
                    Triple(
                        catalog.stockQuotes(cfg, query, 60),
                        catalog.funds(cfg, query, collection, 40),
                        catalog.indexQuotes(cfg, 20) to runCatching { catalog.topMovers(cfg, 1) }.getOrNull(),
                    )
                }
            }
            loading = false
            result.fold(
                onSuccess = { (s, f, idxMovers) ->
                    stocks = s
                    funds = f
                    indexes = idxMovers.first
                    gainer = idxMovers.second?.first?.firstOrNull()
                    loser = idxMovers.second?.second?.firstOrNull()
                },
                onFailure = { error = PostgresPooler.formatThrowable(it) },
            )
        }
    }

    LaunchedEffect(tab, query, collection) { refresh() }

    val filteredStocks = stocks.filter { row ->
        when (chip) {
            "Large cap" -> row.subtitle.contains("Large", true) || row.subtitle.contains("LARGE", true)
            "IT" -> row.subtitle.contains("IT", true) || row.subtitle.contains("Information", true) || row.subtitle.contains("Technolog", true)
            "Banks" -> row.subtitle.contains("Bank", true) || row.subtitle.contains("Financial", true)
            else -> true
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Explore", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                if (tab == "Funds") "Compare" else "Screener",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { if (tab == "Funds") onOpenCompare() else onOpenScreener() },
            )
        }
        Segmented(listOf("Stocks", "Funds", "Indexes"), tab) {
            tab = it
            chip = "All"
            collection = ""
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            singleLine = true,
            placeholder = { Text(if (tab == "Funds") "Fund name or scheme code" else "Symbol or company") },
        )
        when {
            loading && stocks.isEmpty() && funds.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null && stocks.isEmpty() && funds.isEmpty() -> StatusBanner(error!!, warning = true)
            tab == "Stocks" -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                item { SectionTitle("Top movers", "Today") }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        listOfNotNull(gainer, loser).forEach { mover ->
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).clickable { onOpenStock(mover.id) }.padding(10.dp),
                            ) {
                                Text(mover.id, fontWeight = FontWeight.Bold)
                                Text(formatStockPrice(mover.price), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                                Text(com.wealthorbit.android.ui.formatSignedPercent(mover.changePercent), color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                item { ChipRow(listOf("All", "Large cap", "IT", "Banks"), chip) { chip = it } }
                items(filteredStocks, key = { it.id }) { row ->
                    QuoteCard(row.id, row.subtitle.ifBlank { row.name }, formatStockPrice(row.price), row.changePercent, onClick = { onOpenStock(row.id) })
                }
            }
            tab == "Funds" -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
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
                items(funds, key = { it.schemeCode }) { fund ->
                    QuoteCard(
                        fund.name,
                        "${fund.plan} · ${fund.category}",
                        formatStockPrice(fund.nav),
                        meta = "1Y ${formatFractionPercent(fund.return1y)}",
                        onClick = { onOpenFund(fund.schemeCode) },
                    )
                }
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                item { SectionTitle("Indexes", "Open", onOpenIndexes) }
                items(indexes, key = { it.id }) { row ->
                    QuoteCard(row.name, row.asOf, formatIndexLevel(row.price), row.changePercent, onClick = onOpenIndexes)
                }
            }
        }
    }
}

@Composable
private fun CollectionTile(title: String, subtitle: String, colors: List<Color>, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(colors))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Text(title, color = Color.White, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
    }
}
