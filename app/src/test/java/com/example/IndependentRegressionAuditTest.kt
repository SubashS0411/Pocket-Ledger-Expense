package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.remote.validateExpectedUser
import com.example.data.repository.BackupRepository
import com.example.data.repository.LedgerRepository
import com.example.data.repository.RestoreMode
import com.example.domain.BudgetDashboardCalculator
import com.example.domain.DateTimeUtils
import com.example.domain.LedgerAnalyticsCalculator
import com.example.domain.MoneyUtils
import com.example.domain.YearMonthKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

/**
 * Independent end-to-end regression audit covering the local executable steps
 * of the 25-step user journey plus cross-user stale-sync protection and navigation routes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IndependentRegressionAuditTest {

    private val ist = TimeZone.getTimeZone("Asia/Kolkata")

    private fun istMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance(ist).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }.timeInMillis

    @Test
    fun `validateExpectedUser blocks unauthenticated and cross-account stale sync`() {
        assertEquals("alice_123", validateExpectedUser("alice_123", "alice_123"))
        assertEquals("bob_456", validateExpectedUser("bob_456", null))

        try {
            validateExpectedUser(null, "alice_123")
            fail("Expected IllegalStateException for null user")
        } catch (_: IllegalStateException) {
            // expected
        }

        try {
            validateExpectedUser("bob_456", "alice_123")
            fail("Expected CancellationException when active account changed")
        } catch (_: CancellationException) {
            // expected
        }
    }

    @Test
    fun `main navigation tabs expose 5 unique routes`() {
        val routes = MainTab.entries.map { it.route }
        assertEquals(listOf("home", "history", "budget", "reports", "settings"), routes)
        assertEquals(routes.size, routes.toSet().size)
    }

    @Test
    fun journey25StepLocal() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val aliceDbName = "a.db"
        val restoreDbName = "r.db"
        val bobDbName = PocketLedgerDatabase.databaseNameForUser("bob_a", isPrimaryOwner = false)

        val dayNow = istMillis(2026, 12, 20, 18, 0)
        val dec = YearMonthKey(2026, 12)
        val csv: String
        val json: String

        fun openDiskDb(name: String): PocketLedgerDatabase {
            val f = context.getDatabasePath(name)
            f.parentFile?.mkdirs()
            return Room.databaseBuilder(context, PocketLedgerDatabase::class.java, name)
                .addMigrations(*PocketLedgerDatabase.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
        }

        var aliceDb = openDiskDb(aliceDbName)
        try {
            val repo = LedgerRepository(aliceDb)
            repo.ensureDefaultCategoriesSeeded()

            // Steps 2-4: Morning Bus (₹15), Breakfast (₹30), Xerox (₹10)
            val morningBus = repo.saveExpense(
                ExpenseEntity(
                    id = "j-bus-1",
                    amountPaise = 1500L,
                    categoryId = DefaultCategories.TRANSPORT,
                    subcategoryId = DefaultCategories.MORNING_BUS,
                    spentAtEpochMillis = istMillis(2026, 12, 20, 7, 15),
                    timeZoneId = ist.id,
                    createdAtEpochMillis = dayNow,
                    updatedAtEpochMillis = dayNow,
                    paymentMethod = "Cash",
                    journeyType = "Morning Bus",
                    startingLocation = "Home",
                    destination = "College"
                )
            )
            repo.saveExpense(
                ExpenseEntity(
                    id = "j-brk-1",
                    amountPaise = 3000L,
                    categoryId = DefaultCategories.FOOD,
                    subcategoryId = DefaultCategories.BREAKFAST,
                    spentAtEpochMillis = istMillis(2026, 12, 20, 8, 30),
                    timeZoneId = ist.id,
                    createdAtEpochMillis = dayNow,
                    updatedAtEpochMillis = dayNow,
                    paymentMethod = "UPI"
                )
            )
            repo.saveExpense(
                ExpenseEntity(
                    id = "j-xrx-1",
                    amountPaise = 1000L,
                    categoryId = DefaultCategories.EDUCATION,
                    subcategoryId = DefaultCategories.XEROX,
                    spentAtEpochMillis = istMillis(2026, 12, 20, 11, 0),
                    timeZoneId = ist.id,
                    createdAtEpochMillis = dayNow,
                    updatedAtEpochMillis = dayNow,
                    paymentMethod = "Cash"
                )
            )

            // Step 5: Dashboard total == ₹55 (3 txns)
            var cats = repo.allCategories.first().associateBy { it.id }
            var exps = repo.allExpenses.first()
            var dash = LedgerAnalyticsCalculator.buildDashboardSummary(exps, cats, emptyList(), dayNow, ist)
            assertEquals(5500L, dash.todayPaise)
            assertEquals(3, dash.todayTransactionCount)

            // Step 6-7: Edit Morning Bus ₹15 -> ₹25, verify updated total == ₹65
            repo.saveExpense(
                morningBus.copy(amountPaise = 2500L, updatedAtEpochMillis = dayNow + 1000L)
            )
            exps = repo.allExpenses.first()
            dash = LedgerAnalyticsCalculator.buildDashboardSummary(exps, cats, emptyList(), dayNow, ist)
            assertEquals(6500L, dash.todayPaise)

            // Step 8-9: History filter by Transport
            val transportOnly = exps.filter { it.categoryId == DefaultCategories.TRANSPORT }
            assertEquals(1, transportOnly.size)
            assertEquals(2500L, transportOnly.single().amountPaise)

            // Step 10-11: Monthly analytics category totals
            val reports = LedgerAnalyticsCalculator.buildReportsSummary(exps, cats, emptyList(), dec, dayNow, ist)
            val totalsByCat = reports.categoryTotals.associate { it.categoryId to it.totalPaise }
            assertEquals(6500L, reports.monthTotalPaise)
            assertEquals(2500L, totalsByCat[DefaultCategories.TRANSPORT])
            assertEquals(3000L, totalsByCat[DefaultCategories.FOOD])
            assertEquals(1000L, totalsByCat[DefaultCategories.EDUCATION])

            // Step 12-13: Monthly budget ₹1,000 -> remaining ₹935
            repo.saveBudget(2026, 12, null, 100_000L).getOrThrow()
            val budgets = repo.allBudgets.first()
            val budgetSummary = BudgetDashboardCalculator.buildSummary(exps, cats.values.toList(), budgets, dec, dayNow, ist)
            val overall = requireNotNull(budgetSummary.overallStatus)
            assertEquals(6500L, overall.status.spentPaise)
            assertEquals(93_500L, overall.status.remainingPaise)
            assertEquals("₹935.00", MoneyUtils.formatInr(overall.status.remainingPaise))

            // Step 17-18: Close & reopen DB to verify persistence
            aliceDb.close()
            aliceDb = openDiskDb(aliceDbName)
            val reopenedRepo = LedgerRepository(aliceDb)
            val reopenedBackup = BackupRepository(aliceDb)
            val persistedExps = reopenedRepo.allExpenses.first()
            val persistedBudgets = reopenedRepo.allBudgets.first()
            assertEquals(3, persistedExps.size)
            assertEquals(6500L, persistedExps.sumOf { it.amountPaise })
            assertEquals(1, persistedBudgets.size)
            assertEquals(100_000L, persistedBudgets.single().budgetAmountPaise)

            // Step 19-20: Export CSV and JSON backup
            csv = reopenedBackup.exportCsv()
            val csvLines = csv.trim().lines()
            assertEquals(4, csvLines.size) // header + 3 expenses
            assertTrue(csv.contains("Morning Bus"))
            assertTrue(csv.contains("Breakfast"))
            assertTrue(csv.contains("Xerox"))
            assertTrue(csv.contains("25"))

            json = reopenedBackup.exportJsonBackup()
            assertTrue(json.contains("\"schemaVersion\": 2"))
        } finally {
            aliceDb.close()
        }

        // Steps 21-22: Restore JSON backup into an isolated test DB and verify data + double-restore dedup
        val restoreDb = openDiskDb(restoreDbName)
        try {
            val restoreBackupRepo = BackupRepository(restoreDb)
            val restoreRepo = LedgerRepository(restoreDb)
            val preview = restoreBackupRepo.inspectBackup(json).getOrThrow()
            assertEquals(3, preview.totalExpenses)
            assertEquals(1, preview.totalBudgets)

            val firstRestore = restoreBackupRepo.restoreBackup(preview.payload, RestoreMode.MERGE)
            assertEquals(3, firstRestore.expensesInserted)
            assertEquals(0, firstRestore.expensesSkippedDuplicates)
            assertEquals(6500L, restoreRepo.allExpenses.first().sumOf { it.amountPaise })

            val secondPreview = restoreBackupRepo.inspectBackup(json).getOrThrow()
            assertEquals(3, secondPreview.duplicateExpenseCount)
            val secondRestore = restoreBackupRepo.restoreBackup(secondPreview.payload, RestoreMode.MERGE)
            assertEquals(0, secondRestore.expensesInserted)
            assertEquals(3, secondRestore.expensesSkippedDuplicates)
        } finally {
            restoreDb.close()
        }

        // Steps 24-25: Separate user DB is completely isolated (0 records from User A)
        val bobDb = openDiskDb(bobDbName)
        try {
            val bobRepo = LedgerRepository(bobDb)
            bobRepo.ensureDefaultCategoriesSeeded()
            assertEquals(0, bobRepo.allExpenses.first().size)
            assertEquals(0, bobRepo.allBudgets.first().size)
            assertEquals(
                0L,
                LedgerAnalyticsCalculator.buildDashboardSummary(
                    emptyList(),
                    bobRepo.allCategories.first().associateBy { it.id },
                    emptyList(),
                    DateTimeUtils.yearMonthOf(dayNow).let { dayNow },
                    ist
                ).todayPaise
            )
        } finally {
            bobDb.close()
            listOf(aliceDbName, restoreDbName, bobDbName).forEach { name ->
                context.deleteDatabase(name)
            }
        }
    }
}
