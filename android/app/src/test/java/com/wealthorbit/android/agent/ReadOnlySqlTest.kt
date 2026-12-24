package com.wealthorbit.android.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadOnlySqlTest {
    @Test
    fun acceptsSelectAndRemovesTrailingSemicolon() {
        val sql = ReadOnlySql.validate(
            "SELECT i.index_code, h.close FROM market_data.index_reference i JOIN market_data.index_daily_history h ON h.index_id = i.index_id;",
        )
        assertTrue(sql.startsWith("SELECT"))
        assertTrue(!sql.endsWith(";"))
    }

    @Test
    fun acceptsCommonTableExpression() {
        val sql = ReadOnlySql.validate(
            "WITH latest AS (SELECT index_id, MAX(history_date) AS d FROM market_data.index_daily_history GROUP BY index_id) SELECT * FROM latest",
        )
        assertTrue(sql.startsWith("WITH"))
    }

    @Test
    fun allowsForbiddenWordsInsideStringLiterals() {
        val sql = ReadOnlySql.validate(
            "SELECT company_name FROM market_data.stock_reference WHERE company_name ILIKE '%update%'",
        )
        assertTrue(sql.contains("'%update%'"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDelete() {
        ReadOnlySql.validate("DELETE FROM market_data.stock_reference")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDataModifyingCte() {
        ReadOnlySql.validate(
            "WITH gone AS (DELETE FROM market_data.stock_daily_prices RETURNING *) SELECT * FROM gone",
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMultipleStatements() {
        ReadOnlySql.validate("SELECT 1; DROP TABLE market_data.stock_reference")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSelectInto() {
        ReadOnlySql.validate("SELECT * INTO copied FROM market_data.stock_reference")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVaultCiphertext() {
        ReadOnlySql.validate("SELECT ciphertext FROM public.portfolio_vault")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsVaultReadHiddenInQueryToXml() {
        ReadOnlySql.validate("SELECT query_to_xml('SELECT ciphertext FROM public.portfolio_vault', true, false, '')")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonMarketTables() {
        ReadOnlySql.validate("SELECT * FROM public.users")
    }

    @Test
    fun stripsTrailingLineCommentBeforeExecution() {
        val sql = ReadOnlySql.validate("SELECT close FROM market_data.stock_daily_prices -- latest")
        assertTrue(!sql.contains("--"))
    }

    @Test
    fun parsesQueryList() {
        val agent = DatabaseAgent()
        val queries = agent.parseQueries(
            """```json
            {"queries": ["SELECT 1", "SELECT 2"]}
            ```""",
        )
        assertEquals(listOf("SELECT 1", "SELECT 2"), queries)
    }

    @Test
    fun parsesEmptyQueryList() {
        assertEquals(emptyList<String>(), DatabaseAgent().parseQueries("""{"queries": []}"""))
        assertEquals(null, DatabaseAgent().parseQueries("I cannot write a query"))
    }
}
