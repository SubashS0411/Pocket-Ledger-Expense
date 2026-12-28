package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.preferences.PreferencesManager
import com.example.data.repository.BackupRepository
import com.example.data.repository.LedgerRepository
import com.example.domain.BudgetAlertLevel
import com.example.domain.BudgetDashboardCalculator
import com.example.domain.DateTimeUtils
import com.example.domain.DayKey
import com.example.domain.YearMonthKey
import com.example.ui.viewmodel.LedgerViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BudgetDashboardAndDiagnosticsTest {

    private val istZone = TimeZone.getTimeZone("Asia/Kolkata")

    private fun istMillis(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long {
        return Calendar.getInstance(istZone).apply {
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

    @Test
    fun `calculator computes 80 percent warning, 100 percent exceeded, projections, safe daily allowance, and unbudgeted spend`() {
        val dec2026 = YearMonthKey(2026, 12)
        val now = istMillis(2026, 12, 10, 14, 0) // 10 days elapsed, 22 days remaining (including today)

        val budgets = listOf(
            BudgetEntity("b-overall", null, 2026, 12, 500_000L, now, now, "2026-12"), // ₹5,000
            BudgetEntity("b-food", DefaultCategories.FOOD, 2026, 12, 200_000L, now, now, "2026-12"), // ₹2,000
            BudgetEntity("b-bus", DefaultCategories.TRANSPORT, 2026, 12, 100_000L, now, now, "2026-12"), // ₹1,000
            BudgetEntity("b-prev", null, 2026, 11, 450_000L, now, now, "2026-11")
        )
        val expenses = listOf(
            ExpenseEntity("e1", 160_000L, DefaultCategories.FOOD, DefaultCategories.LUNCH, now, "Asia/Kolkata", now, now), // ₹1,600 = 80%
            ExpenseEntity("e2", 120_000L, DefaultCategories.TRANSPORT, DefaultCategories.MORNING_BUS, now, "Asia/Kolkata", now, now), // ₹1,200 = 120%
            ExpenseEntity("e3", 50_000L, DefaultCategories.EDUCATION, DefaultCategories.XEROX, now, "Asia/Kolkata", now, now) // ₹500 unbudgeted
        )

        val summary = BudgetDashboardCalculator.buildSummary(
            expenses = expenses,
            categories = DefaultCategories.all,
            budgets = budgets,
            selectedMonth = dec2026,
            nowMillis = now,
            timeZone = istZone
        )

        assertEquals(330_000L, summary.totalSpentPaise) // ₹3,300
        assertEquals(300_000L, summary.totalCategoryBudgetedPaise) // ₹3,000
        assertEquals(1, summary.previousMonthBudgetCount)
        assertEquals(10, summary.daysElapsed)
        assertEquals(22, summary.daysRemaining)
        assertEquals(31, summary.daysInMonth)

        // Overall: ₹3,300 / ₹5,000 = 66% (SAFE), remaining = ₹1,700, safe daily = 170000 / 22 = 7727 paise
        // Projected: (330000 / 10) * 31 = 1023000 paise (₹10,230) -> overspend = 523000 paise
        val overall = summary.overallStatus
        assertNotNull(overall)
        assertEquals(BudgetAlertLevel.SAFE, overall!!.alertLevel)
        assertEquals(170_000L, overall.status.remainingPaise)
        assertEquals(170_000L / 22L, overall.safeDailyAllowancePaise)
        assertEquals(1_023_000L, overall.projectedEndOfMonthPaise)
        assertEquals(523_000L, overall.projectedOverspendPaise)

        // Food: 80% WARNING_80; Transport: 120% EXCEEDED_100
        val bus = summary.categoryStatuses.first { it.status.budget.categoryId == DefaultCategories.TRANSPORT }
        val food = summary.categoryStatuses.first { it.status.budget.categoryId == DefaultCategories.FOOD }
        assertEquals(BudgetAlertLevel.EXCEEDED_100, bus.alertLevel)
        assertEquals(BudgetAlertLevel.WARNING_80, food.alertLevel)
        assertEquals(1, summary.exceededCount)
        assertEquals(1, summary.warningCount)

        // Unbudgeted: Education ₹500
        assertEquals(1, summary.unbudgetedCategories.size)
        assertEquals(DefaultCategories.EDUCATION, summary.unbudgetedCategories.single().categoryId)
        assertEquals(50_000L, summary.unbudgetedCategories.single().spentPaise)
    }

    @Test
    fun `alert crossing evaluation deduplicates notifications and resets when limit is raised`() {
        val dec2026 = YearMonthKey(2026, 12)
        val now = istMillis(2026, 12, 15, 10, 0)
        val tightBudget = listOf(
            BudgetEntity("b-food", DefaultCategories.FOOD, 2026, 12, 100_000L, now, now, "2026-12")
        )
        val expenses = listOf(
            ExpenseEntity("e1", 85_000L, DefaultCategories.FOOD, DefaultCategories.LUNCH, now, "Asia/Kolkata", now, now)
        )
        val warnSummary = BudgetDashboardCalculator.buildSummary(expenses, DefaultCategories.all, tightBudget, dec2026, now, istZone)

        // First crossing -> posts 80% warning
        val firstEval = BudgetDashboardCalculator.evaluateAlertCrossings(warnSummary, emptySet())
        assertEquals(1, firstEval.notificationsToPost.size)
        assertEquals(BudgetAlertLevel.WARNING_80, firstEval.notificationsToPost.single().level)

        // Re-evaluating with key stored -> no duplicate notification
        val secondEval = BudgetDashboardCalculator.evaluateAlertCrossings(warnSummary, firstEval.keysToAdd)
        assertTrue(secondEval.notificationsToPost.isEmpty())

        // Raising limit so utilization drops below 80% -> clears fired key
        val higherBudget = listOf(
            BudgetEntity("b-food", DefaultCategories.FOOD, 2026, 12, 200_000L, now, now, "2026-12")
        )
        val safeSummary = BudgetDashboardCalculator.buildSummary(expenses, DefaultCategories.all, higherBudget, dec2026, now, istZone)
        val resetEval = BudgetDashboardCalculator.evaluateAlertCrossings(safeSummary, firstEval.keysToAdd)
        assertTrue(resetEval.keysToRemove.contains(warnSummary.categoryStatuses.single().alertKey80))
        assertTrue(resetEval.notificationsToPost.isEmpty())
    }

    @Test
    fun `DateTimeUtils keeps early morning IST dates on the exact same calendar day in DatePicker round trip`() {
        // 2026-12-25 00:30 AM IST is 2026-12-24 19:00 UTC — passing raw millis to DatePicker would show Dec 24!
        val earlyMorningIst = istMillis(2026, 12, 25, 0, 30)
        val pickerUtcMillis = DateTimeUtils.toDatePickerUtcMillis(earlyMorningIst, istZone)
        val pickerDayKey = DateTimeUtils.fromDatePickerUtcMillisToDayKey(pickerUtcMillis)
        assertEquals(DayKey(2026, 12, 25), pickerDayKey)

        // Picking Dec 26 in UTC keeps 00:30 AM IST local time
        val dec26Utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.DECEMBER, 26, 0, 0, 0)
        }.timeInMillis
        val roundTripped = DateTimeUtils.fromDatePickerUtcMillis(dec26Utc, earlyMorningIst, istZone)
        val resultCal = Calendar.getInstance(istZone).apply { timeInMillis = roundTripped }
        assertEquals(2026, resultCal.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, resultCal.get(Calendar.MONTH))
        assertEquals(26, resultCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, resultCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, resultCal.get(Calendar.MINUTE))
    }

    @Test
    fun `copyBudgetsFromMonth supports fill missing and overwrite modes plus direct counts`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            repo.ensureDefaultCategoriesSeeded()
            repo.saveBudget(2026, 11, null, 500_000L).getOrThrow()
            repo.saveBudget(2026, 11, DefaultCategories.FOOD, 200_000L).getOrThrow()
            repo.saveBudget(2026, 12, null, 600_000L).getOrThrow()

            // Fill missing keeps Dec overall ₹6,000 and copies Food ₹2,000
            val fillCopied = repo.copyBudgetsFromMonth(2026, 11, 2026, 12, overwriteExisting = false).getOrThrow()
            assertEquals(1, fillCopied.size)
            assertEquals(DefaultCategories.FOOD, fillCopied.single().first.categoryId)
            assertEquals(600_000L, db.budgetDao().getForMonthAndCategory(2026, 12, null)!!.budgetAmountPaise)
            assertEquals(200_000L, db.budgetDao().getForMonthAndCategory(2026, 12, DefaultCategories.FOOD)!!.budgetAmountPaise)

            // Overwrite replaces Dec overall ₹6,000 with Nov's ₹5,000
            val overwriteCopied = repo.copyBudgetsFromMonth(2026, 11, 2026, 12, overwriteExisting = true).getOrThrow()
            assertEquals(2, overwriteCopied.size)
            assertEquals(500_000L, db.budgetDao().getForMonthAndCategory(2026, 12, null)!!.budgetAmountPaise)

            val counts = repo.getDirectTableCounts()
            assertEquals(0, counts.expenses)
            assertEquals(4, counts.budgets) // 2 in Nov + 2 in Dec
            assertEquals(DefaultCategories.all.size, counts.categories)
        } finally {
            db.close()
        }
    }

    @Test
    fun `viewModel copyPreviousMonthBudgets and runStorageSelfTest update diagnostics cleanly`() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor()
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            val backupRepo = BackupRepository(db)
            val prefs = PreferencesManager(context)
            val vm = LedgerViewModel(
                repository = repo,
                backupRepository = backupRepo,
                preferencesManager = prefs,
                cloudRepository = null,
                databaseId = "test-db"
            )

            repo.ensureDefaultCategoriesSeeded()
            repo.saveBudget(2026, 11, null, 450_000L).getOrThrow()
            repo.saveBudget(2026, 11, DefaultCategories.TRANSPORT, 80_000L).getOrThrow()
            vm.selectReportMonth(YearMonthKey(2026, 12))

            val copyDone = CompletableDeferred<Pair<String, Boolean>>()
            vm.copyPreviousMonthBudgets(overwriteExisting = false) { msg, isErr ->
                copyDone.complete(msg to isErr)
            }
            val (copyMsg, copyErr) = withTimeout(5_000L) { copyDone.await() }
            assertFalse("Copy should succeed: $copyMsg", copyErr)
            assertEquals(2, db.budgetDao().getAll().count { it.year == 2026 && it.month == 12 })

            // Run Room self-test probe (cloudRepository is null on JVM unit test)
            vm.runStorageSelfTest()
            val diag = withTimeout(5_000L) {
                vm.storageDiagnostics.first { !it.isRunningSelfTest && it.selfTestResult != null }
            }
            assertFalse("Expected self-test success, got: ${diag.selfTestResult}", diag.selfTestIsError)
            assertTrue(diag.selfTestResult!!.contains("Room OK"))
            assertEquals(0, diag.directDbCounts.expenses) // probe row was cleaned up
            assertNull(db.expenseDao().getAll().firstOrNull())
            assertEquals("test-db", diag.databaseId)
        } finally {
            db.close()
            Dispatchers.resetMain()
            mainExecutor.shutdown()
        }
    }

    @Test
    fun `calculator deduplicates duplicate month budgets by latest updatedAt and copyReports clear already-exist message`() = runTest {
        val dec2026 = YearMonthKey(2026, 12)
        val now = istMillis(2026, 12, 10, 12, 0)
        val dupBudgets = listOf(
            BudgetEntity("old-overall", null, 2026, 12, 400_000L, now - 5_000L, now - 5_000L, "2026-12"),
            BudgetEntity("new-overall", null, 2026, 12, 600_000L, now - 1_000L, now, "2026-12"),
            BudgetEntity("old-food", DefaultCategories.FOOD, 2026, 12, 100_000L, now - 5_000L, now - 5_000L, "2026-12"),
            BudgetEntity("new-food", DefaultCategories.FOOD, 2026, 12, 250_000L, now - 1_000L, now, "2026-12")
        )
        val summary = BudgetDashboardCalculator.buildSummary(
            expenses = emptyList(),
            categories = DefaultCategories.all,
            budgets = dupBudgets,
            selectedMonth = dec2026,
            nowMillis = now,
            timeZone = istZone
        )
        assertEquals(600_000L, summary.overallStatus!!.status.budget.budgetAmountPaise)
        assertEquals(1, summary.categoryStatuses.size)
        assertEquals(250_000L, summary.totalCategoryBudgetedPaise)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            repo.saveBudget(2026, 11, null, 500_000L).getOrThrow()
            repo.saveBudget(2026, 12, null, 600_000L).getOrThrow()
            val copyErr = repo.copyBudgetsFromMonth(2026, 11, 2026, 12, overwriteExisting = false)
            assertTrue(copyErr.isFailure)
            assertTrue(copyErr.exceptionOrNull()!!.message!!.contains("already exist"))
        } finally {
            db.close()
        }
    }
}
