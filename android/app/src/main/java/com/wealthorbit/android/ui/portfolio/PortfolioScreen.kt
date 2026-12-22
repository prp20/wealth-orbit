package com.wealthorbit.android.ui.portfolio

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
import androidx.compose.material.icons.outlined.Refresh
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.data.CachedHolding
import com.wealthorbit.android.data.PortfolioSnapshot
import com.wealthorbit.android.data.ScreenCache
import com.wealthorbit.android.data.decodePortfolio
import com.wealthorbit.android.data.encodePortfolio
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.HeroCard
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.StatusBanner
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.vault.DecryptedPortfolio
import com.wealthorbit.android.vault.VaultRepository
import java.math.BigDecimal
import java.math.RoundingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PortfolioScreen(
    onOpenStock: (String) -> Unit = {},
    onOpenFund: (String) -> Unit = {},
    onOpenTransactions: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val repo = remember { VaultRepository() }
    val cache = remember { ScreenCache(context) }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var offline by remember { mutableStateOf<String?>(null) }
    var snapshot by remember { mutableStateOf(decodePortfolio(cache.read("portfolio").orEmpty())) }
    var live by remember { mutableStateOf<DecryptedPortfolio?>(null) }
    var filter by remember { mutableStateOf("All") }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                    repo.loadDecrypted(store.load())
                }
            }
            loading = false
            result.fold(
                onSuccess = { portfolio ->
                    live = portfolio
                    if (portfolio == null) {
                        error = "No vault row for this user yet — push from PC first"
                    } else {
                        val snap = toSnapshot(portfolio)
                        snapshot = snap
                        cache.write("portfolio", encodePortfolio(snap))
                        cache.write("transactions", portfolio.transactions.joinToString("\n") { "${it.date}|${it.type}|${it.assetName}|${it.quantity}|${it.amount}|${it.price}" })
                        offline = null
                    }
                },
                onFailure = {
                    val cached = decodePortfolio(cache.read("portfolio").orEmpty())
                    if (cached != null) {
                        snapshot = cached
                        offline = "Offline · showing portfolio saved ${cache.updatedLabel() ?: "earlier"}"
                    } else {
                        error = PostgresPooler.formatThrowable(it)
                    }
                },
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Portfolio", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Transactions", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onOpenTransactions).padding(end = 8.dp))
                IconButton(onClick = { refresh() }, enabled = !loading) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh vault") }
            }
        }
        when {
            loading && snapshot == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            error != null && snapshot == null -> Text(error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            snapshot != null -> {
                val data = snapshot!!
                val holdings = data.holdings.filter {
                    when (filter) {
                        "Funds" -> it.kind == "MUTUAL_FUND"
                        "Stocks" -> it.kind == "STOCK"
                        else -> true
                    }
                }
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (offline != null) item { StatusBanner(offline!!, warning = true) }
                    item { HeroCard("Invested", data.invested, "Cost basis. Positions are not marked to market.", data.chips) }
                    item { ChipRow(listOf("All", "Funds", "Stocks"), filter) { filter = it } }
                    items(holdings, key = { it.name + it.externalId }) { h ->
                        QuoteCard(
                            h.name,
                            h.subtitle,
                            h.invested,
                            meta = "invested",
                            onClick = {
                                when (h.kind) {
                                    "STOCK" -> if (h.externalId.isNotBlank()) onOpenStock(h.externalId)
                                    "MUTUAL_FUND" -> if (h.externalId.isNotBlank()) onOpenFund(h.externalId)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val repo = remember { VaultRepository() }
    var filter by remember { mutableStateOf("All") }
    var rows by remember { mutableStateOf(emptyList<com.wealthorbit.android.vault.TransactionView>()) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            runCatching { repo.loadDecrypted(store.load())?.transactions.orEmpty() }
        }
        result.fold(onSuccess = { rows = it }, onFailure = { error = PostgresPooler.formatThrowable(it) })
    }

    val shown = rows.filter {
        when (filter) {
            "Buy" -> it.type.equals("BUY", true)
            "Sell" -> it.type.equals("SELL", true)
            else -> true
        }
    }
    val grouped = shown.groupBy { it.date.take(7) }

    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back") }
            Text("Transactions", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            ChipRow(listOf("All", "Buy", "Sell"), filter) { filter = it }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            grouped.forEach { (month, items) ->
                item { Text(month.ifBlank { "Unknown date" }, fontWeight = FontWeight.Bold) }
                items(items, key = { it.date + it.assetName + it.amount + it.type }) { tx ->
                    QuoteCard(
                        tx.assetName,
                        "${tx.type} · ${tx.date} · ${tx.quantity} @ ${tx.price}",
                        formatStockPrice(runCatching { BigDecimal(tx.amount) }.getOrNull()),
                        meta = tx.type,
                    )
                }
            }
        }
    }
}

private fun toSnapshot(portfolio: DecryptedPortfolio): PortfolioSnapshot {
    val amounts = portfolio.holdings.map { it to (runCatching { BigDecimal(it.investedAmount) }.getOrNull() ?: BigDecimal.ZERO) }
    val total = amounts.fold(BigDecimal.ZERO) { acc, pair -> acc + pair.second }
    val funds = amounts.filter { it.first.assetType == "MUTUAL_FUND" }.fold(BigDecimal.ZERO) { acc, pair -> acc + pair.second }
    val stocks = amounts.filter { it.first.assetType == "STOCK" }.fold(BigDecimal.ZERO) { acc, pair -> acc + pair.second }
    val chips = if (total > BigDecimal.ZERO) {
        listOf(
            "Funds ${funds.multiply(BigDecimal(100)).divide(total, 0, RoundingMode.HALF_UP)}%",
            "Stocks ${stocks.multiply(BigDecimal(100)).divide(total, 0, RoundingMode.HALF_UP)}%",
        )
    } else emptyList()
    return PortfolioSnapshot(
        invested = formatStockPrice(total),
        chips = chips,
        holdings = portfolio.holdings.map {
            CachedHolding(
                name = it.assetName,
                subtitle = "${it.assetType.ifBlank { "Holding" }} · ${it.quantity}",
                invested = formatStockPrice(runCatching { BigDecimal(it.investedAmount) }.getOrNull()),
                kind = it.assetType,
                externalId = it.externalId,
            )
        },
    )
}
