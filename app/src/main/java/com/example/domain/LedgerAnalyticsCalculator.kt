package com.example.domain

import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.seed.DefaultCategories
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

data class SubcategoryTotal(
    val subcategoryId: String?,
    val label: String,
    val icon: String,
    val totalPaise: Long,
    val percentageWithinCategory: Float,
    val transactionCount: Int
)

data class CategoryBreakdownItem(
    val categoryTotal: CategoryTotal,
    val budgetLimitPaise: Long? = null,
    val utilizationPercent: Float? = null,
    val isNearLimit: Boolean = false,
    val isExceeded: Boolean = false,
    val barFraction: Float = 0f,
    val budgetMarkerFraction: Float? = null,
    val subcategories: List<SubcategoryTotal> = emptyList()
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

data class RouteFrequency(
    val routeLabel: String,
    val count: Int,
    val totalPaise: Long
)

data class BusCommuteSummary(
    val totalTrips: Int,
    val totalPaise: Long,
    val averageFarePaise: Long,
    val morningBusCount: Int,
    val morningBusPaise: Long,
    val eveningBusCount: Int,
    val eveningBusPaise: Long,
    val otherTravelCount: Int,
    val otherTravelPaise: Long,
    val topRoutes: List<RouteFrequency>
)

data class MealBreakdown(
    val subcategoryId: String,
    val label: String,
    val count: Int,
    val totalPaise: Long
)

data class FoodSpendingSummary(
    val totalMeals: Int,
    val totalPaise: Long,
    val averageMealPaise: Long,
    val meals: List<MealBreakdown>
)

data class DashboardSummary(
    val todayPaise: Long,
    val yesterdayPaise: Long,
    val weekPaise: Long,
    val monthPaise: Long,
    val categoryTotalsMonth: List<CategoryTotal>,
    val overallBudgetStatus: BudgetStatus?,
    val categoryBreakdownsMonth: List<CategoryBreakdownItem> = emptyList(),
    val currentMonth: YearMonthKey = DateTimeUtils.yearMonthOf(System.currentTimeMillis()),
    val todayTransactionCount: Int = 0
) {
    val todayVsYesterdayDeltaPaise: Long
        get() = todayPaise - yesterdayPaise
}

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
    val budgetStatuses: List<BudgetStatus>,
    val busSummary: BusCommuteSummary,
    val foodSummary: FoodSpendingSummary,
    val categoryBreakdowns: List<CategoryBreakdownItem> = emptyList()
)

/**
 * Pure domain calculators for dashboard totals, analytics timelines, category aggregation,
 * bus commute & food breakdowns, and budget utilization. Uses exact integer paise math.
 */
object LedgerAnalyticsCalculator {

