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
import com.wealthorbit.android.ui.components.QuoteCard

@Composable
fun SettingsScreen(
    onOpenSetup: () -> Unit,
    onThemeChanged: (ThemeMode) -> Unit = {},
) {
    val context = LocalContext.current
    val cache = remember { ScreenCache(context) }
    val themeStore = remember { ThemeStore(context) }
    val configured = remember { PoolerConfigStore(context).isConfigured() }
    var size by remember { mutableStateOf(cache.sizeLabel()) }
    var updated by remember { mutableStateOf(cache.updatedLabel()) }
    var mode by remember { mutableStateOf(themeStore.load()) }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().padding(4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Local cache", fontWeight = FontWeight.Bold)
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
        }
        QuoteCard("Market connection", if (configured) "Read-only pooler · configured" else "Setup needed", "Edit", onClick = onOpenSetup)
        QuoteCard("Portfolio vault", "Decrypted on this device", "Status")
        QuoteCard("Groq key", "Optional · used by Learn", "Edit", onClick = onOpenSetup)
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
