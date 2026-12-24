package com.wealthorbit.android.agent

/**
 * Accepts only a single read-only SELECT/WITH statement against market_data.
 * Execution also runs inside a read-only transaction with a statement timeout.
 */
object ReadOnlySql {
    private val forbidden = Regex(
        """\b(insert|update|delete|merge|drop|alter|create|truncate|grant|revoke|copy|call|do|execute|vacuum|analyze|refresh|lock|listen|notify|prepare|deallocate|set|reset|discard|reindex|cluster|comment|security|into|pg_sleep|pg_read_file|pg_read_binary_file|pg_ls_dir|lo_import|lo_export|dblink|portfolio_vault|query_to_xml|table_to_xml|cursor_to_xml|database_to_xml|schema_to_xml|xpath|pg_read_file)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val hiddenDanger = Regex(
        """\b(portfolio_vault|query_to_xml|table_to_xml|cursor_to_xml|database_to_xml|schema_to_xml|dblink|pg_read_file|pg_read_binary_file)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val fromJoin = Regex(
        """\b(?:from|join)\s+(?:only\s+)?("?[a-zA-Z_][\w$]*"?(?:\."?[a-zA-Z_][\w$]*"?)?)""",
        RegexOption.IGNORE_CASE,
    )
    private val cteName = Regex(
        """(?:\bwith|,)\s+("?[a-zA-Z_][\w$]*"?)\s+as\s*\(""",
        RegexOption.IGNORE_CASE,
    )

    fun validate(raw: String): String {
        var sql = raw.trim()
        if (sql.startsWith("```")) {
            sql = sql.removePrefix("```sql").removePrefix("```SQL").removePrefix("```")
            sql = sql.substringBeforeLast("```").trim()
        }
        sql = sql.trim().removeSuffix(";").trim()
        require(sql.isNotBlank()) { "Empty SQL" }
        require(!sql.contains(';')) { "Only one SQL statement is allowed" }

        val executable = stripComments(sql)
        val checked = stripLiteralsAndComments(sql)
        require(
            checked.trimStart().startsWith("select", ignoreCase = true) ||
                checked.trimStart().startsWith("with", ignoreCase = true),
        ) { "Only SELECT queries are allowed" }
        val bad = forbidden.find(checked)
        require(bad == null) { "Query is not read-only: ${bad?.value}" }
        val hidden = hiddenDanger.find(executable)
        require(hidden == null) { "Query is not read-only: ${hidden?.value}" }
        requireAllowedRelations(checked)
        return executable.trim()
    }

    private fun requireAllowedRelations(checked: String) {
        val ctes = cteName.findAll(checked).map { unquote(it.groupValues[1]).lowercase() }.toSet()
        fromJoin.findAll(checked).forEach { match ->
            val ident = unquote(match.groupValues[1])
            if (ident.startsWith("(")) return@forEach
            val lower = ident.lowercase()
            if (lower in ctes) return@forEach
            require(lower.startsWith("market_data.")) { "Only market_data tables are allowed" }
        }
    }

    private fun unquote(value: String): String = value.replace("\"", "")

    internal fun stripComments(sql: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < sql.length) {
            val c = sql[i]
            val next = if (i + 1 < sql.length) sql[i + 1] else '\u0000'
            when {
                c == '\'' -> {
                    out.append(c)
                    i++
                    while (i < sql.length) {
                        out.append(sql[i])
                        if (sql[i] == '\'' && i + 1 < sql.length && sql[i + 1] == '\'') {
                            out.append(sql[i + 1])
                            i += 2
                            continue
                        }
                        if (sql[i] == '\'') {
                            i++
                            break
                        }
                        i++
                    }
                }
                c == '-' && next == '-' -> {
                    while (i < sql.length && sql[i] != '\n') i++
                    out.append(' ')
                }
                c == '/' && next == '*' -> {
                    i += 2
                    while (i + 1 < sql.length && !(sql[i] == '*' && sql[i + 1] == '/')) i++
                    i = (i + 2).coerceAtMost(sql.length)
                    out.append(' ')
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }

    internal fun stripLiteralsAndComments(sql: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < sql.length) {
            val c = sql[i]
            val next = if (i + 1 < sql.length) sql[i + 1] else '\u0000'
            when {
                c == '\'' -> {
                    out.append("''")
                    i++
                    while (i < sql.length) {
                        if (sql[i] == '\'' && i + 1 < sql.length && sql[i + 1] == '\'') {
                            i += 2
                            continue
                        }
                        if (sql[i] == '\'') {
                            i++
                            break
                        }
                        i++
                    }
                }
                c == '-' && next == '-' -> {
                    while (i < sql.length && sql[i] != '\n') i++
                    out.append(' ')
                }
                c == '/' && next == '*' -> {
                    i += 2
                    while (i + 1 < sql.length && !(sql[i] == '*' && sql[i + 1] == '/')) i++
                    i = (i + 2).coerceAtMost(sql.length)
                    out.append(' ')
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }
}
