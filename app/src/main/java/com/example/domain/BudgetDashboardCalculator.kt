package com.example.domain

import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt

enum class BudgetAlertLevel {
    SAFE,
    WARNING_80,
    EXCEEDED_100
}

data class EnrichedBudgetStatus(
    val status: BudgetStatus,
    val iconKey: String,
    val alertLevel: BudgetAlertLevel,
    val isCurrentMonth: Boolean,
    val daysRemaining: Int,
    val projectedEndOfMonthPaise: Long,
    val projectedOverspendPaise: Long,
    val safeDailyAllowancePaise: Long,
    val scopeKey: String,
    val alertKey80: String,
    val alertKey100: String
)

data class UnbudgetedCategorySpend(
    val categoryId: String,
    val categoryName: String,
    val icon: String,
    val spentPaise: Long,
    val transactionCount: Int
)

data class BudgetAlertNotificationPayload(
    val dedupKey: String,
    val scopeKey: String,
    val title: String,
    val message: String,
    val level: BudgetAlertLevel,
    val utilizationPercent: Float,
    val categoryId: String?
)

data class BudgetAlertEvaluation(
    val keysToAdd: Set<String>,
    val keysToRemove: Set<String>,
    val notificationsToPost: List<BudgetAlertNotificationPayload>
)

data class BudgetDashboardSummary(
    val selectedMonth: YearMonthKey,
    val isCurrentMonth: Boolean,
    val daysElapsed: Int,
    val daysRemaining: Int,
    val daysInMonth: Int,
    val totalCategoryBudgetedPaise: Long,
    val totalSpentPaise: Long,
    val overallStatus: EnrichedBudgetStatus?,
    val categoryStatuses: List<EnrichedBudgetStatus>,
    val unbudgetedCategories: List<UnbudgetedCategorySpend>,
    val previousMonthBudgetCount: Int,
    val activeAlerts: List<BudgetAlertNotificationPayload>,
    val exceededCount: Int,
    val warningCount: Int
)

/**
 * Pure integer-paise calculator for the Monthly Budget Dashboard, end-of-month
 * projections, safe daily allowance, unbudgeted spend, and deduplicated 80%/100% alerts.
 */
object BudgetDashboardCalculator {

    const val WARNING_THRESHOLD_PERCENT = 80f
    const val EXCEEDED_THRESHOLD_PERCENT = 100f
    const val OVERALL_SCOPE_KEY = "overall"

    fun alertScopeKey(categoryId: String?): String = categoryId ?: OVERALL_SCOPE_KEY

    fun formatAlertKey(periodId: String, scopeKey: String, threshold: Int): String =
        "$periodId|$scopeKey|$threshold"

    fun classifyAlertLevel(utilizationPercent: Float): BudgetAlertLevel = when {
        utilizationPercent >= EXCEEDED_THRESHOLD_PERCENT -> BudgetAlertLevel.EXCEEDED_100
        utilizationPercent >= WARNING_THRESHOLD_PERCENT -> BudgetAlertLevel.WARNING_80
        else -> BudgetAlertLevel.SAFE
    }

