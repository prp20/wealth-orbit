package com.wealthorbit.android.market

import com.wealthorbit.android.db.AppConfig
import com.wealthorbit.android.db.PostgresPooler
import com.wealthorbit.android.ui.dayChangePercent
import java.math.BigDecimal

data class PricedQuote(
    val id: String,
    val name: String,
    val subtitle: String,
    val price: BigDecimal?,
    val previous: BigDecimal?,
    val asOf: String?,
    val changePercent: BigDecimal?,
    val kind: String = "STOCK",
)

data class FundSummary(
    val schemeCode: String,
    val name: String,
    val category: String,
    val plan: String,
    val nav: BigDecimal?,
    val asOf: String?,
    val return1y: BigDecimal?,
)

data class FundDetail(
    val schemeCode: String,
    val name: String,
    val amc: String?,
    val category: String?,
    val plan: String?,
    val option: String?,
    val nav: BigDecimal?,
    val asOf: String?,
    val return1y: BigDecimal?,
    val return3y: BigDecimal?,
    val expenseRatio: BigDecimal?,
    val aum: BigDecimal?,
    val volatility: BigDecimal?,
)

data class HistoryPoint(val date: String, val value: BigDecimal)

data class NamedValue(val label: String, val value: String)

data class ScreenHit(
    val symbol: String,
    val name: String,
    val price: BigDecimal?,
    val pe: BigDecimal?,
    val roe: BigDecimal?,
)

data class FundamentalSnapshot(
    val latestPeriod: String?,
    val priorPeriod: String?,
    val rows: List<Triple<String, String, String>>,
)

data class FundHoldingLine(
    val name: String,
    val weightPct: BigDecimal?,
    val sector: String?,
)

