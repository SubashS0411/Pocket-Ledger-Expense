package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.repository.BackupRepository
import com.example.data.repository.DeleteCategoryResult
import com.example.data.repository.LedgerRepository
import com.example.data.repository.RestoreMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PocketLedgerRobolectricTest {

    private lateinit var db: PocketLedgerDatabase
    private lateinit var repo: LedgerRepository
    private lateinit var backupRepo: BackupRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = PocketLedgerDatabase.buildInMemory(context)
        repo = LedgerRepository(db)
        backupRepo = BackupRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `expense CRUD with bus departure and optional arrival fields persists accurately`() = runTest {
        repo.ensureDefaultCategoriesSeeded()
        val depTime = 1797729000000L
        val arrTime = depTime + 45 * 60 * 1000L

        val busExpense = ExpenseEntity(
            id = "bus-1",
            amountPaise = 1500L,
            categoryId = DefaultCategories.TRANSPORT,
            subcategoryId = DefaultCategories.MORNING_BUS,
            spentAtEpochMillis = depTime,
            timeZoneId = "Asia/Kolkata",
            createdAtEpochMillis = depTime,
            updatedAtEpochMillis = depTime,
            paymentMethod = "Cash",
            description = "Morning college bus",
            journeyType = "Morning Bus",
            arrivalAtEpochMillis = arrTime,
            startingLocation = "Home",
            destination = "College"
        )
        repo.saveExpense(busExpense)

        val fetched = repo.getExpenseById("bus-1")
        assertNotNull(fetched)
        assertEquals(1500L, fetched!!.amountPaise)
        assertEquals("Home", fetched.startingLocation)
        assertEquals("College", fetched.destination)
        assertEquals(arrTime, fetched.arrivalAtEpochMillis)

        // Edit amount
        repo.saveExpense(fetched.copy(amountPaise = 2000L, updatedAtEpochMillis = depTime + 1000L))
        assertEquals(2000L, repo.getExpenseById("bus-1")!!.amountPaise)

        // Delete
        repo.deleteExpenseById("bus-1")
        assertNull(repo.getExpenseById("bus-1"))
    }

    @Test
    fun `category with existing expenses is archived instead of deleted`() = runTest {
        repo.ensureDefaultCategoriesSeeded()
        val customUsed = repo.createCustomCategory("Hostel").getOrThrow()
        val customUnused = repo.createCustomCategory("Gym").getOrThrow()

        repo.saveExpense(
            ExpenseEntity(
                id = "exp-hostel",
                amountPaise = 50000L,
                categoryId = DefaultCategories.OTHER,
                subcategoryId = customUsed.id,
                spentAtEpochMillis = 1797729000000L,
                timeZoneId = "Asia/Kolkata",
                createdAtEpochMillis = 1797729000000L,
                updatedAtEpochMillis = 1797729000000L
            )
        )

        assertEquals(DeleteCategoryResult.ArchivedBecauseInUse, repo.deleteOrArchiveCategory(customUsed.id))
        assertTrue(db.categoryDao().getById(customUsed.id)!!.isArchived)

        assertEquals(DeleteCategoryResult.Deleted, repo.deleteOrArchiveCategory(customUnused.id))
        assertNull(db.categoryDao().getById(customUnused.id))
    }

    @Test
    fun `template saves without creating any expense records`() = runTest {
        repo.ensureDefaultCategoriesSeeded()
        repo.saveTemplate(
            ExpenseTemplateEntity(
                id = "tpl-1",
                templateName = "Morning Bus",
                categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.MORNING_BUS,
                defaultAmountPaise = 1500L,
                paymentMethod = "Cash",
                startingLocation = "Home",
                destination = "College",
                createdAt = 1797729000000L
            )
        )
        assertEquals(1, repo.allTemplates.first().size)
        assertEquals(0, repo.allExpenses.first().size)
    }

    @Test
    fun `JSON backup and restore supports validation, duplicate detection, merge, and replace`() = runTest {
        repo.ensureDefaultCategoriesSeeded()
        val t = 1797729000000L

        repo.saveExpense(
            ExpenseEntity(
                id = "exp-1",
                amountPaise = 3000L,
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.BREAKFAST,
                spentAtEpochMillis = t,
                timeZoneId = "Asia/Kolkata",
                createdAtEpochMillis = t,
                updatedAtEpochMillis = t,
                description = "Idli & tea"
            )
        )
        repo.saveBudget(2026, 12, null, 500000L).getOrThrow()
        repo.saveTemplate(
            ExpenseTemplateEntity(
                id = "tpl-bus",
                templateName = "Evening Bus",
                categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.EVENING_BUS,
                defaultAmountPaise = 1500L,
                paymentMethod = "Cash",
                startingLocation = "College",
                destination = "Home",
                createdAt = t
            )
        )

        val csv = backupRepo.exportCsv()
        assertTrue(csv.contains("amount_paise"))
        assertTrue(csv.contains("3000"))
        assertTrue(csv.contains("Breakfast"))

        val jsonBackup = backupRepo.exportJsonBackup()
        assertTrue(jsonBackup.contains("\"schemaVersion\": 2"))
        assertTrue(jsonBackup.contains("\"currencyCode\": \"INR\""))
        assertTrue(jsonBackup.contains("\"periodId\": \"2026-12\""))

        // Merge back into same DB -> detects 1 duplicate and skips it
        val preview = backupRepo.inspectBackup(jsonBackup).getOrThrow()
        assertEquals(1, preview.totalExpenses)
        assertEquals(1, preview.duplicateExpenseCount)
        assertEquals(1, preview.totalBudgets)
        assertEquals(1, preview.totalTemplates)

        val mergeRes = backupRepo.restoreBackup(preview.payload, RestoreMode.MERGE)
        assertEquals(0, mergeRes.expensesInserted)
        assertEquals(1, mergeRes.expensesSkippedDuplicates)

        // Add another expense, then Replace -> returns strictly to backed-up state
        repo.saveExpense(
            ExpenseEntity(
                id = "exp-2",
                amountPaise = 1000L,
                categoryId = DefaultCategories.EDUCATION,
                subcategoryId = DefaultCategories.XEROX,
                spentAtEpochMillis = t,
                timeZoneId = "Asia/Kolkata",
                createdAtEpochMillis = t,
                updatedAtEpochMillis = t
            )
        )
        assertEquals(2, repo.allExpenses.first().size)

        val replaceRes = backupRepo.restoreBackup(preview.payload, RestoreMode.REPLACE)
        assertEquals(1, replaceRes.expensesInserted)
        assertEquals(1, repo.allExpenses.first().size)
        assertEquals("exp-1", repo.allExpenses.first().first().id)
        assertEquals(1, repo.allBudgets.first().size)
        assertEquals(1, repo.allTemplates.first().size)
    }

    @Test
    fun `invalid JSON backup is rejected cleanly`() = runTest {
        val result = backupRepo.inspectBackup("{ \"not\": \"a valid backup\" }")
        assertTrue(result.isFailure)
    }

    @Test
    fun `saveExpense populates category snapshots and v1 backup restores cleanly`() = runTest {
        repo.ensureDefaultCategoriesSeeded()
        val t = 1797729000000L
        repo.saveExpense(
            ExpenseEntity(
                id = "snap-1",
                amountPaise = 2500L,
                categoryId = DefaultCategories.EDUCATION,
                subcategoryId = DefaultCategories.XEROX,
                spentAtEpochMillis = t,
                timeZoneId = "Asia/Kolkata",
                createdAtEpochMillis = t,
                updatedAtEpochMillis = t
            )
        )
        val saved = repo.getExpenseById("snap-1")!!
        assertEquals("INR", saved.currencyCode)
        assertEquals("Education", saved.categoryNameSnapshot)
        assertEquals("Xerox", saved.subcategoryNameSnapshot)

        val v1Json = """
            {
              "schemaVersion": 1,
              "exportedAtEpochMillis": $t,
              "categories": [],
              "expenses": [
                {
                  "id": "v1-exp-1",
                  "amountPaise": 1500,
                  "categoryId": "${DefaultCategories.TRANSPORT}",
                  "subcategoryId": "${DefaultCategories.MORNING_BUS}",
                  "spentAtEpochMillis": $t,
                  "timeZoneId": "Asia/Kolkata",
                  "createdAtEpochMillis": $t,
                  "updatedAtEpochMillis": $t
                }
              ],
              "budgets": [
                {
                  "id": "v1-bud-1",
                  "year": 2026,
                  "month": 11,
                  "budgetAmountPaise": 300000,
                  "createdAt": $t,
                  "updatedAt": $t
                }
              ],
              "templates": []
            }
        """.trimIndent()
        val parsed = backupRepo.parseAndValidateBackupJson(v1Json).getOrThrow()
        assertEquals("INR", parsed.expenses.first().currencyCode)
        assertEquals("2026-11", parsed.budgets.first().periodId)
    }
}

