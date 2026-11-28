package com.wealthorbit.android.ui.setup

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.setup.parseSetupJson

@Composable
fun SetupScreen(onConfigured: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val existing = remember { store.load() }
    var poolerUrl by remember { mutableStateOf(existing.poolerUrl) }
    var secret by remember { mutableStateOf(existing.encryptionSecret) }
    var vaultUserId by remember { mutableStateOf(existing.vaultUserId) }
    var groqKey by remember { mutableStateOf(existing.groqApiKey) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: throw IllegalStateException("Could not read file")
            val parsed = parseSetupJson(text)
            poolerUrl = parsed.poolerUrl
            secret = parsed.encryptionSecret
            vaultUserId = parsed.vaultUserId
            groqKey = parsed.groqApiKey
            notice = "Imported from file — review fields, then Save & continue"
            error = null
        }.onFailure {
            error = it.message ?: "Import failed"
            notice = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Wealth Orbit", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Paste values, or import a one-time setup JSON from your PC " +
                "(export with portfolio-service/scripts/export_android_setup.py). " +
                "Never use the PC postgres superuser URL.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(
            onClick = { importLauncher.launch("application/json") },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Import setup file")
        }
        OutlinedTextField(
            value = poolerUrl,
            onValueChange = { poolerUrl = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Restricted pooler URL") },
            singleLine = true,
        )
        OutlinedTextField(
            value = secret,
            onValueChange = { secret = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Portfolio encryption secret") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
        )
        OutlinedTextField(
            value = vaultUserId,
            onValueChange = { vaultUserId = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("VAULT_USER_ID") },
            singleLine = true,
        )
        OutlinedTextField(
            value = groqKey,
            onValueChange = { groqKey = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Groq API key (optional)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
        )
        notice?.let {
            Text(it, color = MaterialTheme.colorScheme.secondary)
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = {
                error = when {
                    poolerUrl.isBlank() -> "Pooler URL is required"
                    secret.isBlank() -> "Encryption secret is required"
                    vaultUserId.isBlank() -> "VAULT_USER_ID is required"
                    else -> null
                }
                if (error == null) {
                    try {
                        store.save(
                            AppConfig(
                                poolerUrl = poolerUrl,
                                encryptionSecret = secret,
                                vaultUserId = vaultUserId,
                                groqApiKey = groqKey,
                            ),
                        )
                        onConfigured()
                    } catch (e: Exception) {
                        error = e.message ?: "Could not save setup"
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Save & continue")
        }
    }
}