class MarketCatalog {
    fun stockQuotes(config: AppConfig, query: String = "", limit: Int = 40): List<PricedQuote> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT s.trading_symbol,
                       COALESCE(s.company_name, s.trading_symbol) AS company_name,
                       COALESCE(sec.sector_name, '') AS sector_name,
                       COALESCE(s.market_cap_class, '') AS market_cap_class,
                       lp.close, lp.trading_date::text AS as_of, pp.close AS prev_close
                FROM market_data.stock_reference s
                LEFT JOIN market_data.sector_reference sec ON sec.sector_id = s.sector_id
                LEFT JOIN LATERAL (
                  SELECT close, trading_date
                  FROM market_data.stock_daily_prices d
                  WHERE d.stock_id = s.stock_id
                  ORDER BY d.trading_date DESC
                  LIMIT 1
                ) lp ON TRUE
                LEFT JOIN LATERAL (
                  SELECT close
                  FROM market_data.stock_daily_prices d
                  WHERE d.stock_id = s.stock_id
                  ORDER BY d.trading_date DESC
                  OFFSET 1 LIMIT 1
                ) pp ON TRUE
                WHERE s.is_active = TRUE
                  AND (? = '' OR s.trading_symbol ILIKE ? OR s.company_name ILIKE ?)
                ORDER BY
                  CASE
                    WHEN ? = '' THEN 0
                    WHEN s.trading_symbol ILIKE ? THEN 0
                    WHEN s.trading_symbol ILIKE ? THEN 1
                    ELSE 2
                  END,
                  s.trading_symbol
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                val q = query.trim()
                val like = "%$q%"
                stmt.setString(1, q)
                stmt.setString(2, like)
                stmt.setString(3, like)
                stmt.setString(4, q)
                stmt.setString(5, q)
                stmt.setString(6, "$q%")
                stmt.setInt(7, limit)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<PricedQuote>()
                    while (rs.next()) {
                        val close = rs.getBigDecimal("close")
                        val prev = rs.getBigDecimal("prev_close")
                        val sector = rs.getString("sector_name").orEmpty()
                        val cap = rs.getString("market_cap_class").orEmpty()
                        rows += PricedQuote(
                            id = rs.getString("trading_symbol"),
                            name = rs.getString("company_name"),
                            subtitle = listOf(sector, cap).filter { it.isNotBlank() }.joinToString(" · "),
                            price = close,
                            previous = prev,
                            asOf = rs.getString("as_of"),
                            changePercent = dayChangePercent(close, prev),
                            kind = "STOCK",
                        )
                    }
                    return rows
                }
            }
        }
    }

    fun stockQuotesForSymbols(config: AppConfig, symbols: List<String>): List<PricedQuote> {
        if (symbols.isEmpty()) return emptyList()
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT s.trading_symbol,
                       COALESCE(s.company_name, s.trading_symbol) AS company_name,
                       COALESCE(sec.sector_name, '') AS sector_name,
                       lp.close, lp.trading_date::text AS as_of, pp.close AS prev_close
                FROM market_data.stock_reference s
                LEFT JOIN market_data.sector_reference sec ON sec.sector_id = s.sector_id
                LEFT JOIN LATERAL (
                  SELECT close, trading_date FROM market_data.stock_daily_prices d
                  WHERE d.stock_id = s.stock_id ORDER BY d.trading_date DESC LIMIT 1
                ) lp ON TRUE
                LEFT JOIN LATERAL (
                  SELECT close FROM market_data.stock_daily_prices d
                  WHERE d.stock_id = s.stock_id ORDER BY d.trading_date DESC OFFSET 1 LIMIT 1
                ) pp ON TRUE
                WHERE s.is_active = TRUE AND s.trading_symbol = ANY (?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.setArray(1, conn.createArrayOf("text", symbols.map { it.uppercase() }.toTypedArray()))
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<PricedQuote>()
                    while (rs.next()) {
                        val close = rs.getBigDecimal("close")
                        val prev = rs.getBigDecimal("prev_close")
                        rows += PricedQuote(
                            id = rs.getString("trading_symbol"),
                            name = rs.getString("company_name"),
                            subtitle = rs.getString("sector_name").orEmpty(),
                            price = close,
                            previous = prev,
                            asOf = rs.getString("as_of"),
                            changePercent = dayChangePercent(close, prev),
                        )
                    }
                    val order = symbols.map { it.uppercase() }
                    return rows.sortedBy { order.indexOf(it.id.uppercase()).let { i -> if (i < 0) 999 else i } }
                }
            }
        }
    }

    fun topMovers(config: AppConfig, limit: Int = 8): Pair<List<PricedQuote>, List<PricedQuote>> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                WITH recent AS (
                  SELECT s.trading_symbol,
                         COALESCE(s.company_name, s.trading_symbol) AS company_name,
                         p.close,
                         p.trading_date,
                         LAG(p.close) OVER (PARTITION BY p.stock_id ORDER BY p.trading_date) AS prev_close,
                         ROW_NUMBER() OVER (PARTITION BY p.stock_id ORDER BY p.trading_date DESC) AS rn
                  FROM market_data.stock_daily_prices p
                  JOIN market_data.stock_reference s ON s.stock_id = p.stock_id
                  WHERE s.is_active = TRUE
                    AND p.trading_date >= CURRENT_DATE - 14
                )
                SELECT trading_symbol, company_name, close, prev_close, trading_date::text AS as_of,
                       CASE WHEN prev_close IS NULL OR prev_close = 0 THEN NULL
                            ELSE ((close - prev_close) / prev_close) * 100 END AS change_pct
                FROM recent
                WHERE rn = 1 AND prev_close IS NOT NULL AND prev_close <> 0
                ORDER BY change_pct DESC
                """.trimIndent(),
            ).use { stmt ->
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<PricedQuote>()
                    while (rs.next()) {
                        rows += PricedQuote(
                            id = rs.getString("trading_symbol"),
                            name = rs.getString("company_name"),
                            subtitle = rs.getString("as_of").orEmpty(),
                            price = rs.getBigDecimal("close"),
                            previous = rs.getBigDecimal("prev_close"),
                            asOf = rs.getString("as_of"),
                            changePercent = rs.getBigDecimal("change_pct"),
                        )
                    }
                    val gainers = rows.take(limit)
                    val losers = rows.takeLast(limit).reversed()
                    return gainers to losers
                }
            }
        }
    }

    fun indexQuotes(config: AppConfig, limit: Int = 12): List<PricedQuote> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT i.index_code, i.index_name, lp.close, lp.history_date::text AS as_of, pp.close AS prev_close
                FROM market_data.index_reference i
                LEFT JOIN LATERAL (
                  SELECT close, history_date FROM market_data.index_daily_history d
                  WHERE d.index_id = i.index_id ORDER BY d.history_date DESC LIMIT 1
                ) lp ON TRUE
                LEFT JOIN LATERAL (
                  SELECT close FROM market_data.index_daily_history d
                  WHERE d.index_id = i.index_id ORDER BY d.history_date DESC OFFSET 1 LIMIT 1
                ) pp ON TRUE
                WHERE i.is_active = TRUE
                ORDER BY i.index_code
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setInt(1, limit)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<PricedQuote>()
                    while (rs.next()) {
                        val close = rs.getBigDecimal("close")
                        val prev = rs.getBigDecimal("prev_close")
                        rows += PricedQuote(
                            id = rs.getString("index_code"),
                            name = rs.getString("index_name") ?: rs.getString("index_code"),
                            subtitle = rs.getString("as_of").orEmpty(),
                            price = close,
                            previous = prev,
                            asOf = rs.getString("as_of"),
                            changePercent = dayChangePercent(close, prev),
                            kind = "INDEX",
                        )
                    }
                    return rows
                }
            }
        }
    }

    private fun mfUrl(config: AppConfig): String {
        val url = config.mfPoolerUrl.trim()
        if (url.isBlank()) throw IllegalStateException("Fund catalog is not available on this connection")
        return url
    }

    fun funds(config: AppConfig, query: String = "", category: String = "", limit: Int = 40): List<FundSummary> {
        mfUrl(config)
        return try {
            fundsDetailed(config, query, category, limit)
        } catch (detailed: Exception) {
            if (missingFundCatalog(detailed)) throw IllegalStateException("Fund catalog is not available on this connection")
            try {
                fundsBasic(config, query, category, limit)
            } catch (basic: Exception) {
                if (missingFundCatalog(basic) || missingFundCatalog(detailed)) {
                    throw IllegalStateException("Fund catalog is not available on this connection")
                }
                throw basic
            }
        }
    }

    private fun missingFundCatalog(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            val message = current.message.orEmpty()
            if (message.contains("mutual_fund", ignoreCase = true) && message.contains("does not exist", ignoreCase = true)) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun fundsDetailed(config: AppConfig, query: String, category: String, limit: Int): List<FundSummary> {
        PostgresPooler.open(mfUrl(config)).use { conn ->
            conn.prepareStatement(
                """
                SELECT f.scheme_code, f.scheme_name, f.plan_type, f.option_type,
                       COALESCE(sc.subcategory_name, c.category_name, '') AS category_name,
                       nav.nav, nav.nav_date::text AS as_of, m.trailing_return
                FROM market_data.mutual_fund_reference f
                LEFT JOIN market_data.mutual_fund_subcategories sc ON sc.subcategory_id = f.subcategory_id
                LEFT JOIN market_data.mutual_fund_categories c ON c.category_id = sc.category_id
                LEFT JOIN LATERAL (
                  SELECT nav, nav_date FROM market_data.mutual_fund_nav_history n
                  WHERE n.scheme_id = f.scheme_id ORDER BY n.nav_date DESC LIMIT 1
                ) nav ON TRUE
                LEFT JOIN LATERAL (
                  SELECT trailing_return FROM market_data.mutual_fund_metric_snapshots s
                  WHERE s.scheme_id = f.scheme_id AND s.metric_period = '1Y' AND s.available = TRUE
                  ORDER BY s.as_of_date DESC LIMIT 1
                ) m ON TRUE
                WHERE COALESCE(f.is_active, TRUE) = TRUE
                  AND (? = '' OR f.scheme_name ILIKE ? OR CAST(f.scheme_code AS TEXT) ILIKE ?)
                  AND (? = '' OR c.category_name ILIKE ? OR sc.subcategory_name ILIKE ?)
                ORDER BY f.scheme_name
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                return readFundRows(stmt, query, category, limit)
            }
        }
    }

    private fun fundsBasic(config: AppConfig, query: String, category: String, limit: Int): List<FundSummary> {
        PostgresPooler.open(mfUrl(config)).use { conn ->
            conn.prepareStatement(
                """
                SELECT f.scheme_code, f.scheme_name, f.plan_type, f.option_type,
                       '' AS category_name, NULL::numeric AS nav, NULL::text AS as_of, NULL::numeric AS trailing_return
                FROM market_data.mutual_fund_reference f
                WHERE COALESCE(f.is_active, TRUE) = TRUE
                  AND (? = '' OR f.scheme_name ILIKE ? OR CAST(f.scheme_code AS TEXT) ILIKE ?)
                  AND (? = '' OR f.scheme_name ILIKE ?)
                ORDER BY f.scheme_name
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                val q = query.trim()
                val like = "%$q%"
                val cat = category.trim()
                stmt.setString(1, q)
                stmt.setString(2, like)
                stmt.setString(3, like)
                stmt.setString(4, cat)
                stmt.setString(5, "%$cat%")
                stmt.setInt(6, limit)
                stmt.executeQuery().use { rs ->
                    return readFundResult(rs)
                }
            }
        }
    }

    private fun readFundRows(stmt: java.sql.PreparedStatement, query: String, category: String, limit: Int): List<FundSummary> {
        val q = query.trim()
        val like = "%$q%"
        val cat = category.trim()
        stmt.setString(1, q)
        stmt.setString(2, like)
        stmt.setString(3, like)
        stmt.setString(4, cat)
        stmt.setString(5, "%$cat%")
        stmt.setString(6, "%$cat%")
        stmt.setInt(7, limit)
        stmt.executeQuery().use { rs ->
            return readFundResult(rs)
        }
    }

    private fun readFundResult(rs: java.sql.ResultSet): List<FundSummary> {
        val rows = mutableListOf<FundSummary>()
        while (rs.next()) {
            val code = rs.getString("scheme_code").orEmpty()
            if (code.isBlank()) continue
            rows += FundSummary(
                schemeCode = code,
                name = rs.getString("scheme_name") ?: code,
                category = rs.getString("category_name").orEmpty(),
                plan = listOfNotNull(rs.getString("plan_type"), rs.getString("option_type")).joinToString(" "),
                nav = rs.getBigDecimal("nav"),
                asOf = rs.getString("as_of"),
                return1y = rs.getBigDecimal("trailing_return"),
            )
        }
        return rows
    }

    fun fundsByCodes(config: AppConfig, codes: List<String>): List<FundSummary> {
        if (codes.isEmpty()) return emptyList()
        return codes.mapNotNull { code -> funds(config, query = code, limit = 5).firstOrNull { it.schemeCode.equals(code, true) } }
    }

    fun fundDetail(config: AppConfig, schemeCode: String): FundDetail? {
        try {
        PostgresPooler.open(mfUrl(config)).use { conn ->
            conn.prepareStatement(
                """
                SELECT f.scheme_code, f.scheme_name, f.plan_type, f.option_type,
                       a.amc_name, COALESCE(sc.subcategory_name, c.category_name) AS category_name,
                       nav.nav, nav.nav_date::text AS as_of,
                       y1.trailing_return AS ret_1y, y3.cagr AS ret_3y, y1.standard_deviation,
                       e.expense_ratio, e.aum
                FROM market_data.mutual_fund_reference f
                LEFT JOIN market_data.amc_reference a ON a.amc_id = f.amc_id
                LEFT JOIN market_data.mutual_fund_subcategories sc ON sc.subcategory_id = f.subcategory_id
                LEFT JOIN market_data.mutual_fund_categories c ON c.category_id = sc.category_id
                LEFT JOIN LATERAL (
                  SELECT nav, nav_date FROM market_data.mutual_fund_nav_history n
                  WHERE n.scheme_id = f.scheme_id ORDER BY n.nav_date DESC LIMIT 1
                ) nav ON TRUE
                LEFT JOIN LATERAL (
                  SELECT trailing_return, standard_deviation FROM market_data.mutual_fund_metric_snapshots s
                  WHERE s.scheme_id = f.scheme_id AND s.metric_period = '1Y'
                  ORDER BY s.as_of_date DESC LIMIT 1
                ) y1 ON TRUE
                LEFT JOIN LATERAL (
                  SELECT cagr FROM market_data.mutual_fund_metric_snapshots s
                  WHERE s.scheme_id = f.scheme_id AND s.metric_period = '3Y'
                  ORDER BY s.as_of_date DESC LIMIT 1
                ) y3 ON TRUE
                LEFT JOIN LATERAL (
                  SELECT expense_ratio, aum FROM market_data.mutual_fund_enrichment e
                  WHERE e.scheme_id = f.scheme_id ORDER BY e.as_of_date DESC LIMIT 1
                ) e ON TRUE
                WHERE f.scheme_code = ? AND f.is_active = TRUE
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, schemeCode)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    return FundDetail(
                        schemeCode = rs.getString("scheme_code"),
                        name = rs.getString("scheme_name"),
                        amc = rs.getString("amc_name"),
                        category = rs.getString("category_name"),
                        plan = rs.getString("plan_type"),
                        option = rs.getString("option_type"),
                        nav = rs.getBigDecimal("nav"),
                        asOf = rs.getString("as_of"),
                        return1y = rs.getBigDecimal("ret_1y"),
                        return3y = rs.getBigDecimal("ret_3y"),
                        expenseRatio = rs.getBigDecimal("expense_ratio"),
                        aum = rs.getBigDecimal("aum"),
                        volatility = rs.getBigDecimal("standard_deviation"),
                    )
                }
            }
        }
        } catch (error: Exception) {
            if (missingFundCatalog(error)) throw IllegalStateException("Fund catalog is not available on this connection")
            throw error
        }
    }

    fun fundHoldings(config: AppConfig, schemeCode: String, limit: Int = 12): List<FundHoldingLine> {
        PostgresPooler.open(mfUrl(config)).use { conn ->
            conn.prepareStatement(
                """
                SELECT h.security_name, h.weight_pct, h.sector
                FROM market_data.mutual_fund_portfolio_holdings h
                JOIN market_data.mutual_fund_portfolio_disclosures d ON d.disclosure_id = h.disclosure_id
                JOIN market_data.mutual_fund_reference f ON f.scheme_id = d.scheme_id
                WHERE f.scheme_code = ?
                  AND d.as_of_date = (
                    SELECT MAX(d2.as_of_date)
                    FROM market_data.mutual_fund_portfolio_disclosures d2
                    WHERE d2.scheme_id = f.scheme_id
                  )
                ORDER BY h.weight_pct DESC
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, schemeCode)
                stmt.setInt(2, limit)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<FundHoldingLine>()
                    while (rs.next()) {
                        rows += FundHoldingLine(
                            name = rs.getString("security_name"),
                            weightPct = rs.getBigDecimal("weight_pct"),
                            sector = rs.getString("sector"),
                        )
                    }
                    return rows
                }
            }
        }
    }

    fun fundOverlapPercent(config: AppConfig, left: String, right: String): BigDecimal? {
        val a = fundHoldings(config, left, limit = 80).map { it.name.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
        val b = fundHoldings(config, right, limit = 80).map { it.name.trim().lowercase() }.filter { it.isNotBlank() }.toSet()
        if (a.isEmpty() || b.isEmpty()) return null
        val shared = a.intersect(b).size
        val union = a.union(b).size
        if (union == 0) return null
        return BigDecimal(shared * 100).divide(BigDecimal(union), 1, java.math.RoundingMode.HALF_UP)
    }

    fun stockHistory(config: AppConfig, symbol: String, days: Int): List<HistoryPoint> {
        return history(
            config,
            """
            SELECT p.trading_date::text AS d, p.close AS v
            FROM market_data.stock_daily_prices p
            JOIN market_data.stock_reference s ON s.stock_id = p.stock_id
            WHERE s.trading_symbol = ?
              AND p.trading_date >= CURRENT_DATE - (? * INTERVAL '1 day')
            ORDER BY p.trading_date
            """.trimIndent(),
            symbol.uppercase(),
            days,
        )
    }

    fun fundHistory(config: AppConfig, schemeCode: String, days: Int): List<HistoryPoint> {
        return historyOn(
            mfUrl(config),
            """
            SELECT n.nav_date::text AS d, n.nav AS v
            FROM market_data.mutual_fund_nav_history n
            JOIN market_data.mutual_fund_reference f ON f.scheme_id = n.scheme_id
            WHERE f.scheme_code = ?
              AND n.nav_date >= CURRENT_DATE - (? * INTERVAL '1 day')
            ORDER BY n.nav_date
            """.trimIndent(),
            schemeCode,
            days,
        )
    }

    fun indexHistory(config: AppConfig, code: String, days: Int): List<HistoryPoint> {
        return history(
            config,
            """
            SELECT h.history_date::text AS d, h.close AS v
            FROM market_data.index_daily_history h
            JOIN market_data.index_reference i ON i.index_id = h.index_id
            WHERE i.index_code = ?
              AND h.history_date >= CURRENT_DATE - (? * INTERVAL '1 day')
            ORDER BY h.history_date
            """.trimIndent(),
            code,
            days,
        )
    }

    fun previousClose(config: AppConfig, symbol: String): BigDecimal? {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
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
                stmt.executeQuery().use { rs ->
                    return if (rs.next()) rs.getBigDecimal("close") else null
                }
            }
        }
    }

    fun fundamentals(
        config: AppConfig,
        symbol: String,
        basis: String,
        annual: Boolean,
    ): FundamentalSnapshot {
        val table = if (annual) {
            "market_data.stock_annual_fundamental_values"
        } else {
            "market_data.stock_quarterly_fundamental_values"
        }
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT r.metric_code, v.period_end_date::text AS period_end, v.metric_value
                FROM $table v
                JOIN market_data.fundamental_metric_reference r ON r.metric_id = v.metric_id
                JOIN market_data.stock_reference s ON s.stock_id = v.stock_id
                WHERE s.trading_symbol = ?
                  AND v.reporting_basis = ?
                  AND r.metric_code IN ('REVENUE', 'NET_PROFIT', 'EPS')
                ORDER BY v.period_end_date DESC, r.metric_code
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.setString(2, basis)
                stmt.executeQuery().use { rs ->
                    val byPeriod = linkedMapOf<String, MutableMap<String, BigDecimal?>>()
                    while (rs.next()) {
                        val period = rs.getString("period_end")
                        val map = byPeriod.getOrPut(period) { mutableMapOf() }
                        map[rs.getString("metric_code")] = rs.getBigDecimal("metric_value")
                    }
                    val periods = byPeriod.keys.take(2)
                    val latest = periods.getOrNull(0)
                    val prior = periods.getOrNull(1)
                    fun cell(period: String?, code: String): String {
                        if (period == null) return "—"
                        val value = byPeriod[period]?.get(code) ?: return "—"
                        return if (code == "EPS") value.stripTrailingZeros().toPlainString()
                        else com.wealthorbit.android.ui.formatLargeMoney(value)
                    }
                    val rows = listOf("REVENUE" to "Revenue", "NET_PROFIT" to "Net profit", "EPS" to "EPS").map { (code, label) ->
                        Triple(label, cell(prior, code), cell(latest, code))
                    }
                    return FundamentalSnapshot(latest, prior, rows)
                }
            }
        }
    }

    fun shareholding(config: AppConfig, symbol: String): List<NamedValue> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT h.promoter_pct, h.fii_pct, h.dii_pct, h.period_end_date::text AS as_of
                FROM market_data.stock_shareholding_history h
                JOIN market_data.stock_reference s ON s.stock_id = h.stock_id
                WHERE s.trading_symbol = ?
                ORDER BY h.period_end_date DESC
                LIMIT 1
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) return emptyList()
                    return listOf(
                        NamedValue("Promoters", pctPoints(rs.getBigDecimal("promoter_pct"))),
                        NamedValue("FII", pctPoints(rs.getBigDecimal("fii_pct"))),
                        NamedValue("DII", pctPoints(rs.getBigDecimal("dii_pct"))),
                        NamedValue("As of", rs.getString("as_of") ?: "—"),
                    )
                }
            }
        }
    }

    fun technicals(config: AppConfig, symbol: String): List<NamedValue> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT t.indicator_code, t.indicator_period, t.component, t.indicator_value, t.trading_date::text AS as_of
                FROM market_data.stock_technical_indicators t
                JOIN market_data.stock_reference s ON s.stock_id = t.stock_id
                WHERE s.trading_symbol = ?
                  AND t.trading_date = (
                    SELECT MAX(t2.trading_date)
                    FROM market_data.stock_technical_indicators t2
                    WHERE t2.stock_id = s.stock_id
                  )
                ORDER BY t.indicator_code, t.indicator_period, t.component
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<NamedValue>()
                    while (rs.next()) {
                        val code = rs.getString("indicator_code")
                        val period = rs.getInt("indicator_period")
                        val component = rs.getString("component")
                        val label = buildString {
                            append(code)
                            if (period > 0) append(" ").append(period)
                            if (!component.isNullOrBlank() && component != "VALUE") append(" ").append(component)
                        }
                        rows += NamedValue(label, rs.getBigDecimal("indicator_value")?.stripTrailingZeros()?.toPlainString() ?: "—")
                    }
                    return rows
                }
            }
        }
    }

    fun peers(config: AppConfig, symbol: String, limit: Int = 6): List<PricedQuote> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT p.trading_symbol
                FROM market_data.stock_reference s
                JOIN market_data.stock_reference p ON p.sector_id = s.sector_id AND p.stock_id <> s.stock_id
                WHERE s.trading_symbol = ? AND p.is_active = TRUE
                ORDER BY p.trading_symbol
                LIMIT ?
                """.trimIndent(),
            ).use { stmt ->
                stmt.setString(1, symbol.uppercase())
                stmt.setInt(2, limit)
                stmt.executeQuery().use { rs ->
                    val symbols = mutableListOf<String>()
                    while (rs.next()) symbols += rs.getString("trading_symbol")
                    return stockQuotesForSymbols(config, symbols)
                }
            }
        }
    }

    fun qualityValueScreen(config: AppConfig, maxPe: BigDecimal, minRoe: BigDecimal): List<ScreenHit> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT s.trading_symbol, COALESCE(s.company_name, s.trading_symbol) AS company_name,
                       lp.close, m.stock_pe, m.roe
                FROM market_data.stock_reference s
                JOIN LATERAL (
                  SELECT stock_pe, roe FROM market_data.stock_daily_metrics x
                  WHERE x.stock_id = s.stock_id ORDER BY x.metric_date DESC LIMIT 1
                ) m ON TRUE
                LEFT JOIN LATERAL (
                  SELECT close FROM market_data.stock_daily_prices d
                  WHERE d.stock_id = s.stock_id ORDER BY d.trading_date DESC LIMIT 1
                ) lp ON TRUE
                WHERE s.is_active = TRUE
                  AND m.stock_pe IS NOT NULL AND m.roe IS NOT NULL
                  AND m.stock_pe <= ? AND m.roe >= ?
                ORDER BY m.roe DESC
                LIMIT 40
                """.trimIndent(),
            ).use { stmt ->
                stmt.setBigDecimal(1, maxPe)
                stmt.setBigDecimal(2, minRoe)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<ScreenHit>()
                    while (rs.next()) {
                        rows += ScreenHit(
                            symbol = rs.getString("trading_symbol"),
                            name = rs.getString("company_name"),
                            price = rs.getBigDecimal("close"),
                            pe = rs.getBigDecimal("stock_pe"),
                            roe = rs.getBigDecimal("roe"),
                        )
                    }
                    return rows
                }
            }
        }
    }

    fun dividendScreen(config: AppConfig, minYield: BigDecimal): List<ScreenHit> {
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT s.trading_symbol, COALESCE(s.company_name, s.trading_symbol) AS company_name,
                       lp.close, m.stock_pe, m.dividend_yield AS roe
                FROM market_data.stock_reference s
                JOIN LATERAL (
                  SELECT stock_pe, dividend_yield FROM market_data.stock_daily_metrics x
                  WHERE x.stock_id = s.stock_id ORDER BY x.metric_date DESC LIMIT 1
                ) m ON TRUE
                LEFT JOIN LATERAL (
                  SELECT close FROM market_data.stock_daily_prices d
                  WHERE d.stock_id = s.stock_id ORDER BY d.trading_date DESC LIMIT 1
                ) lp ON TRUE
                WHERE s.is_active = TRUE
                  AND m.dividend_yield IS NOT NULL
                  AND m.dividend_yield >= ?
                ORDER BY m.dividend_yield DESC
                LIMIT 40
                """.trimIndent(),
            ).use { stmt ->
                stmt.setBigDecimal(1, minYield)
                stmt.executeQuery().use { rs ->
                    val rows = mutableListOf<ScreenHit>()
                    while (rs.next()) {
                        rows += ScreenHit(
                            symbol = rs.getString("trading_symbol"),
                            name = rs.getString("company_name"),
                            price = rs.getBigDecimal("close"),
                            pe = rs.getBigDecimal("stock_pe"),
                            roe = rs.getBigDecimal("roe"),
                        )
                    }
                    return rows
                }
            }
        }
    }

    fun symbolsForIsins(config: AppConfig, isins: List<String>): Map<String, String> {
        val keys = isins.map { it.trim().uppercase() }.filter { it.isNotBlank() }.distinct()
        if (keys.isEmpty()) return emptyMap()
        PostgresPooler.open(config.poolerUrl).use { conn ->
            conn.prepareStatement(
                """
                SELECT isin, trading_symbol
                FROM market_data.stock_reference
                WHERE is_active = TRUE AND UPPER(isin) = ANY (?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.setArray(1, conn.createArrayOf("text", keys.toTypedArray()))
                stmt.executeQuery().use { rs ->
                    val found = mutableMapOf<String, String>()
                    while (rs.next()) {
                        val isin = rs.getString("isin")?.uppercase().orEmpty()
                        val symbol = rs.getString("trading_symbol").orEmpty()
                        if (isin.isNotBlank() && symbol.isNotBlank()) found[isin] = symbol
                    }
                    return found
                }
            }
        }
    }

    fun schemeCodesForNames(config: AppConfig, names: List<String>): Map<String, String> {
        val found = mutableMapOf<String, String>()
        names.map { it.trim() }.filter { it.isNotBlank() }.distinct().forEach { name ->
            val hits = runCatching { funds(config, query = name, limit = 8) }.getOrDefault(emptyList())
            val match = hits.firstOrNull { it.name.equals(name, true) }
            if (match != null) found[name] = match.schemeCode
        }
        return found
    }

    private fun history(config: AppConfig, sql: String, id: String, days: Int): List<HistoryPoint> {
        return historyOn(config.poolerUrl, sql, id, days)
    }

    private fun historyOn(url: String, sql: String, id: String, days: Int): List<HistoryPoint> {
        PostgresPooler.open(url).use { conn ->
            conn.prepareStatement(sql).use { stmt ->
                stmt.setString(1, id)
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
    }

    private fun downsample(rows: List<HistoryPoint>, max: Int): List<HistoryPoint> {
        if (rows.size <= max) return rows
        val step = rows.size.toDouble() / max
        val sampled = (0 until max - 1).map { rows[(it * step).toInt().coerceAtMost(rows.lastIndex)] }
        return sampled + rows.last()
    }

    private fun pctPoints(value: BigDecimal?): String =
        if (value == null) "—" else "${value.stripTrailingZeros().toPlainString()}%"
}