    fun buildSummary(
        expenses: List<ExpenseEntity>,
        categories: List<CategoryEntity>,
        budgets: List<BudgetEntity>,
        selectedMonth: YearMonthKey,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): BudgetDashboardSummary {
        val categoriesById = categories.associateBy { it.id }
        val (monthStart, monthEnd) = DateTimeUtils.monthRangeMillis(selectedMonth, timeZone)
        val monthExpenses = expenses.filter { it.spentAtEpochMillis in monthStart until monthEnd }
        val monthTotalPaise = monthExpenses.sumOf { it.amountPaise }
        val spentByCategory = monthExpenses.groupBy { it.categoryId }
        val spentPaiseByCategory = spentByCategory.mapValues { (_, list) -> list.sumOf { it.amountPaise } }

        val currentMonth = DateTimeUtils.yearMonthOf(nowMillis, timeZone)
        val isCurrentMonth = selectedMonth == currentMonth
        val isPastMonth = selectedMonth.year < currentMonth.year ||
            (selectedMonth.year == currentMonth.year && selectedMonth.month < currentMonth.month)

        val daysInMonth = DateTimeUtils.daysInMonth(selectedMonth).coerceAtLeast(1)
        val todayDayOfMonth = DateTimeUtils.toCalendar(nowMillis, timeZone)
            .get(Calendar.DAY_OF_MONTH)
            .coerceIn(1, daysInMonth)

        val daysElapsed = when {
            isCurrentMonth -> todayDayOfMonth
            isPastMonth -> daysInMonth
            else -> 0
        }
        val daysRemaining = when {
            isCurrentMonth -> (daysInMonth - todayDayOfMonth + 1).coerceAtLeast(1)
            isPastMonth -> 0
            else -> daysInMonth
        }

        val periodId = BudgetEntity.formatPeriodId(selectedMonth.year, selectedMonth.month)
        val monthBudgets = LedgerAnalyticsCalculator.deduplicateBudgetsByCategory(
            budgets.filter { it.year == selectedMonth.year && it.month == selectedMonth.month }
        )
        val prevMonth = selectedMonth.previousMonth()
        val prevBudgetCount = LedgerAnalyticsCalculator.deduplicateBudgetsByCategory(
            budgets.filter { it.year == prevMonth.year && it.month == prevMonth.month }
        ).size

        fun enrich(budget: BudgetEntity, label: String, iconKey: String, spentPaise: Long): EnrichedBudgetStatus {
            val base = LedgerAnalyticsCalculator.calculateBudgetStatus(budget, label, spentPaise)
            val level = classifyAlertLevel(base.utilizationPercent)
            val projected = if (isCurrentMonth && daysElapsed > 0 && spentPaise > 0L) {
                (spentPaise / daysElapsed.toLong()) * daysInMonth.toLong()
            } else {
                spentPaise
            }
            val projectedOverspend = (projected - budget.budgetAmountPaise).coerceAtLeast(0L)
            val safeDaily = if (isCurrentMonth && base.remainingPaise > 0L && daysRemaining > 0) {
                base.remainingPaise / daysRemaining.toLong()
            } else {
                0L
            }
            val scope = alertScopeKey(budget.categoryId)
            return EnrichedBudgetStatus(
                status = base,
                iconKey = iconKey,
                alertLevel = level,
                isCurrentMonth = isCurrentMonth,
                daysRemaining = daysRemaining,
                projectedEndOfMonthPaise = projected,
                projectedOverspendPaise = projectedOverspend,
                safeDailyAllowancePaise = safeDaily,
                scopeKey = scope,
                alertKey80 = formatAlertKey(periodId, scope, 80),
                alertKey100 = formatAlertKey(periodId, scope, 100)
            )
        }

        val overallBudget = monthBudgets.firstOrNull { it.categoryId == null }
        val overallStatus = overallBudget?.let {
            enrich(it, "Overall Monthly Budget", "wallet", monthTotalPaise)
        }

        val categoryStatuses = monthBudgets
            .filter { it.categoryId != null }
            .map { budget ->
                val cat = categoriesById[budget.categoryId]
                val label = cat?.name ?: "Category"
                val iconKey = cat?.icon ?: "category"
                val spent = spentPaiseByCategory[budget.categoryId] ?: 0L
                enrich(budget, label, iconKey, spent)
            }
            .sortedWith(
                compareByDescending<EnrichedBudgetStatus> { it.alertLevel.ordinal }
                    .thenByDescending { it.status.utilizationPercent }
                    .thenBy { it.status.categoryName.lowercase() }
            )

        val budgetedCategoryIds = monthBudgets.mapNotNull { it.categoryId }.toSet()
        val unbudgeted = spentByCategory.entries
            .filter { (catId, list) -> catId !in budgetedCategoryIds && list.sumOf { it.amountPaise } > 0L }
            .map { (catId, list) ->
                val cat = categoriesById[catId]
                val fallbackName = list.firstNotNullOfOrNull { it.categoryNameSnapshot } ?: "Other"
                UnbudgetedCategorySpend(
                    categoryId = catId,
                    categoryName = cat?.name ?: fallbackName,
                    icon = cat?.icon ?: "category",
                    spentPaise = list.sumOf { it.amountPaise },
                    transactionCount = list.size
                )
            }
            .sortedByDescending { it.spentPaise }

        val activeAlerts = buildList {
            overallStatus?.let { buildAlertPayload(it)?.let(this::add) }
            categoryStatuses.forEach { st ->
                buildAlertPayload(st)?.let(this::add)
            }
        }.sortedByDescending { it.level.ordinal }

        val mainCategorySum = categoryStatuses.sumOf { it.status.budget.budgetAmountPaise }
        val exceededCount = activeAlerts.count { it.level == BudgetAlertLevel.EXCEEDED_100 }
        val warningCount = activeAlerts.count { it.level == BudgetAlertLevel.WARNING_80 }

        return BudgetDashboardSummary(
            selectedMonth = selectedMonth,
            isCurrentMonth = isCurrentMonth,
            daysElapsed = daysElapsed,
            daysRemaining = daysRemaining,
            daysInMonth = daysInMonth,
            totalCategoryBudgetedPaise = mainCategorySum,
            totalSpentPaise = monthTotalPaise,
            overallStatus = overallStatus,
            categoryStatuses = categoryStatuses,
            unbudgetedCategories = unbudgeted,
            previousMonthBudgetCount = prevBudgetCount,
            activeAlerts = activeAlerts,
            exceededCount = exceededCount,
            warningCount = warningCount
        )
    }

