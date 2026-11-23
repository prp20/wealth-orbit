package com.wealthorbit.android.ui.portfolio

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
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.ui.components.QuoteRow
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.vault.DecryptedPortfolio
import com.wealthorbit.android.vault.VaultRepository
import java.math.BigDecimal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PortfolioScreen() {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val repo = remember { VaultRepository() }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var portfolio by remember { mutableStateOf<DecryptedPortfolio?>(null) }

    fun refresh() {
        scope.launch {
            loading = true
            error = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!store.isConfigured()) {
                        throw IllegalStateException("Complete setup first")
                    }
                    repo.loadDecrypted(store.load())
                }
            }
            loading = false
            result.fold(
                onSuccess = {
                    portfolio = it
                    if (it == null) error = "No vault row for this user yet — push from PC first"
                },
                onFailure = {
                    error = PostgresPooler.formatThrowable(it)
                    portfolio = null
                },
            )
        }
    }

    LaunchedEffect(Unit) { refresh() }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Portfolio", style = MaterialTheme.typography.headlineSmall)
            IconButton(onClick = { refresh() }, enabled = !loading) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Refresh vault")
            }
        }

        when {
            loading && portfolio == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            error != null && portfolio == null -> {
                Text(
                    error!!,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(20.dp),
                )
            }
            portfolio != null -> {
                val p = portfolio!!
                Text(
                    "${p.holdings.size} holdings · ${p.transactionCount} transactions",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                ) {
                    items(p.holdings, key = { it.assetName + it.quantity }) { h ->
                        val invested = runCatching { BigDecimal(h.investedAmount) }.getOrNull()
                        QuoteRow(
                            title = h.assetName,
                            subtitle = "Qty ${h.quantity}",
                            value = formatStockPrice(invested),
                            meta = "invested",
                        )
                    }
                }
            }
        }
    }
}
