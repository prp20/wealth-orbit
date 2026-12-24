package com.wealthorbit.android.market

import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.db.PostgresPooler
import java.sql.Connection

/**
 * Read-only recent history for small trend lines.
 * Existing quote loading stays in [MarketCatalog].
 */
class SparklineCatalog {
    fun stocks(config: AppConfig, symbols: List<String>, points: Int = 24): Map<String, List<Float>> =
        load(
            config,
            symbols.map { it.uppercase() }.distinct(),
            points,
            """
            WITH ranked AS (
              SELECT s.trading_symbol::text AS id, p.trading_date AS d, p.close AS v,
                     ROW_NUMBER() OVER (PARTITION BY s.trading_symbol ORDER BY p.trading_date DESC) AS rn
              FROM market_data.stock_daily_prices p
              JOIN market_data.stock_reference s ON s.stock_id = p.stock_id
              WHERE s.trading_symbol::text = ANY(?)
                AND p.close IS NOT NULL
            )
            SELECT id, v FROM ranked WHERE rn <= ? ORDER BY id, d
            """.trimIndent(),
        )

    fun indexes(config: AppConfig, codes: List<String>, points: Int = 24): Map<String, List<Float>> =
        load(
            config,
            codes.distinct(),
            points,
            """
            WITH ranked AS (
              SELECT i.index_code::text AS id, h.history_date AS d, h.close AS v,
                     ROW_NUMBER() OVER (PARTITION BY i.index_code ORDER BY h.history_date DESC) AS rn
              FROM market_data.index_daily_history h
              JOIN market_data.index_reference i ON i.index_id = h.index_id
              WHERE i.index_code::text = ANY(?)
                AND h.close IS NOT NULL
            )
            SELECT id, v FROM ranked WHERE rn <= ? ORDER BY id, d
            """.trimIndent(),
        )

    fun funds(config: AppConfig, codes: List<String>, points: Int = 24): Map<String, List<Float>> {
        val url = config.mfPoolerUrl.trim()
        if (url.isBlank()) throw IllegalStateException("Fund catalog is not available on this connection")
        return loadOn(
            url,
            codes.distinct(),
            points,
            """
            WITH ranked AS (
              SELECT f.scheme_code::text AS id, n.nav_date AS d, n.nav AS v,
                     ROW_NUMBER() OVER (PARTITION BY f.scheme_code ORDER BY n.nav_date DESC) AS rn
              FROM market_data.mutual_fund_nav_history n
              JOIN market_data.mutual_fund_reference f ON f.scheme_id = n.scheme_id
              WHERE f.scheme_code::text = ANY(?)
                AND n.nav IS NOT NULL
            )
            SELECT id, v FROM ranked WHERE rn <= ? ORDER BY id, d
            """.trimIndent(),
        )
    }

    private fun load(config: AppConfig, ids: List<String>, points: Int, sql: String): Map<String, List<Float>> =
        loadOn(config.poolerUrl, ids, points, sql)

    private fun loadOn(url: String, ids: List<String>, points: Int, sql: String): Map<String, List<Float>> {
        if (ids.isEmpty()) return emptyMap()
        PostgresPooler.open(url).use { conn ->
            conn.isReadOnly = true
            return query(conn, ids, points, sql)
        }
    }

    private fun query(conn: Connection, ids: List<String>, points: Int, sql: String): Map<String, List<Float>> {
        val out = linkedMapOf<String, MutableList<Float>>()
        conn.prepareStatement(sql).use { stmt ->
            stmt.setArray(1, conn.createArrayOf("text", ids.toTypedArray()))
            stmt.setInt(2, points.coerceIn(2, 60))
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val id = rs.getString(1) ?: continue
                    val value = rs.getBigDecimal(2) ?: continue
                    out.getOrPut(id) { mutableListOf() }.add(value.toFloat())
                }
            }
        }
        return out.filterValues { it.size >= 2 }
    }
}
