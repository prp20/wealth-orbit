package com.wealthorbit.android.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.data.ScreenCache
import com.wealthorbit.android.data.ThemeMode
import com.wealthorbit.android.data.ThemeStore
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.OrbitCard
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.ScreenHeader

@Composable
fun SettingsScreen(
    onOpenSetup: () -> Unit,
    onThemeChanged: (ThemeMode) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val cache = remember { ScreenCache(context) }
    val themeStore = remember { ThemeStore(context) }
    val configured = remember { PoolerConfigStore(context).isConfigured() }
    var size by remember { mutableStateOf(cache.sizeLabel()) }
    var updated by remember { mutableStateOf(cache.updatedLabel()) }
    var mode by remember { mutableStateOf(themeStore.load()) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader(title = "Settings", subtitle = "Saved data and appearance", onBack = onBack)
        OrbitCard {
            Text("Local cache", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            Text(size, style = MaterialTheme.typography.bodyLarge)
            Text("Last updated ${updated ?: "—"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = {
                size = cache.sizeLabel()
                updated = cache.updatedLabel()
            }, modifier = Modifier.fillMaxWidth()) { Text("Update saved data") }
            OutlinedButton(onClick = {
                cache.clear()
                size = cache.sizeLabel()
                updated = cache.updatedLabel()
            }, modifier = Modifier.fillMaxWidth()) { Text("Clear local market cache") }
            OutlinedButton(onClick = {
                updated = runCatching {
                    val money = com.wealthorbit.android.money.MoneyStore(context)
                    val added = com.wealthorbit.android.money.SmsInbox.ingest(money, com.wealthorbit.android.money.SmsInbox.read(context))
                    "Rescanned SMS · $added new review items"
                }.getOrElse { "Grant SMS permission in Spend tracker first" }
            }, modifier = Modifier.fillMaxWidth()) { Text("Rescan SMS") }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            QuoteCard("Market connection", if (configured) "Read-only pooler · configured" else "Setup needed", "Edit", onClick = onOpenSetup, groupIndex = 0, groupCount = 3)
            QuoteCard("Portfolio vault", "Decrypted on this device", "Status", groupIndex = 1, groupCount = 3)
            QuoteCard("Groq key", "Optional · used by Learn", "Edit", onClick = onOpenSetup, groupIndex = 2, groupCount = 3)
        }
        Text("Appearance", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        ChipRow(listOf("System", "Light", "Dark"), mode.name.lowercase().replaceFirstChar { it.uppercase() }) {
            mode = when (it) {
                "Light" -> ThemeMode.LIGHT
                "Dark" -> ThemeMode.DARK
                else -> ThemeMode.SYSTEM
            }
            themeStore.save(mode)
            onThemeChanged(mode)
        }
        Text("Vault reset is PC-only. This app never deletes portfolio vault rows.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = onOpenSetup, modifier = Modifier.fillMaxWidth()) { Text("Edit connection setup") }
    }
}
