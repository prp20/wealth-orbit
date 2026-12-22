package com.wealthorbit.android.ui.explore

import androidx.compose.foundation.layout.Arrangement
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
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.HistoryPoint
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.market.PricedQuote
import com.wealthorbit.android.market.ScreenHit
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.LineChart
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.formatIndexLevel
import com.wealthorbit.android.ui.formatPercentPoints
import com.wealthorbit.android.ui.formatRatio
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.ui.formatStoredPercent
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ScreenerScreen(onBack: () -> Unit, onOpenStock: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    var preset by remember { mutableStateOf("Quality value") }
    var hits by remember { mutableStateOf<List<ScreenHit>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(preset) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val cfg = store.load()
                when (preset) {
                    "Dividend" -> catalog.dividendScreen(cfg, BigDecimal("1.0"))
                    "GARP" -> catalog.qualityValueScreen(cfg, BigDecimal("30"), BigDecimal("0.12"))
                    else -> catalog.qualityValueScreen(cfg, BigDecimal("25"), BigDecimal("0.15"))
                }
            }
        }
        result.fold(onSuccess = { hits = it; error = null }, onFailure = { error = PostgresPooler.formatThrowable(it) })
    }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text("Screener", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            ChipRow(listOf("Quality value", "GARP", "Dividend"), preset) { preset = it }
            Text(
                when (preset) {
                    "Dividend" -> "Dividend yield at least 1%, from stored metrics."
                    "GARP" -> "P/E ≤ 30 and ROE ≥ 12%, from stored metrics."
                    else -> "P/E ≤ 25 and ROE ≥ 15%, from stored metrics."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text("${hits.size} matches", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(hits, key = { it.symbol }) { hit ->
                val meta = if (preset == "Dividend") {
                    "P/E ${formatRatio(hit.pe)} · Yield ${formatPercentPoints(hit.roe)}"
                } else {
                    "P/E ${formatRatio(hit.pe)} · ROE ${formatStoredPercent(hit.roe)}"
                }
                QuoteCard(hit.symbol, meta, formatStockPrice(hit.price), onClick = { onOpenStock(hit.symbol) })
            }
        }
    }
}

@Composable
fun IndexesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val catalog = remember { MarketCatalog() }
    var rows by remember { mutableStateOf<List<PricedQuote>>(emptyList()) }
    var selected by remember { mutableStateOf<PricedQuote?>(null) }
    var history by remember { mutableStateOf<List<HistoryPoint>>(emptyList()) }
    var filter by remember { mutableStateOf("Broad") }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) { runCatching { catalog.indexQuotes(store.load(), 30) } }
        result.fold(
            onSuccess = {
                rows = it
                selected = it.firstOrNull()
            },
            onFailure = { error = PostgresPooler.formatThrowable(it) },
        )
    }
    LaunchedEffect(selected?.id) {
        val code = selected?.id ?: return@LaunchedEffect
        history = withContext(Dispatchers.IO) { runCatching { catalog.indexHistory(store.load(), code, 365) }.getOrDefault(emptyList()) }
    }

    val shown = rows.filter {
        val sector = it.name.contains("Bank", true) || it.name.contains("IT", true) || it.id.contains("BANK", true)
        if (filter == "Sector") sector else !sector || filter == "Broad" && (it.id.contains("NIFTY") || it.id.contains("SENSEX") || it.name.contains("Nifty", true) || it.name.contains("Sensex", true) || !sector)
    }.ifEmpty { rows }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text("Indexes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            ChipRow(listOf("Broad", "Sector"), filter) { filter = it }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { row ->
                QuoteCard(row.name, row.asOf, formatIndexLevel(row.price), row.changePercent, onClick = { selected = row })
            }
            item { SectionTitle("${selected?.name ?: "Index"} · 1Y") }
            item { LineChart(history.map { it.value.toFloat() }) }
        }
    }
}