    private fun buildAlertPayload(enriched: EnrichedBudgetStatus): BudgetAlertNotificationPayload? {
        val status = enriched.status
        val pct = status.utilizationPercent.roundToInt()
        val limitStr = MoneyUtils.formatInr(status.budget.budgetAmountPaise, includeDecimals = false)
        return when (enriched.alertLevel) {
            BudgetAlertLevel.EXCEEDED_100 -> {
                val overStr = MoneyUtils.formatInr((-status.remainingPaise).coerceAtLeast(0L), includeDecimals = false)
                BudgetAlertNotificationPayload(
                    dedupKey = enriched.alertKey100,
                    scopeKey = enriched.scopeKey,
                    title = "${status.categoryName} limit exceeded",
                    message = "Over $limitStr by $overStr ($pct% used).",
                    level = BudgetAlertLevel.EXCEEDED_100,
                    utilizationPercent = status.utilizationPercent,
                    categoryId = status.budget.categoryId
                )
            }
            BudgetAlertLevel.WARNING_80 -> {
                val remStr = MoneyUtils.formatInr(status.remainingPaise.coerceAtLeast(0L), includeDecimals = false)
                BudgetAlertNotificationPayload(
                    dedupKey = enriched.alertKey80,
                    scopeKey = enriched.scopeKey,
                    title = "Approaching ${status.categoryName} limit",
                    message = "$pct% of $limitStr used · $remStr left.",
                    level = BudgetAlertLevel.WARNING_80,
                    utilizationPercent = status.utilizationPercent,
                    categoryId = status.budget.categoryId
                )
            }
            BudgetAlertLevel.SAFE -> null
        }
    }

    /**
     * Compares live budget statuses against previously fired DataStore keys so each
     * (month, scope, threshold) notifies once per crossing and resets when spending drops
     * or the INR limit is raised back below that threshold.
     */
    fun evaluateAlertCrossings(
        summary: BudgetDashboardSummary,
        previouslyFiredKeys: Set<String>
    ): BudgetAlertEvaluation {
        val toAdd = mutableSetOf<String>()
        val toRemove = mutableSetOf<String>()
        val toNotify = mutableListOf<BudgetAlertNotificationPayload>()

        val allStatuses = buildList {
            summary.overallStatus?.let(this::add)
            addAll(summary.categoryStatuses)
        }

        val activePeriodPrefix = "${BudgetEntity.formatPeriodId(summary.selectedMonth.year, summary.selectedMonth.month)}|"
        val liveScopes = allStatuses.map { it.scopeKey }.toSet()

        // Remove stale keys for budgets that were deleted in this month.
        previouslyFiredKeys
            .filter { it.startsWith(activePeriodPrefix) }
            .forEach { key ->
                val parts = key.split("|")
                if (parts.size == 3 && parts[1] !in liveScopes) {
                    toRemove.add(key)
                }
            }

        allStatuses.forEach { st ->
            when (st.alertLevel) {
                BudgetAlertLevel.EXCEEDED_100 -> {
                    if (st.alertKey100 !in previouslyFiredKeys) {
                        toAdd.add(st.alertKey100)
                        toAdd.add(st.alertKey80)
                        buildAlertPayload(st)?.let(toNotify::add)
                    }
                }
                BudgetAlertLevel.WARNING_80 -> {
                    if (st.alertKey100 in previouslyFiredKeys) {
                        toRemove.add(st.alertKey100)
                    }
                    if (st.alertKey80 !in previouslyFiredKeys) {
                        toAdd.add(st.alertKey80)
                        buildAlertPayload(st)?.let(toNotify::add)
                    }
                }
                BudgetAlertLevel.SAFE -> {
                    if (st.alertKey80 in previouslyFiredKeys) toRemove.add(st.alertKey80)
                    if (st.alertKey100 in previouslyFiredKeys) toRemove.add(st.alertKey100)
                }
            }
        }

        return BudgetAlertEvaluation(
            keysToAdd = toAdd,
            keysToRemove = toRemove,
            notificationsToPost = toNotify
        )
    }

    /**
     * Convenience helper returning all active MAIN categories (including custom if any).
     */
    fun activeMainCategories(categories: List<CategoryEntity>): List<CategoryEntity> =
        categories.filter { it.categoryType == CategoryType.MAIN && !it.isArchived }
}
