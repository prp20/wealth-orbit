package com.wealthorbit.android.learn

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GlossaryTerm(
    val term: String,
    val aliases: List<String> = emptyList(),
    val definition: String,
)

@Serializable
private data class GlossaryFile(
    val terms: List<GlossaryTerm> = emptyList(),
)

object GlossaryLoader {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(context: Context): List<GlossaryTerm> = runCatching {
        val raw = context.assets.open("glossary_seed.json").bufferedReader().use { it.readText() }
        json.decodeFromString<GlossaryFile>(raw).terms
    }.getOrDefault(emptyList())

    fun search(terms: List<GlossaryTerm>, query: String): List<GlossaryTerm> {
        val q = query.trim()
        if (q.isBlank()) return terms
        return terms.filter { term ->
            term.term.contains(q, ignoreCase = true) ||
                term.aliases.any { it.contains(q, ignoreCase = true) } ||
                term.definition.contains(q, ignoreCase = true)
        }
    }
}
