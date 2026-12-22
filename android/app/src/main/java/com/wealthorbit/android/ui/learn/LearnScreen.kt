package com.wealthorbit.android.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.agent.ChatMessage
import com.wealthorbit.android.agent.DatabaseAgent
import com.wealthorbit.android.agent.SkillLoader
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.learn.GlossaryLoader
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.vault.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ChatLine(val mine: Boolean, val text: String, val meta: String? = null)

@Composable
fun LearnScreen() {
    val context = LocalContext.current
    val terms = remember { GlossaryLoader.load(context) }
    val store = remember { PoolerConfigStore(context) }
    val vaultRepo = remember { VaultRepository() }
    val agent = remember { DatabaseAgent() }
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf("Glossary") }
    var query by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var lines by remember { mutableStateOf(listOf<ChatLine>()) }

    val shown = GlossaryLoader.search(terms, query)

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Learn", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("New chat", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                lines = emptyList()
                question = ""
                error = null
            })
        }
        ChipRow(listOf("Glossary", "Ask about my data"), mode) { mode = it }
        if (mode == "Glossary") {
            ChipRow(listOf("NAV", "ROE", "Expense ratio", "Index fund"), query.ifBlank { "NAV" }) { query = it }
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Search a term") })
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                items(shown, key = { it.term }) { term ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp),
                    ) {
                        Text(term.term, fontWeight = FontWeight.Bold)
                        Text(term.definition, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                        Text("Glossary · educational definition", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            Text(
                "When you ask a question, your decrypted portfolio, the stored market data needed to answer it, and the local skill.md are sent to Groq over HTTPS. Educational explanations only.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lines) { line ->
                    Column(
                        Modifier
                            .widthIn(max = 320.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (line.mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface)
                            .padding(10.dp),
                    ) {
                        Text(line.text, color = if (line.mine) Color.White else MaterialTheme.colorScheme.onSurface)
                        line.meta?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = if (line.mine) Color.White.copy(0.8f) else MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
            OutlinedTextField(question, { question = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Ask about a term or your stored data") }, minLines = 2)
            Button(
                enabled = !loading && question.isNotBlank(),
                onClick = {
                    val asked = question.trim()
                    val prior = lines.takeLast(6).map {
                        ChatMessage(if (it.mine) "user" else "assistant", it.text)
                    }
                    lines = lines + ChatLine(true, asked)
                    question = ""
                    scope.launch {
                        loading = true
                        error = null
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val cfg = store.load()
                                if (cfg.groqApiKey.isBlank()) throw IllegalStateException("Add a Groq API key in Setup")
                                if (!store.isConfigured()) throw IllegalStateException("Complete setup first")
                                val skill = SkillLoader.load(context)
                                val portfolio = runCatching { vaultRepo.loadDecrypted(cfg) }.getOrNull()
                                agent.answer(
                                    config = cfg,
                                    question = asked,
                                    skill = skill,
                                    portfolio = portfolio,
                                    history = prior,
                                )
                            }
                        }
                        loading = false
                        result.fold(
                            onSuccess = { lines = lines + ChatLine(false, it, "Educational explanation") },
                            onFailure = { error = it.message ?: "Learn request failed" },
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (loading) "Asking…" else "Ask") }
            if (loading) CircularProgressIndicator()
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
