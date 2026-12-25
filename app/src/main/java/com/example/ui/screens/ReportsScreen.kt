package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.BusCommuteSummary
import com.example.domain.DateTimeUtils
import com.example.domain.FoodSpendingSummary
import com.example.domain.MoneyUtils
import com.example.domain.ReportsSummary
import com.example.domain.YearMonthKey
import com.example.ui.components.BudgetProgressCard
import com.example.ui.components.BudgetRingGaugeCard
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.EmptyLedgerState
import com.example.ui.components.HeaderThemeToggleSwitch
import com.example.ui.components.InteractiveDonutChart
import com.example.ui.components.Isometric3DBarChart
import com.example.ui.components.LedgerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedPillControl
import com.example.ui.components.SpendingBarChart
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyMediumStyle
import com.example.ui.viewmodel.HealthScoreUiState
import com.example.ui.viewmodel.SpendingHealthScore
import kotlin.math.roundToInt

private enum class ChartViewMode(val label: String) {
    DONUT("Donut"),
    TIMELINE("Timeline"),
    ISOMETRIC_3D("3D Bars")
}

private enum class ChartTimeframe(val label: String) {
    DAILY("Daily"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly")
}

@Composable
fun ReportsScreen(
    summary: ReportsSummary,
    onSelectMonth: (YearMonthKey) -> Unit,
    onManageBudgets: () -> Unit,
    healthState: HealthScoreUiState = HealthScoreUiState.Idle,
    onRunHealthCheck: () -> Unit = {},
    onOpenAssistant: () -> Unit = {},
    isDarkTheme: Boolean = false,
    onToggleTheme: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var chartMode by remember { mutableStateOf(ChartViewMode.DONUT) }
    var timeframe by remember { mutableStateOf(ChartTimeframe.DAILY) }
    val activeBuckets = when (timeframe) {
        ChartTimeframe.DAILY -> summary.dailyTimeline
        ChartTimeframe.WEEKLY -> summary.weeklyTimeline
        ChartTimeframe.MONTHLY -> summary.monthlyTimeline
    }

    val diffFromPrev = summary.monthTotalPaise - summary.previousMonthTotalPaise
    val semantic = LocalLedgerColors.current
    val overallBudget = remember(summary.budgetStatuses) {
        summary.budgetStatuses.firstOrNull { it.budget.categoryId == null }
    }
    val categoryBudgets = remember(summary.budgetStatuses) {
        summary.budgetStatuses.filter { it.budget.categoryId != null }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Title & Month Switcher
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Reports",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            HeaderThemeToggleSwitch(
                                isDark = isDarkTheme,
                                onToggle = onToggleTheme
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                IconButton(
                                    onClick = onOpenAssistant,
                                    modifier = Modifier.testTag("reports_assistant_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = "Open Budget Assistant",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onSelectMonth(summary.selectedMonth.previousMonth()) },
                                modifier = Modifier.testTag("reports_prev_month")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "Previous month")
                            }
                            Text(
                                text = summary.selectedMonth.displayLabel(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = { onSelectMonth(summary.selectedMonth.nextMonth()) },
                                modifier = Modifier.testTag("reports_next_month")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Next month")
                            }
                        }
                    }
                }
            }

            // Summary KPIs
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LedgerCard(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Month Total",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = MoneyUtils.formatInr(summary.monthTotalPaise, includeDecimals = false),
                                style = MoneyMediumStyle,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("reports_month_total")
                            )
                            if (summary.previousMonthTotalPaise > 0L) {
                                Spacer(Modifier.height(2.dp))
                                val prefix = if (diffFromPrev >= 0L) "+" else ""
                                Text(
                                    text = "$prefix${MoneyUtils.formatInr(diffFromPrev, includeDecimals = false)} vs last mo",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (diffFromPrev > 0L) semantic.budgetWarning else semantic.success
                                )
                            }
                        }
                    }
                    LedgerCard(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Avg Daily Spend",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = MoneyUtils.formatInr(summary.averageDailyPaise, includeDecimals = false),
                                style = MoneyMediumStyle,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("reports_avg_daily")
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = summary.selectedMonth.displayLabel(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Segmented Interactive Chart Card (Donut Pie Chart + Timeline Bars)
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SegmentedPillControl(
                            options = ChartViewMode.entries,
                            selected = chartMode,
                            labelOf = { it.label },
                            onSelect = { chartMode = it },
                            tagPrefix = "chart_mode"
                        )

                        when (chartMode) {
                            ChartViewMode.DONUT -> {
                                InteractiveDonutChart(
                                    categoryTotals = summary.categoryTotals,
                                    totalPaise = summary.monthTotalPaise
                                )
                            }
                            ChartViewMode.TIMELINE -> {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        ChartTimeframe.entries.forEach { tf ->
                                            FilterChip(
                                                selected = timeframe == tf,
                                                onClick = { timeframe = tf },
                                                label = { Text(tf.label) },
                                                modifier = Modifier.testTag("chart_tf_${tf.name.lowercase()}")
                                            )
                                        }
                                    }
                                    SpendingBarChart(buckets = activeBuckets)
                                }
                            }
                            ChartViewMode.ISOMETRIC_3D -> {
                                Isometric3DBarChart(categoryTotals = summary.categoryTotals)
                            }
                        }
                    }
                }
            }

            // AI Spending Health Check (Structured Rubric Scoring via Firebase AI Logic)
            item {
                SpendingHealthCheckCard(
                    state = healthState,
                    monthLabel = summary.selectedMonth.shortLabel(),
                    onRunCheck = onRunHealthCheck
                )
            }

            // Highlights: Top Category & Highest Spending Day
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LedgerCard(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.TrendingUp,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Top Category",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            val topCat = summary.highestSpendingCategory
                            Text(
                                text = topCat?.categoryName ?: "—",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = topCat?.let {
                                    "${MoneyUtils.formatInr(it.totalPaise, includeDecimals = false)} · ${it.percentage.roundToInt()}%"
                                } ?: "No data",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    LedgerCard(modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.BarChart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Highest Day",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            val topDay = summary.highestSpendingDay
                            Text(
                                text = topDay?.let {
                                    DateTimeUtils.formatShortDate(DateTimeUtils.startOfDayMillis(it.dayKey))
                                } ?: "—",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = topDay?.let {
                                    "${MoneyUtils.formatInr(it.totalPaise, includeDecimals = false)} · ${it.transactionCount} txn${if (it.transactionCount == 1) "" else "s"}"
                                } ?: "No data",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Monthly Budgets (Overall Ring Gauge + Category Progress Rows)
            item {
                SectionHeader(
                    title = "Monthly Budgets",
                    trailing = {
                        TextButton(
                            onClick = onManageBudgets,
                            modifier = Modifier.testTag("reports_manage_budgets_button")
                        ) {
                            Text("Manage")
                        }
                    }
                )
            }

            item {
                if (overallBudget == null && categoryBudgets.isEmpty()) {
                    LedgerCard(modifier = Modifier.fillMaxWidth(), onClick = onManageBudgets) {
                        EmptyLedgerState(
                            icon = Icons.Outlined.AccountBalanceWallet,
                            title = "No budgets set for ${summary.selectedMonth.shortLabel()}",
                            description = "Set an overall monthly budget or category limits to track Budget Remaining.",
                            action = {
                                TextButton(onClick = onManageBudgets) { Text("Set Budgets") }
                            }
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        overallBudget?.let {
                            BudgetRingGaugeCard(
                                status = it,
                                subtitleLabel = "${summary.selectedMonth.shortLabel().uppercase()} BUDGET",
                                onClick = onManageBudgets
                            )
                        }
                        categoryBudgets.forEach { status ->
                            BudgetProgressCard(status = status, onClick = onManageBudgets)
                        }
                    }
                }
            }

            // Category Breakdown
            item {
                SectionHeader(title = "Category Breakdown")
            }

            item {
                if (summary.categoryTotals.isEmpty()) {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyLedgerState(
                            icon = Icons.Outlined.PieChart,
                            title = "No spending in ${summary.selectedMonth.shortLabel()}",
                            description = "Add expenses to see your donut chart and proportional category breakdown."
                        )
                    }
                } else {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            summary.categoryTotals.forEach { catTotal ->
                                val (fg, _) = semantic.categoryTint(catTotal.categoryId)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CategoryIconBadge(
                                            mainCategoryId = catTotal.categoryId,
                                            iconKey = catTotal.icon,
                                            sizeDp = 36
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = catTotal.categoryName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${catTotal.transactionCount} transaction${if (catTotal.transactionCount == 1) "" else "s"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = MoneyUtils.formatInr(catTotal.totalPaise),
                                                style = MaterialTheme.typography.labelLarge.copy(
                                                    fontFamily = JetBrainsMonoFontFamily,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "${catTotal.percentage.roundToInt()}%",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth((catTotal.percentage / 100f).coerceIn(0f, 1f))
                                                .height(7.dp)
                                                .clip(CircleShape)
                                                .background(fg)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bus Commute Analytics
            if (summary.busSummary.totalTrips > 0) {
                item {
                    BusCommuteAnalyticsCard(bus = summary.busSummary)
                }
            }

            // Food Spending Analytics
            if (summary.foodSummary.totalMeals > 0) {
                item {
                    FoodSpendingAnalyticsCard(food = summary.foodSummary)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpendingHealthCheckCard(
    state: HealthScoreUiState,
    monthLabel: String,
    onRunCheck: () -> Unit
) {
    val semantic = LocalLedgerColors.current

    LedgerCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reports_health_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "AI Spending Health Check",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Structured rubric score · $monthLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (state is HealthScoreUiState.Success || state is HealthScoreUiState.Error) {
                    TextButton(
                        onClick = onRunCheck,
                        modifier = Modifier.testTag("health_check_retry_button")
                    ) {
                        Text(if (state is HealthScoreUiState.Error) "Retry" else "Re-score")
                    }
                }
            }

            when (state) {
                HealthScoreUiState.Idle -> {
                    Text(
                        text = "Score your month against student budget habits: budget limit adherence, food share, and commute efficiency.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onRunCheck,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("health_check_run_button")
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Run Health Check")
                    }
                }
                HealthScoreUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Scoring your $monthLabel spending...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                is HealthScoreUiState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is HealthScoreUiState.Success -> {
                    val result: SpendingHealthScore = state.result
                    val badgeColor = when (result.statusLabel) {
                        "On Track" -> semantic.success
                        "Over Limit" -> semantic.budgetOver
                        else -> semantic.budgetWarning
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(badgeColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${result.score}",
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = badgeColor
                                )
                                Text(
                                    text = "/100",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = badgeColor.copy(alpha = 0.8f)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Surface(
                                color = badgeColor.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = result.statusLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = badgeColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            if (result.verdict.isNotBlank()) {
                                Text(
                                    text = result.verdict,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HealthCheckPill("Within Budget", result.withinBudget)
                        HealthCheckPill("Balanced Food", result.balancedFoodSpend)
                        HealthCheckPill("Commute Efficient", result.commuteEfficient)
                    }

                    if (result.actionTip.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Tip (${result.topPriorityCategory}): ${result.actionTip}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HealthCheckPill(label: String, passed: Boolean) {
    val semantic = LocalLedgerColors.current
    val tint = if (passed) semantic.success else semantic.budgetWarning
    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (passed) Icons.Outlined.CheckCircle else Icons.Outlined.Cancel,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = tint
            )
        }
    }
}

@Composable
private fun BusCommuteAnalyticsCard(bus: BusCommuteSummary) {
    val semantic = LocalLedgerColors.current
    LedgerCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reports_bus_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(semantic.transportBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DirectionsBus,
                            contentDescription = null,
                            tint = semantic.transportFg,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Bus & Commute", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${bus.totalTrips} trip${if (bus.totalTrips == 1) "" else "s"} · Avg ${MoneyUtils.formatInr(bus.averageFarePaise, includeDecimals = false)}/trip",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = MoneyUtils.formatInr(bus.totalPaise, includeDecimals = false),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactStatTile("Morning", bus.morningBusCount, bus.morningBusPaise, Modifier.weight(1f))
                CompactStatTile("Evening", bus.eveningBusCount, bus.eveningBusPaise, Modifier.weight(1f))
                CompactStatTile("Other", bus.otherTravelCount, bus.otherTravelPaise, Modifier.weight(1f))
            }
            if (bus.topRoutes.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Frequent Routes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    bus.topRoutes.forEach { route ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "${route.routeLabel} (${route.count}×)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                MoneyUtils.formatInr(route.totalPaise, includeDecimals = false),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = semantic.transportFg
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodSpendingAnalyticsCard(food: FoodSpendingSummary) {
    val semantic = LocalLedgerColors.current
    LedgerCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reports_food_card")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(semantic.foodBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Restaurant,
                            contentDescription = null,
                            tint = semantic.foodFg,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Food & Meals", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${food.totalMeals} meal${if (food.totalMeals == 1) "" else "s"} · Avg ${MoneyUtils.formatInr(food.averageMealPaise, includeDecimals = false)}/meal",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = MoneyUtils.formatInr(food.totalPaise, includeDecimals = false),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                food.meals.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { meal ->
                            CompactStatTile(meal.label, meal.count, meal.totalPaise, Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactStatTile(
    label: String,
    count: Int,
    totalPaise: Long,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = MoneyUtils.formatInr(totalPaise, includeDecimals = false),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$count×",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
