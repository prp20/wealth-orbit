package com.wealthorbit.android.market

import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.ui.dayChangePercent
import com.wealthorbit.android.ui.formatStatementAmount
import java.math.BigDecimal
import java.math.RoundingMode
import java.sql.Connection

data class StatementRow(
    val code: String,
    val label: String,
    val values: List<String>,
    val change: BigDecimal?,
)

data class StatementSection(
    val title: String,
    val periods: List<String>,
    val rows: List<StatementRow>,
)

data class FundamentalsView(
    val sections: List<StatementSection>,
    val debtToEquity: BigDecimal?,
)

data class HoldingSlice(
    val label: String,
    val percent: BigDecimal?,
)

data class ShareholdingView(
    val asOf: String?,
    val slices: List<HoldingSlice>,
    val shareholders: Long?,
)

data class IndicatorValue(
    val code: String,
    val period: Int,
    val component: String,
    val label: String,
    val value: BigDecimal?,
    val priceLike: Boolean,
)

data class TechnicalsView(
    val asOf: String?,
    val indicators: List<IndicatorValue>,
    val peers: List<PricedQuote>,
)

data class OverviewPack(
    val detail: StockDetail?,
    val previous: BigDecimal?,
    val history: List<HistoryPoint> = emptyList(),
)

/**
 * Loads stock-detail sections with one database connection per section.
 */
