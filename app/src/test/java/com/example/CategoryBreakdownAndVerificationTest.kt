package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.repository.LedgerRepository
import com.example.domain.DateTimeUtils
import com.example.domain.LedgerAnalyticsCalculator
import com.example.domain.YearMonthKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CategoryBreakdownAndVerificationTest {

    private val ist = TimeZone.getTimeZone("Asia/Kolkata")
    private val catsById = DefaultCategories.all.associateBy { it.id }

    private fun expense(
        id: String,
        paise: Long,
        catId: String,
        subId: String? = null,
        millis: Long,
        catSnap: String? = null,
        subSnap: String? = null
    ) = ExpenseEntity(
        id = id,
        amountPaise = paise,
        currencyCode = "INR",
        categoryId = catId,
        categoryNameSnapshot = catSnap,
        subcategoryId = subId,
        subcategoryNameSnapshot = subSnap,
        spentAtEpochMillis = millis,
        timeZoneId = "Asia/Kolkata",
        createdAtEpochMillis = millis,
        updatedAtEpochMillis = millis
    )

    @Test
    fun `budget marker fractions and warning states are exact across all thresholds`() {
        val dec2026 = YearMonthKey(2026, 12)
        val t = DateTimeUtils.startOfDayMillis(com.example.domain.DayKey(2026, 12, 15), ist)

        val monthExpenses = listOf(
            // Food: ₹1,250 spent vs ₹1,000 limit -> EXCEEDED (bar=1.0, marker=0.8)
            expense("e1", 75_000L, DefaultCategories.FOOD, DefaultCategories.LUNCH, t),
            expense("e2", 50_000L, DefaultCategories.FOOD, DefaultCategories.SNACKS, t + 1_000L),
            // Education: ₹800 spent vs ₹1,000 limit -> NEAR LIMIT (bar=0.8, marker=1.0)
            expense("e3", 80_000L, DefaultCategories.EDUCATION, DefaultCategories.PRINTING, t + 2_000L),
            // Transport: ₹600 spent vs ₹1,000 limit -> OK (bar=0.6, marker=1.0)
            expense("e4", 60_000L, DefaultCategories.TRANSPORT, DefaultCategories.MORNING_BUS, t + 3_000L),
            // Personal: ₹1,000 spent vs ₹1,000 limit -> EXACT 100% (near limit, not exceeded)
            expense("e5", 100_000L, DefaultCategories.PERSONAL, DefaultCategories.RECHARGE, t + 4_000L),
            // Other: ₹500 spent, unbudgeted (marker=null, bar = 500/1250 = 0.4)
            expense("e6", 50_000L, DefaultCategories.OTHER, null, t + 5_000L)
        )

        val budgets = listOf(
            BudgetEntity("b_food", DefaultCategories.FOOD, dec2026.year, dec2026.month, 100_000L, t, t),
            BudgetEntity("b_edu", DefaultCategories.EDUCATION, dec2026.year, dec2026.month, 100_000L, t, t),
            BudgetEntity("b_trans", DefaultCategories.TRANSPORT, dec2026.year, dec2026.month, 100_000L, t, t),
            BudgetEntity("b_pers", DefaultCategories.PERSONAL, dec2026.year, dec2026.month, 100_000L, t, t)
        )

        val breakdowns = LedgerAnalyticsCalculator.buildCategoryBreakdowns(monthExpenses, catsById, budgets)
        assertEquals(5, breakdowns.size)

        // Sorted descending by spend: Food (1250), Personal (1000), Education (800), Transport (600), Other (500)
        assertEquals(
            listOf(
                DefaultCategories.FOOD,
                DefaultCategories.PERSONAL,
                DefaultCategories.EDUCATION,
                DefaultCategories.TRANSPORT,
                DefaultCategories.OTHER
            ),
            breakdowns.map { it.categoryTotal.categoryId }
        )

        val food = breakdowns.first { it.categoryTotal.categoryId == DefaultCategories.FOOD }
        assertTrue(food.isExceeded)
        assertFalse(food.isNearLimit)
        assertEquals(1.0f, food.barFraction, 0.001f)
        assertEquals(0.8f, food.budgetMarkerFraction!!, 0.001f)
        assertEquals(125f, food.utilizationPercent!!, 0.01f)
        assertEquals(2, food.subcategories.size)
        assertEquals("Lunch", food.subcategories[0].label)
        assertEquals(60f, food.subcategories[0].percentageWithinCategory, 0.01f)
        assertEquals("Snacks", food.subcategories[1].label)
        assertEquals(40f, food.subcategories[1].percentageWithinCategory, 0.01f)

        val personal = breakdowns.first { it.categoryTotal.categoryId == DefaultCategories.PERSONAL }
        assertFalse(personal.isExceeded)
        assertTrue(personal.isNearLimit)
        assertEquals(1.0f, personal.barFraction, 0.001f)
        assertEquals(1.0f, personal.budgetMarkerFraction!!, 0.001f)

        val edu = breakdowns.first { it.categoryTotal.categoryId == DefaultCategories.EDUCATION }
        assertFalse(edu.isExceeded)
        assertTrue(edu.isNearLimit)
        assertEquals(0.8f, edu.barFraction, 0.001f)
        assertEquals(1.0f, edu.budgetMarkerFraction!!, 0.001f)

        val trans = breakdowns.first { it.categoryTotal.categoryId == DefaultCategories.TRANSPORT }
        assertFalse(trans.isExceeded)
        assertFalse(trans.isNearLimit)
        assertEquals(0.6f, trans.barFraction, 0.001f)
        assertEquals(1.0f, trans.budgetMarkerFraction!!, 0.001f)

        val other = breakdowns.first { it.categoryTotal.categoryId == DefaultCategories.OTHER }
        assertNull(other.budgetLimitPaise)
        assertNull(other.budgetMarkerFraction)
        assertEquals(0.4f, other.barFraction, 0.001f)
        assertEquals("General", other.subcategories.single().label)

        // Category share percentages must sum to 100%
        val pctSum = breakdowns.sumOf { it.categoryTotal.percentage.toDouble() }
        assertEquals(100.0, pctSum, 0.05)
    }

    @Test
    fun `empty month, single category, and snapshot fallback edge cases behave safely`() {
        val empty = LedgerAnalyticsCalculator.buildCategoryBreakdowns(emptyList(), catsById, emptyList())
        assertTrue(empty.isEmpty())

        val single = LedgerAnalyticsCalculator.buildCategoryBreakdowns(
            listOf(
                expense(
                    id = "snap-1",
                    paise = 25_000L,
                    catId = "deleted_custom_cat",
                    subId = "deleted_sub",
                    millis = 1_797_729_000_000L,
                    catSnap = "Hostel Laundry",
                    subSnap = "Dry Clean"
                )
            ),
            catsById,
            emptyList()
        )
        assertEquals(1, single.size)
        assertEquals("Hostel Laundry", single.single().categoryTotal.categoryName)
        assertEquals(100f, single.single().categoryTotal.percentage, 0.001f)
        assertEquals("Dry Clean", single.single().subcategories.single().label)
    }

    @Test
    fun `end-to-end Room storage updates Reports and Home breakdowns identically across edits and deletes`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            repo.ensureDefaultCategoriesSeeded()

            val dec = YearMonthKey(2026, 12)
            val nov = YearMonthKey(2026, 11)
            val decMillis = DateTimeUtils.startOfDayMillis(com.example.domain.DayKey(2026, 12, 10), ist)
            val novMillis = DateTimeUtils.startOfDayMillis(com.example.domain.DayKey(2026, 11, 10), ist)

            repo.saveBudget(dec.year, dec.month, DefaultCategories.FOOD, 200_000L).getOrThrow()
            repo.saveExpense(expense("d1", 100_000L, DefaultCategories.FOOD, DefaultCategories.LUNCH, decMillis))
            repo.saveExpense(expense("d2", 65_000L, DefaultCategories.FOOD, DefaultCategories.DINNER, decMillis + 1000L))
            repo.saveExpense(expense("d3", 35_000L, DefaultCategories.EDUCATION, DefaultCategories.XEROX, decMillis + 2000L))
            repo.saveExpense(expense("n1", 90_000L, DefaultCategories.TRANSPORT, DefaultCategories.MORNING_BUS, novMillis))

            val allExpenses = repo.allExpenses.first()
            val allCats = repo.allCategories.first().associateBy { it.id }
            val allBudgets = repo.allBudgets.first()

            val decDash = LedgerAnalyticsCalculator.buildDashboardSummary(
                expenses = allExpenses,
                categoriesById = allCats,
                budgets = allBudgets,
                nowMillis = decMillis,
                timeZone = ist
            )
            val decReport = LedgerAnalyticsCalculator.buildReportsSummary(
                expenses = allExpenses,
                categoriesById = allCats,
                budgets = allBudgets,
                selectedMonth = dec,
                nowMillis = decMillis,
                timeZone = ist
            )

            assertEquals(200_000L, decDash.monthPaise)
            assertEquals(200_000L, decReport.monthTotalPaise)
            assertEquals(decDash.categoryBreakdownsMonth, decReport.categoryBreakdowns)

            val foodDec = decReport.categoryBreakdowns.first { it.categoryTotal.categoryId == DefaultCategories.FOOD }
            assertEquals(165_000L, foodDec.categoryTotal.totalPaise)
            assertTrue(foodDec.isNearLimit) // 82.5% of ₹2,000
            assertEquals(2, foodDec.subcategories.size)

            // Month switcher to November must isolate November transactions cleanly
            val novReport = LedgerAnalyticsCalculator.buildReportsSummary(
                expenses = allExpenses,
                categoriesById = allCats,
                budgets = allBudgets,
                selectedMonth = nov,
                nowMillis = decMillis,
                timeZone = ist
            )
            assertEquals(90_000L, novReport.monthTotalPaise)
            assertEquals(listOf(DefaultCategories.TRANSPORT), novReport.categoryBreakdowns.map { it.categoryTotal.categoryId })

            // Deleting dinner expense immediately reduces Food below 80% warning threshold
            repo.deleteExpenseById("d2")
            val afterDelete = LedgerAnalyticsCalculator.buildReportsSummary(
                expenses = repo.allExpenses.first(),
                categoriesById = allCats,
                budgets = allBudgets,
                selectedMonth = dec,
                nowMillis = decMillis,
                timeZone = ist
            )
            assertEquals(135_000L, afterDelete.monthTotalPaise)
            val foodAfter = afterDelete.categoryBreakdowns.first { it.categoryTotal.categoryId == DefaultCategories.FOOD }
            assertFalse(foodAfter.isNearLimit)
            assertFalse(foodAfter.isExceeded)
            assertEquals(1, foodAfter.subcategories.size)
        } finally {
            db.close()
        }
    }
}
