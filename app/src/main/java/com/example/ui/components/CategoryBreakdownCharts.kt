package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.CategoryBreakdownItem
import com.example.domain.MoneyUtils
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Reusable Compose Canvas horizontal spending bar with a crisp vertical budget limit marker.
 * Scales against max(spent, budget) when budgeted so overspending pushes past the marker tick.
 */
@Composable
fun CategoryBudgetBarCanvas(
    barFraction: Float,
    markerFraction: Float?,
    fillColor: Color,
    isExceeded: Boolean,
    isNearLimit: Boolean,
    modifier: Modifier = Modifier,
    barHeight: Dp = 10.dp
) {
    val semantic = LocalLedgerColors.current
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val markerColor = when {
        isExceeded -> semantic.budgetOver
        isNearLimit -> semantic.budgetWarning
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    }

    var targetProgress by remember(barFraction) { mutableFloatStateOf(0f) }
    LaunchedEffect(barFraction) { targetProgress = barFraction.coerceIn(0f, 1f) }
    val animatedFill by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 520),
        label = "cat_bar_fill"
    )

    val canvasHeight = barHeight + 8.dp
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(canvasHeight)
    ) {
        val barPx = barHeight.toPx()
        val topY = (size.height - barPx) / 2f
        val corner = CornerRadius(barPx / 2f, barPx / 2f)

        // Track
        drawRoundRect(
            color = trackColor,
            topLeft = Offset(0f, topY),
            size = Size(size.width, barPx),
            cornerRadius = corner
        )

        // Animated value bar
        val fillW = (size.width * animatedFill).coerceAtLeast(if (barFraction > 0f) barPx * 0.6f else 0f)
        if (fillW > 0f) {
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(0f, topY),
                size = Size(fillW.coerceAtMost(size.width), barPx),
                cornerRadius = corner
            )
        }

        // Budget limit vertical marker tick
        if (markerFraction != null) {
            val strokeW = 2.5.dp.toPx()
            val clampedX = (size.width * markerFraction.coerceIn(0f, 1f))
                .coerceIn(strokeW, size.width - strokeW)
            drawLine(
                color = markerColor,
                start = Offset(clampedX, 0f),
                end = Offset(clampedX, size.height),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Full interactive Category Breakdown combining an animated Compose Canvas Donut ring
 * with synchronized horizontal budget-marked bars, inline subcategory drill-down, and
 * a one-tap "View in History" deep-link.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryBreakdownChartCard(
    breakdowns: List<CategoryBreakdownItem>,
    totalPaise: Long,
    monthLabel: String,
    onViewCategoryInHistory: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    var selectedCategoryId by remember(breakdowns, monthLabel) { mutableStateOf<String?>(null) }

    var animTarget by remember(breakdowns, monthLabel) { mutableFloatStateOf(0f) }
    LaunchedEffect(breakdowns, monthLabel) { animTarget = 1f }
    val sweepProgress by animateFloatAsState(
        targetValue = animTarget,
        animationSpec = tween(durationMillis = 620),
        label = "breakdown_donut_sweep"
    )

    val selectedItem = remember(breakdowns, selectedCategoryId) {
        breakdowns.firstOrNull { it.categoryTotal.categoryId == selectedCategoryId }
    }

    if (breakdowns.isEmpty() || totalPaise <= 0L) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(190.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No category spending in $monthLabel yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val slices = remember(breakdowns, totalPaise) {
        var cursor = 0f
        breakdowns.map { item ->
            val rawSweep = (item.categoryTotal.totalPaise.toDouble() / totalPaise.toDouble() * 360.0).toFloat()
            val start = cursor
            cursor += rawSweep
            Triple(item, start, rawSweep)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_category_breakdown_chart"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Animated Interactive Donut Ring
        Box(
            modifier = Modifier
                .size(216.dp)
                .align(Alignment.CenterHorizontally),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(204.dp)
                    .pointerInput(slices) {
                        detectTapGestures { offset ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = offset.x - cx
                            val dy = offset.y - cy
                            val distance = hypot(dx, dy)
                            val radius = minOf(size.width, size.height) / 2f
                            if (distance in radius * 0.44f..radius * 1.08f) {
                                var angle = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat() + 90f
                                if (angle < 0f) angle += 360f
                                val hit = slices.firstOrNull { (_, start, sweep) ->
                                    angle >= start && angle < start + sweep
                                }?.first
                                val hitId = hit?.categoryTotal?.categoryId
                                selectedCategoryId = if (hitId == selectedCategoryId) null else hitId
                            } else {
                                selectedCategoryId = null
                            }
                        }
                    }
            ) {
                val baseStroke = 26.dp.toPx()
                val activeStroke = 34.dp.toPx()
                val inset = activeStroke / 2f + 2.dp.toPx()
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)

                drawArc(
                    color = trackColor.copy(alpha = 0.65f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = baseStroke)
                )

                val gap = if (slices.size > 1) 2.5f else 0f
                slices.forEach { (item, startAngle, rawSweep) ->
                    val catId = item.categoryTotal.categoryId
                    val isSelected = selectedCategoryId == catId
                    val isDimmed = selectedCategoryId != null && !isSelected
                    val (fg, _) = semantic.categoryTint(catId)
                    val color = if (isDimmed) fg.copy(alpha = 0.28f) else fg
                    val sweep = ((rawSweep - gap) * sweepProgress).coerceAtLeast(0.5f)
                    drawArc(
                        color = color,
                        startAngle = -90f + startAngle + gap / 2f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(
                            width = if (isSelected) activeStroke else baseStroke,
                            cap = StrokeCap.Butt
                        )
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                if (selectedItem != null) {
                    val ct = selectedItem.categoryTotal
                    val (fg, _) = semantic.categoryTint(ct.categoryId)
                    Text(
                        text = ct.categoryName.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = MoneyUtils.formatInr(ct.totalPaise, includeDecimals = false),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "${ct.percentage.roundToInt()}% · ${ct.transactionCount} txn${if (ct.transactionCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "TOTAL SPEND",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = MoneyUtils.formatInr(totalPaise, includeDecimals = false),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "Tap slice or bar",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    )
                }
            }
        }

        // 2. Legend Chips
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            breakdowns.forEach { item ->
                val ct = item.categoryTotal
                val (fg, bg) = semantic.categoryTint(ct.categoryId)
                val isSelected = selectedCategoryId == ct.categoryId
                Surface(
                    onClick = { selectedCategoryId = if (isSelected) null else ct.categoryId },
                    shape = RoundedCornerShape(20.dp),
                    color = if (isSelected) bg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = if (isSelected) BorderStroke(1.dp, fg.copy(alpha = 0.7f)) else null,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("breakdown_legend_${ct.categoryId}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(fg)
                        )
                        Text(
                            text = "${ct.categoryName} ${ct.percentage.roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) fg else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

        // 3. Budget Marker Legend (shown when any category has a monthly limit)
        if (breakdowns.any { it.budgetLimitPaise != null }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(12.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f))
                )
                Text(
                    text = "Vertical tick marks each category's monthly INR budget limit",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 4. Horizontal Category Bars + Inline Subcategory Drill-down
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            breakdowns.forEach { item ->
                val ct = item.categoryTotal
                val (fg, bg) = semantic.categoryTint(ct.categoryId)
                val isSelected = selectedCategoryId == ct.categoryId
                val barColor = when {
                    item.isExceeded -> semantic.budgetOver
                    item.isNearLimit -> semantic.budgetWarning
                    else -> fg
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isSelected) {
                        bg.copy(alpha = if (semantic.isDark) 0.4f else 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = if (isSelected) {
                        BorderStroke(1.dp, fg.copy(alpha = 0.55f))
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            selectedCategoryId = if (isSelected) null else ct.categoryId
                        }
                        .testTag("breakdown_bar_${ct.categoryId}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CategoryIconBadge(
                                mainCategoryId = ct.categoryId,
                                iconKey = ct.icon,
                                sizeDp = 34
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ct.categoryName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val budgetNote = when {
                                    item.budgetLimitPaise != null && item.isExceeded -> {
                                        val over = ct.totalPaise - item.budgetLimitPaise
                                        "Over by ${MoneyUtils.formatInr(over, includeDecimals = false)}"
                                    }
                                    item.budgetLimitPaise != null && item.isNearLimit -> {
                                        "${item.utilizationPercent?.roundToInt() ?: 80}% of ${MoneyUtils.formatInr(item.budgetLimitPaise, includeDecimals = false)}"
                                    }
                                    item.budgetLimitPaise != null -> {
                                        "Limit ${MoneyUtils.formatInr(item.budgetLimitPaise, includeDecimals = false)}"
                                    }
                                    else -> "${ct.transactionCount} txn${if (ct.transactionCount == 1) "" else "s"}"
                                }
                                Text(
                                    text = budgetNote,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = when {
                                        item.isExceeded -> semantic.budgetOver
                                        item.isNearLimit -> semantic.budgetWarning
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = MoneyUtils.formatInr(ct.totalPaise, includeDecimals = false),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${ct.percentage.roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (isSelected) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (isSelected) "Collapse subcategories" else "Expand subcategories",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        CategoryBudgetBarCanvas(
                            barFraction = item.barFraction,
                            markerFraction = item.budgetMarkerFraction,
                            fillColor = barColor,
                            isExceeded = item.isExceeded,
                            isNearLimit = item.isNearLimit
                        )

                        AnimatedVisibility(
                            visible = isSelected,
                            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                            exit = fadeOut(tween(140)) + shrinkVertically(tween(180))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(color = fg.copy(alpha = 0.25f))
                                item.subcategories.forEach { sub ->
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${sub.label} (${sub.transactionCount})",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "${MoneyUtils.formatInr(sub.totalPaise, includeDecimals = false)} · ${sub.percentageWithinCategory.roundToInt()}%",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.Medium
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(5.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth((sub.percentageWithinCategory / 100f).coerceIn(0f, 1f))
                                                    .height(5.dp)
                                                    .clip(CircleShape)
                                                    .background(fg.copy(alpha = 0.85f))
                                            )
                                        }
                                    }
                                }
                                TextButton(
                                    onClick = { onViewCategoryInHistory(ct.categoryId) },
                                    modifier = Modifier
                                        .align(Alignment.End)
                                        .heightIn(min = 48.dp)
                                        .testTag("breakdown_view_history_${ct.categoryId}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("View in History")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact monthly breakdown card for Home: mini Compose Canvas donut ring paired with
 * top category horizontal bars + budget limit markers and a "Full Report" link.
 */
@Composable
fun CompactMonthlyBreakdownCard(
    breakdowns: List<CategoryBreakdownItem>,
    totalPaise: Long,
    onOpenFullReport: () -> Unit,
    onCategoryClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val topItems = remember(breakdowns) { breakdowns.take(4) }

    var animTarget by remember(breakdowns) { mutableFloatStateOf(0f) }
    LaunchedEffect(breakdowns) { animTarget = 1f }
    val sweepProgress by animateFloatAsState(
        targetValue = animTarget,
        animationSpec = tween(durationMillis = 560),
        label = "home_mini_donut"
    )

    LedgerCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_compact_breakdown_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "This Month Breakdown",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = onOpenFullReport,
                    modifier = Modifier.testTag("home_breakdown_full_report_btn")
                ) {
                    Text("Full Report")
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Mini Donut Ring
                Box(
                    modifier = Modifier.size(96.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(92.dp)) {
                        val stroke = 14.dp.toPx()
                        val inset = stroke / 2f + 1.dp.toPx()
                        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                        val topLeft = Offset(inset, inset)
                        drawArc(
                            color = trackColor.copy(alpha = 0.7f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = stroke)
                        )
                        val gap = if (breakdowns.size > 1) 3f else 0f
                        var cursor = 0f
                        breakdowns.forEach { item ->
                            val raw = if (totalPaise > 0L) {
                                (item.categoryTotal.totalPaise.toDouble() / totalPaise.toDouble() * 360.0).toFloat()
                            } else 0f
                            val (fg, _) = semantic.categoryTint(item.categoryTotal.categoryId)
                            drawArc(
                                color = fg,
                                startAngle = -90f + cursor + gap / 2f,
                                sweepAngle = ((raw - gap) * sweepProgress).coerceAtLeast(0.5f),
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Butt)
                            )
                            cursor += raw
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${breakdowns.size}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (breakdowns.size == 1) "cat" else "cats",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Top Category Mini Bars with Budget Markers
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    topItems.forEach { item ->
                        val ct = item.categoryTotal
                        val (fg, _) = semantic.categoryTint(ct.categoryId)
                        val fillColor = when {
                            item.isExceeded -> semantic.budgetOver
                            item.isNearLimit -> semantic.budgetWarning
                            else -> fg
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onCategoryClick(ct.categoryId) }
                                .padding(vertical = 2.dp)
                                .testTag("home_breakdown_bar_${ct.categoryId}"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ct.categoryName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${MoneyUtils.formatInr(ct.totalPaise, includeDecimals = false)} · ${ct.percentage.roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = if (item.isExceeded) semantic.budgetOver else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            CategoryBudgetBarCanvas(
                                barFraction = item.barFraction,
                                markerFraction = item.budgetMarkerFraction,
                                fillColor = fillColor,
                                isExceeded = item.isExceeded,
                                isNearLimit = item.isNearLimit,
                                barHeight = 6.dp
                            )
                        }
                    }
                }
            }
        }
    }
}