    /**
     * Picks the latest-updated budget per logical category slot (null = overall monthly)
     * so duplicate rows from cross-device sync or backup merges never double-count.
     */
    fun deduplicateBudgetsByCategory(monthBudgets: List<BudgetEntity>): List<BudgetEntity> {
        if (monthBudgets.size <= 1) return monthBudgets
        return monthBudgets
            .groupBy { it.categoryId }
            .values
            .map { list -> list.maxWith(compareBy<BudgetEntity> { it.updatedAt }.thenBy { it.id }) }
    }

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
                val fallbackName = list.firstNotNullOfOrNull { it.categoryNameSnapshot } ?: "Other"
                CategoryTotal(
                    categoryId = catId,
                    categoryName = cat?.name ?: fallbackName,
                    icon = cat?.icon ?: "category",
                    totalPaise = sum,
                    percentage = pct,
                    transactionCount = list.size
                )
            }
            .sortedByDescending { it.totalPaise }
    }

    /**
     * Builds enriched per-category breakdowns combining spending shares, inline subcategory
     * rollups (with snapshot fallback for archived/deleted categories), and monthly budget markers.
     */
    fun buildCategoryBreakdowns(
        monthExpenses: List<ExpenseEntity>,
        categoriesById: Map<String, CategoryEntity>,
        monthBudgets: List<BudgetEntity>
    ): List<CategoryBreakdownItem> {
        val totals = aggregateByMainCategory(monthExpenses, categoriesById)
        if (totals.isEmpty()) return emptyList()

        val maxSpent = totals.maxOfOrNull { it.totalPaise } ?: 0L
        val expensesByCategory = monthExpenses.groupBy { it.categoryId }
        val budgetByCategory = deduplicateBudgetsByCategory(monthBudgets)
            .filter { it.categoryId != null && it.budgetAmountPaise > 0L }
            .associateBy { it.categoryId!! }

        return totals.map { catTotal ->
            val catExpenses = expensesByCategory[catTotal.categoryId].orEmpty()
            val catTotalPaise = catTotal.totalPaise
            val subRollups = catExpenses
                .groupBy { it.subcategoryId }
                .map { (subId, list) ->
                    val subCat = subId?.let { categoriesById[it] }
                    val subSum = list.sumOf { it.amountPaise }
                    val snapshotName = list.firstNotNullOfOrNull { it.subcategoryNameSnapshot?.takeIf { s -> s.isNotBlank() } }
                    val label = when {
                        subCat != null -> subCat.name
                        snapshotName != null -> snapshotName
                        subId != null -> "Other"
                        else -> "General"
                    }
                    val icon = subCat?.icon ?: catTotal.icon
                    val pctInCat = if (catTotalPaise > 0L) {
                        (subSum.toDouble() / catTotalPaise.toDouble() * 100.0).toFloat()
                    } else 0f
                    SubcategoryTotal(
                        subcategoryId = subId,
                        label = label,
                        icon = icon,
                        totalPaise = subSum,
                        percentageWithinCategory = pctInCat,
                        transactionCount = list.size
                    )
                }
                .sortedByDescending { it.totalPaise }

            val budgetPaise = budgetByCategory[catTotal.categoryId]?.budgetAmountPaise
            val utilization = budgetPaise?.takeIf { it > 0L }?.let { limit ->
                (catTotalPaise.toDouble() / limit.toDouble() * 100.0).toFloat()
            }
            val exceeded = budgetPaise != null && catTotalPaise > budgetPaise
            val nearLimit = utilization != null && utilization >= 80f && !exceeded

            val (barFraction, markerFraction) = if (budgetPaise != null && budgetPaise > 0L) {
                val scaleMax = maxOf(catTotalPaise, budgetPaise).coerceAtLeast(1L)
                val bar = (catTotalPaise.toDouble() / scaleMax.toDouble()).toFloat().coerceIn(0f, 1f)
                val marker = (budgetPaise.toDouble() / scaleMax.toDouble()).toFloat().coerceIn(0f, 1f)
                bar to marker
            } else {
                val bar = if (maxSpent > 0L) {
                    (catTotalPaise.toDouble() / maxSpent.toDouble()).toFloat().coerceIn(0f, 1f)
                } else 0f
                bar to null
            }

            CategoryBreakdownItem(
                categoryTotal = catTotal,
                budgetLimitPaise = budgetPaise,
                utilizationPercent = utilization,
                isNearLimit = nearLimit,
                isExceeded = exceeded,
                barFraction = barFraction,
                budgetMarkerFraction = markerFraction,
                subcategories = subRollups
            )
        }
    }

    fun buildBusSummary(monthExpenses: List<ExpenseEntity>): BusCommuteSummary {
        val transport = monthExpenses.filter { it.categoryId == DefaultCategories.TRANSPORT }
        val totalPaise = transport.sumOf { it.amountPaise }
        val morning = transport.filter { it.subcategoryId == DefaultCategories.MORNING_BUS }
        val evening = transport.filter { it.subcategoryId == DefaultCategories.EVENING_BUS }
        val other = transport.filter {
            it.subcategoryId != DefaultCategories.MORNING_BUS &&
                it.subcategoryId != DefaultCategories.EVENING_BUS
        }
        val topRoutes = transport
            .mapNotNull { exp ->
                val from = exp.startingLocation?.trim().orEmpty()
                val to = exp.destination?.trim().orEmpty()
                when {
                    from.isNotEmpty() && to.isNotEmpty() -> "$from → $to" to exp.amountPaise
                    else -> null
                }
            }
            .groupBy({ it.first }, { it.second })
            .map { (route, fares) ->
                RouteFrequency(routeLabel = route, count = fares.size, totalPaise = fares.sum())
            }
            .sortedByDescending { it.count }
            .take(3)

        return BusCommuteSummary(
            totalTrips = transport.size,
            totalPaise = totalPaise,
            averageFarePaise = if (transport.isNotEmpty()) totalPaise / transport.size else 0L,
            morningBusCount = morning.size,
            morningBusPaise = morning.sumOf { it.amountPaise },
            eveningBusCount = evening.size,
            eveningBusPaise = evening.sumOf { it.amountPaise },
            otherTravelCount = other.size,
            otherTravelPaise = other.sumOf { it.amountPaise },
            topRoutes = topRoutes
        )
    }

    fun buildFoodSummary(monthExpenses: List<ExpenseEntity>): FoodSpendingSummary {
        val food = monthExpenses.filter { it.categoryId == DefaultCategories.FOOD }
        val totalPaise = food.sumOf { it.amountPaise }
        val mealDefs = listOf(
            DefaultCategories.BREAKFAST to "Breakfast",
            DefaultCategories.LUNCH to "Lunch",
            DefaultCategories.SNACKS to "Snacks",
            DefaultCategories.DINNER to "Dinner"
        )
        val breakdowns = mealDefs.map { (subId, label) ->
            val items = food.filter { it.subcategoryId == subId }
            MealBreakdown(
                subcategoryId = subId,
                label = label,
                count = items.size,
                totalPaise = items.sumOf { it.amountPaise }
            )
        }
        return FoodSpendingSummary(
            totalMeals = food.size,
            totalPaise = totalPaise,
            averageMealPaise = if (food.isNotEmpty()) totalPaise / food.size else 0L,
            meals = breakdowns
        )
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

        val yesterdayStart = Calendar.getInstance(timeZone).apply {
            timeInMillis = todayStart
            add(Calendar.DAY_OF_MONTH, -1)
        }.timeInMillis

        val (weekStart, weekEnd) = DateTimeUtils.weekRangeMillis(nowMillis, timeZone)
        val currentMonth = DateTimeUtils.yearMonthOf(nowMillis, timeZone)
        val (monthStart, monthEnd) = DateTimeUtils.monthRangeMillis(currentMonth, timeZone)

        val monthExpenses = expenses.filter { it.spentAtEpochMillis in monthStart until monthEnd }
        val monthTotal = monthExpenses.sumOf { it.amountPaise }

        val currentMonthBudgets = deduplicateBudgetsByCategory(
            budgets.filter { it.year == currentMonth.year && it.month == currentMonth.month }
        )
        val overallBudget = currentMonthBudgets.firstOrNull { it.categoryId == null }

        val todayExpenses = expenses.filter { it.spentAtEpochMillis in todayStart until todayEnd }
        return DashboardSummary(
            todayPaise = todayExpenses.sumOf { it.amountPaise },
            yesterdayPaise = totalInRange(expenses, yesterdayStart, todayStart),
            weekPaise = totalInRange(expenses, weekStart, weekEnd),
            monthPaise = monthTotal,
            categoryTotalsMonth = aggregateByMainCategory(monthExpenses, categoriesById),
            overallBudgetStatus = overallBudget?.let {
                calculateBudgetStatus(it, "Overall Monthly Budget", monthTotal)
            },
            categoryBreakdownsMonth = buildCategoryBreakdowns(monthExpenses, categoriesById, currentMonthBudgets),
            currentMonth = currentMonth,
            todayTransactionCount = todayExpenses.size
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

        val spentByCategory = monthExpenses.groupBy { it.categoryId }.mapValues { (_, list) -> list.sumOf { it.amountPaise } }
        val selectedMonthBudgets = deduplicateBudgetsByCategory(
            budgets.filter { it.year == selectedMonth.year && it.month == selectedMonth.month }
        )
        val budgetStatuses = selectedMonthBudgets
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
            budgetStatuses = budgetStatuses,
            busSummary = buildBusSummary(monthExpenses),
            foodSummary = buildFoodSummary(monthExpenses),
            categoryBreakdowns = buildCategoryBreakdowns(monthExpenses, categoriesById, selectedMonthBudgets)
        )
    }
}
