package com.example.domain

import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import java.util.Calendar
import java.util.TimeZone

data class CategoryTotal(
    val categoryId: String,
    val categoryName: String,
    val icon: String,
    val totalPaise: Long,
    val percentage: Float,
    val transactionCount: Int
)

data class TimelineBucket(
    val label: String,
    val fullLabel: String,
    val totalPaise: Long,
    val startMillis: Long
)

data class DaySpendingSummary(
    val dayKey: DayKey,
    val totalPaise: Long,
    val transactionCount: Int
)

data class BudgetStatus(
    val budget: BudgetEntity,
    val categoryName: String,
    val spentPaise: Long,
    val remainingPaise: Long,
    val utilizationPercent: Float
)

data class DashboardSummary(
    val todayPaise: Long,
    val weekPaise: Long,
    val monthPaise: Long,
    val categoryTotalsMonth: List<CategoryTotal>,
    val overallBudgetStatus: BudgetStatus?
)

data class ReportsSummary(
    val selectedMonth: YearMonthKey,
    val monthTotalPaise: Long,
    val previousMonthTotalPaise: Long,
    val averageDailyPaise: Long,
    val highestSpendingDay: DaySpendingSummary?,
    val highestSpendingCategory: CategoryTotal?,
    val categoryTotals: List<CategoryTotal>,
    val dailyTimeline: List<TimelineBucket>,
    val weeklyTimeline: List<TimelineBucket>,
    val monthlyTimeline: List<TimelineBucket>,
    val budgetStatuses: List<BudgetStatus>
)

/**
 * Pure domain calculators for dashboard totals, analytics timelines, category aggregation,
 * and budget utilization. Uses exact integer paise math throughout.
 */
object LedgerAnalyticsCalculator {

    fun calculateBudgetStatus(
        budget: BudgetEntity,
        categoryName: String,
        spentPaise: Long
    ): BudgetStatus {
        val remaining = budget.budgetAmountPaise - spentPaise
        val pct = if (budget.budgetAmountPaise > 0L) {
            (spentPaise.toDouble() / budget.budgetAmountPaise.toDouble() * 100.0).toFloat()
        } else {
            0f
        }
        return BudgetStatus(
            budget = budget,
            categoryName = categoryName,
            spentPaise = spentPaise,
            remainingPaise = remaining,
            utilizationPercent = pct
        )
    }

    fun totalInRange(
        expenses: List<ExpenseEntity>,
        startInclusiveMillis: Long,
        endExclusiveMillis: Long
    ): Long {
        return expenses
            .filter { it.spentAtEpochMillis in startInclusiveMillis until endExclusiveMillis }
            .sumOf { it.amountPaise }
    }

    fun aggregateByMainCategory(
        expenses: List<ExpenseEntity>,
        categoriesById: Map<String, CategoryEntity>
    ): List<CategoryTotal> {
        if (expenses.isEmpty()) return emptyList()
        val grandTotal = expenses.sumOf { it.amountPaise }
        return expenses
            .groupBy { it.categoryId }
            .map { (catId, list) ->
                val cat = categoriesById[catId]
                val sum = list.sumOf { it.amountPaise }
                val pct = if (grandTotal > 0L) (sum.toDouble() / grandTotal.toDouble() * 100.0).toFloat() else 0f
                CategoryTotal(
                    categoryId = catId,
                    categoryName = cat?.name ?: "Other",
                    icon = cat?.icon ?: "category",
                    totalPaise = sum,
                    percentage = pct,
                    transactionCount = list.size
                )
            }
            .sortedByDescending { it.totalPaise }
    }

    fun buildDashboardSummary(
        expenses: List<ExpenseEntity>,
        categoriesById: Map<String, CategoryEntity>,
        budgets: List<BudgetEntity>,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): DashboardSummary {
        val todayKey = DateTimeUtils.dayKeyOf(nowMillis, timeZone)
        val todayStart = DateTimeUtils.startOfDayMillis(todayKey, timeZone)
        val todayEnd = DateTimeUtils.endOfDayExclusiveMillis(todayKey, timeZone)

        val (weekStart, weekEnd) = DateTimeUtils.weekRangeMillis(nowMillis, timeZone)
        val currentMonth = DateTimeUtils.yearMonthOf(nowMillis, timeZone)
        val (monthStart, monthEnd) = DateTimeUtils.monthRangeMillis(currentMonth, timeZone)

        val monthExpenses = expenses.filter { it.spentAtEpochMillis in monthStart until monthEnd }
        val monthTotal = monthExpenses.sumOf { it.amountPaise }

        val overallBudget = budgets.firstOrNull {
            it.year == currentMonth.year && it.month == currentMonth.month && it.categoryId == null
        }

        return DashboardSummary(
            todayPaise = totalInRange(expenses, todayStart, todayEnd),
            weekPaise = totalInRange(expenses, weekStart, weekEnd),
            monthPaise = monthTotal,
            categoryTotalsMonth = aggregateByMainCategory(monthExpenses, categoriesById),
            overallBudgetStatus = overallBudget?.let {
                calculateBudgetStatus(it, "Overall Monthly Budget", monthTotal)
            }
        )
    }

