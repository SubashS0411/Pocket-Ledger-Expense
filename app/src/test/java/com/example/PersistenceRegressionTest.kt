package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.preferences.PreferencesManager
import com.example.data.remote.buildBudgetCreateMap
import com.example.data.remote.buildBudgetUpdateMap
import com.example.data.remote.buildCategoryCreateMap
import com.example.data.remote.buildCategoryUpdateMap
import com.example.data.remote.buildExpenseCreateMap
import com.example.data.remote.buildExpenseUpdateMap
import com.example.data.remote.buildTemplateCreateMap
import com.example.data.remote.buildTemplateUpdateMap
import com.example.data.repository.BackupRepository
import com.example.data.repository.LedgerRepository
import com.example.ui.viewmodel.LedgerViewModel
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersistenceRegressionTest {

    @Test
    fun `v1 to v2 migration validates schema and preserves rows`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "m12_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // 1. Create a real v1 SQLite database with pre-existing rows across all 4 tables.
        val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        raw.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, `categoryType` TEXT NOT NULL, `parentCategoryId` TEXT, `isDefault` INTEGER NOT NULL, `isArchived` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_parentCategoryId` ON `categories` (`parentCategoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_categoryType` ON `categories` (`categoryType`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_isArchived` ON `categories` (`isArchived`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `expenses` (`id` TEXT NOT NULL, `amountPaise` INTEGER NOT NULL, `categoryId` TEXT NOT NULL, `subcategoryId` TEXT, `spentAtEpochMillis` INTEGER NOT NULL, `timeZoneId` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `paymentMethod` TEXT, `description` TEXT, `journeyType` TEXT, `arrivalAtEpochMillis` INTEGER, `startingLocation` TEXT, `destination` TEXT, PRIMARY KEY(`id`), FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`subcategoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_subcategoryId` ON `expenses` (`subcategoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_spentAtEpochMillis` ON `expenses` (`spentAtEpochMillis`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `budgets` (`id` TEXT NOT NULL, `categoryId` TEXT, `year` INTEGER NOT NULL, `month` INTEGER NOT NULL, `budgetAmountPaise` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_year_month_categoryId` ON `budgets` (`year`, `month`, `categoryId`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `expense_templates` (`id` TEXT NOT NULL, `templateName` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `subcategoryId` TEXT, `defaultAmountPaise` INTEGER NOT NULL, `paymentMethod` TEXT, `startingLocation` TEXT, `destination` TEXT, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_categoryId` ON `expense_templates` (`categoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_subcategoryId` ON `expense_templates` (`subcategoryId`)")

        val t = 1797000000000L
        raw.execSQL("INSERT INTO categories VALUES ('${DefaultCategories.TRANSPORT}', 'Transport', 'bus', 'MAIN', NULL, 1, 0)")
        raw.execSQL("INSERT INTO categories VALUES ('${DefaultCategories.MORNING_BUS}', 'Morning Bus', 'bus', 'SUBCATEGORY', '${DefaultCategories.TRANSPORT}', 1, 0)")
        raw.execSQL("INSERT INTO expenses VALUES ('old-exp-1', 1500, '${DefaultCategories.TRANSPORT}', '${DefaultCategories.MORNING_BUS}', $t, 'Asia/Kolkata', $t, $t, 'Cash', 'Morning ride', 'Morning Bus', NULL, 'Home', 'College')")
        raw.execSQL("INSERT INTO budgets VALUES ('old-bud-1', NULL, 2026, 11, 500000, $t, $t)")
        raw.execSQL("INSERT INTO expense_templates VALUES ('old-tpl-1', 'College Bus', '${DefaultCategories.TRANSPORT}', '${DefaultCategories.MORNING_BUS}', 1500, 'Cash', 'Home', 'College', $t)")
        raw.version = 1
        raw.close()

        // 2. Open via Room v2 with MIGRATION_1_2 — must pass TableInfo validation without throwing!
        val migratedDb = Room.databaseBuilder(context, PocketLedgerDatabase::class.java, dbName)
            .addMigrations(*PocketLedgerDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = LedgerRepository(migratedDb)
            val exp = repo.getExpenseById("old-exp-1")
            assertNotNull(exp)
            assertEquals("INR", exp!!.currencyCode)
            assertEquals("Transport", exp.categoryNameSnapshot)
            assertEquals("Morning Bus", exp.subcategoryNameSnapshot)
            assertFalse(exp.createdFromTemplate)

            val budgets = repo.allBudgets.first()
            assertEquals(1, budgets.size)
            assertEquals("2026-11", budgets.first().periodId)

            val templates = repo.allTemplates.first()
            assertEquals(1, templates.size)
            assertEquals(t, templates.first().updatedAt)

            // 3. Verify saving new rows works cleanly on the migrated database.
            val enriched = repo.saveExpense(
                ExpenseEntity(
                    id = "new-exp-2",
                    amountPaise = 4500L,
                    categoryId = DefaultCategories.FOOD,
                    subcategoryId = DefaultCategories.LUNCH,
                    spentAtEpochMillis = t + 5000L,
                    timeZoneId = "Asia/Kolkata",
                    createdAtEpochMillis = t + 5000L,
                    updatedAtEpochMillis = t + 5000L
                )
            )
            assertEquals("Food", enriched.categoryNameSnapshot)
            assertEquals("Lunch", enriched.subcategoryNameSnapshot)
            assertEquals(2, repo.allExpenses.first().size)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `v2 to v3 migration self-heals defaults and preserves rows`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "m23_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        // Reproduce the exact broken v2 state produced by the earlier ALTER TABLE migration.
        val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        raw.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, `categoryType` TEXT NOT NULL, `parentCategoryId` TEXT, `isDefault` INTEGER NOT NULL, `isArchived` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_parentCategoryId` ON `categories` (`parentCategoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_categoryType` ON `categories` (`categoryType`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_isArchived` ON `categories` (`isArchived`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `expenses` (`id` TEXT NOT NULL, `amountPaise` INTEGER NOT NULL, `categoryId` TEXT NOT NULL, `subcategoryId` TEXT, `spentAtEpochMillis` INTEGER NOT NULL, `timeZoneId` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `paymentMethod` TEXT, `description` TEXT, `journeyType` TEXT, `arrivalAtEpochMillis` INTEGER, `startingLocation` TEXT, `destination` TEXT, `currencyCode` TEXT NOT NULL DEFAULT 'INR', `categoryNameSnapshot` TEXT, `subcategoryNameSnapshot` TEXT, `createdFromTemplate` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`), FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`subcategoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_subcategoryId` ON `expenses` (`subcategoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_spentAtEpochMillis` ON `expenses` (`spentAtEpochMillis`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `budgets` (`id` TEXT NOT NULL, `categoryId` TEXT, `year` INTEGER NOT NULL, `month` INTEGER NOT NULL, `budgetAmountPaise` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `periodId` TEXT NOT NULL DEFAULT '', PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_year_month_categoryId` ON `budgets` (`year`, `month`, `categoryId`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `expense_templates` (`id` TEXT NOT NULL, `templateName` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `subcategoryId` TEXT, `defaultAmountPaise` INTEGER NOT NULL, `paymentMethod` TEXT, `startingLocation` TEXT, `destination` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_categoryId` ON `expense_templates` (`categoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_subcategoryId` ON `expense_templates` (`subcategoryId`)")

        val t = 1797000000000L
        raw.execSQL("INSERT INTO categories VALUES ('${DefaultCategories.FOOD}', 'Food', 'food', 'MAIN', NULL, 1, 0)")
        raw.execSQL("INSERT INTO categories VALUES ('${DefaultCategories.LUNCH}', 'Lunch', 'lunch', 'SUBCATEGORY', '${DefaultCategories.FOOD}', 1, 0)")
        raw.execSQL("INSERT INTO expenses VALUES ('broken-exp-1', 6000, '${DefaultCategories.FOOD}', '${DefaultCategories.LUNCH}', $t, 'Asia/Kolkata', $t, $t, 'UPI', 'Mess lunch', NULL, NULL, NULL, NULL, '', NULL, NULL, 0)")
        raw.execSQL("INSERT INTO budgets VALUES ('broken-bud-1', NULL, 2026, 12, 500000, $t, $t, '')")
        raw.execSQL("INSERT INTO expense_templates VALUES ('broken-tpl-1', 'Mess Lunch', '${DefaultCategories.FOOD}', '${DefaultCategories.LUNCH}', 6000, 'UPI', NULL, NULL, $t, 0)")
        raw.version = 2
        raw.close()

        val healedDb = Room.databaseBuilder(context, PocketLedgerDatabase::class.java, dbName)
            .addMigrations(*PocketLedgerDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = LedgerRepository(healedDb)
            val oldExp = repo.getExpenseById("broken-exp-1")
            assertNotNull(oldExp)
            assertEquals("INR", oldExp!!.currencyCode)
            assertEquals("Food", oldExp.categoryNameSnapshot)
            assertEquals("Lunch", oldExp.subcategoryNameSnapshot)

            val oldBudget = repo.allBudgets.first().single()
            assertEquals("2026-12", oldBudget.periodId)

            val oldTpl = repo.allTemplates.first().single()
            assertEquals(t, oldTpl.updatedAt)

            // Confirm brand-new writes succeed cleanly after repair.
            repo.saveExpense(
                ExpenseEntity(
                    id = "post-heal-exp-2",
                    amountPaise = 2500L,
                    categoryId = DefaultCategories.EDUCATION,
                    subcategoryId = DefaultCategories.XEROX,
                    spentAtEpochMillis = t + 2000L,
                    timeZoneId = "Asia/Kolkata",
                    createdAtEpochMillis = t + 2000L,
                    updatedAtEpochMillis = t + 2000L
                )
            )
            assertEquals(2, healedDb.expenseDao().getAll().size)
        } finally {
            healedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun `budgets, templates, and custom categories persist CRUD cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            repo.ensureDefaultCategoriesSeeded()

            // Budget create -> update -> delete
            val bud = repo.saveBudget(2026, 12, null, 400000L).getOrThrow()
            assertEquals("2026-12", bud.periodId)
            val updated = repo.saveBudget(2026, 12, null, 600000L).getOrThrow()
            assertEquals(bud.id, updated.id)
            assertEquals(600000L, repo.allBudgets.first().single().budgetAmountPaise)
            repo.deleteBudget(bud.id)
            assertTrue(repo.allBudgets.first().isEmpty())

            // Custom category create -> rename -> archive
            val cat = repo.createCustomCategory("Laundry", "category").getOrThrow()
            repo.updateCategoryName(cat.id, "Dry Cleaning").getOrThrow()
            assertEquals("Dry Cleaning", db.categoryDao().getById(cat.id)!!.name)
            repo.setCategoryArchived(cat.id, true)
            assertTrue(db.categoryDao().getById(cat.id)!!.isArchived)

            // Template create -> update -> delete
            val t = 1797729000000L
            val tpl = ExpenseTemplateEntity(
                id = "tpl-crud-1",
                templateName = "Idli Breakfast",
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.BREAKFAST,
                defaultAmountPaise = 3500L,
                paymentMethod = "UPI",
                createdAt = t,
                updatedAt = t
            )
            repo.saveTemplate(tpl)
            repo.saveTemplate(tpl.copy(defaultAmountPaise = 4000L, updatedAt = t + 1000L))
            assertEquals(4000L, repo.allTemplates.first().single().defaultAmountPaise)
            repo.deleteTemplate(tpl.id)
            assertTrue(repo.allTemplates.first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `firestore payload builders strictly match firestore rules keys and delete cleared fields`() {
        val uid = "uid_123"
        val now = 1797729000000L

        val expense = ExpenseEntity(
            id = "exp-1",
            amountPaise = 2500L,
            categoryId = DefaultCategories.TRANSPORT,
            subcategoryId = null,
            spentAtEpochMillis = now,
            timeZoneId = "Asia/Kolkata",
            createdAtEpochMillis = now,
            updatedAtEpochMillis = now + 1000L,
            paymentMethod = "UPI",
            description = null,
            categoryNameSnapshot = "Transport",
            subcategoryNameSnapshot = null,
            createdFromTemplate = true
        )
        val expCreateAllowed = setOf(
            "userId", "amountPaise", "currencyCode", "categoryId", "categoryNameSnapshot",
            "subcategoryId", "subcategoryNameSnapshot", "spentAtEpochMillis", "timeZoneId",
            "createdAtEpochMillis", "updatedAtEpochMillis", "paymentMethod", "description",
            "journeyType", "arrivalAtEpochMillis", "startingLocation", "destination",
            "createdFromTemplate", "createdAt", "updatedAt"
        )
        val expCreate = buildExpenseCreateMap(uid, expense)
        assertTrue(expCreateAllowed.containsAll(expCreate.keys))
        assertTrue(expCreate.keys.containsAll(listOf("userId", "amountPaise", "categoryId", "spentAtEpochMillis", "timeZoneId", "createdAtEpochMillis", "updatedAtEpochMillis", "createdAt", "updatedAt")))

        val expUpdateAllowed = expCreateAllowed - setOf("userId", "createdAt", "createdAtEpochMillis")
        val expUpdate = buildExpenseUpdateMap(expense)
        assertTrue(expUpdateAllowed.containsAll(expUpdate.keys))
        assertEquals(FieldValue.delete(), expUpdate["description"])
        assertEquals(FieldValue.delete(), expUpdate["subcategoryId"])

        val cat = CategoryEntity("custom_abc", "Gym", "category", CategoryType.SUBCATEGORY, DefaultCategories.OTHER, isDefault = false, isArchived = false)
        val catCreateAllowed = setOf("userId", "name", "icon", "categoryType", "parentCategoryId", "defaultCategory", "archived", "createdAt", "updatedAt")
        assertTrue(catCreateAllowed.containsAll(buildCategoryCreateMap(uid, cat).keys))
        val catUpdateAllowed = setOf("name", "icon", "categoryType", "parentCategoryId", "archived", "updatedAt")
        assertTrue(catUpdateAllowed.containsAll(buildCategoryUpdateMap(cat).keys))

        val bud = BudgetEntity("bud-1", null, 2026, 12, 500000L, now, now)
        val budCreateAllowed = setOf("userId", "categoryId", "year", "month", "periodId", "budgetAmountPaise", "createdAtEpochMillis", "updatedAtEpochMillis", "createdAt", "updatedAt")
        assertTrue(budCreateAllowed.containsAll(buildBudgetCreateMap(uid, bud).keys))
        val budUpdateAllowed = setOf("categoryId", "year", "month", "periodId", "budgetAmountPaise", "updatedAtEpochMillis", "updatedAt")
        val budUpdate = buildBudgetUpdateMap(bud)
        assertTrue(budUpdateAllowed.containsAll(budUpdate.keys))
        assertEquals(FieldValue.delete(), budUpdate["categoryId"])

        val tpl = ExpenseTemplateEntity("tpl-1", "Bus", DefaultCategories.TRANSPORT, DefaultCategories.MORNING_BUS, 1500L, "Cash", "Home", "College", now, now)
        val tplCreateAllowed = setOf("userId", "templateName", "categoryId", "subcategoryId", "defaultAmountPaise", "paymentMethod", "startingLocation", "destination", "createdAtEpochMillis", "updatedAtEpochMillis", "createdAt", "updatedAt")
        assertTrue(tplCreateAllowed.containsAll(buildTemplateCreateMap(uid, tpl).keys))
        val tplUpdateAllowed = setOf("templateName", "categoryId", "subcategoryId", "defaultAmountPaise", "paymentMethod", "startingLocation", "destination", "updatedAtEpochMillis", "updatedAt")
        assertTrue(tplUpdateAllowed.containsAll(buildTemplateUpdateMap(tpl).keys))
    }

    @Test
    fun `viewModel surfaces local database failure honestly instead of saying saved`() = kotlinx.coroutines.runBlocking {
        val mainExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            val backupRepo = BackupRepository(db)
            val prefs = PreferencesManager(context)
            val vm = LedgerViewModel(repo, backupRepo, prefs, cloudRepository = null)

            kotlinx.coroutines.withContext(Dispatchers.IO) {
                repo.ensureDefaultCategoriesSeeded()
            }

            // 1. Invalid budget limit must surface error status and never say "Budget saved".
            val snackbar1 = kotlinx.coroutines.CompletableDeferred<String>()
            val collector1 = launch(mainDispatcher) {
                vm.snackbarEvents.collect { event ->
                    snackbar1.complete(event.message)
                }
            }
            val status1 = kotlinx.coroutines.CompletableDeferred<Pair<String, Boolean>>()
            vm.saveBudget(
                year = 2026,
                month = 12,
                categoryId = null,
                amountPaise = 0L,
                onStatus = { msg, isErr -> status1.complete(msg to isErr) }
            )
            val (callbackStatus, callbackIsError) = kotlinx.coroutines.withTimeout(5_000L) {
                status1.await()
            }
            val snackbarMsg1 = kotlinx.coroutines.withTimeout(5_000L) {
                snackbar1.await()
            }
            collector1.cancel()

            assertTrue("Expected error status flag", callbackIsError)
            assertTrue("Expected failure message, got: $callbackStatus", callbackStatus.contains("Could not save budget"))
            assertFalse("Must never claim saved on failure: $snackbarMsg1", snackbarMsg1.equals("Budget saved", ignoreCase = true))

            // 2. Real SQLite FK constraint failure on saveExpense must surface error and never say "Expense saved".
            val snackbar2 = kotlinx.coroutines.CompletableDeferred<String>()
            val collector2 = launch(mainDispatcher) {
                vm.snackbarEvents.collect { event ->
                    snackbar2.complete(event.message)
                }
            }
            val now = 1797729000000L
            vm.saveExpense(
                expense = ExpenseEntity(
                    id = "fk-fail-1",
                    amountPaise = 5000L,
                    categoryId = "nonexistent_category_id",
                    spentAtEpochMillis = now,
                    timeZoneId = "Asia/Kolkata",
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now
                ),
                isEdit = false
            )
            val snackbarMsg2 = kotlinx.coroutines.withTimeout(5_000L) {
                snackbar2.await()
            }
            collector2.cancel()

            assertTrue("Expected FK error message, got: $snackbarMsg2", snackbarMsg2.contains("Could not save expense"))
            assertFalse("Must never claim saved on FK failure: $snackbarMsg2", snackbarMsg2.equals("Expense saved", ignoreCase = true))
        } finally {
            db.close()
            Dispatchers.resetMain()
            mainExecutor.shutdown()
        }
    }

    @Test
    fun `viewModel saveExpense and saveExpenseWithTemplate persist to Room and emit in expenses flow`() = kotlinx.coroutines.runBlocking {
        val mainExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            val backupRepo = BackupRepository(db)
            val prefs = PreferencesManager(context)
            val vm = LedgerViewModel(repo, backupRepo, prefs, cloudRepository = null)

            val localResult1 = kotlinx.coroutines.CompletableDeferred<Pair<Boolean, String?>>()
            val now = 1797729000000L
            vm.saveExpense(
                expense = ExpenseEntity(
                    id = "vm-exp-1",
                    amountPaise = 4500L,
                    categoryId = DefaultCategories.FOOD,
                    subcategoryId = DefaultCategories.LUNCH,
                    spentAtEpochMillis = now,
                    timeZoneId = "Asia/Kolkata",
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now
                ),
                isEdit = false,
                onLocalResult = { ok, err -> localResult1.complete(ok to err) }
            )
            val (ok1, err1) = kotlinx.coroutines.withTimeout(5_000L) { localResult1.await() }
            assertTrue("Expected local save success, got err=$err1", ok1)

            val localResult2 = kotlinx.coroutines.CompletableDeferred<Pair<Boolean, String?>>()
            val tpl = ExpenseTemplateEntity(
                id = "vm-tpl-1",
                templateName = "Morning Bus 21A",
                categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.MORNING_BUS,
                defaultAmountPaise = 1500L,
                paymentMethod = "Cash",
                startingLocation = "Home",
                destination = "College",
                createdAt = now,
                updatedAt = now
            )
            vm.saveExpenseWithTemplate(
                expense = ExpenseEntity(
                    id = "vm-exp-2",
                    amountPaise = 1500L,
                    categoryId = DefaultCategories.TRANSPORT,
                    subcategoryId = DefaultCategories.MORNING_BUS,
                    spentAtEpochMillis = now + 1000L,
                    timeZoneId = "Asia/Kolkata",
                    createdAtEpochMillis = now + 1000L,
                    updatedAtEpochMillis = now + 1000L,
                    startingLocation = "Home",
                    destination = "College"
                ),
                template = tpl,
                onLocalResult = { ok, err -> localResult2.complete(ok to err) }
            )
            val (ok2, err2) = kotlinx.coroutines.withTimeout(5_000L) { localResult2.await() }
            assertTrue("Expected local saveWithTemplate success, got err=$err2", ok2)

            val storedExpenses = db.expenseDao().getAll()
            assertEquals(2, storedExpenses.size)
            val storedTemplates = db.templateDao().getAll()
            assertTrue("Expected saved template vm-tpl-1", storedTemplates.any { it.id == "vm-tpl-1" })
            assertTrue(
                "Expected only vm-tpl-1 (plus optional 7 starter presets), got ${storedTemplates.size}",
                storedTemplates.size == 1 || storedTemplates.size == 8
            )

            val emitted = kotlinx.coroutines.withTimeout(5_000L) {
                vm.expenses.first { it.size == 2 }
            }
            assertEquals(setOf("vm-exp-1", "vm-exp-2"), emitted.map { it.id }.toSet())
        } finally {
            db.close()
            Dispatchers.resetMain()
            mainExecutor.shutdown()
        }
    }

    @Test
    fun `real SQLite v3 to v4 migration adds category updatedAt and preserves rows`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "v3_migration_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()

        val raw = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        raw.execSQL("CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, `categoryType` TEXT NOT NULL, `parentCategoryId` TEXT, `isDefault` INTEGER NOT NULL, `isArchived` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_parentCategoryId` ON `categories` (`parentCategoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_categoryType` ON `categories` (`categoryType`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_isArchived` ON `categories` (`isArchived`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `expenses` (`id` TEXT NOT NULL, `amountPaise` INTEGER NOT NULL, `categoryId` TEXT NOT NULL, `subcategoryId` TEXT, `spentAtEpochMillis` INTEGER NOT NULL, `timeZoneId` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, `paymentMethod` TEXT, `description` TEXT, `journeyType` TEXT, `arrivalAtEpochMillis` INTEGER, `startingLocation` TEXT, `destination` TEXT, `currencyCode` TEXT NOT NULL, `categoryNameSnapshot` TEXT, `subcategoryNameSnapshot` TEXT, `createdFromTemplate` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT , FOREIGN KEY(`subcategoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT )")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_subcategoryId` ON `expenses` (`subcategoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_spentAtEpochMillis` ON `expenses` (`spentAtEpochMillis`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `budgets` (`id` TEXT NOT NULL, `categoryId` TEXT, `year` INTEGER NOT NULL, `month` INTEGER NOT NULL, `budgetAmountPaise` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `periodId` TEXT NOT NULL, PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_year_month_categoryId` ON `budgets` (`year`, `month`, `categoryId`)")

        raw.execSQL("CREATE TABLE IF NOT EXISTS `expense_templates` (`id` TEXT NOT NULL, `templateName` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `subcategoryId` TEXT, `defaultAmountPaise` INTEGER NOT NULL, `paymentMethod` TEXT, `startingLocation` TEXT, `destination` TEXT, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_categoryId` ON `expense_templates` (`categoryId`)")
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_subcategoryId` ON `expense_templates` (`subcategoryId`)")

        raw.execSQL("INSERT INTO categories VALUES ('custom_gym', 'Gym', 'category', 'SUBCATEGORY', '${DefaultCategories.OTHER}', 0, 0)")
        raw.version = 3
        raw.close()

        val upgraded = Room.databaseBuilder(context, PocketLedgerDatabase::class.java, dbName)
            .addMigrations(*PocketLedgerDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val gym = upgraded.categoryDao().getById("custom_gym")
            assertNotNull(gym)
            assertEquals(0L, gym!!.updatedAt)
            val repo = LedgerRepository(upgraded)
            val renamed = repo.updateCategoryName("custom_gym", "Fitness Gym").getOrThrow()
            assertTrue(renamed.updatedAt > 0L)
        } finally {
            upgraded.close()
            dbFile.delete()
        }
    }

    @Test
    fun `atomic saveExpenseWithTemplate rolls back expense when template validation fails`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            repo.ensureDefaultCategoriesSeeded()
            val t = 1797729000000L
            val expense = ExpenseEntity(
                id = "orphan-check-1",
                amountPaise = 2000L,
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.LUNCH,
                spentAtEpochMillis = t,
                timeZoneId = "Asia/Kolkata",
                createdAtEpochMillis = t,
                updatedAtEpochMillis = t
            )
            val invalidTemplate = ExpenseTemplateEntity(
                id = "bad-tpl-1",
                templateName = "   ",
                categoryId = DefaultCategories.FOOD,
                defaultAmountPaise = 2000L,
                createdAt = t,
                updatedAt = t
            )
            val failed = runCatching { repo.saveExpenseWithTemplate(expense, invalidTemplate) }.isFailure
            assertTrue("Expected template validation failure", failed)
            assertTrue("Expense must be rolled back on template failure", db.expenseDao().getAll().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun `payload builders normalize invalid periodId and categoryType, and repository enforces Firestore bounds`() = runTest {
        val now = 1797729000000L
        val badBudget = BudgetEntity("b1", null, 2026, 1, 5000L, now, now, periodId = "2026-1")
        assertEquals("2026-01", buildBudgetCreateMap("u1", badBudget)["periodId"])
        assertEquals("2026-01", buildBudgetUpdateMap(badBudget)["periodId"])

        val badCat = CategoryEntity("c1", "Test", "category", "UNKNOWN_TYPE", DefaultCategories.OTHER)
        assertEquals(CategoryType.SUBCATEGORY, buildCategoryCreateMap("u1", badCat)["categoryType"])
        assertEquals(CategoryType.SUBCATEGORY, buildCategoryUpdateMap(badCat)["categoryType"])

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            assertTrue(repo.saveBudget(1999, 12, null, 5000L).isFailure)
            assertTrue(repo.saveBudget(2101, 1, null, 5000L).isFailure)
            assertTrue(repo.saveBudget(2026, 12, null, 100_000_000_001L).isFailure)
            assertTrue(repo.createCustomCategory("a".repeat(81)).isFailure)
        } finally {
            db.close()
        }
    }

    @Test
    fun `backup validation rejects malformed rules violations and CSV export sanitizes formula prefixes`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            val backupRepo = BackupRepository(db)
            repo.ensureDefaultCategoriesSeeded()
            val t = 1797729000000L

            repo.saveExpense(
                ExpenseEntity(
                    id = "csv-1",
                    amountPaise = 2500L,
                    categoryId = DefaultCategories.FOOD,
                    subcategoryId = DefaultCategories.SNACKS,
                    spentAtEpochMillis = t,
                    timeZoneId = "Asia/Kolkata",
                    createdAtEpochMillis = t,
                    updatedAtEpochMillis = t,
                    description = "=HYPERLINK(\"http://evil.example\")"
                )
            )
            val csv = backupRepo.exportCsv()
            assertTrue("CSV must neutralize formula prefix", csv.contains("'=HYPERLINK"))

            // Reject arrival before departure
            val badArrivalJson = """
                {
                  "schemaVersion": 2,
                  "categories": [],
                  "expenses": [
                    {
                      "id": "e1",
                      "amountPaise": 1000,
                      "categoryId": "${DefaultCategories.TRANSPORT}",
                      "spentAtEpochMillis": $t,
                      "arrivalAtEpochMillis": ${t - 1000},
                      "timeZoneId": "Asia/Kolkata"
                    }
                  ],
                  "budgets": [],
                  "templates": []
                }
            """.trimIndent()
            assertTrue(backupRepo.parseAndValidateBackupJson(badArrivalJson).isFailure)

            // Reject unknown budget categoryId
            val badBudgetCatJson = """
                {
                  "schemaVersion": 2,
                  "categories": [],
                  "expenses": [],
                  "budgets": [
                    {
                      "id": "b1",
                      "categoryId": "does_not_exist",
                      "year": 2026,
                      "month": 12,
                      "budgetAmountPaise": 5000
                    }
                  ],
                  "templates": []
                }
            """.trimIndent()
            assertTrue(backupRepo.parseAndValidateBackupJson(badBudgetCatJson).isFailure)

            // Repair malformed periodId and zero createdAt on import
            val repairJson = """
                {
                  "schemaVersion": 2,
                  "categories": [],
                  "expenses": [],
                  "budgets": [
                    {
                      "id": "b2",
                      "year": 2026,
                      "month": 3,
                      "periodId": "bad",
                      "budgetAmountPaise": 5000,
                      "createdAt": 0,
                      "updatedAt": 0
                    }
                  ],
                  "templates": []
                }
            """.trimIndent()
            val repaired = backupRepo.parseAndValidateBackupJson(repairJson).getOrThrow().budgets.single()
            assertEquals("2026-03", repaired.periodId)
            assertTrue(repaired.createdAt > 0L)
        } finally {
            db.close()
        }
    }

    @Test
    fun `multi-account database naming and preferences stay isolated per user`() = kotlinx.coroutines.runBlocking {
        assertEquals(PocketLedgerDatabase.DATABASE_NAME, PocketLedgerDatabase.databaseNameForUser("uid_a", isPrimaryOwner = true))
        val secondaryName = PocketLedgerDatabase.databaseNameForUser("uid_b", isPrimaryOwner = false)
        assertTrue(secondaryName != PocketLedgerDatabase.DATABASE_NAME)
        assertTrue(secondaryName.contains("uid_b"))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = PreferencesManager(context)
        assertTrue(prefs.resolveIsPrimaryLocalOwner("owner_1"))
        assertTrue(prefs.resolveIsPrimaryLocalOwner("owner_1"))
        assertFalse(prefs.resolveIsPrimaryLocalOwner("owner_2"))

        prefs.setStarterTemplatesSeeded(true, userId = "owner_1", isPrimaryOwner = true)
        assertTrue(prefs.getStarterTemplatesSeeded(userId = "owner_1", isPrimaryOwner = true))
        assertFalse(prefs.getStarterTemplatesSeeded(userId = "owner_2", isPrimaryOwner = false))

        prefs.updateFiredBudgetAlertKeys(setOf("2026-12|overall|80"), emptySet(), userId = "owner_1", isPrimaryOwner = true)
        assertTrue(prefs.getFiredBudgetAlertKeys(userId = "owner_1", isPrimaryOwner = true).contains("2026-12|overall|80"))
        assertTrue(prefs.getFiredBudgetAlertKeys(userId = "owner_2", isPrimaryOwner = false).isEmpty())
    }
}
