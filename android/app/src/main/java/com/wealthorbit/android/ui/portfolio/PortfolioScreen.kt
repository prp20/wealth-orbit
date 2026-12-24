package com.wealthorbit.android.ui.portfolio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.data.CachedHolding
import com.wealthorbit.android.data.ImportedHoldingsStore
import com.wealthorbit.android.data.PortfolioSnapshot
import com.wealthorbit.android.data.ScreenCache
import com.wealthorbit.android.data.allHoldings
import com.wealthorbit.android.data.decodePortfolio
import com.wealthorbit.android.data.encodePortfolio
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.importer.HoldingsImport
import com.wealthorbit.android.ui.components.AllocationBar
import com.wealthorbit.android.ui.components.AllocationSlice
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.HeroCard
import com.wealthorbit.android.ui.components.OrbitCard
import com.wealthorbit.android.ui.components.OrbitRefresh
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.ScreenHeader
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.SkeletonScreen
import com.wealthorbit.android.ui.components.StatusBanner
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.ui.theme.LocalNumberStyles
import com.wealthorbit.android.ui.theme.LocalOrbitColors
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
    onAddTrade: () -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val repo = remember { VaultRepository() }
    val cache = remember { ScreenCache(context) }
    val importedStore = remember { ImportedHoldingsStore(context) }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var offline by remember { mutableStateOf<String?>(null) }
    var importMessage by remember { mutableStateOf<String?>(null) }
    var snapshot by remember { mutableStateOf(decodePortfolio(cache.read("portfolio").orEmpty())) }
    var live by remember { mutableStateOf<DecryptedPortfolio?>(null) }
    var filter by remember { mutableStateOf("All") }
    var amountsHidden by remember { mutableStateOf(true) }

    fun applyPortfolio(portfolio: DecryptedPortfolio, vaultWarning: String? = null) {
        live = portfolio
        val snap = toSnapshot(portfolio)
        snapshot = snap
        cache.write("portfolio", encodePortfolio(snap))
        cache.write("transactions", portfolio.transactions.joinToString("\n") { "${it.date}|${it.type}|${it.assetName}|${it.quantity}|${it.amount}|${it.price}" })
        offline = vaultWarning
        error = null
    }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            val imported = importedStore.load()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val cfg = if (store.isConfigured()) store.load() else null
                    val vault = cfg?.let { runCatching { repo.loadDecrypted(it) }.getOrNull() }
                    val merged = HoldingsImport.merge(vault, imported)
                    merged to vault
                }
            }
            loading = false
            result.fold(
                onSuccess = { (merged, vault) ->
                    if (merged.holdings.isEmpty() && vault == null && imported.allHoldings().isEmpty()) {
                        error = if (store.isConfigured()) {
                            "No vault row for this user yet — push from PC first, or import an Excel holdings statement"
                        } else {
                            "Import an Excel holdings statement, or complete setup to load the vault"
                        }
                    } else {
                        applyPortfolio(
                            merged,
                            vaultWarning = if (vault == null && imported.allHoldings().isNotEmpty()) {
                                "Showing holdings imported from Excel on this phone"
                            } else {
                                null
                            },
                        )
                    }
                },
                onFailure = {
                    val merged = HoldingsImport.merge(null, imported)
                    if (merged.holdings.isNotEmpty()) {
                        applyPortfolio(merged, "Showing holdings imported from Excel on this phone")
                    } else {
                        val cached = decodePortfolio(cache.read("portfolio").orEmpty())
                        if (cached != null) {
                            snapshot = cached
                            offline = "Offline · showing portfolio saved ${cache.updatedLabel() ?: "earlier"}"
                        } else {
                            error = PostgresPooler.formatThrowable(it)
                        }
                    }
                },
            )
        }
    }

    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            loading = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val config = if (store.isConfigured()) store.load() else null
                    HoldingsImport.importUris(context, uris, config)
                }
            }
            result.fold(
                onSuccess = { imported ->
                    val stocks = imported.stocks.size
                    val funds = imported.funds.size
                    importMessage = "Imported on this phone · $stocks stocks · $funds funds"
                    refresh()
                },
                onFailure = {
                    loading = false
                    importMessage = it.message ?: "Could not import that Excel file"
                },
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Portfolio",
            subtitle = "Current holdings",
            modifier = Modifier.padding(horizontal = 16.dp),
        ) {
            IconButton(onClick = onAddTrade) {
                Icon(Icons.Outlined.Add, contentDescription = "Add trade")
            }
            IconButton(onClick = { importer.launch(arrayOf("*/*")) }) {
                Icon(Icons.Outlined.FileUpload, contentDescription = "Import Excel holdings")
            }
            IconButton(onClick = onOpenTransactions) {
                Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = "Transactions")
            }
            IconButton(onClick = { amountsHidden = !amountsHidden }) {
                Icon(
                    if (amountsHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (amountsHidden) "Show portfolio amounts" else "Hide portfolio amounts",
                )
            }
            IconButton(onClick = { refresh() }, enabled = !loading) { Icon(Icons.Outlined.Refresh, contentDescription = "Refresh vault") }
        }
        when {
            loading && snapshot == null -> SkeletonScreen(includeHero = true)
            error != null && snapshot == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (importMessage != null) StatusBanner(importMessage!!, warning = true)
                Text(error!!, color = MaterialTheme.colorScheme.error)
                Text("Tap the import icon to load a stocks or mutual funds Excel statement. The file stays on this phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            snapshot != null -> {
                val data = snapshot!!
                val holdings = data.holdings.filter {
                    when (filter) {
                        "Funds" -> it.kind == "MUTUAL_FUND"
                        "Stocks" -> it.kind == "STOCK"
                        else -> true
                    }
                }
                OrbitRefresh(refreshing = loading, onRefresh = { refresh() }) {
                    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                        if (offline != null) item { Box(Modifier.padding(bottom = 8.dp)) { StatusBanner(offline!!, warning = true) } }
                        if (importMessage != null) item { Box(Modifier.padding(bottom = 8.dp)) { StatusBanner(importMessage!!) } }
                        item {
                            HeroCard(
                                "Portfolio",
                                data.current.ifBlank { data.invested },
                                if (data.current.isNotBlank()) "Current value from imported statements." else "Cost basis. Current value is not available yet.",
                                chips = emptyList(),
                                hidden = amountsHidden,
                                onToggleHidden = { amountsHidden = !amountsHidden },
                                secondaryLabel = "Invested",
                                secondaryAmount = data.invested,
                                footer = {
                                    val slices = allocationSlices(data, onHero = true)
                                    if (slices.isNotEmpty() && !amountsHidden) {
                                        Box(Modifier.padding(top = 14.dp)) {
                                            AllocationBar(slices, onHero = true)
                                        }
                                    }
                                },
                            )
                        }
                        item { SectionTitle("Holdings") }
                        item { ChipRow(listOf("All", "Funds", "Stocks"), filter) { filter = it } }
                        itemsIndexed(holdings, key = { _, h -> h.name + h.externalId + h.subtitle }) { index, h ->
                            QuoteCard(
                                h.name,
                                if (amountsHidden) prettyHoldingKind(h.subtitle) else prettyHoldingSubtitle(h.subtitle),
                                if (amountsHidden) "••••" else h.current.ifBlank { h.invested },
                                meta = if (amountsHidden) null else holdingMeta(h, data),
                                onClick = {
                                    when (h.kind) {
                                        "STOCK" -> if (h.externalId.isNotBlank() && !h.externalId.startsWith("INE") && !h.externalId.startsWith("INF")) onOpenStock(h.externalId)
                                        "MUTUAL_FUND" -> onOpenFund(h.externalId.ifBlank { h.name })
                                    }
                                },
                                groupIndex = index,
                                groupCount = holdings.size,
                                sharedSymbol = if (h.kind == "STOCK" && h.externalId.isNotBlank() && !h.externalId.startsWith("INE") && !h.externalId.startsWith("INF")) h.externalId else null,
                                titleMaxLines = if (h.kind == "MUTUAL_FUND") 2 else 1,
                            )
                            if (index < holdings.lastIndex) Box(Modifier.padding(top = 2.dp))
                        }
                        if (holdings.isEmpty()) {
                            item {
                                Text(
                                    "No holdings in this view.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            }
                        }
                        item { SectionTitle("Allocation") }
                        item {
                            OrbitCard {
                                val slices = allocationSlices(data, onHero = false)
                                if (slices.isEmpty()) {
                                    Text("Allocation appears once holdings have a portfolio value.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else if (amountsHidden) {
                                    Text("Portfolio amounts are hidden. Tap the eye icon to show them.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    AllocationBar(slices)
                                    slices.forEach { slice ->
                                        Row(
                                            Modifier.fillMaxWidth().padding(top = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(slice.label, style = MaterialTheme.typography.bodyMedium)
                                            Text(formatStockPrice(slice.amount), style = LocalNumberStyles.current.medium)
                                        }
                                    }
                                }
                                Text(
                                    "Based on current portfolio value when the imported statement includes it.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 10.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun allocationSlices(data: PortfolioSnapshot, onHero: Boolean): List<AllocationSlice> {
    val orbit = LocalOrbitColors.current
    var funds = BigDecimal.ZERO
    var stocks = BigDecimal.ZERO
    var other = BigDecimal.ZERO
    data.holdings.forEach { holding ->
        val amount = holdingAmount(holding)
        when (holding.kind) {
            "MUTUAL_FUND" -> funds += amount
            "STOCK" -> stocks += amount
            else -> other += amount
        }
    }
    return listOf(
        AllocationSlice("Funds", funds, if (onHero) Color(0xFFB7F0D8) else orbit.funds),
        AllocationSlice("Stocks", stocks, if (onHero) Color(0xFFB9D4F5) else orbit.stocks),
        AllocationSlice("Other", other, if (onHero) Color(0xFFF3D9A4) else orbit.other),
    ).filter { it.amount.signum() > 0 }
}

private fun prettyHoldingKind(subtitle: String): String =
    prettyHoldingSubtitle(subtitle).substringBefore(" · ")

private fun prettyHoldingSubtitle(subtitle: String): String {
    val parts = subtitle.split(" · ")
    val kind = when (parts.firstOrNull().orEmpty()) {
        "MUTUAL_FUND" -> "Fund"
        "STOCK" -> "Stock"
        else -> parts.firstOrNull().orEmpty().ifBlank { "Holding" }
    }
    val rest = parts.drop(1).joinToString(" · ") { part ->
        part.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString() ?: part
    }
    return if (rest.isBlank()) kind else "$kind · $rest"
}

private fun holdingAmount(holding: CachedHolding): BigDecimal {
    holding.currentAmount?.toBigDecimalOrNull()?.let { return it }
    holding.amount?.toBigDecimalOrNull()?.let { return it }
    val cleaned = holding.current.ifBlank { holding.invested }.replace(Regex("[^0-9.\\-]"), "")
    return cleaned.toBigDecimalOrNull() ?: BigDecimal.ZERO
}

private fun holdingMeta(holding: CachedHolding, data: PortfolioSnapshot): String {
    val share = holdingShare(holding, data)
    return if (holding.current.isNotBlank() && holding.invested.isNotBlank()) {
        "Invested ${holding.invested} · $share"
    } else {
        share
    }
}

private fun holdingShare(holding: CachedHolding, data: PortfolioSnapshot): String {
    val total = data.holdings.fold(BigDecimal.ZERO) { acc, item -> acc + holdingAmount(item) }
    if (total.signum() <= 0) return "portfolio"
    val pct = holdingAmount(holding).multiply(BigDecimal(100)).divide(total, 1, RoundingMode.HALF_UP)
    return "$pct% of portfolio"
}

@Composable
fun TransactionsScreen(onBack: () -> Unit, onEditTrade: (String) -> Unit = {}) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val repo = remember { VaultRepository() }
    var filter by remember { mutableStateOf("All") }
    var amountsHidden by remember { mutableStateOf(true) }
    var rows by remember { mutableStateOf(emptyList<com.wealthorbit.android.vault.TransactionView>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        val result = withContext(Dispatchers.IO) {
            runCatching { repo.loadDecrypted(store.load())?.transactions.orEmpty() }
        }
        loading = false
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
        ScreenHeader(title = "Transactions", onBack = onBack) {
            IconButton(onClick = { amountsHidden = !amountsHidden }) {
                Icon(
                    if (amountsHidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (amountsHidden) "Show invested amounts" else "Hide invested amounts",
                )
            }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            ChipRow(listOf("All", "Buy", "Sell"), filter) { filter = it }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        if (loading) {
            com.wealthorbit.android.ui.components.SkeletonScreen(includeHero = false)
        } else LazyColumn(contentPadding = PaddingValues(16.dp)) {
            if (shown.isEmpty() && error == null) {
                item { Text("No trades in this view.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            grouped.forEach { (month, monthItems) ->
                item { SectionTitle(month.ifBlank { "Unknown date" }) }
                itemsIndexed(monthItems, key = { _, tx -> tx.date + tx.assetName + tx.amount + tx.type }) { index, tx ->
                    QuoteCard(
                        tx.assetName,
                        if (amountsHidden) "${tx.type} · ${tx.date}" else "${tx.type} · ${tx.date} · ${tx.quantity} @ ${tx.price}",
                        if (amountsHidden) "••••" else formatStockPrice(runCatching { BigDecimal(tx.amount) }.getOrNull()),
                        groupIndex = index,
                        groupCount = monthItems.size,
                        titleMaxLines = 2,
                        onClick = { if (tx.transactionId.isNotBlank()) onEditTrade(tx.transactionId) },
                    )
                    if (index < monthItems.lastIndex) Box(Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

private fun holdingInvested(holding: com.wealthorbit.android.vault.HoldingView): BigDecimal? =
    holding.investedAmount.toBigDecimalOrNull()

private fun holdingCurrent(holding: com.wealthorbit.android.vault.HoldingView): BigDecimal? =
    holding.currentValue.toBigDecimalOrNull()

private fun toSnapshot(portfolio: DecryptedPortfolio): PortfolioSnapshot {
    val investedTotal = portfolio.holdings.mapNotNull { holdingInvested(it) }.fold(BigDecimal.ZERO, BigDecimal::add)
    val currentValues = portfolio.holdings.mapNotNull { holdingCurrent(it) }
    val currentTotal = currentValues.fold(BigDecimal.ZERO, BigDecimal::add)
    val hasCurrent = currentValues.isNotEmpty()
    val funds = portfolio.holdings.filter { it.assetType == "MUTUAL_FUND" }.mapNotNull { holdingCurrent(it) }.fold(BigDecimal.ZERO, BigDecimal::add)
    val stocks = portfolio.holdings.filter { it.assetType == "STOCK" }.mapNotNull { holdingCurrent(it) }.fold(BigDecimal.ZERO, BigDecimal::add)
    val chips = if (currentTotal > BigDecimal.ZERO) {
        listOf(
            "Funds ${funds.multiply(BigDecimal(100)).divide(currentTotal, 0, RoundingMode.HALF_UP)}%",
            "Stocks ${stocks.multiply(BigDecimal(100)).divide(currentTotal, 0, RoundingMode.HALF_UP)}%",
        )
    } else emptyList()
    return PortfolioSnapshot(
        invested = if (portfolio.holdings.any { holdingInvested(it) != null }) formatStockPrice(investedTotal) else "—",
        chips = chips,
        current = if (hasCurrent) formatStockPrice(currentTotal) else "",
        holdings = portfolio.holdings.map {
            val invested = holdingInvested(it)
            val current = it.currentValue.toBigDecimalOrNull()
            CachedHolding(
                name = it.assetName,
                subtitle = listOfNotNull(
                    it.assetType.ifBlank { "Holding" },
                    it.quantity.ifBlank { "—" },
                    it.folio.takeIf { folio -> folio.isNotBlank() }?.let { folio -> "Folio $folio" },
                ).joinToString(" · "),
                invested = invested?.let { value -> formatStockPrice(value) } ?: "—",
                kind = it.assetType,
                externalId = it.externalId,
                amount = invested?.toPlainString(),
                current = current?.let { value -> formatStockPrice(value) }.orEmpty(),
                currentAmount = current?.toPlainString(),
            )
        },
    )
}