class StockDetailData {
    fun overview(config: AppConfig, symbol: String): OverviewPack {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            val detail = loadDetail(conn, symbol)
            val previous = conn.prepareStatement(
                """
                SELECT p.close
                FROM market_data.stock_daily_prices p
                JOIN market_data.stock_reference s ON s.stock_id = p.stock_id
                WHERE s.trading_symbol = ?
                ORDER BY p.trading_date DESC
                OFFSET 1 LIMIT 1
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.executeQuery().use { rs -> if (rs.next()) rs.getBigDecimal("close") else null }
            }
            return OverviewPack(detail, previous)
        }
    }

    fun overviewWithHistory(config: AppConfig, symbol: String, days: Int): OverviewPack {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            val detail = loadDetail(conn, symbol)
            val previous = conn.prepareStatement(
                """
                SELECT p.close
                FROM market_data.stock_daily_prices p
                JOIN market_data.stock_reference s ON s.stock_id = p.stock_id
                WHERE s.trading_symbol = ?
                ORDER BY p.trading_date DESC
                OFFSET 1 LIMIT 1
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.executeQuery().use { rs -> if (rs.next()) rs.getBigDecimal("close") else null }
            }
            return OverviewPack(detail, previous, loadHistory(conn, symbol, days))
        }
    }

    private fun loadHistory(conn: Connection, symbol: String, days: Int): List<HistoryPoint> {
            conn.prepareStatement(
                """
                SELECT p.trading_date::text AS d, p.close AS v
                FROM market_data.stock_daily_prices p
                JOIN market_data.stock_reference s ON s.stock_id = p.stock_id
                WHERE s.trading_symbol = ?
                  AND p.trading_date >= CURRENT_DATE - (? * INTERVAL '1 day')
                ORDER BY p.trading_date
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.setInt(2, days)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<HistoryPoint>()
                    while (rs.next()) {
                        val value = rs.getBigDecimal("v") ?: continue
                        rows += HistoryPoint(rs.getString("d"), value)
                    }
                    return downsample(rows, 80)
                }
            }
    }

    fun fundamentals(
        config: AppConfig,
        symbol: String,
        basis: String,
        annual: Boolean,
    ): Pair<FundamentalsView, ShareholdingView> {
        val table = if (annual) {
            "market_data.stock_annual_fundamental_values"
        } else {
            "market_data.stock_quarterly_fundamental_values"
        }
        PostgresPooler.open(config.poolerUrl).use { conn ->
            val byPeriod = linkedMapOf<String, MutableMap<String, BigDecimal?>>()
            val meta = linkedMapOf<String, Pair<String, String>>()
            conn.prepareStatement(
                """
                SELECT r.metric_code, r.metric_name, COALESCE(r.statement_type, '') AS statement_type,
                       v.period_end_date::text AS period_end, v.metric_value
                FROM $table v
                JOIN market_data.fundamental_metric_reference r ON r.metric_id = v.metric_id
                JOIN market_data.stock_reference s ON s.stock_id = v.stock_id
                WHERE s.trading_symbol = ?
                  AND v.reporting_basis = ?
                  AND v.period_end_date IN (
                    SELECT DISTINCT v2.period_end_date
                    FROM $table v2
                    JOIN market_data.stock_reference s2 ON s2.stock_id = v2.stock_id
                    WHERE s2.trading_symbol = ? AND v2.reporting_basis = ?
                    ORDER BY v2.period_end_date DESC
                    LIMIT 2
                  )
                ORDER BY v.period_end_date DESC
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.setString(2, basis)
                stmt.setString(3, symbol.uppercase())
                stmt.setString(4, basis)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        val code = rs.getString("metric_code")
                        val period = rs.getString("period_end")
                        byPeriod.getOrPut(period) { mutableMapOf() }[code] = rs.getBigDecimal("metric_value")
                        meta[code] = rs.getString("metric_name").orEmpty() to rs.getString("statement_type").orEmpty()
                    }
                }
            }
            val periodsDesc = byPeriod.keys.toList()
            val periodsAsc = periodsDesc.reversed()
            val sectionDefs = if (annual) {
                listOf("PL" to "Profit & loss", "BS" to "Balance sheet", "CF" to "Cash flow")
            } else {
                listOf("PL" to "Quarterly results")
            }
            val sections = sectionDefs.mapNotNull { (type, title) ->
                val codes = LINE_ORDER.filter { code ->
                    meta[code]?.second == type && periodsDesc.any { byPeriod[it]?.get(code) != null }
                } + meta.keys.filter { code ->
                    code !in LINE_ORDER && meta[code]?.second == type && periodsDesc.any { byPeriod[it]?.get(code) != null }
                }.sorted()
                if (codes.isEmpty()) return@mapNotNull null
                val rows = codes.map { code ->
                    val latest = periodsDesc.getOrNull(0)?.let { byPeriod[it]?.get(code) }
                    val prior = periodsDesc.getOrNull(1)?.let { byPeriod[it]?.get(code) }
                    val change = if (code in CHANGE_CODES) {
                        com.wealthorbit.android.ui.periodChangePercent(prior, latest)
                    } else {
                        null
                    }
                    StatementRow(
                        code = code,
                        label = LABELS[code] ?: meta[code]?.first?.ifBlank { code } ?: code,
                        values = periodsAsc.map { period -> formatStatementAmount(code, byPeriod[period]?.get(code)) },
                        change = change,
                    )
                }
                StatementSection(title, periodsAsc, rows)
            }

            val latestAnnual = loadLatestAnnual(conn, symbol, basis)
            val equity = listOfNotNull(latestAnnual["EQUITY_CAPITAL"], latestAnnual["RESERVES"])
                .fold(BigDecimal.ZERO) { acc, value -> acc + value }
            val borrowings = latestAnnual["BORROWINGS"] ?: latestAnnual["TOTAL_DEBT"]
            val debtToEquity = if (borrowings != null && equity.signum() > 0) {
                borrowings.divide(equity, 2, RoundingMode.HALF_UP)
            } else {
                null
            }

            val holding = loadShareholding(conn, symbol)
            return FundamentalsView(sections, debtToEquity) to holding
        }
    }

    fun technicals(config: AppConfig, symbol: String): TechnicalsView {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            val indicators = mutableListOf<IndicatorValue>()
            var asOf: String? = null
            conn.prepareStatement(
                """
                SELECT t.indicator_code, t.indicator_period, COALESCE(t.component, 'VALUE') AS component,
                       t.indicator_value, t.trading_date::text AS as_of
                FROM market_data.stock_technical_indicators t
                JOIN market_data.stock_reference s ON s.stock_id = t.stock_id
                WHERE s.trading_symbol = ?
                  AND t.trading_date = (
                    SELECT MAX(t2.trading_date)
                    FROM market_data.stock_technical_indicators t2
                    WHERE t2.stock_id = s.stock_id
                  )
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        val code = rs.getString("indicator_code").uppercase()
                        val period = rs.getInt("indicator_period")
                        val component = rs.getString("component").uppercase()
                        asOf = rs.getString("as_of")
                        indicators += IndicatorValue(
                            code = code,
                            period = period,
                            component = component,
                            label = indicatorLabel(code, period, component),
                            value = rs.getBigDecimal("indicator_value"),
                            priceLike = code in setOf("SMA", "EMA", "BB", "ATR"),
                        )
                    }
                }
            }
            return TechnicalsView(asOf, indicators, loadPeers(conn, symbol))
        }
    }

    private fun loadLatestAnnual(conn: Connection, symbol: String, basis: String): Map<String, BigDecimal?> {
        val values = mutableMapOf<String, BigDecimal?>()
        conn.prepareStatement(
            """
            SELECT r.metric_code, v.metric_value
            FROM market_data.stock_annual_fundamental_values v
            JOIN market_data.fundamental_metric_reference r ON r.metric_id = v.metric_id
            JOIN market_data.stock_reference s ON s.stock_id = v.stock_id
            WHERE s.trading_symbol = ?
              AND v.reporting_basis = ?
              AND r.metric_code IN ('BORROWINGS', 'TOTAL_DEBT', 'EQUITY_CAPITAL', 'RESERVES')
              AND v.period_end_date = (
                SELECT MAX(v2.period_end_date)
                FROM market_data.stock_annual_fundamental_values v2
                WHERE v2.stock_id = s.stock_id AND v2.reporting_basis = ?
              )
            """.trimIndent(),
        ).use { stmt ->
            stmt.setString(1, symbol.uppercase())
            stmt.setString(2, basis)
            stmt.setString(3, basis)
            stmt.executeQuery().use { rs ->
                while (rs.next()) values[rs.getString("metric_code")] = rs.getBigDecimal("metric_value")
            }
        }
        return values
    }

    private fun loadShareholding(conn: Connection, symbol: String): ShareholdingView {
        conn.prepareStatement(
            """
            SELECT h.promoter_pct, h.fii_pct, h.dii_pct, h.government_pct, h.public_pct,
                   h.shareholder_count, h.period_end_date::text AS as_of
            FROM market_data.stock_shareholding_history h
            JOIN market_data.stock_reference s ON s.stock_id = h.stock_id
            WHERE s.trading_symbol = ?
            ORDER BY h.period_end_date DESC
            LIMIT 1
            """.trimIndent(),
        ).use { stmt ->
            stmt.setString(1, symbol.uppercase())
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return ShareholdingView(null, emptyList(), null)
                val slices = listOf(
                    HoldingSlice("Promoters", rs.getBigDecimal("promoter_pct")),
                    HoldingSlice("FII", rs.getBigDecimal("fii_pct")),
                    HoldingSlice("DII", rs.getBigDecimal("dii_pct")),
                    HoldingSlice("Government", rs.getBigDecimal("government_pct")),
                    HoldingSlice("Public", rs.getBigDecimal("public_pct")),
                ).filter { it.percent != null && (it.label != "Government" || it.percent.signum() > 0) }
                val count = rs.getObject("shareholder_count")?.let { (it as Number).toLong() }
                return ShareholdingView(rs.getString("as_of"), slices, count)
            }
        }
    }

    private fun loadPeers(conn: Connection, symbol: String): List<PricedQuote> {
        conn.prepareStatement(
            """
            SELECT p.trading_symbol,
                   COALESCE(p.company_name, p.trading_symbol) AS company_name,
                   COALESCE(ind.industry_name, '') AS industry_name,
                   lp.close, lp.trading_date::text AS as_of, pp.close AS prev_close
            FROM market_data.stock_reference s
            JOIN market_data.stock_reference p
              ON p.stock_id <> s.stock_id
             AND p.is_active = TRUE
             AND (
               (s.industry_id IS NOT NULL AND p.industry_id = s.industry_id)
               OR (s.sector_id IS NOT NULL AND p.sector_id = s.sector_id)
             )
            LEFT JOIN market_data.industry_reference ind ON ind.industry_id = p.industry_id
            LEFT JOIN LATERAL (
              SELECT close, trading_date FROM market_data.stock_daily_prices d
              WHERE d.stock_id = p.stock_id ORDER BY d.trading_date DESC LIMIT 1
            ) lp ON TRUE
            LEFT JOIN LATERAL (
              SELECT close FROM market_data.stock_daily_prices d
              WHERE d.stock_id = p.stock_id ORDER BY d.trading_date DESC OFFSET 1 LIMIT 1
            ) pp ON TRUE
            LEFT JOIN LATERAL (
              SELECT market_cap FROM market_data.stock_daily_metrics m
              WHERE m.stock_id = p.stock_id ORDER BY m.metric_date DESC LIMIT 1
            ) mc ON TRUE
            WHERE s.trading_symbol = ?
            ORDER BY CASE WHEN s.industry_id IS NOT NULL AND p.industry_id = s.industry_id THEN 0 ELSE 1 END,
                     mc.market_cap DESC NULLS LAST, p.trading_symbol
            LIMIT 6
            """.trimIndent(),
        ).use { stmt ->
            stmt.setString(1, symbol.uppercase())
            stmt.executeQuery().use { rs ->
                val rows = mutableListOf<PricedQuote>()
                while (rs.next()) {
                    val close = rs.getBigDecimal("close")
                    val prev = rs.getBigDecimal("prev_close")
                    rows += PricedQuote(
                        id = rs.getString("trading_symbol"),
                        name = rs.getString("company_name"),
                        subtitle = rs.getString("industry_name").orEmpty(),
                        price = close,
                        previous = prev,
                        asOf = rs.getString("as_of"),
                        changePercent = dayChangePercent(close, prev),
                    )
                }
                return rows
            }
        }
    }

    private fun loadDetail(conn: Connection, symbol: String): StockDetail? {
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
            stmt.setString(1, symbol.trim().uppercase())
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

    private fun downsample(rows: List<HistoryPoint>, max: Int): List<HistoryPoint> {
        if (rows.size <= max) return rows
        val step = rows.size.toDouble() / max
        return (0 until max).map { rows[(it * step).toInt().coerceAtMost(rows.lastIndex)] }
    }

    companion object {
        private val LINE_ORDER = listOf(
            "REVENUE", "SALES", "TOTAL_EXPENSES", "OPERATING_PROFIT", "OPERATING_MARGIN",
            "OTHER_INCOME", "EBITDA", "DEPRECIATION", "INTEREST_EXPENSE", "PROFIT_BEFORE_TAX",
            "TAX_RATE", "NET_PROFIT", "EPS",
            "EQUITY_CAPITAL", "RESERVES", "BORROWINGS", "TOTAL_DEBT", "OTHER_LIABILITIES",
            "TOTAL_LIABILITIES", "FIXED_ASSETS", "CWIP", "INVESTMENTS", "OTHER_ASSETS", "TOTAL_ASSETS",
            "NET_DEBT",
            "CASH_FROM_OPERATING_ACTIVITIES", "CASH_FROM_INVESTING_ACTIVITIES",
            "CASH_FROM_FINANCING_ACTIVITIES", "OPERATING_CASH_FLOW", "FREE_CASH_FLOW", "NET_CASH_FLOW",
        )

        private val LABELS = mapOf(
            "REVENUE" to "Revenue",
            "SALES" to "Sales",
            "TOTAL_EXPENSES" to "Expenses",
            "OPERATING_PROFIT" to "Operating profit",
            "OPERATING_MARGIN" to "Operating margin",
            "OTHER_INCOME" to "Other income",
            "EBITDA" to "EBITDA",
            "DEPRECIATION" to "Depreciation",
            "INTEREST_EXPENSE" to "Interest",
            "PROFIT_BEFORE_TAX" to "Profit before tax",
            "TAX_RATE" to "Tax rate",
            "NET_PROFIT" to "Net profit",
            "EPS" to "EPS",
            "EQUITY_CAPITAL" to "Equity capital",
            "RESERVES" to "Reserves",
            "BORROWINGS" to "Borrowings",
            "TOTAL_DEBT" to "Total debt",
            "OTHER_LIABILITIES" to "Other liabilities",
            "TOTAL_LIABILITIES" to "Total liabilities",
            "FIXED_ASSETS" to "Fixed assets",
            "CWIP" to "Capital work in progress",
            "INVESTMENTS" to "Investments",
            "OTHER_ASSETS" to "Other assets",
            "TOTAL_ASSETS" to "Total assets",
            "NET_DEBT" to "Net debt",
            "CASH_FROM_OPERATING_ACTIVITIES" to "Operating cash flow",
            "CASH_FROM_INVESTING_ACTIVITIES" to "Investing cash flow",
            "CASH_FROM_FINANCING_ACTIVITIES" to "Financing cash flow",
            "OPERATING_CASH_FLOW" to "Operating cash flow",
            "FREE_CASH_FLOW" to "Free cash flow",
            "NET_CASH_FLOW" to "Net cash flow",
        )

        private val CHANGE_CODES = setOf("REVENUE", "SALES", "OPERATING_PROFIT", "NET_PROFIT", "EPS")

        fun indicatorLabel(code: String, period: Int, component: String): String {
            return when (code) {
                "SMA" -> "SMA $period"
                "EMA" -> "EMA $period"
                "RSI" -> "RSI $period"
                "ATR" -> "ATR $period"
                "BB" -> when (component) {
                    "UPPER" -> "Bollinger upper"
                    "MIDDLE" -> "Bollinger middle"
                    "LOWER" -> "Bollinger lower"
                    else -> "Bollinger $component"
                }
                "MACD" -> when (component) {
                    "SIGNAL" -> "Signal"
                    "HISTOGRAM" -> "Histogram"
                    else -> "MACD"
                }
                "STOCH" -> when (component) {
                    "K" -> "Stochastic %K"
                    "D" -> "Stochastic %D"
                    else -> "Stochastic $component"
                }
                else -> buildString {
                    append(code)
                    if (period > 0) append(" ").append(period)
                    if (component.isNotBlank() && component != "VALUE") append(" ").append(component)
                }
            }
        }
    }
}
