package com.wealthorbit.android.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.agent.ChatMessage
import com.wealthorbit.android.agent.DatabaseAgent
import com.wealthorbit.android.agent.SkillLoader
import com.wealthorbit.android.db.PoolerConfigStore
import com.wealthorbit.android.learn.GlossaryLoader
import com.wealthorbit.android.ui.components.ChipRow
import com.wealthorbit.android.ui.components.ScreenHeader
import com.wealthorbit.android.ui.components.SearchPill
import com.wealthorbit.android.ui.components.SkeletonBlock
import com.wealthorbit.android.ui.components.TonalAction
import com.wealthorbit.android.ui.components.pressScale
import com.wealthorbit.android.ui.theme.LocalOrbitColors
import com.wealthorbit.android.ui.theme.OrbitShapes
import com.wealthorbit.android.vault.VaultRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ChatLine(val mine: Boolean, val text: String, val meta: String? = null)

private val glossaryPrompts = listOf("NAV", "ROE", "Expense ratio", "Index fund")
private val dataPrompts = listOf(
    "What did Nifty 50 close at today?",
    "Which of my holdings are mutual funds?",
    "Show the latest prices of my stocks",
)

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
    val listState = rememberLazyListState()

    val shown = GlossaryLoader.search(terms, query)

    fun ask(raw: String) {
        val asked = raw.trim()
        if (loading || asked.isBlank()) return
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
    }

    LaunchedEffect(lines.size, loading) {
        if (lines.isNotEmpty()) {
            listState.animateScrollToItem(lines.lastIndex.coerceAtLeast(0))
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ScreenHeader(title = "Learn", subtitle = "Glossary and your data") {
            TonalAction("New chat") {
                lines = emptyList()
                question = ""
                error = null
            }
        }
        ChipRow(listOf("Glossary", "Ask about my data"), mode) { mode = it }
        if (mode == "Glossary") {
            SearchPill(query, { query = it }, "Search a term")
            Text("Try a question", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                glossaryPrompts.forEach { prompt ->
                    SuggestionChip(prompt) { query = prompt }
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 88.dp)) {
                item {
                    ChatBubble(
                        mine = false,
                        text = if (query.isBlank()) {
                            "Ask about a market term, or pick one below. I'll explain it in plain language."
                        } else {
                            "Here is what the glossary says about “$query”."
                        },
                        meta = "Wealth Orbit",
                    )
                }
                items(shown, key = { it.term }) { term ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ChatBubble(mine = true, text = "What is ${term.term}?")
                        ChatBubble(mine = false, text = term.definition, meta = "Glossary · educational definition")
                    }
                }
            }
        } else {
            Text(
                "Questions can use the portfolio and market data stored on this phone. Answers are educational only.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(Modifier.weight(1f), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lines.isEmpty()) {
                    item {
                        ChatBubble(
                            mine = false,
                            text = "I can explain a term or look through the market data and portfolio stored on this phone.",
                            meta = "Wealth Orbit",
                        )
                    }
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                            Text("Suggested questions", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            dataPrompts.forEach { prompt ->
                                SuggestionChip(prompt) { ask(prompt) }
                            }
                        }
                    }
                }
                items(lines) { line ->
                    ChatBubble(mine = line.mine, text = line.text, meta = line.meta)
                }
                if (loading) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SkeletonBlock(Modifier.fillMaxWidth(0.72f).padding(vertical = 2.dp).size(width = 220.dp, height = 14.dp), OrbitShapes.medium)
                            SkeletonBlock(Modifier.size(width = 160.dp, height = 14.dp), OrbitShapes.medium)
                        }
                    }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Composer(
                value = question,
                onValueChange = { question = it },
                enabled = !loading,
                onSend = { ask(question) },
            )
        }
    }
}

@Composable
private fun SuggestionChip(label: String, onClick: () -> Unit) {
    Text(
        label,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(OrbitShapes.pill)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .pressScale(onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}

@Composable
private fun ChatBubble(mine: Boolean, text: String, meta: String? = null) {
    val shape = if (mine) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            Modifier
                .widthIn(max = 300.dp)
                .clip(shape)
                .background(if (mine) MaterialTheme.colorScheme.primary else LocalOrbitColors.current.groupedSurface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text,
                color = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
            )
            meta?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (mine) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Composer(value: String, onValueChange: (String) -> Unit, enabled: Boolean, onSend: () -> Unit) {
    val canSend = enabled && value.isNotBlank()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(OrbitShapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    "Ask about a term or your stored data",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                minLines = 1,
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        IconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier
                .size(40.dp)
                .clip(OrbitShapes.pill)
                .background(if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.Send,
                contentDescription = "Ask",
                tint = if (canSend) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
