package com.wealthorbit.android.ui.portfolio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.market.MarketCatalog
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.ScreenHeader
import com.wealthorbit.android.vault.TradeDraft
import com.wealthorbit.android.vault.VaultConflictException
import com.wealthorbit.android.vault.VaultWriteStore
import com.wealthorbit.android.vault.VaultWriter
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TradeScreen(onBack: () -> Unit, existingId: String? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("STOCK") }
    var side by remember { mutableStateOf("BUY") }
    var query by remember { mutableStateOf("") }
    var externalId by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var hits by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(existingId) {
        val id = existingId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val store = PoolerConfigStore(context)
                if (!store.isConfigured()) error("Complete setup first")
                val (snapshot, _) = VaultWriter().loadSnapshot(store.load())
                val tx = snapshot.transactions.first { it.transactionId == id }
                val asset = snapshot.assets.first { it.assetId == tx.assetId }
                Triple(tx, asset, snapshot)
            }
        }
        loaded.fold(
            onSuccess = { (tx, asset, _) ->
                kind = asset.assetType
                side = tx.transactionType
                externalId = asset.externalId
                name = asset.assetName
                query = asset.assetName
                quantity = tx.quantity
                price = tx.pricePerUnit
                date = tx.transactionDate
            },
            onFailure = { error = it.message ?: "Could not load that trade" },
        )
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ScreenHeader(title = if (existingId == null) "Add trade" else "Edit trade", subtitle = "Saved on this phone", onBack = onBack)
        ChipRow(listOf("Stock", "Mutual fund"), if (kind == "MUTUAL_FUND") "Mutual fund" else "Stock") {
            kind = if (it == "Mutual fund") "MUTUAL_FUND" else "STOCK"
        }
        ChipRow(listOf("BUY", "SELL"), side) { side = it }
        OutlinedTextField(query, {
            query = it
            scope.launch {
                val cfg = PoolerConfigStore(context)
                if (!cfg.isConfigured() || it.isBlank()) {
                    hits = emptyList()
                    return@launch
                }
                hits = withContext(Dispatchers.IO) {
                    runCatching {
                        val catalog = MarketCatalog()
                        if (kind == "STOCK") catalog.stockQuotes(cfg.load(), it, 6).map { row -> row.id to row.name }
                        else catalog.funds(cfg.load(), it, limit = 6).map { row -> row.schemeCode to row.name }
                    }.getOrDefault(emptyList())
                }
            }
        }, label = { Text(if (kind == "MUTUAL_FUND") "Search fund" else "Search stock") }, modifier = Modifier.fillMaxWidth())
        hits.forEachIndexed { index, hit ->
            QuoteCard(hit.second, hit.first, "Select", onClick = {
                externalId = hit.first
                name = hit.second
                query = hit.second
                hits = emptyList()
            }, groupIndex = index, groupCount = hits.size)
        }
        OutlinedTextField(externalId, { externalId = it }, label = { Text("Symbol or scheme code") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(quantity, { quantity = it }, label = { Text("Quantity") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(price, { price = it }, label = { Text("Price") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(date, { date = it }, label = { Text("Date YYYY-MM-DD") }, modifier = Modifier.fillMaxWidth())
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
        Button(
            enabled = !saving,
            onClick = {
                saving = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val store = PoolerConfigStore(context)
                            if (!store.isConfigured()) error("Complete setup first")
                            require(externalId.isNotBlank()) { "Symbol or scheme code is required" }
                            require(runCatching { LocalDate.parse(date.trim()) }.isSuccess) { "Date must be YYYY-MM-DD" }
                            VaultWriter().saveTrade(
                                store.load(),
                                TradeDraft(kind, externalId.trim(), name.ifBlank { externalId.trim() }, side, quantity.trim(), price.trim(), date.trim(), existingId),
                            )
                            VaultWriteStore(context).markStarted()
                        }
                    }
                    saving = false
                    result.fold(
                        onSuccess = { onBack() },
                        onFailure = {
                            error = when (it) {
                                is VaultConflictException -> "Vault changed elsewhere. Go back, refresh, and retry."
                                else -> PostgresPooler.formatThrowable(it)
                            }
                        },
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (saving) "Saving…" else "Save trade") }
        if (!existingId.isNullOrBlank()) {
            OutlinedButton(
                enabled = !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val store = PoolerConfigStore(context)
                                if (!store.isConfigured()) error("Complete setup first")
                                VaultWriter().deleteTrade(store.load(), existingId)
                                VaultWriteStore(context).markStarted()
                            }
                        }
                        saving = false
                        result.fold(
                            onSuccess = { onBack() },
                            onFailure = {
                                error = when (it) {
                                    is VaultConflictException -> "Vault changed elsewhere. Go back, refresh, and retry."
                                    else -> PostgresPooler.formatThrowable(it)
                                }
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Delete trade") }
        }
    }
}
