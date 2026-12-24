package com.wealthorbit.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wealthorbit.android.ui.formatSignedPercent
import com.wealthorbit.android.ui.initials
import com.wealthorbit.android.ui.theme.LocalMarketColors
import com.wealthorbit.android.ui.theme.LocalNumberStyles
import com.wealthorbit.android.ui.theme.LocalOrbitColors
import com.wealthorbit.android.ui.theme.OrbitMotion
import com.wealthorbit.android.ui.theme.OrbitShapes
import java.math.BigDecimal

@Composable
fun Modifier.pressScale(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = OrbitMotion.press(),
        label = "press",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(interactionSource = interaction, indication = androidx.compose.material3.ripple(), onClick = onClick)
}

@Composable
fun ChangePill(change: BigDecimal?) {
    val colors = LocalMarketColors.current
    val positive = change != null && change.signum() > 0
    val negative = change != null && change.signum() < 0
    val bg = when {
        positive -> colors.upWash
        negative -> colors.downWash
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        positive -> colors.up
        negative -> colors.down
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val arrow = when {
        positive -> "▲ "
        negative -> "▼ "
        else -> ""
    }
    Text(
        arrow + formatSignedPercent(change),
        color = fg,
        style = LocalNumberStyles.current.small,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .clip(OrbitShapes.pill)
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
fun SymbolBadge(label: String, size: Dp = 38.dp) {
    val tones = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
    )
    val tone = tones[(label.hashCode().and(0x7fffffff)) % tones.size]
    Box(
        modifier = Modifier
            .size(size)
            .clip(OrbitShapes.medium)
            .background(tone.first),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials(label),
            color = tone.second,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

@Composable
fun Sparkline(values: List<Float>, modifier: Modifier = Modifier, change: BigDecimal? = null) {
    if (values.size < 2) return
    val colors = LocalMarketColors.current
    val direction = change?.signum() ?: (values.last() - values.first()).let {
        when {
            it > 0f -> 1
            it < 0f -> -1
            else -> 0
        }
    }
    val line = when {
        direction > 0 -> colors.up
        direction < 0 -> colors.down
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Canvas(modifier = modifier.then(Modifier.size(width = 54.dp, height = 26.dp))) {
        val min = values.minOrNull() ?: return@Canvas
        val max = values.maxOrNull() ?: return@Canvas
        val span = (max - min).takeIf { it > 0f } ?: 1f
        val step = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { index, value ->
            val x = index * step
            val y = size.height - ((value - min) / span) * (size.height - 2f) - 1f
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, line, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun QuoteCard(
    title: String,
    subtitle: String?,
    value: String,
    change: BigDecimal? = null,
    meta: String? = null,
    onClick: (() -> Unit)? = null,
    sparkline: List<Float> = emptyList(),
    groupIndex: Int? = null,
    groupCount: Int = 1,
    sharedSymbol: String? = null,
    titleMaxLines: Int = 1,
    trailing: (@Composable () -> Unit)? = null,
) {
    val grouped = groupIndex != null
    val shape = if (grouped) OrbitShapes.segment(groupIndex!!, groupCount.coerceAtLeast(1)) else OrbitShapes.large
    val surface = if (grouped) LocalOrbitColors.current.groupedSurface else MaterialTheme.colorScheme.surface
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(surface)
            .then(if (onClick != null) Modifier.pressScale(onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SymbolBadge(title)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sharedStockSymbol(sharedSymbol),
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (sparkline.size >= 2) {
                Sparkline(sparkline, change = change)
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.wrapContentWidth()) {
                Text(value, style = LocalNumberStyles.current.medium, maxLines = 1, softWrap = false)
                if (change != null) {
                    Spacer(Modifier.height(2.dp))
                    ChangePill(change)
                } else if (!meta.isNullOrBlank()) {
                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            trailing?.invoke()
        }
        if (grouped && groupIndex!! < groupCount - 1) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 60.dp),
                thickness = 0.6.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

/** A non-lazy grouped list. Use [QuoteCard] with groupIndex inside a LazyColumn. */
@Composable
fun GroupedList(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(OrbitShapes.large)
            .background(LocalOrbitColors.current.groupedSurface),
        content = content,
    )
}

@Composable
fun HeroCard(
    label: String,
    amount: String,
    subtitle: String,
    chips: List<String> = emptyList(),
    hidden: Boolean = false,
    onToggleHidden: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    secondaryAmount: String? = null,
    compact: Boolean = false,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val orbit = LocalOrbitColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(OrbitShapes.extraLarge)
            .background(Brush.linearGradient(listOf(orbit.heroStart, orbit.heroMid, orbit.heroEnd))),
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(
                color = Color.White.copy(alpha = 0.06f),
                radius = size.minDimension * 0.62f,
                center = Offset(size.width * 0.96f, size.height * 0.08f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.05f),
                radius = size.minDimension * 0.38f,
                center = Offset(size.width * 0.82f, size.height * 0.95f),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.10f),
                radius = size.minDimension * 0.22f,
                center = Offset(size.width * 1.02f, size.height * 0.42f),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = if (compact) 14.dp else 18.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label.uppercase(),
                    color = orbit.heroMuted,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
                if (onToggleHidden != null) {
                    IconButton(onClick = onToggleHidden, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                            contentDescription = if (hidden) "Show portfolio amounts" else "Hide portfolio amounts",
                            tint = orbit.onHero,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (compact && !secondaryAmount.isNullOrBlank()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text(
                        if (hidden) "••••••" else amount,
                        color = orbit.onHero,
                        style = LocalNumberStyles.current.hero,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            secondaryLabel.orEmpty(),
                            color = orbit.heroMuted,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Text(
                            if (hidden) "••••" else secondaryAmount,
                            color = orbit.onHero,
                            style = LocalNumberStyles.current.large,
                            maxLines = 1,
                        )
                    }
                }
            } else {
                Text(
                    if (hidden) "••••••" else amount,
                    color = orbit.onHero,
                    style = LocalNumberStyles.current.hero,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
                if (!secondaryAmount.isNullOrBlank()) {
                    Text(
                        if (hidden) "${secondaryLabel ?: "Invested"}  ••••••" else "${secondaryLabel ?: "Invested"}  $secondaryAmount",
                        color = orbit.heroMuted,
                        style = LocalNumberStyles.current.large,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            Text(
                subtitle,
                color = orbit.heroMuted,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (chips.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 14.dp)) {
                    chips.forEach { chip ->
                        Text(
                            chip,
                            color = orbit.onHero,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(OrbitShapes.pill)
                                .background(Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
            footer?.invoke(this)
        }
    }
}

@Composable
fun LineChart(
    values: List<Float>,
    modifier: Modifier = Modifier,
    height: Dp = 140.dp,
    emphasized: Boolean = false,
) {
    val market = LocalMarketColors.current
    val rising = values.size >= 2 && values.last() >= values.first()
    val line = when {
        values.size < 2 -> MaterialTheme.colorScheme.primary
        rising -> market.up
        else -> market.down
    }
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(if (emphasized) OrbitShapes.large else OrbitShapes.medium)
            .background(if (emphasized) Color.Transparent else MaterialTheme.colorScheme.surface)
            .padding(if (emphasized) 4.dp else 8.dp),
    ) {
        if (emphasized) {
            for (i in 1..3) {
                val y = size.height * i / 4f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
        }
        if (values.size < 2) return@Canvas
        val min = values.minOrNull() ?: return@Canvas
        val max = values.maxOrNull() ?: return@Canvas
        val span = (max - min).takeIf { it > 0f } ?: 1f
        val inset = 6.dp.toPx()
        val usable = size.height - inset * 2
        val step = size.width / (values.size - 1)
        val path = Path()
        val fill = Path()
        values.forEachIndexed { index, value ->
            val x = index * step
            val y = inset + usable - ((value - min) / span) * usable
            if (index == 0) {
                path.moveTo(x, y)
                fill.moveTo(x, size.height)
                fill.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(size.width, size.height)
        fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.26f), Color.Transparent)))
        drawPath(
            path,
            line,
            style = Stroke(width = if (emphasized) 2.4.dp.toPx() else 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val last = values.last()
        val lastY = inset + usable - ((last - min) / span) * usable
        drawCircle(line.copy(alpha = 0.22f), radius = 6.dp.toPx(), center = Offset(size.width - 2.dp.toPx(), lastY))
        drawCircle(line, radius = 3.dp.toPx(), center = Offset(size.width - 2.dp.toPx(), lastY))
    }
}

@Composable
fun SectionTitle(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (action != null && onAction != null) {
            Text(
                action,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(OrbitShapes.pill)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
fun StatusBanner(text: String, warning: Boolean = false) {
    val orbit = LocalOrbitColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(OrbitShapes.medium)
            .background(if (warning) orbit.warningContainer else MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (warning) orbit.warning else MaterialTheme.colorScheme.primary),
        )
        Text(
            text,
            color = if (warning) orbit.warning else MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun QuietStatus(text: String, warning: Boolean = false) {
    val orbit = LocalOrbitColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(vertical = 2.dp),
    ) {
        Box(
            Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (warning) orbit.warning else MaterialTheme.colorScheme.primary),
        )
        Text(
            text,
            color = if (warning) orbit.warning else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ConnectedOption(
    option: String,
    selected: Boolean,
    index: Int,
    count: Int,
    modifier: Modifier,
    onSelect: () -> Unit,
) {
    val outer = 18.dp
    val inner = 4.dp
    val start = if (index == 0) outer else inner
    val end = if (index == count - 1) outer else inner
    val shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end)
    val background by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = OrbitMotion.effects(),
        label = "segment-color",
    )
    val content by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = OrbitMotion.effects(),
        label = "segment-text",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(background)
            .clickable(onClick = onSelect)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            option,
            color = content,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Connected segmented control. Long option sets wrap onto the next line so every choice stays visible. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    val longSet = options.size >= 6 || options.sumOf { it.length } > 36
    if (longSet) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            maxItemsInEachRow = if (options.size >= 6) 3 else 4,
        ) {
            options.forEach { option ->
                ConnectedOption(
                    option = option,
                    selected = option == selected,
                    index = 0,
                    count = 1,
                    modifier = Modifier,
                    onSelect = { onSelect(option) },
                )
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, option ->
                ConnectedOption(
                    option = option,
                    selected = option == selected,
                    index = index,
                    count = options.size,
                    modifier = Modifier.weight(1f),
                    onSelect = { onSelect(option) },
                )
            }
        }
    }
}

@Composable
fun Segmented(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, option ->
            ConnectedOption(
                option = option,
                selected = option == selected,
                index = index,
                count = options.size,
                modifier = Modifier.weight(1f),
                onSelect = { onSelect(option) },
            )
        }
    }
}

@Composable
fun StatGrid(rows: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                pair.forEach { (label, value) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(OrbitShapes.medium)
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(value, style = LocalNumberStyles.current.medium, modifier = Modifier.padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun PulseCard(
    label: String,
    value: String,
    change: BigDecimal?,
    onClick: (() -> Unit)? = null,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(OrbitShapes.large)
            .background(LocalOrbitColors.current.groupedSurface)
            .then(if (onClick != null) Modifier.pressScale(onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(value, style = LocalNumberStyles.current.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
        ChangePill(change)
    }
}

@Composable
fun SearchPill(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(OrbitShapes.pill)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            IconButton(onClick = { onValueChange("") }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Outlined.Close, contentDescription = "Clear search", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
        } else if (onMenu != null) {
            IconButton(onClick = onMenu) {
                Icon(Icons.Outlined.Menu, contentDescription = "Open menu")
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        actions()
    }
}

@Composable
fun TonalAction(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        modifier = modifier
            .clip(OrbitShapes.pill)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .pressScale(onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrbitRefresh(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val state = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
        state = state,
        indicator = {
            if (refreshing || state.distanceFraction > 0f) {
                androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                    state = state,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        },
        content = content,
    )
}

@Composable
private fun skeletonBrush(): Brush {
    val orbit = LocalOrbitColors.current
    val transition = rememberInfiniteTransition(label = "skeleton")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Restart),
        label = "skeleton-shift",
    )
    val start = -300f + shift * 900f
    return Brush.linearGradient(
        colors = listOf(orbit.skeleton, orbit.skeletonHighlight, orbit.skeleton),
        start = Offset(start, 0f),
        end = Offset(start + 300f, 120f),
    )
}

@Composable
fun SkeletonBlock(modifier: Modifier = Modifier, shape: RoundedCornerShape = OrbitShapes.small) {
    Box(modifier.clip(shape).background(skeletonBrush()))
}

@Composable
fun SkeletonList(rows: Int = 5, modifier: Modifier = Modifier, includeHero: Boolean = false) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (includeHero) {
            SkeletonBlock(Modifier.fillMaxWidth().height(132.dp).padding(bottom = 10.dp), OrbitShapes.extraLarge)
        }
        repeat(rows) { index ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(OrbitShapes.segment(index, rows))
                    .background(LocalOrbitColors.current.groupedSurface)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkeletonBlock(Modifier.size(38.dp), OrbitShapes.medium)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBlock(Modifier.fillMaxWidth(0.55f).height(12.dp))
                    SkeletonBlock(Modifier.fillMaxWidth(0.8f).height(10.dp))
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SkeletonBlock(Modifier.width(64.dp).height(12.dp))
                    SkeletonBlock(Modifier.width(44.dp).height(10.dp))
                }
            }
        }
    }
}

@Composable
fun SkeletonScreen(includeHero: Boolean = true) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        SkeletonList(rows = 6, includeHero = includeHero)
    }
}

data class AllocationSlice(val label: String, val amount: BigDecimal, val color: Color)

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun AllocationBar(slices: List<AllocationSlice>, onHero: Boolean = false) {
    val total = slices.fold(BigDecimal.ZERO) { acc, slice -> acc + slice.amount.max(BigDecimal.ZERO) }
    if (total.signum() <= 0) return
    val visible = slices.filter { it.amount.signum() > 0 }
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(OrbitShapes.pill),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            visible.forEach { slice ->
                val fraction = slice.amount.toFloat() / total.toFloat()
                val animated by animateFloatAsState(fraction.coerceIn(0.02f, 1f), OrbitMotion.spatial(), label = "allocation")
                Box(
                    Modifier
                        .weight(animated.coerceAtLeast(0.02f))
                        .fillMaxHeight()
                        .background(if (onHero) slice.color else slice.color),
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            visible.forEach { slice ->
                val pct = slice.amount.multiply(BigDecimal(100)).divide(total, 0, java.math.RoundingMode.HALF_UP)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(slice.color))
                    Text(
                        "${slice.label} $pct%",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (onHero) LocalOrbitColors.current.onHero else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun OrbitCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(OrbitShapes.large)
            .background(LocalOrbitColors.current.groupedSurface)
            .padding(14.dp),
        content = content,
    )
}
