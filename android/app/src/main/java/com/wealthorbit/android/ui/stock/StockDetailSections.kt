package com.wealthorbit.android.ui.stock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.market.FundamentalsView
import com.wealthorbit.android.market.IndicatorValue
import com.wealthorbit.android.market.PricedQuote
import com.wealthorbit.android.market.ShareholdingView
import com.wealthorbit.android.market.StatementSection
import com.wealthorbit.android.market.StockDetail
import com.wealthorbit.android.market.TechnicalsView
import com.wealthorbit.android.ui.components.QuoteCard
import com.wealthorbit.android.ui.components.SectionTitle
import com.wealthorbit.android.ui.components.StatGrid
import com.wealthorbit.android.ui.formatIndicatorValue
import com.wealthorbit.android.ui.formatPercentPoints
import com.wealthorbit.android.ui.formatPeriodLabel
import com.wealthorbit.android.ui.formatRatio
import com.wealthorbit.android.ui.formatReadableDate
import com.wealthorbit.android.ui.formatSignedPercent
import com.wealthorbit.android.ui.formatStockPrice
import com.wealthorbit.android.ui.formatStoredPercent
import com.wealthorbit.android.ui.theme.LocalMarketColors
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

@Composable
fun SectionLoading(label: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(
            label,
            modifier = Modifier.padding(bottom = 6.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        com.wealthorbit.android.ui.components.SkeletonList(rows = 4)
    }
}

@Composable
fun FundamentalsContent(
    detail: StockDetail,
    fundamentals: FundamentalsView?,
    holding: ShareholdingView?,
    annual: Boolean,
    basisLabel: String,
    error: String?,
) {
    if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        return
    }
    if (fundamentals == null) {
        SectionLoading("Loading fundamentals…")
        return
    }

    if (fundamentals.sections.isEmpty()) {
        EmptyCard(
            if (annual) {
                "No annual statements are stored for the ${basisLabel.lowercase()} basis."
            } else {
                "No quarterly results are stored for the ${basisLabel.lowercase()} basis."
            },
        )
    } else {
        fundamentals.sections.forEachIndexed { index, section ->
            StatementCard(section, annual, collapsible = index > 0, initiallyExpanded = index == 0)
        }
    }

    SectionTitle("Key ratios")
    val ratios = buildList {
        add("ROE" to formatStoredPercent(detail.roe))
        if (detail.roce != null) add("ROCE" to formatStoredPercent(detail.roce))
        if (fundamentals.debtToEquity != null) add("Debt / equity" to formatRatio(fundamentals.debtToEquity))
        add("Book value" to formatStockPrice(detail.bookValue))
        add("P/B" to formatRatio(detail.pb))
        add("P/E" to formatRatio(detail.pe))
    }
    StatGrid(ratios)

    if (holding != null && holding.slices.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Shareholding", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            holding.asOf?.let {
                Text(
                    "As of ${formatReadableDate(it)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ShareholdingCard(holding)
    }
}

@Composable
private fun StatementCard(
    section: StatementSection,
    annual: Boolean,
    collapsible: Boolean,
    initiallyExpanded: Boolean,
) {
    var expanded by rememberSaveable(section.title) { mutableStateOf(initiallyExpanded) }
    val colors = LocalMarketColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(com.wealthorbit.android.ui.theme.OrbitShapes.large)
            .background(com.wealthorbit.android.ui.theme.LocalOrbitColors.current.groupedSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (collapsible) Modifier.clickable { expanded = !expanded } else Modifier)
                .padding(bottom = if (expanded) 6.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                section.title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            if (collapsible) {
                Text(
                    if (expanded) "Hide" else "Show",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        if (!expanded) return@Column

        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Metric",
                modifier = Modifier.weight(1.25f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            section.periods.forEach { period ->
                Text(
                    formatPeriodLabel(period, annual),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        section.rows.forEachIndexed { index, row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1.25f)) {
                    Text(
                        row.label,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (row.code in setOf("REVENUE", "NET_PROFIT", "TOTAL_ASSETS", "NET_CASH_FLOW")) {
                            FontWeight.SemiBold
                        } else {
                            FontWeight.Normal
                        },
                    )
                    row.change?.let { change ->
                        val color = when {
                            change.signum() > 0 -> colors.up
                            change.signum() < 0 -> colors.down
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            "${formatSignedPercent(change)} vs prior",
                            style = MaterialTheme.typography.bodySmall,
                            color = color,
                        )
                    }
                }
                row.values.forEachIndexed { valueIndex, value ->
                    Text(
                        value,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.End,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (valueIndex == row.values.lastIndex) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (index < section.rows.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            }
        }
    }
}

@Composable
private fun ShareholdingCard(holding: ShareholdingView) {
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        Color(0xFF3D7EC4),
        Color(0xFFD0893A),
        Color(0xFF7A5AA6),
        MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(com.wealthorbit.android.ui.theme.OrbitShapes.large)
            .background(com.wealthorbit.android.ui.theme.LocalOrbitColors.current.groupedSurface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        holding.slices.forEachIndexed { index, slice ->
            val fraction = ((slice.percent ?: BigDecimal.ZERO).toFloat() / 100f).coerceIn(0f, 1f)
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(slice.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        formatPercentPoints(slice.percent?.setScale(2, RoundingMode.HALF_UP)),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    Modifier
                        .padding(top = 5.dp)
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette[index % palette.size]),
                    )
                }
            }
        }
        holding.shareholders?.let {
            Text(
                "${formatCount(it)} shareholders",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun TechnicalsContent(
    detail: StockDetail,
    technicals: TechnicalsView?,
    error: String?,
    onOpenStock: (String) -> Unit,
) {
    if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        return
    }
    if (technicals == null) {
        SectionLoading("Loading technicals…")
        return
    }
    Text(
        if (technicals.asOf.isNullOrBlank()) {
            "Calculated from stored prices."
        } else {
            "Latest trading day · ${formatReadableDate(technicals.asOf)}. Calculated from stored prices."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    if (technicals.indicators.isEmpty()) {
        EmptyCard("No technical indicators are stored for this stock.")
    } else {
        val groups = listOf(
            "Moving averages" to technicals.indicators.filter { it.code == "SMA" || it.code == "EMA" }
                .sortedWith(compareBy({ if (it.code == "SMA") 0 else 1 }, { it.period })),
            "Momentum" to technicals.indicators.filter { it.code in setOf("RSI", "MACD", "STOCH") }
                .sortedWith(compareBy({ momentumOrder(it) }, { it.component })),
            "Volatility" to technicals.indicators.filter { it.code == "BB" || it.code == "ATR" }
                .sortedWith(compareBy({ if (it.code == "BB") 0 else 1 }, { bandOrder(it.component) })),
        )
        val known = setOf("SMA", "EMA", "RSI", "MACD", "STOCH", "BB", "ATR")
        val other = technicals.indicators.filter { it.code !in known }

        groups.forEach { (title, rows) ->
            if (rows.isNotEmpty()) {
                SectionTitle(title)
                IndicatorCard(rows, detail.close, movingAverages = title == "Moving averages")
            }
        }
        if (other.isNotEmpty()) {
            SectionTitle("Other indicators")
            IndicatorCard(other, detail.close, movingAverages = false)
        }
    }

    if (technicals.peers.isNotEmpty()) {
        SectionTitle("Peers")
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            technicals.peers.forEachIndexed { index, peer ->
                PeerRow(peer, onOpenStock, index, technicals.peers.size)
            }
        }
    }
}

@Composable
private fun IndicatorCard(rows: List<IndicatorValue>, close: BigDecimal?, movingAverages: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(com.wealthorbit.android.ui.theme.OrbitShapes.large)
            .background(com.wealthorbit.android.ui.theme.LocalOrbitColors.current.groupedSurface)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        rows.forEachIndexed { index, row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(row.label, style = MaterialTheme.typography.bodyMedium)
                    val note = indicatorNote(row, close, movingAverages)
                    if (note != null) {
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (movingAverages) {
                                if (note.contains("above")) LocalMarketColors.current.up else MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
                Text(
                    formatIndicatorValue(row.value, row.priceLike),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (index < rows.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f))
            }
        }
    }
}

@Composable
private fun PeerRow(peer: PricedQuote, onOpenStock: (String) -> Unit, index: Int, count: Int) {
    QuoteCard(
        title = peer.id,
        subtitle = peer.name,
        value = formatStockPrice(peer.price),
        change = peer.changePercent,
        onClick = { onOpenStock(peer.id) },
        groupIndex = index,
        groupCount = count,
    )
}

@Composable
private fun EmptyCard(message: String) {
    Text(
        message,
        modifier = Modifier
            .fillMaxWidth()
            .clip(com.wealthorbit.android.ui.theme.OrbitShapes.large)
            .background(com.wealthorbit.android.ui.theme.LocalOrbitColors.current.groupedSurface)
            .padding(14.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun indicatorNote(row: IndicatorValue, close: BigDecimal?, movingAverages: Boolean): String? {
    if (movingAverages && close != null && row.value != null) {
        return when {
            close > row.value -> "Price is above this average"
            close < row.value -> "Price is below this average"
            else -> "Price is at this average"
        }
    }
    if (row.code == "RSI" && row.value != null) {
        return when {
            row.value >= BigDecimal(70) -> "Above 70"
            row.value <= BigDecimal(30) -> "Below 30"
            else -> "Between 30 and 70"
        }
    }
    return null
}

private fun momentumOrder(row: IndicatorValue): Int = when (row.code) {
    "RSI" -> 0
    "MACD" -> when (row.component) {
        "VALUE" -> 1
        "SIGNAL" -> 2
        else -> 3
    }
    "STOCH" -> if (row.component == "K") 4 else 5
    else -> 9
}

private fun bandOrder(component: String): Int = when (component) {
    "UPPER" -> 0
    "MIDDLE" -> 1
    "LOWER" -> 2
    else -> 3
}

private val countFormat = NumberFormat.getIntegerInstance(Locale("en", "IN"))

fun formatCount(value: Long): String = countFormat.format(value)
