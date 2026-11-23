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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.MarketRepository
import com.wealthorbit.android.market.StockDetail
import com.wealthorbit.android.ui.formatAsOf
import com.wealthorbit.android.ui.formatIndexLevel
import com.wealthorbit.android.ui.formatStockPrice
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StockDetailScreen(
    symbol: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val repo = remember { MarketRepository() }
    val compact = LocalConfiguration.current.screenWidthDp < 360
    val contentPad = if (compact) 16.dp else 20.dp
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<StockDetail?>(null) }
    var aboutExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(symbol) {
        loading = true
        error = null
        aboutExpanded = false
        val result = withContext(Dispatchers.IO) {
            runCatching {
                if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                repo.stockDetail(store.load(), symbol)
            }
        }
        loading = false
        result.fold(
            onSuccess = {
                detail = it
                if (it == null) error = "No market data for $symbol"
            },
            onFailure = {
                error = PostgresPooler.formatThrowable(it)
                detail = null
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            Text(
                symbol.uppercase(),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 2.dp),
            )
        }

        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Text(
                error!!,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(contentPad),
            )
            detail != null -> {
                val d = detail!!
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = contentPad, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Text(
                            d.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta = listOfNotNull(d.exchange, d.sector, d.industry, d.marketCapClass)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        if (meta.isNotBlank()) {
                            Text(
                                meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    item {
                        Text(
                            formatStockPrice(d.close),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "As of ${formatAsOf(d.asOf).ifBlank { "—" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    item { Section("Snapshot") }
                    item {
                        MetricGrid(
                            listOf(
                                "Volume" to formatVolume(d.volume),
                                "52W high" to formatStockPrice(d.high52w),
                                "52W low" to formatStockPrice(d.low52w),
                                "Market cap" to formatLargeMoney(d.marketCap),
                                "P/E" to formatRatio(d.pe),
                                "P/B" to formatRatio(d.pb),
                                "Div yield" to formatPercent(d.dividendYield),
                                "ROE" to formatPercent(d.roe),
                                "ROCE" to formatPercent(d.roce),
                                "Book value" to formatStockPrice(d.bookValue),
                            ),
                        )
                        if (!d.metricsAsOf.isNullOrBlank()) {
                            Text(
                                "Metrics as of ${formatAsOf(d.metricsAsOf)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    if (!d.isin.isNullOrBlank()) {
                        item { Section("Identifiers") }
                        item {
                            MetricGrid(listOf("ISIN" to d.isin))
                        }
                    }
                    if (!d.summary.isNullOrBlank()) {
                        item { Section("About") }
                        item {
                            val summary = d.summary.trim()
                            Text(
                                summary,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = if (aboutExpanded) Int.MAX_VALUE else 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                if (aboutExpanded) "Show less" else "Read more",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 4.dp)
                                    .clickable { aboutExpanded = !aboutExpanded },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun MetricGrid(rows: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { (label, value) ->
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            value,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (pair.size == 1) {
                    Box(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

private fun formatRatio(value: BigDecimal?): String =
    if (value == null) "—" else formatIndexLevel(value)

private fun formatPercent(value: BigDecimal?): String {
    if (value == null) return "—"
    return "${formatIndexLevel(value)}%"
}

private fun formatVolume(value: Long?): String {
    if (value == null) return "—"
    return NumberFormat.getIntegerInstance(Locale.US).format(value)
}

private fun formatLargeMoney(value: BigDecimal?): String {
    if (value == null) return "—"
    val abs = value.abs()
    val crore = BigDecimal("10000000")
    val lakh = BigDecimal("100000")
    return when {
        abs >= crore -> "₹${formatIndexLevel(value.divide(crore))} Cr"
        abs >= lakh -> "₹${formatIndexLevel(value.divide(lakh))} L"
        else -> formatStockPrice(value)
    }
}
