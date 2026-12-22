package com.wealthorbit.android.ui.watchlist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.wealthorbit.android.data.WatchItem
import com.wealthorbit.android.data.WatchlistStore
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.FundSummary
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.market.PricedQuote
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.formatFractionPercent
import com.wealthorbit.android.ui.formatStockPrice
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
    val watch = remember { WatchlistStore(context) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(watch.load()) }
    var filter by remember { mutableStateOf("All") }
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var stockHits by remember { mutableStateOf<List<PricedQuote>>(emptyList()) }
    var fundHits by remember { mutableStateOf<List<FundSummary>>(emptyList()) }
    var quotes by remember { mutableStateOf<Map<String, PricedQuote>>(emptyMap()) }
    var funds by remember { mutableStateOf<Map<String, FundSummary>>(emptyMap()) }
    var error by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        scope.launch {
            val current = watch.load()
            items = current
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cfg = store.load()
                    val stockRows = catalog.stockQuotesForSymbols(cfg, current.filter { it.kind == "STOCK" }.map { it.id })
                    val fundRows = catalog.fundsByCodes(cfg, current.filter { it.kind == "FUND" }.map { it.id })
                    stockRows.associateBy { it.id.uppercase() } to fundRows.associateBy { it.schemeCode }
                }
            }
            result.fold(
                onSuccess = {
                    quotes = it.first
                    funds = it.second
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
            runCatching { catalog.stockQuotes(store.load(), query, 8) to catalog.funds(store.load(), query, limit = 8) }
        }
        result.onSuccess {
            stockHits = it.first
            fundHits = it.second
        }
    }

    val shown = items.filter {
        when (filter) {
            "Stocks" -> it.kind == "STOCK"
            "Funds" -> it.kind == "FUND"
            else -> true
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Watchlist", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                if (adding) "Done" else "+ Add",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { adding = !adding }.padding(4.dp),
            )
        }
        ChipRow(listOf("All", "Stocks", "Funds"), filter) { filter = it }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (adding) {
            OutlinedTextField(
                query,
                { query = it },
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                singleLine = true,
                placeholder = { Text("Symbol, company, or fund") },
            )
        }
        LazyColumn(contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (adding) {
                items(stockHits, key = { "add-s-${it.id}" }) { hit ->
                    QuoteCard(hit.id, hit.name, formatStockPrice(hit.price), hit.changePercent, onClick = {
                        watch.toggle(WatchItem("STOCK", hit.id, hit.id))
                        refresh()
                    })
                }
                items(fundHits, key = { "add-f-${it.schemeCode}" }) { hit ->
                    QuoteCard(hit.name, hit.category, formatStockPrice(hit.nav), meta = formatFractionPercent(hit.return1y), onClick = {
                        watch.toggle(WatchItem("FUND", hit.schemeCode, hit.name))
                        refresh()
                    })
                }
            }
            items(shown, key = { it.kind + it.id }) { item ->
                Column {
                    if (item.kind == "FUND") {
                        val fund = funds[item.id]
                        QuoteCard(
                            item.label,
                            "Fund · NAV ${fund?.asOf ?: "—"}",
                            formatStockPrice(fund?.nav),
                            meta = "1Y ${formatFractionPercent(fund?.return1y)}",
                            onClick = { onOpenFund(item.id) },
                        )
                    } else {
                        val quote = quotes[item.id.uppercase()]
                        QuoteCard(
                            item.id,
                            quote?.name ?: item.label,
                            formatStockPrice(quote?.price),
                            quote?.changePercent,
                            onClick = { onOpenStock(item.id) },
                        )
                    }
                    Text(
                        "Remove",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .padding(start = 8.dp, top = 2.dp)
                            .clickable {
                                watch.toggle(item)
                                refresh()
                            },
                    )
                }
            }
            item {
                Text(
                    "Watched instruments refresh first. Missing prices stay as an em dash.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
