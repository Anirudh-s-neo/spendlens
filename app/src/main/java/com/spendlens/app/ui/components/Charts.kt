@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.spendlens.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendlens.app.domain.Category
import com.spendlens.app.domain.CategorySlice
import com.spendlens.app.domain.TimeBucket
import com.spendlens.app.ui.theme.Ink
import com.spendlens.app.ui.theme.StackOther
import com.spendlens.app.ui.theme.StackPalette
import com.spendlens.app.util.Money
import androidx.compose.ui.graphics.drawscope.DrawScope

/** A bar whose data-end is rounded and whose baseline end is square. */
private fun DrawScope.drawValueBar(
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    color: Color,
    radius: Float,
    roundEnd: BarEnd,
) {
    if (width <= 0f || height <= 0f) return
    val r = minOf(radius, height / 2f, width)
    val rect = Rect(left, top, left + width, top + height)
    val rounded = when (roundEnd) {
        BarEnd.RIGHT -> RoundRect(
            rect,
            topLeft = CornerRadius.Zero,
            topRight = CornerRadius(r, r),
            bottomRight = CornerRadius(r, r),
            bottomLeft = CornerRadius.Zero,
        )
        BarEnd.TOP -> RoundRect(
            rect,
            topLeft = CornerRadius(r, r),
            topRight = CornerRadius(r, r),
            bottomRight = CornerRadius.Zero,
            bottomLeft = CornerRadius.Zero,
        )
        BarEnd.NONE -> RoundRect(rect, CornerRadius.Zero)
    }
    drawPath(Path().apply { addRoundRect(rounded) }, color)
}

private enum class BarEnd { RIGHT, TOP, NONE }

/**
 * Category breakdown as horizontal bars in a single colour.
 *
 * Deliberately not a 12-colour donut: a single series needs no colour encoding, and
 * the category name sits directly on each row, so identity never depends on hue.
 */
@Composable
fun CategoryBars(
    slices: List<CategorySlice>,
    modifier: Modifier = Modifier,
    maxRows: Int = 12,
    onRowClick: (Category) -> Unit = {},
) {
    if (slices.isEmpty()) {
        EmptyChart("No spending in this period", modifier)
        return
    }
    val rows = slices.take(maxRows)
    val maxValue = rows.maxOf { it.totalPaise }.coerceAtLeast(1L)

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        rows.forEach { slice ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .pointerInput(slice.category) {
                        detectTapGestures { onRowClick(slice.category) }
                    },
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(slice.category.tint),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        slice.category.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Ink.Primary,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        Money.format(slice.totalPaise),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Ink.Primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${(slice.share * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Ink.Muted,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Canvas(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                ) {
                    // Recessive track, then the value bar on top.
                    drawValueBar(0f, 0f, size.width, size.height, Ink.Hairline, 3.dp.toPx(), BarEnd.RIGHT)
                    val w = size.width * (slice.totalPaise.toFloat() / maxValue)
                    drawValueBar(0f, 0f, w, size.height, Ink.Accent, 3.dp.toPx(), BarEnd.RIGHT)
                }
            }
        }
    }
}

/**
 * Monthly spend as a stacked column chart.
 *
 * Segments are separated by a 2px surface gap so adjacent fills stay readable, and
 * the category-to-colour mapping is passed in from all-time totals so changing the
 * filter never repaints the surviving series.
 */
@Composable
fun MonthlyStackedBars(
    buckets: List<TimeBucket>,
    stackOrder: List<Category>,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 180.dp,
) {
    if (buckets.isEmpty()) {
        EmptyChart("Not enough history yet", modifier)
        return
    }
    var selected by remember(buckets.size) { mutableIntStateOf(-1) }
    val maxValue = buckets.maxOf { it.totalPaise }.coerceAtLeast(1L)
    val density = LocalDensity.current
    val colorFor: (Category) -> Color = { c ->
        val i = stackOrder.indexOf(c)
        if (i >= 0 && i < StackPalette.size) StackPalette[i] else StackOther
    }

    Column(modifier.fillMaxWidth()) {
        // Tapped-bar read-out sits above the plot so it never covers the marks.
        val active = buckets.getOrNull(selected)
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                active?.let { "${it.label} · ${Money.format(it.totalPaise)}" }
                    ?: "Tap a month for its total",
                style = MaterialTheme.typography.labelSmall,
                color = if (active != null) Ink.Primary else Ink.Muted,
            )
        }

        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(buckets.size) {
                    detectTapGestures { offset: Offset ->
                        val slot = size.width / buckets.size.toFloat()
                        val idx = (offset.x / slot).toInt().coerceIn(0, buckets.size - 1)
                        selected = if (selected == idx) -1 else idx
                    }
                },
        ) {
            val gapPx = with(density) { 2.dp.toPx() }
            val slot = size.width / buckets.size
            val barWidth = (slot * 0.56f).coerceAtMost(with(density) { 28.dp.toPx() })
            val radius = with(density) { 4.dp.toPx() }
            val baseline = size.height

            // Recessive gridline at the top of the scale.
            drawLine(
                Ink.Hairline,
                Offset(0f, 0f),
                Offset(size.width, 0f),
                strokeWidth = with(density) { 1.dp.toPx() },
            )

            buckets.forEachIndexed { index, bucket ->
                val cx = slot * index + slot / 2f
                val left = cx - barWidth / 2f
                val fullHeight = (bucket.totalPaise.toFloat() / maxValue) * (size.height - 8f)
                if (fullHeight <= 0f) return@forEachIndexed

                val parts = if (bucket.byCategory.isEmpty()) {
                    listOf(Category.OTHER to bucket.totalPaise)
                } else {
                    // Draw in stack order, with Other last so it sits at the base.
                    stackOrder.mapNotNull { c ->
                        bucket.byCategory[c]?.takeIf { it > 0 }?.let { c to it }
                    } + listOfNotNull(
                        bucket.byCategory[Category.OTHER]?.takeIf { it > 0 }
                            ?.let { Category.OTHER to it },
                    )
                }

                var cursorY = baseline
                val dim = selected >= 0 && selected != index
                parts.forEachIndexed { partIndex, (category, value) ->
                    val segH = (value.toFloat() / bucket.totalPaise) * fullHeight
                    if (segH <= 0.5f) return@forEachIndexed
                    val top = cursorY - segH
                    val isTop = partIndex == parts.lastIndex
                    val base = colorFor(category)
                    drawValueBar(
                        left = left,
                        top = top,
                        width = barWidth,
                        height = segH - if (isTop) 0f else gapPx,
                        color = if (dim) base.copy(alpha = 0.3f) else base,
                        radius = radius,
                        roundEnd = if (isTop) BarEnd.TOP else BarEnd.NONE,
                    )
                    cursorY = top
                }
            }
        }

        // X labels: every bar when there is room, else every other one.
        val step = if (buckets.size > 8) 2 else 1
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            buckets.forEachIndexed { index, bucket ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (index % step == 0) {
                        Text(
                            bucket.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (index == selected) Ink.Primary else Ink.Muted,
                        )
                    }
                }
            }
        }

        if (stackOrder.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            ChartLegend(stackOrder, colorFor)
        }
    }
}

