package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.local.seed.StarterCollegeTemplates
import com.example.data.repository.BackupRepository
import com.example.data.repository.LedgerRepository
import com.example.data.repository.RestoreMode
import com.example.domain.BudgetAlertLevel
import com.example.domain.BudgetDashboardCalculator
import com.example.domain.DateTimeUtils
import com.example.domain.DayKey
import com.example.domain.LedgerAnalyticsCalculator
import com.example.domain.MoneyUtils
import com.example.domain.YearMonthKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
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
import kotlin.system.measureTimeMillis

/**
 * Comprehensive End-to-End QA verification suite covering Phases 5, 6, 7, 9, 11, 14, and 15
 * using isolated in-memory / temp Room databases and exact integer-paise arithmetic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EndToEndQaSuiteTest {

    private val ist: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")
    private val catsById: Map<String, CategoryEntity> = DefaultCategories.all.associateBy { it.id }

    private fun istMillis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        second: Int = 0,
        millis: Int = 0
    ): Long = Calendar.getInstance(ist).apply {
        clear()
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
        set(Calendar.SECOND, second)
        set(Calendar.MILLISECOND, millis)
    }.timeInMillis

    private fun deterministicDec20Dataset(): List<ExpenseEntity> {
        val depMorning = istMillis(2026, 12, 20, 7, 0)
        val arrMorning = istMillis(2026, 12, 20, 8, 0)
        val depEvening = istMillis(2026, 12, 20, 18, 45)
        return listOf(
            ExpenseEntity(
                id = "qa-bus-morning",
                amountPaise = 1500L,
                categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.MORNING_BUS,
                spentAtEpochMillis = depMorning,
                timeZoneId = ist.id,
                createdAtEpochMillis = depMorning,
                updatedAtEpochMillis = depMorning,
                paymentMethod = "Cash",
                journeyType = "Morning Bus",
                arrivalAtEpochMillis = arrMorning,
                startingLocation = "Home",
                destination = "College"
            ),
            ExpenseEntity(
                id = "qa-breakfast",
                amountPaise = 3000L,
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.BREAKFAST,
                spentAtEpochMillis = istMillis(2026, 12, 20, 8, 20),
                timeZoneId = ist.id,
                createdAtEpochMillis = depMorning,
                updatedAtEpochMillis = depMorning,
                description = null,
                paymentMethod = "UPI"
            ),
            ExpenseEntity(
                id = "qa-xerox",
                amountPaise = 1000L,
                categoryId = DefaultCategories.EDUCATION,
                subcategoryId = DefaultCategories.XEROX,
                spentAtEpochMillis = istMillis(2026, 12, 20, 10, 30),
                timeZoneId = ist.id,
                createdAtEpochMillis = depMorning,
                updatedAtEpochMillis = depMorning,
                paymentMethod = "Cash"
            ),
            ExpenseEntity(
                id = "qa-lunch",
                amountPaise = 6000L,
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.LUNCH,
                spentAtEpochMillis = istMillis(2026, 12, 20, 13, 0),
                timeZoneId = ist.id,
                createdAtEpochMillis = depMorning,
                updatedAtEpochMillis = depMorning,
                paymentMethod = "UPI"
            ),
            ExpenseEntity(
                id = "qa-snacks",
                amountPaise = 2000L,
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.SNACKS,
                spentAtEpochMillis = istMillis(2026, 12, 20, 16, 15),
                timeZoneId = ist.id,
                createdAtEpochMillis = depMorning,
                updatedAtEpochMillis = depMorning,
                paymentMethod = "Cash"
            ),
            ExpenseEntity(
                id = "qa-bus-evening",
                amountPaise = 1500L,
                categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.EVENING_BUS,
                spentAtEpochMillis = depEvening,
                timeZoneId = ist.id,
                createdAtEpochMillis = depEvening,
                updatedAtEpochMillis = depEvening,
                paymentMethod = "Cash",
                journeyType = "Evening Bus",
                arrivalAtEpochMillis = null,
                startingLocation = "College",
                destination = "Home"
            ),
            ExpenseEntity(
                id = "qa-dinner",
                amountPaise = 3500L,
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.DINNER,
                spentAtEpochMillis = istMillis(2026, 12, 20, 20, 30),
                timeZoneId = ist.id,
                createdAtEpochMillis = depEvening,
                updatedAtEpochMillis = depEvening,
                paymentMethod = "UPI"
            )
        )
    }

    @Test
    fun `qa_phase5_6_deterministic_dec20_dataset_edit_delete_and_bus_food_integrity`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            repo.ensureDefaultCategoriesSeeded()

            // Persist deterministic 20 Dec 2026 dataset + previous day (19 Dec 2026) expense (₹50)
            val dec20Items = deterministicDec20Dataset()
            dec20Items.forEach { repo.saveExpense(it) }
            val dec19Expense = ExpenseEntity(
                id = "qa-prev-day",
                amountPaise = 5000L,
                categoryId = DefaultCategories.PERSONAL,
                subcategoryId = DefaultCategories.RECHARGE,
                spentAtEpochMillis = istMillis(2026, 12, 19, 14, 0),
                timeZoneId = ist.id,
                createdAtEpochMillis = istMillis(2026, 12, 19, 14, 0),
                updatedAtEpochMillis = istMillis(2026, 12, 19, 14, 0),
                paymentMethod = "UPI"
            )
            repo.saveExpense(dec19Expense)

            val allExpenses = repo.allExpenses.first()
            val cats = repo.allCategories.first().associateBy { it.id }
            val now = istMillis(2026, 12, 20, 21, 0)

            // Verify Morning Bus and Evening Bus are independent with exact fields
            val morning = repo.getExpenseById("qa-bus-morning")!!
            val evening = repo.getExpenseById("qa-bus-evening")!!
            assertEquals("Home", morning.startingLocation)
            assertEquals("College", morning.destination)
            assertEquals(istMillis(2026, 12, 20, 8, 0), morning.arrivalAtEpochMillis)
            assertEquals("Cash", morning.paymentMethod)
            assertNull(evening.arrivalAtEpochMillis)
            assertEquals("College", evening.startingLocation)
            assertEquals("Home", evening.destination)
            assertNull(repo.getExpenseById("qa-breakfast")!!.description)

            // Verify Dashboard exact integer-paise totals
            val dash = LedgerAnalyticsCalculator.buildDashboardSummary(
                expenses = allExpenses,
                categoriesById = cats,
                budgets = emptyList(),
                nowMillis = now,
                timeZone = ist
            )
            assertEquals(18500L, dash.todayPaise) // ₹185.00
            assertEquals(7, dash.todayTransactionCount)
            assertEquals(5000L, dash.yesterdayPaise) // ₹50.00
            assertEquals(13500L, dash.todayVsYesterdayDeltaPaise) // +₹135.00
            assertEquals(23500L, dash.weekPaise) // Sat 19 + Sun 20 = ₹235.00 (same Mon-Sun week)
            assertEquals(23500L, dash.monthPaise)

            // Verify category breakdown on 20 Dec only: Transport ₹30, Food ₹145, Education ₹10, Personal ₹0, Other ₹0
            val dec20Only = allExpenses.filter { DateTimeUtils.dayKeyOf(it.spentAtEpochMillis, ist) == DayKey(2026, 12, 20) }
            val byCat = LedgerAnalyticsCalculator.aggregateByMainCategory(dec20Only, cats).associateBy { it.categoryId }
            assertEquals(3000L, byCat[DefaultCategories.TRANSPORT]?.totalPaise)
            assertEquals(14500L, byCat[DefaultCategories.FOOD]?.totalPaise)
            assertEquals(1000L, byCat[DefaultCategories.EDUCATION]?.totalPaise)
            assertNull(byCat[DefaultCategories.PERSONAL])
            assertNull(byCat[DefaultCategories.OTHER])

            // Verify Food breakdown (Breakfast ₹30, Lunch ₹60, Snacks ₹20, Dinner ₹35)
            val foodSummary = LedgerAnalyticsCalculator.buildFoodSummary(dec20Only)
            assertEquals(4, foodSummary.totalMeals)
            assertEquals(14500L, foodSummary.totalPaise)
            val mealMap = foodSummary.meals.associateBy { it.subcategoryId }
            assertEquals(3000L, mealMap[DefaultCategories.BREAKFAST]?.totalPaise)
            assertEquals(6000L, mealMap[DefaultCategories.LUNCH]?.totalPaise)
            assertEquals(2000L, mealMap[DefaultCategories.SNACKS]?.totalPaise)
            assertEquals(3500L, mealMap[DefaultCategories.DINNER]?.totalPaise)

            // Edit Morning Bus ₹15 -> ₹20 and verify recalculation (no double counting)
            repo.saveExpense(morning.copy(amountPaise = 2000L, updatedAtEpochMillis = now + 1000L))
            val dashAfterEdit = LedgerAnalyticsCalculator.buildDashboardSummary(
                expenses = repo.allExpenses.first(),
                categoriesById = cats,
                budgets = emptyList(),
                nowMillis = now,
                timeZone = ist
            )
            assertEquals(19000L, dashAfterEdit.todayPaise)
            assertEquals(7, dashAfterEdit.todayTransactionCount)

            // Delete Dinner ₹35 and verify recalculation
            repo.deleteExpenseById("qa-dinner")
            val dashAfterDelete = LedgerAnalyticsCalculator.buildDashboardSummary(
                expenses = repo.allExpenses.first(),
                categoriesById = cats,
                budgets = emptyList(),
                nowMillis = now,
                timeZone = ist
            )
            assertEquals(15500L, dashAfterDelete.todayPaise)
            assertEquals(6, dashAfterDelete.todayTransactionCount)

            // Duplicate ID upsert must not double count
            val reUpsert = repo.getExpenseById("qa-lunch")!!
            repo.saveExpense(reUpsert.copy(updatedAtEpochMillis = now + 2000L))
            assertEquals(6, repo.allExpenses.first().count { DateTimeUtils.dayKeyOf(it.spentAtEpochMillis, ist) == DayKey(2026, 12, 20) })

            // MoneyUtils deterministic checks
            assertEquals(100L, MoneyUtils.parseValidAmountInrToPaise("1"))
            assertEquals(1500L, MoneyUtils.parseValidAmountInrToPaise("15"))
            assertEquals(12550L, MoneyUtils.parseValidAmountInrToPaise("125.50"))
            assertEquals(100000L, MoneyUtils.parseValidAmountInrToPaise("1,000"))
            assertEquals("₹15", MoneyUtils.formatInr(1500L, includeDecimals = false))
            assertEquals("₹125.50", MoneyUtils.formatInr(12550L))
            assertEquals("₹1,000", MoneyUtils.formatInr(100000L, includeDecimals = false))
            assertEquals("₹10,000", MoneyUtils.formatInr(1000000L, includeDecimals = false))
        } finally {
            db.close()
        }
    }

    @Test
    fun `qa_phase7_midnight_year_leap_week_and_timezone_boundaries`() {
        val midnight = istMillis(2026, 12, 20, 0, 0, 0, 0)
        val beforeMidnight = istMillis(2026, 12, 19, 23, 59, 59, 999)
        val afterMidnight = istMillis(2026, 12, 20, 0, 0, 1, 0)
        val dec31End = istMillis(2026, 12, 31, 23, 59, 59, 999)
        val jan1Start = istMillis(2027, 1, 1, 0, 0, 0, 0)
        val sunEnd = istMillis(2026, 12, 20, 23, 59, 59, 999)
        val monStart = istMillis(2026, 12, 21, 0, 0, 0, 0)

        assertEquals(DayKey(2026, 12, 19), DateTimeUtils.dayKeyOf(beforeMidnight, ist))
        assertEquals(DayKey(2026, 12, 20), DateTimeUtils.dayKeyOf(midnight, ist))
        assertEquals(DayKey(2026, 12, 20), DateTimeUtils.dayKeyOf(afterMidnight, ist))

        assertEquals(YearMonthKey(2026, 12), DateTimeUtils.yearMonthOf(dec31End, ist))
        assertEquals(YearMonthKey(2027, 1), DateTimeUtils.yearMonthOf(jan1Start, ist))
        assertEquals(YearMonthKey(2027, 1), YearMonthKey(2026, 12).nextMonth())
        assertEquals(YearMonthKey(2026, 12), YearMonthKey(2027, 1).previousMonth())

        // Leap years
        assertEquals(29, DateTimeUtils.daysInMonth(YearMonthKey(2024, 2)))
        assertEquals(28, DateTimeUtils.daysInMonth(YearMonthKey(2026, 2)))
        assertEquals(29, DateTimeUtils.daysInMonth(YearMonthKey(2028, 2)))

        // Week transition (Monday-start): Sun Dec 20 is previous week, Mon Dec 21 is next week
        val (sunWkStart, sunWkEnd) = DateTimeUtils.weekRangeMillis(sunEnd, ist)
        val (monWkStart, monWkEnd) = DateTimeUtils.weekRangeMillis(monStart, ist)
        assertTrue(sunEnd in sunWkStart until sunWkEnd)
        assertFalse(monStart in sunWkStart until sunWkEnd)
        assertTrue(monStart in monWkStart until monWkEnd)
        assertEquals(DayKey(2026, 12, 14), DateTimeUtils.dayKeyOf(sunWkStart, ist))
        assertEquals(DayKey(2026, 12, 21), DateTimeUtils.dayKeyOf(monWkStart, ist))

        // Timezone change preserves exact epoch instant
        val instant = istMillis(2026, 12, 20, 0, 30) // 2026-12-19 19:00 UTC
        val utcZone = TimeZone.getTimeZone("UTC")
        assertEquals(DayKey(2026, 12, 20), DateTimeUtils.dayKeyOf(instant, ist))
        assertEquals(DayKey(2026, 12, 19), DateTimeUtils.dayKeyOf(instant, utcZone))
    }

    @Test
    fun `qa_phase9_budget_4000_spent_2450_remaining_1550_and_all_thresholds`() {
        val dec = YearMonthKey(2026, 12)
        val now = istMillis(2026, 12, 20, 12, 0)
        val budgets = listOf(
            BudgetEntity("b-overall", null, 2026, 12, 400_000L, now, now, "2026-12"), // ₹4,000
            BudgetEntity("b-trans", DefaultCategories.TRANSPORT, 2026, 12, 100_000L, now, now, "2026-12"), // <50%
            BudgetEntity("b-food", DefaultCategories.FOOD, 2026, 12, 200_000L, now, now, "2026-12"), // 50-80%
            BudgetEntity("b-edu", DefaultCategories.EDUCATION, 2026, 12, 50_000L, now, now, "2026-12"), // 80-100%
            BudgetEntity("b-pers", DefaultCategories.PERSONAL, 2026, 12, 20_000L, now, now, "2026-12"), // >100%
            BudgetEntity("b-nov", null, 2026, 11, 350_000L, now, now, "2026-11") // historical
        )
        val expenses = listOf(
            ExpenseEntity("t1", 30_000L, DefaultCategories.TRANSPORT, DefaultCategories.MORNING_BUS, now, ist.id, now, now), // ₹300 (30%)
            ExpenseEntity("f1", 140_000L, DefaultCategories.FOOD, DefaultCategories.LUNCH, now, ist.id, now, now), // ₹1,400 (70%)
            ExpenseEntity("e1", 45_000L, DefaultCategories.EDUCATION, DefaultCategories.XEROX, now, ist.id, now, now), // ₹450 (90%)
            ExpenseEntity("p1", 30_000L, DefaultCategories.PERSONAL, DefaultCategories.SHOPPING, now, ist.id, now, now) // ₹300 (150%)
        )
        val summary = BudgetDashboardCalculator.buildSummary(expenses, DefaultCategories.all, budgets, dec, now, ist)
        val overall = requireNotNull(summary.overallStatus)
        assertEquals(245_000L, overall.status.spentPaise) // ₹2,450
        assertEquals(155_000L, overall.status.remainingPaise) // ₹1,550
        assertEquals(61.25f, overall.status.utilizationPercent, 0.01f)
        assertEquals(BudgetAlertLevel.SAFE, overall.alertLevel)

        val byCat = summary.categoryStatuses.associateBy { it.status.budget.categoryId }
        assertEquals(BudgetAlertLevel.SAFE, byCat[DefaultCategories.TRANSPORT]!!.alertLevel) // 30%
        assertEquals(BudgetAlertLevel.SAFE, byCat[DefaultCategories.FOOD]!!.alertLevel) // 70%
        assertEquals(BudgetAlertLevel.WARNING_80, byCat[DefaultCategories.EDUCATION]!!.alertLevel) // 90%
        assertEquals(BudgetAlertLevel.EXCEEDED_100, byCat[DefaultCategories.PERSONAL]!!.alertLevel) // 150%
        assertEquals(-10_000L, byCat[DefaultCategories.PERSONAL]!!.status.remainingPaise) // negative remaining preserved

        // Historical November budget isolated cleanly
        val novSummary = BudgetDashboardCalculator.buildSummary(expenses, DefaultCategories.all, budgets, YearMonthKey(2026, 11), now, ist)
        val novOverall = requireNotNull(novSummary.overallStatus)
        assertEquals(350_000L, novOverall.status.budget.budgetAmountPaise)
        assertEquals(0L, novSummary.totalSpentPaise)
        assertEquals(350_000L, novOverall.status.remainingPaise)
    }

    @Test
    fun `qa_phase11_backup_double_restore_corrupt_json_incompatible_schema_and_reopen`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "qa_reopen_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // 1. Write data, close DB, reopen DB (simulates app kill & restart persistence)
        var db = Room.databaseBuilder(context, PocketLedgerDatabase::class.java, dbName)
            .addMigrations(*PocketLedgerDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = LedgerRepository(db)
            val backupRepo = BackupRepository(db)
            repo.ensureDefaultCategoriesSeeded()
            deterministicDec20Dataset().forEach { repo.saveExpense(it) }
            repo.saveBudget(2026, 12, null, 400_000L).getOrThrow()
            repo.saveTemplate(StarterCollegeTemplates.defaults().first())

            val csv = backupRepo.exportCsv()
            val lines = csv.trim().lines()
            assertEquals(8, lines.size) // 1 header + 7 rows
            assertTrue(lines.first().contains("amount_paise"))

            val json = backupRepo.exportJsonBackup()
            db.close()

            // Reopen from disk
            db = Room.databaseBuilder(context, PocketLedgerDatabase::class.java, dbName)
                .addMigrations(*PocketLedgerDatabase.ALL_MIGRATIONS)
                .allowMainThreadQueries()
                .build()
            val reopenedRepo = LedgerRepository(db)
            val reopenedBackup = BackupRepository(db)
            assertEquals(7, reopenedRepo.allExpenses.first().size)
            assertEquals(1, reopenedRepo.allBudgets.first().size)

            // Double restore MERGE skips all 7 duplicates
            val preview1 = reopenedBackup.inspectBackup(json).getOrThrow()
            assertEquals(7, preview1.duplicateExpenseCount)
            val merge1 = reopenedBackup.restoreBackup(preview1.payload, RestoreMode.MERGE)
            assertEquals(0, merge1.expensesInserted)
            assertEquals(7, merge1.expensesSkippedDuplicates)

            // Replace resets cleanly to exact backup
            reopenedRepo.saveExpense(
                ExpenseEntity("extra-temp", 500L, DefaultCategories.OTHER, null, istMillis(2026, 12, 20, 22, 0), ist.id, istMillis(2026, 12, 20, 22, 0), istMillis(2026, 12, 20, 22, 0))
            )
            assertEquals(8, reopenedRepo.allExpenses.first().size)
            val replaceRes = reopenedBackup.restoreBackup(preview1.payload, RestoreMode.REPLACE)
            assertEquals(7, replaceRes.expensesInserted)
            assertEquals(7, reopenedRepo.allExpenses.first().size)

            // Reject corrupt JSON, missing schemaVersion, incompatible schemaVersion 99
            assertTrue(reopenedBackup.inspectBackup("{broken json").isFailure)
            assertTrue(reopenedBackup.inspectBackup("""{"expenses":[]}""").isFailure)
            assertTrue(reopenedBackup.inspectBackup("""{"schemaVersion":99,"expenses":[]}""").isFailure)
        } finally {
            db.close()
            dbFile.delete()
        }
    }

    @Test
    fun `qa_phase15_performance_benchmark_100_1000_5000_transactions`() = runTest {
        val sizes = listOf(100, 1_000, 5_000)
        val now = istMillis(2026, 12, 20, 18, 0)
        val dec = YearMonthKey(2026, 12)
        val budgets = listOf(
            BudgetEntity("perf-overall", null, 2026, 12, 5_000_000L, now, now, "2026-12"),
            BudgetEntity("perf-food", DefaultCategories.FOOD, 2026, 12, 2_000_000L, now, now, "2026-12")
        )
        val catChoices = listOf(
            DefaultCategories.TRANSPORT to DefaultCategories.MORNING_BUS,
            DefaultCategories.FOOD to DefaultCategories.LUNCH,
            DefaultCategories.EDUCATION to DefaultCategories.XEROX,
            DefaultCategories.PERSONAL to DefaultCategories.RECHARGE,
            DefaultCategories.OTHER to null
        )

        for (n in sizes) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = PocketLedgerDatabase.buildInMemory(context)
            try {
                db.categoryDao().insertAllIgnore(DefaultCategories.all)
                val items = (0 until n).map { i ->
                    val (cat, sub) = catChoices[i % catChoices.size]
                    val day = (i % 20) + 1
                    val ts = istMillis(2026, 12, day, (i % 12) + 8, i % 60)
                    ExpenseEntity(
                        id = "perf-$n-$i",
                        amountPaise = ((i % 100) + 1) * 100L,
                        categoryId = cat,
                        subcategoryId = sub,
                        spentAtEpochMillis = ts,
                        timeZoneId = ist.id,
                        createdAtEpochMillis = ts,
                        updatedAtEpochMillis = ts,
                        paymentMethod = if (i % 2 == 0) "UPI" else "Cash",
                        description = "Txn $i"
                    )
                }

                val insertMs = measureTimeMillis { db.expenseDao().upsertAll(items) }
                val loaded = db.expenseDao().getAll()
                assertEquals(n, loaded.size)

                val dashMs = measureTimeMillis {
                    val s = LedgerAnalyticsCalculator.buildDashboardSummary(loaded, catsById, budgets, now, ist)
                    assertTrue(s.monthPaise > 0L)
                }
                val reportsMs = measureTimeMillis {
                    val r = LedgerAnalyticsCalculator.buildReportsSummary(loaded, catsById, budgets, dec, now, ist)
                    assertTrue(r.monthTotalPaise > 0L)
                }
                val budgetMs = measureTimeMillis {
                    val b = BudgetDashboardCalculator.buildSummary(loaded, DefaultCategories.all, budgets, dec, now, ist)
                    assertNotNull(b.overallStatus)
                }
                val backupRepo = BackupRepository(db)
                val csvMs = measureTimeMillis {
                    val csv = backupRepo.exportCsv()
                    assertTrue(csv.length > n)
                }
                val jsonMs = measureTimeMillis {
                    val json = backupRepo.exportJsonBackup()
                    assertTrue(json.length > n)
                }

                println("QA_PERF N=$n insertMs=$insertMs dashMs=$dashMs reportsMs=$reportsMs budgetMs=$budgetMs csvMs=$csvMs jsonMs=$jsonMs")
                assertTrue("Dashboard calculation too slow for N=$n: ${dashMs}ms", dashMs < 5_000L)
                assertTrue("Reports calculation too slow for N=$n: ${reportsMs}ms", reportsMs < 5_000L)
            } finally {
                db.close()
            }
        }
    }
}
