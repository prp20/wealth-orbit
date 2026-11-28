package com.wealthorbit.android.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.IndexQuote
import com.wealthorbit.android.market.MarketRepository
import com.wealthorbit.android.market.StockQuote
import com.wealthorbit.android.market.StockSearchHit
import com.wealthorbit.android.ui.components.QuoteRow
import com.wealthorbit.android.ui.formatAsOf
import com.wealthorbit.android.ui.formatIndexLevel
import com.wealthorbit.android.ui.formatStockPrice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DEFAULT_WATCHLIST = listOf("RELIANCE", "TCS", "INFY", "HDFCBANK", "ITC")

@Composable
fun HomeScreen(
    onOpenStock: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val repo = remember { MarketRepository() }
    val scope = rememberCoroutineScope()

    var loading by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var indexes by remember { mutableStateOf<List<IndexQuote>>(emptyList()) }
    var stocks by remember { mutableStateOf<List<StockQuote>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<StockSearchHit>>(emptyList()) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!store.isConfigured()) {
                        throw IllegalStateException("Complete setup first")
                    }
                    val cfg = store.load()
                    val idx = repo.latestIndexes(cfg, limit = 5)
                    val quotes = repo.latestStockQuotes(cfg, DEFAULT_WATCHLIST)
                    idx to quotes
                }
            }
            loading = false
            result.fold(
                onSuccess = { (idx, quotes) ->
                    indexes = idx
                    stocks = quotes
                },
                onFailure = {
                    error = PostgresPooler.formatThrowable(it)
                    indexes = emptyList()
                    stocks = emptyList()
                },
            )
        }
    }

    fun runSearch(text: String) {
        searchJob?.cancel()
        if (text.isBlank()) {
            hits = emptyList()
            searching = false
            return
        }
        searchJob = scope.launch {
            delay(280)
            searching = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!store.isConfigured()) emptyList()
                    else repo.searchStocks(store.load(), text, limit = 20)
                }
            }
            searching = false
            result.fold(
                onSuccess = { hits = it },
                onFailure = {
                    hits = emptyList()
                    error = PostgresPooler.formatThrowable(it)
                },
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }

    val compact = LocalConfiguration.current.screenWidthDp < 360
    val contentPad = if (compact) 16.dp else 20.dp

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = contentPad, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Market", style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = { refresh() }, enabled = !loading) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it.uppercase()
                runSearch(it)
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = contentPad),
            singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            placeholder = { Text("Search NSE symbol or company") },
            trailingIcon = {
                if (searching) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(10.dp)
                            .size(20.dp),
                        strokeWidth = 2.dp,
                    )
                }
            },
        )

        when {
            loading && indexes.isEmpty() && stocks.isEmpty() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            error != null && indexes.isEmpty() -> {
                Text(
                    error!!,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(contentPad),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = contentPad, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    if (hits.isNotEmpty()) {
                        item { SectionLabel("Search results") }
                        items(hits, key = { it.symbol }) { hit ->
                            QuoteRow(
                                title = hit.symbol,
                                subtitle = hit.name,
                                value = "Open",
                                onClick = { onOpenStock(hit.symbol) },
                            )
                        }
                    }

                    item { SectionLabel("Indexes") }
                    items(indexes, key = { it.code }) { row ->
                        QuoteRow(
                            title = row.code,
                            subtitle = row.name,
                            value = formatIndexLevel(row.close),
                            meta = formatAsOf(row.asOf),
                        )
                    }

                    item { SectionLabel("Watchlist") }
                    items(stocks, key = { it.symbol }) { row ->
                        QuoteRow(
                            title = row.symbol,
                            subtitle = row.name,
                            value = formatStockPrice(row.close),
                            meta = formatAsOf(row.asOf),
                            onClick = { onOpenStock(row.symbol) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
    )
}
