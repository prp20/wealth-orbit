package com.wealthorbit.android.market

import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.db.PostgresPooler
import java.math.BigDecimal

data class IndexQuote(
    val code: String,
    val name: String,
    val close: BigDecimal?,
    val asOf: String?,
)

data class StockQuote(
    val symbol: String,
    val name: String = symbol,
    val close: BigDecimal?,
    val asOf: String?,
)

data class StockSearchHit(
    val symbol: String,
    val name: String,
)

data class StockDetail(
    val symbol: String,
    val name: String,
    val exchange: String?,
    val sector: String?,
    val industry: String?,
    val marketCapClass: String?,
    val isin: String?,
    val close: BigDecimal?,
    val asOf: String?,
    val volume: Long?,
    val high52w: BigDecimal?,
    val low52w: BigDecimal?,
    val marketCap: BigDecimal?,
    val pe: BigDecimal?,
    val pb: BigDecimal?,
    val dividendYield: BigDecimal?,
    val roe: BigDecimal?,
    val roce: BigDecimal?,
    val bookValue: BigDecimal?,
    val metricsAsOf: String?,
    val summary: String?,
)

class MarketRepository {
    fun latestIndexes(config: AppConfig, limit: Int = 5): List<IndexQuote> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT i.index_code,
                       i.index_name,
                       h.close,
                       h.history_date::text AS as_of
                FROM market_data.index_reference i
                JOIN LATERAL (
                  SELECT close, history_date
                  FROM market_data.index_daily_history d
                  WHERE d.index_id = i.index_id
                  ORDER BY d.history_date DESC
                  LIMIT 1
                ) h ON TRUE
                WHERE i.is_active = TRUE
                ORDER BY i.index_code
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setInt(1, limit)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<IndexQuote>()
                    while (rs.next()) {
                        rows += IndexQuote(
                            code = rs.getString("index_code"),
                            name = rs.getString("index_name") ?: rs.getString("index_code"),
                            close = rs.getBigDecimal("close"),
                            asOf = rs.getString("as_of"),
                        )
                    }
                    return rows
                }
            }
        }
    }

    fun latestStockQuotes(config: AppConfig, symbols: List<String>): List<StockQuote> {
        if (symbols.isEmpty()) return emptyList()
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT s.trading_symbol,
                       COALESCE(s.company_name, s.trading_symbol) AS company_name,
                       p.close,
                       p.trading_date::text AS as_of
                FROM market_data.stock_reference s
                JOIN LATERAL (
                  SELECT close, trading_date
                  FROM market_data.stock_daily_prices d
                  WHERE d.stock_id = s.stock_id
                  ORDER BY d.trading_date DESC
                  LIMIT 1
                ) p ON TRUE
                WHERE s.is_active = TRUE
                  AND s.trading_symbol = ANY (?)
                ORDER BY s.trading_symbol
                """.trimIndent(),
            ).use { stmt ->
                val arr = conn.createArrayOf("text", symbols.toTypedArray())
                stmt.setArray(1, arr)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<StockQuote>()
                    while (rs.next()) {
                        rows += StockQuote(
                            symbol = rs.getString("trading_symbol"),
                            name = rs.getString("company_name") ?: rs.getString("trading_symbol"),
                            close = rs.getBigDecimal("close"),
                            asOf = rs.getString("as_of"),
                        )
                    }
                    return rows
                }
            }
        }
    }

    fun searchStocks(config: AppConfig, query: String, limit: Int = 20): List<StockSearchHit> {
        val q = query.trim()
        if (q.length < 1) return emptyList()
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT trading_symbol,
                       COALESCE(company_name, trading_symbol) AS company_name
                FROM market_data.stock_reference
                WHERE is_active = TRUE
                  AND (
                    trading_symbol ILIKE ? ESCAPE '\'
                    OR company_name ILIKE ? ESCAPE '\'
                  )
                ORDER BY
                  CASE WHEN trading_symbol ILIKE ? THEN 0 ELSE 1 END,
                  trading_symbol
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                val like = "%" + escapeLike(q) + "%"
                val prefix = escapeLike(q) + "%"
                stmt.setString(1, like)
                stmt.setString(2, like)
                stmt.setString(3, prefix)
                stmt.setInt(4, limit)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<StockSearchHit>()
                    while (rs.next()) {
                        rows += StockSearchHit(
                            symbol = rs.getString("trading_symbol"),
                            name = rs.getString("company_name") ?: rs.getString("trading_symbol"),
                        )
                    }
                    return rows
                }
            }
        }
    }

    fun quoteForSymbol(config: AppConfig, symbol: String): StockQuote? {
        return latestStockQuotes(config, listOf(symbol.uppercase())).firstOrNull()
    }

    fun stockDetail(config: AppConfig, symbol: String): StockDetail? {
        val sym = symbol.trim().uppercase()
        if (sym.isEmpty()) return null
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                WITH base AS (
                  SELECT s.stock_id, s.trading_symbol, s.company_name, s.exchange,
                         s.isin, s.market_cap_class, s.business_summary,
                         sr.sector_name, ir.industry_name
                  FROM market_data.stock_reference s
                  LEFT JOIN market_data.sector_reference sr ON sr.sector_id = s.sector_id
                  LEFT JOIN market_data.industry_reference ir ON ir.industry_id = s.industry_id
                  WHERE s.trading_symbol = ? AND s.is_active = TRUE
                ),
                latest_price AS (
                  SELECT p.trading_date, p.close, p.volume
                  FROM market_data.stock_daily_prices p
                  JOIN base b ON b.stock_id = p.stock_id
                  ORDER BY p.trading_date DESC
                  LIMIT 1
                ),
                price_range AS (
                  SELECT MAX(p.high) AS high_52w, MIN(p.low) AS low_52w
                  FROM market_data.stock_daily_prices p
                  JOIN base b ON b.stock_id = p.stock_id
                  JOIN latest_price lp ON TRUE
                  WHERE p.trading_date >= (lp.trading_date - INTERVAL '365 days')
                ),
                latest_metrics AS (
                  SELECT m.metric_date, m.market_cap, m.stock_pe, m.price_to_book,
                         m.dividend_yield, m.book_value, m.roe, m.roce
                  FROM market_data.stock_daily_metrics m
                  JOIN base b ON b.stock_id = m.stock_id
                  ORDER BY m.metric_date DESC
                  LIMIT 1
                )
                SELECT b.trading_symbol, b.company_name, b.exchange, b.isin, b.market_cap_class,
                       b.business_summary, b.sector_name, b.industry_name,
                       lp.trading_date::text AS price_date, lp.close, lp.volume,
                       pr.high_52w, pr.low_52w,
                       lm.metric_date::text AS metrics_date, lm.market_cap, lm.stock_pe,
                       lm.price_to_book, lm.dividend_yield, lm.book_value, lm.roe, lm.roce
                FROM base b
                LEFT JOIN latest_price lp ON TRUE
                LEFT JOIN price_range pr ON TRUE
                LEFT JOIN latest_metrics lm ON TRUE
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, sym)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    return StockDetail(
                        symbol = rs.getString("trading_symbol"),
                        name = rs.getString("company_name") ?: rs.getString("trading_symbol"),
                        exchange = rs.getString("exchange"),
                        sector = rs.getString("sector_name"),
                        industry = rs.getString("industry_name"),
                        marketCapClass = rs.getString("market_cap_class"),
                        isin = rs.getString("isin"),
                        close = rs.getBigDecimal("close"),
                        asOf = rs.getString("price_date"),
                        volume = rs.getObject("volume")?.let { (it as Number).toLong() },
                        high52w = rs.getBigDecimal("high_52w"),
                        low52w = rs.getBigDecimal("low_52w"),
                        marketCap = rs.getBigDecimal("market_cap"),
                        pe = rs.getBigDecimal("stock_pe"),
                        pb = rs.getBigDecimal("price_to_book"),
                        dividendYield = rs.getBigDecimal("dividend_yield"),
                        roe = rs.getBigDecimal("roe"),
                        roce = rs.getBigDecimal("roce"),
                        bookValue = rs.getBigDecimal("book_value"),
                        metricsAsOf = rs.getString("metrics_date"),
                        summary = rs.getString("business_summary"),
                    )
                }
            }
        }
    }

    private fun escapeLike(value: String): String =
        value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
