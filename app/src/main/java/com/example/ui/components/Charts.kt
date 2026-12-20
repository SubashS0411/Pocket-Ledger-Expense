package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.CategoryTotal
import com.example.domain.MoneyUtils
import com.example.domain.TimelineBucket
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Interactive animated Donut / Pie chart for category spending breakdown.
 * Tap any slice or legend item to highlight it and inspect its exact amount and share.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveDonutChart(
    categoryTotals: List<CategoryTotal>,
    totalPaise: Long,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    var selectedCategoryId by remember(categoryTotals) { mutableStateOf<String?>(null) }

    var animTarget by remember(categoryTotals) { mutableFloatStateOf(0f) }
    LaunchedEffect(categoryTotals) { animTarget = 1f }
    val sweepProgress by animateFloatAsState(
        targetValue = animTarget,
        animationSpec = tween(durationMillis = 650),
        label = "donut_sweep"
    )

    val selectedItem = remember(categoryTotals, selectedCategoryId) {
        categoryTotals.firstOrNull { it.categoryId == selectedCategoryId }
    }

    if (categoryTotals.isEmpty() || totalPaise <= 0L) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(190.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "No category spending yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    // Precompute angle ranges matching drawing order (-90° start clockwise)
    val slices = remember(categoryTotals, totalPaise) {
        var cursor = 0f
        categoryTotals.map { item ->
            val rawSweep = (item.totalPaise.toDouble() / totalPaise.toDouble() * 360.0).toFloat()
            val start = cursor
            cursor += rawSweep
            Triple(item, start, rawSweep)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_donut_chart"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(216.dp),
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
                            if (distance in radius * 0.45f..radius * 1.08f) {
                                // Convert tap angle to 0..360 starting at top (-90°)
                                var angle = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat() + 90f
                                if (angle < 0f) angle += 360f
                                val hit = slices.firstOrNull { (_, start, sweep) ->
                                    angle >= start && angle < start + sweep
                                }?.first
                                selectedCategoryId = if (hit?.categoryId == selectedCategoryId) null else hit?.categoryId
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

                // Soft background ring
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
                    val isSelected = selectedCategoryId == item.categoryId
                    val isDimmed = selectedCategoryId != null && !isSelected
                    val (fg, _) = semantic.categoryTint(item.categoryId)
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

            // Center readout
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 24.dp)
            ) {
                if (selectedItem != null) {
                    val (fg, _) = semantic.categoryTint(selectedItem.categoryId)
                    Text(
                        text = selectedItem.categoryName.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = MoneyUtils.formatInr(selectedItem.totalPaise, includeDecimals = false),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Text(
                        text = "${selectedItem.percentage.roundToInt()}% · ${selectedItem.transactionCount} txn${if (selectedItem.transactionCount == 1) "" else "s"}",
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
                        text = "Tap slice",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Interactive Legend Chips
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            categoryTotals.forEach { item ->
                val (fg, bg) = semantic.categoryTint(item.categoryId)
                val isSelected = selectedCategoryId == item.categoryId
                Surface(
                    onClick = {
                        selectedCategoryId = if (isSelected) null else item.categoryId
                    },
                    shape = RoundedCornerShape(20.dp),
                    color = if (isSelected) bg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(fg)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${item.categoryName} ${item.percentage.roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (isSelected) fg else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

/**
 * Rounded multi-color stacked horizontal bar chart (inspired by History reference screenshot)
 * displaying proportional spending shares across categories with a crisp dot legend.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StackedCategoryBarCard(
    totalPaise: Long,
    categoryTotals: List<CategoryTotal>,
    label: String = "Total Spend",
    modifier: Modifier = Modifier
) {
    if (categoryTotals.isEmpty() || totalPaise <= 0L) return
    val semantic = LocalLedgerColors.current

    LedgerCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = MoneyUtils.formatInr(totalPaise),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Segmented rounded horizontal bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                categoryTotals.forEach { item ->
                    val (fg, _) = semantic.categoryTint(item.categoryId)
                    val w = (item.totalPaise.toFloat() / totalPaise.toFloat()).coerceAtLeast(0.05f)
                    Box(
                        modifier = Modifier
                            .weight(w)
                            .height(14.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(fg)
                    )
                }
            }

            // Clean dot legend
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categoryTotals.forEach { item ->
                    val (fg, _) = semantic.categoryTint(item.categoryId)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(fg)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = item.categoryName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean animated vertical bar chart for Daily / Weekly / Monthly timelines.
 */
@Composable
fun SpendingBarChart(
    buckets: List<TimelineBucket>,
    modifier: Modifier = Modifier
) {
    val maxPaise = remember(buckets) { buckets.maxOfOrNull { it.totalPaise } ?: 0L }
    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val gridColor = MaterialTheme.colorScheme.outline

    var animTarget by remember(buckets) { mutableFloatStateOf(0f) }
    LaunchedEffect(buckets) { animTarget = 1f }
    val barProgress by animateFloatAsState(
        targetValue = animTarget,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "bar_growth"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (maxPaise == 0L) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No spending recorded in this period",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
            ) {
                val count = buckets.size.coerceAtLeast(1)
                val slotWidth = size.width / count
                val barWidth = (slotWidth * 0.54f).coerceAtMost(42.dp.toPx())
                val chartHeight = size.height - 6.dp.toPx()

                drawLine(
                    color = gridColor,
                    start = Offset(0f, chartHeight),
                    end = Offset(size.width, chartHeight),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = gridColor.copy(alpha = 0.5f),
                    start = Offset(0f, chartHeight / 2f),
                    end = Offset(size.width, chartHeight / 2f),
                    strokeWidth = 1.dp.toPx()
                )

                buckets.forEachIndexed { index, bucket ->
                    val centerX = slotWidth * index + slotWidth / 2f
                    val left = centerX - barWidth / 2f
                    drawRoundRect(
                        color = trackColor.copy(alpha = 0.55f),
                        topLeft = Offset(left, 0f),
                        size = Size(barWidth, chartHeight),
                        cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                    )
                    if (bucket.totalPaise > 0L) {
                        val ratio = (bucket.totalPaise.toFloat() / maxPaise.toFloat()).coerceIn(0.06f, 1f)
                        val barHeight = chartHeight * ratio * barProgress
                        drawRoundRect(
                            color = primaryColor,
                            topLeft = Offset(left, chartHeight - barHeight),
                            size = Size(barWidth, barHeight),
                            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            buckets.forEach { bucket ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = bucket.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (bucket.totalPaise > 0L) {
                        Text(
                            text = "₹${bucket.totalPaise / 100L}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive 3D-perspective isometric prism bar chart built natively with Compose Canvas
 * (60fps offline, drag left/right to tilt viewing angle with smooth lighting & ground shadows).
 */
@Composable
fun Isometric3DBarChart(
    categoryTotals: List<CategoryTotal>,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    val maxPaise = remember(categoryTotals) { categoryTotals.maxOfOrNull { it.totalPaise } ?: 0L }
    var targetTilt by remember { mutableFloatStateOf(0.55f) }
    val tilt by animateFloatAsState(
        targetValue = targetTilt,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "iso_tilt"
    )
    var animTarget by remember(categoryTotals) { mutableFloatStateOf(0f) }
    LaunchedEffect(categoryTotals) { animTarget = 1f }
    val heightProgress by animateFloatAsState(
        targetValue = animTarget,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "iso_growth"
    )

    if (categoryTotals.isEmpty() || maxPaise <= 0L) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(190.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Add expenses to explore 3D category bars",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val floorColor = MaterialTheme.colorScheme.surfaceVariant
    val shadowColor = MaterialTheme.colorScheme.onBackground.copy(alpha = if (semantic.isDark) 0.35f else 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("reports_3d_chart"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        targetTilt = 0.25f + ratio * 0.7f
                    }
                }
        ) {
            val count = categoryTotals.size.coerceAtLeast(1)
            val baseY = size.height - 28.dp.toPx()
            val maxBarHeight = size.height - 62.dp.toPx()
            val slotW = (size.width - 28.dp.toPx()) / count
            val barW = (slotW * 0.52f).coerceAtMost(48.dp.toPx())
            val depthX = barW * (0.28f + tilt * 0.24f)
            val depthY = barW * (0.22f + tilt * 0.16f)

            // Studio perspective ground plane
            val floorPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(10.dp.toPx(), baseY + 6.dp.toPx())
                lineTo(size.width - 10.dp.toPx(), baseY + 6.dp.toPx())
                lineTo(size.width - 10.dp.toPx() + depthX * 0.5f, baseY - depthY * 1.15f)
                lineTo(10.dp.toPx() + depthX * 0.5f, baseY - depthY * 1.15f)
                close()
            }
            drawPath(floorPath, color = floorColor.copy(alpha = 0.65f))

            categoryTotals.forEachIndexed { idx, item ->
                val (baseColor, _) = semantic.categoryTint(item.categoryId)
                val centerX = 14.dp.toPx() + slotW * idx + slotW / 2f
                val left = centerX - barW / 2f
                val ratio = (item.totalPaise.toFloat() / maxPaise.toFloat()).coerceIn(0.08f, 1f)
                val h = maxBarHeight * ratio * heightProgress
                val topY = baseY - h

                // Soft contact shadow ellipse
                drawOval(
                    color = shadowColor,
                    topLeft = Offset(left - 2.dp.toPx(), baseY - 2.dp.toPx()),
                    size = Size(barW + depthX * 0.85f, 12.dp.toPx())
                )

                // Front face
                val frontPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(left, topY)
                    lineTo(left + barW, topY)
                    lineTo(left + barW, baseY)
                    lineTo(left, baseY)
                    close()
                }
                drawPath(frontPath, color = baseColor)

                // Right side face (shaded darker for studio key-light contrast)
                val rightFace = androidx.compose.ui.graphics.Path().apply {
                    moveTo(left + barW, topY)
                    lineTo(left + barW + depthX, topY - depthY)
                    lineTo(left + barW + depthX, baseY - depthY)
                    lineTo(left + barW, baseY)
                    close()
                }
                drawPath(
                    rightFace,
                    color = androidx.compose.ui.graphics.Color(
                        red = (baseColor.red * 0.72f).coerceIn(0f, 1f),
                        green = (baseColor.green * 0.72f).coerceIn(0f, 1f),
                        blue = (baseColor.blue * 0.72f).coerceIn(0f, 1f),
                        alpha = 1f
                    )
                )

                // Top face (lit highlight)
                val topFace = androidx.compose.ui.graphics.Path().apply {
                    moveTo(left, topY)
                    lineTo(left + depthX, topY - depthY)
                    lineTo(left + barW + depthX, topY - depthY)
                    lineTo(left + barW, topY)
                    close()
                }
                drawPath(
                    topFace,
                    color = androidx.compose.ui.graphics.Color(
                        red = (baseColor.red + (1f - baseColor.red) * 0.28f).coerceIn(0f, 1f),
                        green = (baseColor.green + (1f - baseColor.green) * 0.28f).coerceIn(0f, 1f),
                        blue = (baseColor.blue + (1f - baseColor.blue) * 0.28f).coerceIn(0f, 1f),
                        alpha = 1f
                    )
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            categoryTotals.forEach { item ->
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = item.categoryName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "₹${item.totalPaise / 100L}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
        Text(
            text = "Tap across the stage to shift the 3D angle",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