/** Legend is always present for a multi-series chart, so identity is never colour-only. */
@Composable
private fun ChartLegend(order: List<Category>, colorFor: (Category) -> Color) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        (order + Category.OTHER).forEach { category ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colorFor(category)),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Ink.Secondary,
                )
            }
        }
    }
}

/**
 * Daily spend as a single-series column chart. Only the peak is labelled directly -
 * a number on every column is noise, not information.
 */
@Composable
fun DailyTrendBars(
    buckets: List<TimeBucket>,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 120.dp,
) {
    if (buckets.isEmpty()) {
        EmptyChart("No spending in this period", modifier)
        return
    }
    var selected by remember(buckets.size) { mutableIntStateOf(-1) }
    val maxValue = buckets.maxOf { it.totalPaise }.coerceAtLeast(1L)
    val peakIndex = buckets.indexOfFirst { it.totalPaise == maxValue }
    val density = LocalDensity.current
    val active = buckets.getOrNull(selected) ?: buckets.getOrNull(peakIndex)

    Column(modifier.fillMaxWidth()) {
        Text(
            active?.let {
                val prefix = if (selected >= 0) "" else "Peak · "
                "$prefix${it.label} · ${Money.format(it.totalPaise)}"
            } ?: "",
            style = MaterialTheme.typography.labelSmall,
            color = Ink.Secondary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(buckets.size) {
                    detectTapGestures { offset: Offset ->
                        val slot = size.width / buckets.size.toFloat()
                        val idx = (offset.x / slot).toInt().coerceIn(0, buckets.size - 1)
                        selected = if (selected == idx) -1 else idx
                    }
                },
        ) {
            val slot = size.width / buckets.size
            val barWidth = (slot * 0.6f).coerceAtLeast(1.5f)
            val radius = with(density) { 3.dp.toPx() }

            buckets.forEachIndexed { index, bucket ->
                if (bucket.totalPaise <= 0L) return@forEachIndexed
                val h = (bucket.totalPaise.toFloat() / maxValue) * size.height
                val left = slot * index + (slot - barWidth) / 2f
                val isActive = index == selected || (selected < 0 && index == peakIndex)
                drawValueBar(
                    left = left,
                    top = size.height - h,
                    width = barWidth,
                    height = h,
                    color = if (isActive) Ink.Accent else Ink.Accent.copy(alpha = 0.42f),
                    radius = radius,
                    roundEnd = BarEnd.TOP,
                )
            }
            // Baseline, kept recessive.
            drawLine(
                Ink.Hairline,
                Offset(0f, size.height),
                Offset(size.width, size.height),
                strokeWidth = with(density) { 1.dp.toPx() },
            )
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(
                buckets.first().label,
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
            Spacer(Modifier.weight(1f))
            Text(
                buckets.last().label,
                style = MaterialTheme.typography.labelSmall,
                color = Ink.Muted,
            )
        }
    }
}

/** Budget progress with an 80% marker; colour is paired with a label, never alone. */
@Composable
fun BudgetMeter(
    spentPaise: Long,
    limitPaise: Long,
    modifier: Modifier = Modifier,
) {
    val ratio = if (limitPaise <= 0) 0f else (spentPaise.toFloat() / limitPaise)
    val barColor = when {
        ratio >= 1f -> Ink.Critical
        ratio >= 0.8f -> Ink.Warning
        else -> Ink.Accent
    }
    val density = LocalDensity.current
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        val radius = with(density) { 4.dp.toPx() }
        drawValueBar(0f, 0f, size.width, size.height, Ink.Hairline, radius, BarEnd.RIGHT)
        drawValueBar(
            0f, 0f,
            size.width * ratio.coerceIn(0f, 1f),
            size.height,
            barColor,
            radius,
            BarEnd.RIGHT,
        )
        // 80% threshold tick, drawn in the surface colour so it reads as a notch.
        val x = size.width * 0.8f
        drawLine(
            Ink.Surface,
            Offset(x, 0f),
            Offset(x, size.height),
            strokeWidth = with(density) { 2.dp.toPx() },
        )
    }
}

@Composable
private fun EmptyChart(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(96.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Ink.Muted)
    }
}
