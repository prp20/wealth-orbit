package com.wealthorbit.android.ui.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.agent.DatabaseAgent
import com.wealthorbit.android.agent.SkillLoader
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.vault.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AgentScreen() {
    val context = LocalContext.current
    val store = remember { PoolerConfigStore(context) }
    val vaultRepo = remember { VaultRepository() }
    val agent = remember { DatabaseAgent() }
    val scope = rememberCoroutineScope()

    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Agent", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Disclosure: when you ask a question, your decrypted portfolio, the stored market " +
                "data needed to answer it, and the local skill.md are sent to Groq over HTTPS. " +
                "Wealth Orbit does not give personalized investment advice.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
        )
        OutlinedTextField(
            value = question,
            onValueChange = { question = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Your question") },
            minLines = 3,
        )
        Button(
            enabled = !loading && question.isNotBlank(),
            onClick = {
                scope.launch {
                    loading = true
                    error = null
                    answer = null
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            val cfg = store.load()
                            if (cfg.groqApiKey.isBlank()) {
                                throw IllegalStateException("Add a Groq API key in Setup")
                            }
                            if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                            val skill = SkillLoader.load(context)
                            val portfolio = runCatching { com.wealthorbit.android.vault.PortfolioBook.load(context, cfg, vaultRepo) }.getOrNull()
                            agent.answer(
                                config = cfg,
                                question = question.trim(),
                                skill = skill,
                                portfolio = portfolio,
                            )
                        }
                    }
                    loading = false
                    result.fold(
                        onSuccess = { answer = it },
                        onFailure = { error = it.message ?: "Agent failed" },
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (loading) "Asking Groq…" else "Ask")
        }
        if (loading) com.wealthorbit.android.ui.components.SkeletonList(rows = 2)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        answer?.let {
            Text("Answer", style = MaterialTheme.typography.titleMedium)
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
