package com.wealthorbit.android.agent

import android.util.Log
import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.vault.DecryptedPortfolio
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate

/**
 * Answers questions from data stored in the database.
 *
 * The model writes read-only SQL against the tables the Android role can read.
 * The app runs that SQL and asks the model to answer from the returned rows,
 * together with the decrypted portfolio.
 */
class DatabaseAgent(
    private val groq: GroqClient = GroqClient(),
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun answer(
        config: AppConfig,
        question: String,
        skill: String,
        portfolio: DecryptedPortfolio?,
        history: List<ChatMessage> = emptyList(),
    ): String {
        val schema = loadSchema(config)
        val portfolioText = portfolioText(portfolio)
        val queries = planQueries(config.groqApiKey, question, schema, history)
        val executed = executeWithRepair(config, question, schema, history, queries)
        val results = limitResults(executed)

        val context = buildString {
            appendLine(skill)
            appendLine()
            appendLine("Today's date: ${LocalDate.now()}")
            appendLine("Answer from the stored data below. If the stored data does not contain the answer, say what is missing.")
            appendLine("When the latest stored date differs from today, give the latest stored value and state its date.")
            appendLine("Do not tell the user to look up a value elsewhere when that value is present below.")
            appendLine("Do not give personalized investment advice.")
            appendLine()
            appendLine("Decrypted portfolio:")
            appendLine(portfolioText)
            appendLine()
            if (results.isEmpty()) {
                appendLine("No database query was run for this question.")
            } else {
                appendLine("Database query results:")
                results.forEachIndexed { index, result ->
                    appendLine("Query ${index + 1}:")
                    appendLine(result.sql)
                    appendLine(result.output)
                    appendLine()
                }
            }
        }

        val messages = buildList {
            add(ChatMessage("system", context))
            addAll(history.takeLast(6))
            add(ChatMessage("user", question.trim()))
        }
        return groq.chat(config.groqApiKey, messages)
    }

    private fun planQueries(
        apiKey: String,
        question: String,
        schema: String,
        history: List<ChatMessage>,
    ): List<String> {
        var feedback = ""
        repeat(2) {
            val prompt = buildString {
                appendLine("You translate a user's question into PostgreSQL SELECT queries over the Wealth Orbit database.")
                appendLine("Return only JSON in this form: {\"queries\": [\"SELECT ...\"]}")
                appendLine("Use at most 3 queries. Use {\"queries\": []} when the question does not need stored market data, for example a glossary definition or a question answered only by the portfolio.")
                appendLine("Rules:")
                appendLine("- Only SELECT or WITH ... SELECT. No writes.")
                appendLine("- Use only tables and columns listed in the schema. Qualify tables with the market_data schema.")
                appendLine("- Join reference tables to get symbols and names.")
                appendLine("- Index codes include NIFTY50 for Nifty 50. Match names case-insensitively, for example index_code ILIKE '%nifty50%'.")
                appendLine("- For 'today' or 'latest', use the most recent stored date and include that date in the result.")
                appendLine("- For price changes, include the previous stored session so the change can be calculated.")
                appendLine("- Limit result rows to 200 or fewer, and select only the columns needed.")
                appendLine("- Fundamental values join fundamental_metric_reference on metric_id. Use metric_code to identify a metric.")
                appendLine("- Do not query public.portfolio_vault. Portfolio holdings are supplied separately after decryption.")
                appendLine()
                appendLine("Today's date: ${LocalDate.now()}")
                appendLine()
                appendLine("Schema:")
                appendLine(schema)
                if (history.isNotEmpty()) {
                    appendLine()
                    appendLine("Recent conversation:")
                    history.takeLast(6).forEach { appendLine("${it.role}: ${it.content.take(500)}") }
                }
                if (feedback.isNotBlank()) {
                    appendLine()
                    appendLine("The previous query failed. Correct it.")
                    appendLine(feedback)
                }
            }
            val raw = groq.chat(
                apiKey,
                listOf(
                    ChatMessage("system", prompt),
                    ChatMessage("user", question.trim()),
                ),
            )
            val planned = parseQueries(raw)
            if (planned == null) {
                feedback = "The response was not JSON. Return only {\"queries\": [\"SELECT ...\"]}."
                return@repeat
            }
            val invalid = planned.firstOrNull { sql ->
                runCatching { ReadOnlySql.validate(sql) }.isFailure
            }
            if (invalid != null) {
                feedback = "Rejected query: $invalid\nReason: ${runCatching { ReadOnlySql.validate(invalid) }.exceptionOrNull()?.message}"
                return@repeat
            }
            return planned.map { ReadOnlySql.validate(it) }
        }
        throw IllegalStateException("Could not build a read-only database query for this question")
    }

    internal fun parseQueries(raw: String): List<String>? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val obj = runCatching { json.parseToJsonElement(raw.substring(start, end + 1)) as? JsonObject }
            .getOrNull() ?: return null
        val array = obj["queries"] as? JsonArray
        if (array != null) {
            return array.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }.take(3)
        }
        val single = obj["sql"]?.jsonPrimitive?.contentOrNull?.trim()
        return if (single.isNullOrEmpty()) null else listOf(single)
    }

    private fun executeWithRepair(
        config: AppConfig,
        question: String,
        schema: String,
        history: List<ChatMessage>,
        queries: List<String>,
    ): List<QueryResult> {
        val results = queries.map { sql -> execute(config, sql) }
        val failed = results.filter { it.output.startsWith("Query failed:") }
        if (failed.isEmpty()) return results

        val repair = groq.chat(
            config.groqApiKey,
            listOf(
                ChatMessage(
                    "system",
                    buildString {
                        appendLine("Correct failed PostgreSQL queries for the Wealth Orbit database.")
                        appendLine("Return only JSON in this form: {\"queries\": [\"SELECT ...\"]}")
                        appendLine("Only SELECT or WITH ... SELECT. Use only tables and columns in the schema.")
                        appendLine("Qualify tables with the market_data schema. Do not query public.portfolio_vault.")
                        appendLine("Index codes include NIFTY50 for Nifty 50.")
                        appendLine()
                        appendLine("Schema:")
                        appendLine(schema)
                        appendLine()
                        failed.forEach {
                            appendLine("Failed SQL:")
                            appendLine(it.sql)
                            appendLine(it.output.take(800))
                        }
                    },
                ),
                ChatMessage("user", question.trim()),
            ),
        )
        val corrected = parseQueries(repair).orEmpty()
            .filter { runCatching { ReadOnlySql.validate(it) }.isSuccess }
            .map { ReadOnlySql.validate(it) }
        if (corrected.isEmpty()) return results
        val kept = results.filterNot { it.output.startsWith("Query failed:") }
        return kept + corrected.map { execute(config, it) }
    }

    private fun limitResults(results: List<QueryResult>): List<QueryResult> {
        if (results.isEmpty()) return results
        val budget = MAX_RESULT_CHARS / results.size
        return results.map { result ->
            if (result.output.length <= budget) result
            else result.copy(output = result.output.take(budget) + "\n(result truncated)")
        }
    }

    private fun loadSchema(config: AppConfig): String {
        val stock = loadSchemaFrom(config.poolerUrl)
        val mfUrl = config.mfPoolerUrl.trim()
        if (mfUrl.isBlank()) return stock
        val funds = runCatching { loadSchemaFrom(mfUrl) }.getOrDefault("")
        return listOf(stock, funds).filter { it.isNotBlank() }.joinToString("\n")
    }

    private fun loadSchemaFrom(url: String): String {
        PostgresPooler.open(url).use { conn ->
            PostgresPooler.restrictAgent(conn)
            conn.prepareStatement(
                """
                SELECT c.table_schema, c.table_name, c.column_name, c.data_type
                FROM information_schema.columns c
                JOIN information_schema.tables t
                  ON t.table_schema = c.table_schema AND t.table_name = c.table_name
                WHERE c.table_schema = 'market_data'
                  AND t.table_type = 'BASE TABLE'
                  AND has_table_privilege(current_user, quote_ident(c.table_schema) || '.' || quote_ident(c.table_name), 'SELECT')
                ORDER BY c.table_schema, c.table_name, c.ordinal_position
                """.trimIndent(),
            ).use { stmt ->
                stmt.executeQuery().use { rs ->
                    val tables = linkedMapOf<String, MutableList<String>>()
                    while (rs.next()) {
                        val name = "${rs.getString("table_schema")}.${rs.getString("table_name")}"
                        tables.getOrPut(name) { mutableListOf() }
                            .add("${rs.getString("column_name")} ${rs.getString("data_type")}")
                    }
                    return tables.entries.joinToString("\n") { (table, cols) ->
                        "$table(${cols.joinToString(", ")})"
                    }
                }
            }
        }
    }

    private fun urlForSql(config: AppConfig, sql: String): String {
        val lower = sql.lowercase()
        val fundQuery = lower.contains("mutual_fund") || lower.contains("amc_reference")
        if (fundQuery) {
            val mfUrl = config.mfPoolerUrl.trim()
            if (mfUrl.isBlank()) throw IllegalStateException("Fund catalog is not available on this connection")
            return mfUrl
        }
        return config.poolerUrl
    }

    private data class QueryResult(val sql: String, val output: String)

    private fun execute(config: AppConfig, sql: String): QueryResult {
        val safe = ReadOnlySql.validate(sql)
        return try {
            PostgresPooler.open(urlForSql(config, safe)).use { conn ->
                PostgresPooler.restrictAgent(conn)
                conn.autoCommit = false
                conn.isReadOnly = true
                try {
                    conn.createStatement().use { it.execute("SET TRANSACTION READ ONLY") }
                    conn.createStatement().use { it.execute("SET LOCAL statement_timeout = '20s'") }
                    val wrapped = "SELECT * FROM ($safe) AS agent_query LIMIT ${MAX_ROWS + 1}"
                    conn.createStatement().use { stmt ->
                        stmt.executeQuery(wrapped).use { rs ->
                            val meta = rs.metaData
                            val columns = (1..meta.columnCount).map { meta.getColumnLabel(it) }
                            val lines = mutableListOf<String>()
                            lines += columns.joinToString(" | ")
                            var rows = 0
                            var truncated = false
                            while (rs.next()) {
                                if (rows == MAX_ROWS) {
                                    truncated = true
                                    break
                                }
                                lines += columns.indices.joinToString(" | ") { idx ->
                                    rs.getString(idx + 1)?.replace('\n', ' ') ?: "NULL"
                                }
                                rows++
                            }
                            if (rows == 0) lines += "(no rows)"
                            if (truncated) lines += "(showing first $MAX_ROWS rows)"
                            var text = lines.joinToString("\n")
                            if (text.length > MAX_RESULT_CHARS) {
                                text = text.take(MAX_RESULT_CHARS) + "\n(result truncated)"
                            }
                            QueryResult(safe, text)
                        }
                    }
                } finally {
                    conn.rollback()
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "agent query failed: ${e.message}")
            QueryResult(safe, "Query failed: ${PostgresPooler.formatThrowable(e)}")
        }
    }

    private fun portfolioText(portfolio: DecryptedPortfolio?): String {
        if (portfolio == null) return "(no vault holdings loaded)"
        val holdings = if (portfolio.holdings.isEmpty()) {
            "(no holdings)"
        } else {
            portfolio.holdings.joinToString("\n") {
                val symbol = if (it.externalId.isBlank()) "" else ", symbol ${it.externalId}"
                val type = if (it.assetType.isBlank()) "" else ", type ${it.assetType}"
                "- ${it.assetName}: qty ${it.quantity}, invested ${it.investedAmount}$symbol$type"
            }
        }
        val transactions = if (portfolio.transactions.isEmpty()) {
            "(no transactions)"
        } else {
            portfolio.transactions.takeLast(40).joinToString("\n") {
                "- ${it.date}: ${it.type} ${it.assetName}, qty ${it.quantity}, amount ${it.amount}, price ${it.price}"
            }
        }
        val text = "Holdings:\n$holdings\n\nTransactions:\n$transactions"
        return if (text.length <= 4_000) text else text.take(4_000) + "\n(portfolio truncated)"
    }

    private companion object {
        const val TAG = "WealthOrbit.Agent"
        const val MAX_ROWS = 80
        // Groq on-demand tier rejects requests above 8,000 tokens per minute.
        const val MAX_RESULT_CHARS = 6_000
    }
}
