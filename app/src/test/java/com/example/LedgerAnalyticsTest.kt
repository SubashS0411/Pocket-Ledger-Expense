package com.example

import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.seed.DefaultCategories
import com.example.domain.DateTimeUtils
import com.example.domain.DayKey
import com.example.domain.LedgerAnalyticsCalculator
import com.example.domain.YearMonthKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class LedgerAnalyticsTest {

    private val ist: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")
    private val categoriesById: Map<String, CategoryEntity> = DefaultCategories.all.associateBy { it.id }

    private fun epochAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        return Calendar.getInstance(ist).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private fun makeExpense(
        id: String,
        amountPaise: Long,
        categoryId: String,
        spentAt: Long
    ): ExpenseEntity = ExpenseEntity(
        id = id,
        amountPaise = amountPaise,
        categoryId = categoryId,
        subcategoryId = null,
        spentAtEpochMillis = spentAt,
        timeZoneId = ist.id,
        createdAtEpochMillis = spentAt,
        updatedAtEpochMillis = spentAt
    )

    @Test
    fun `daily weekly and monthly totals respect local timezone boundaries`() {
        // Sunday 20 Dec 2026 18:00 IST
        val now = epochAt(2026, 12, 20, 18, 0)
        val expenses = listOf(
            // Today (Sun 20 Dec): ₹15 + ₹30 = ₹45 (4500 paise)
            makeExpense("e1", 1500L, DefaultCategories.TRANSPORT, epochAt(2026, 12, 20, 7, 0)),
            makeExpense("e2", 3000L, DefaultCategories.FOOD, epochAt(2026, 12, 20, 8, 15)),
            // Mon 14 Dec (same week, Mon-Sun): ₹100
            makeExpense("e3", 10000L, DefaultCategories.EDUCATION, epochAt(2026, 12, 14, 0, 5)),
            // Sun 13 Dec (previous week, same month): ₹200
            makeExpense("e4", 20000L, DefaultCategories.PERSONAL, epochAt(2026, 12, 13, 23, 55)),
            // Previous month (Nov 30 23:59 IST): ₹500
            makeExpense("e5", 50000L, DefaultCategories.FOOD, epochAt(2026, 11, 30, 23, 59))
        )

        val summary = LedgerAnalyticsCalculator.buildDashboardSummary(
            expenses = expenses,
            categoriesById = categoriesById,
            budgets = emptyList(),
            nowMillis = now,
            timeZone = ist
        )

        assertEquals(4500L, summary.todayPaise)
        assertEquals(14500L, summary.weekPaise)
        assertEquals(34500L, summary.monthPaise)
    }

    @Test
    fun `budget remaining equals limit minus actual spending including overspend`() {
        val budget = BudgetEntity(
            id = "b1",
            categoryId = null,
            year = 2026,
            month = 12,
            budgetAmountPaise = 50000L, // ₹500
            createdAt = 0L,
            updatedAt = 0L
        )

        val underStatus = LedgerAnalyticsCalculator.calculateBudgetStatus(budget, "Overall", 35000L)
        assertEquals(15000L, underStatus.remainingPaise)
        assertEquals(70f, underStatus.utilizationPercent, 0.01f)

        val overStatus = LedgerAnalyticsCalculator.calculateBudgetStatus(budget, "Overall", 62500L)
        assertEquals(-12500L, overStatus.remainingPaise)
        assertEquals(125f, overStatus.utilizationPercent, 0.01f)
    }

    @Test
    fun `reports aggregate categories, highest day, and average daily spend accurately`() {
        val now = epochAt(2026, 12, 10, 12, 0) // Day 10 of December
        val expenses = listOf(
            makeExpense("e1", 3000L, DefaultCategories.FOOD, epochAt(2026, 12, 1, 9, 0)),
            makeExpense("e2", 7000L, DefaultCategories.FOOD, epochAt(2026, 12, 5, 13, 0)),
            makeExpense("e3", 5000L, DefaultCategories.TRANSPORT, epochAt(2026, 12, 5, 18, 0))
        )

        val report = LedgerAnalyticsCalculator.buildReportsSummary(
            expenses = expenses,
            categoriesById = categoriesById,
            budgets = emptyList(),
            selectedMonth = YearMonthKey(2026, 12),
            nowMillis = now,
            timeZone = ist
        )

        assertEquals(15000L, report.monthTotalPaise)
        // 15000 / 10 elapsed days = 1500 paise/day
        assertEquals(1500L, report.averageDailyPaise)
        val topDay = report.highestSpendingDay
        assertNotNull(topDay)
        assertEquals(DayKey(2026, 12, 5), topDay!!.dayKey)
        assertEquals(12000L, topDay.totalPaise)
        assertEquals(DefaultCategories.FOOD, report.highestSpendingCategory?.categoryId)
        assertEquals(10000L, report.highestSpendingCategory?.totalPaise)
    }

    @Test
    fun `week range starts on Monday and ends exclusively next Monday`() {
        // Wed 16 Dec 2026
        val wed = epochAt(2026, 12, 16, 15, 30)
        val (start, end) = DateTimeUtils.weekRangeMillis(wed, ist)
        assertEquals(DayKey(2026, 12, 14), DateTimeUtils.dayKeyOf(start, ist))
        assertEquals(DayKey(2026, 12, 21), DateTimeUtils.dayKeyOf(end, ist))
        // CategoryType constant sanity
        assertEquals("MAIN", CategoryType.MAIN)
    }

    @Test
    fun `dashboard calculates yesterday total and delta accurately`() {
        val now = epochAt(2026, 12, 20, 18, 0)
        val expenses = listOf(
            makeExpense("today", 4500L, DefaultCategories.FOOD, epochAt(2026, 12, 20, 9, 0)),
            makeExpense("yest", 7000L, DefaultCategories.TRANSPORT, epochAt(2026, 12, 19, 17, 0))
        )
        val summary = LedgerAnalyticsCalculator.buildDashboardSummary(
            expenses = expenses,
            categoriesById = categoriesById,
            budgets = emptyList(),
            nowMillis = now,
            timeZone = ist
        )
        assertEquals(4500L, summary.todayPaise)
        assertEquals(1, summary.todayTransactionCount)
        assertEquals(7000L, summary.yesterdayPaise)
        assertEquals(-2500L, summary.todayVsYesterdayDeltaPaise)
    }

    @Test
    fun `bus and food summaries compute counts averages and top routes accurately`() {
        val expenses = listOf(
            ExpenseEntity(
                id = "b1", amountPaise = 1500L, categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.MORNING_BUS, spentAtEpochMillis = epochAt(2026, 12, 1, 8, 0),
                timeZoneId = ist.id, createdAtEpochMillis = 0L, updatedAtEpochMillis = 0L,
                startingLocation = "Home", destination = "College"
            ),
            ExpenseEntity(
                id = "b2", amountPaise = 2000L, categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.EVENING_BUS, spentAtEpochMillis = epochAt(2026, 12, 1, 17, 0),
                timeZoneId = ist.id, createdAtEpochMillis = 0L, updatedAtEpochMillis = 0L,
                startingLocation = "College", destination = "Home"
            ),
            ExpenseEntity(
                id = "b3", amountPaise = 1500L, categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.MORNING_BUS, spentAtEpochMillis = epochAt(2026, 12, 2, 8, 0),
                timeZoneId = ist.id, createdAtEpochMillis = 0L, updatedAtEpochMillis = 0L,
                startingLocation = "Home", destination = "College"
            ),
            ExpenseEntity(
                id = "f1", amountPaise = 4000L, categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.BREAKFAST, spentAtEpochMillis = epochAt(2026, 12, 2, 9, 0),
                timeZoneId = ist.id, createdAtEpochMillis = 0L, updatedAtEpochMillis = 0L
            ),
            ExpenseEntity(
                id = "f2", amountPaise = 8000L, categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.LUNCH, spentAtEpochMillis = epochAt(2026, 12, 2, 13, 0),
                timeZoneId = ist.id, createdAtEpochMillis = 0L, updatedAtEpochMillis = 0L
            )
        )

        val bus = LedgerAnalyticsCalculator.buildBusSummary(expenses)
        assertEquals(3, bus.totalTrips)
        assertEquals(5000L, bus.totalPaise)
        assertEquals(1666L, bus.averageFarePaise)
        assertEquals(2, bus.morningBusCount)
        assertEquals(1, bus.eveningBusCount)
        assertEquals("Home → College", bus.topRoutes.first().routeLabel)
        assertEquals(2, bus.topRoutes.first().count)

        val food = LedgerAnalyticsCalculator.buildFoodSummary(expenses)
        assertEquals(2, food.totalMeals)
        assertEquals(12000L, food.totalPaise)
        assertEquals(6000L, food.averageMealPaise)
        assertEquals(4000L, food.meals.first { it.subcategoryId == DefaultCategories.BREAKFAST }.totalPaise)
        assertEquals(8000L, food.meals.first { it.subcategoryId == DefaultCategories.LUNCH }.totalPaise)
    }
}

