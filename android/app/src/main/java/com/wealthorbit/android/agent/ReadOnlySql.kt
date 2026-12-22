package com.wealthorbit.android.agent

/**
 * Accepts only a single read-only SELECT/WITH statement generated for the agent.
 * Execution also runs inside a read-only transaction with a statement timeout.
 */
object ReadOnlySql {
    private val forbidden = Regex(
        """\b(insert|update|delete|merge|drop|alter|create|truncate|grant|revoke|copy|call|do|execute|vacuum|analyze|refresh|lock|listen|notify|prepare|deallocate|set|reset|discard|reindex|cluster|comment|security|into|pg_sleep|pg_read_file|pg_read_binary_file|pg_ls_dir|lo_import|lo_export|dblink|portfolio_vault)\b""",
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

        val checked = stripLiteralsAndComments(sql)
        require(
            checked.trimStart().startsWith("select", ignoreCase = true) ||
                checked.trimStart().startsWith("with", ignoreCase = true),
        ) { "Only SELECT queries are allowed" }
        val bad = forbidden.find(checked)
        require(bad == null) { "Query is not read-only: ${bad?.value}" }
        return sql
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
                    i += 2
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