    fun buildReportsSummary(
        expenses: List<ExpenseEntity>,
        categoriesById: Map<String, CategoryEntity>,
        budgets: List<BudgetEntity>,
        selectedMonth: YearMonthKey,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): ReportsSummary {
        val (monthStart, monthEnd) = DateTimeUtils.monthRangeMillis(selectedMonth, timeZone)
        val prevMonth = selectedMonth.previousMonth()
        val (prevStart, prevEnd) = DateTimeUtils.monthRangeMillis(prevMonth, timeZone)

        val monthExpenses = expenses.filter { it.spentAtEpochMillis in monthStart until monthEnd }
        val monthTotal = monthExpenses.sumOf { it.amountPaise }
        val prevTotal = totalInRange(expenses, prevStart, prevEnd)

        val categoryTotals = aggregateByMainCategory(monthExpenses, categoriesById)

        // Daily average: divide by elapsed days if viewing current month, else total days in that month.
        val currentYm = DateTimeUtils.yearMonthOf(nowMillis, timeZone)
        val divisorDays = when {
            selectedMonth == currentYm -> DateTimeUtils.toCalendar(nowMillis, timeZone)
                .get(Calendar.DAY_OF_MONTH).coerceAtLeast(1)
            else -> DateTimeUtils.daysInMonth(selectedMonth).coerceAtLeast(1)
        }
        val avgDaily = if (monthTotal > 0L) monthTotal / divisorDays else 0L

        val daySummaries = monthExpenses
            .groupBy { DateTimeUtils.dayKeyOf(it.spentAtEpochMillis, timeZone) }
            .map { (dayKey, items) ->
                DaySpendingSummary(
                    dayKey = dayKey,
                    totalPaise = items.sumOf { it.amountPaise },
                    transactionCount = items.size
                )
            }
        val highestDay = daySummaries.maxByOrNull { it.totalPaise }

        // Daily timeline (last 7 days ending at today if current month, else last 7 days of selected month)
        val dailyAnchor = if (selectedMonth == currentYm) {
            DateTimeUtils.startOfDayMillis(nowMillis, timeZone)
        } else {
            Calendar.getInstance(timeZone).apply {
                timeInMillis = monthEnd
                add(Calendar.DAY_OF_MONTH, -1)
            }.timeInMillis
        }
        val dailyTimeline = (6 downTo 0).map { daysAgo ->
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = DateTimeUtils.startOfDayMillis(dailyAnchor, timeZone)
                add(Calendar.DAY_OF_MONTH, -daysAgo)
            }
            val start = cal.timeInMillis
            cal.add(Calendar.DAY_OF_MONTH, 1)
            val end = cal.timeInMillis
            TimelineBucket(
                label = DateTimeUtils.formatDayOfWeekShort(start, timeZone),
                fullLabel = DateTimeUtils.formatShortDate(start, timeZone),
                totalPaise = totalInRange(expenses, start, end),
                startMillis = start
            )
        }

        // Weekly timeline (last 4 weeks relative to anchor)
        val (anchorWeekStart, _) = DateTimeUtils.weekRangeMillis(dailyAnchor, timeZone)
        val weeklyTimeline = (3 downTo 0).map { weeksAgo ->
            val cal = Calendar.getInstance(timeZone).apply {
                timeInMillis = anchorWeekStart
                add(Calendar.DAY_OF_MONTH, -weeksAgo * 7)
            }
            val start = cal.timeInMillis
            cal.add(Calendar.DAY_OF_MONTH, 7)
            val end = cal.timeInMillis
            TimelineBucket(
                label = if (weeksAgo == 0) "This Wk" else DateTimeUtils.formatShortDate(start, timeZone),
                fullLabel = "${DateTimeUtils.formatShortDate(start, timeZone)} – ${DateTimeUtils.formatShortDate(end - 1L, timeZone)}",
                totalPaise = totalInRange(expenses, start, end),
                startMillis = start
            )
        }

        // Monthly timeline (6 months ending at selectedMonth)
        val monthlySequence = mutableListOf<YearMonthKey>()
        var cursor = selectedMonth
        repeat(6) {
            monthlySequence.add(cursor)
            cursor = cursor.previousMonth()
        }
        monthlySequence.reverse()
        val monthlyTimeline = monthlySequence.map { ym ->
            val (s, e) = DateTimeUtils.monthRangeMillis(ym, timeZone)
            val shortMon = Calendar.getInstance(timeZone).apply {
                clear()
                set(Calendar.YEAR, ym.year)
                set(Calendar.MONTH, ym.month - 1)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val label = java.text.SimpleDateFormat("MMM", java.util.Locale("en", "IN")).format(shortMon.time)
            TimelineBucket(
                label = label,
                fullLabel = ym.shortLabel(),
                totalPaise = totalInRange(expenses, s, e),
                startMillis = s
            )
        }

        // Budgets for selectedMonth
        val spentByCategory = monthExpenses.groupBy { it.categoryId }.mapValues { (_, list) -> list.sumOf { it.amountPaise } }
        val budgetStatuses = budgets
            .filter { it.year == selectedMonth.year && it.month == selectedMonth.month }
            .sortedBy { if (it.categoryId == null) 0 else 1 }
            .map { budget ->
                val catName = if (budget.categoryId == null) {
                    "Overall Monthly Budget"
                } else {
                    categoriesById[budget.categoryId]?.name ?: "Category"
                }
                val spent = if (budget.categoryId == null) monthTotal else (spentByCategory[budget.categoryId] ?: 0L)
                calculateBudgetStatus(budget, catName, spent)
            }

        return ReportsSummary(
            selectedMonth = selectedMonth,
            monthTotalPaise = monthTotal,
            previousMonthTotalPaise = prevTotal,
            averageDailyPaise = avgDaily,
            highestSpendingDay = highestDay,
            highestSpendingCategory = categoryTotals.firstOrNull(),
            categoryTotals = categoryTotals,
            dailyTimeline = dailyTimeline,
            weeklyTimeline = weeklyTimeline,
            monthlyTimeline = monthlyTimeline,
            budgetStatuses = budgetStatuses
        )
    }
}
