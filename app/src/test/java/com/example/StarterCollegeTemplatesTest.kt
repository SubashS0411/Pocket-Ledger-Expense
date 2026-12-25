package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.seed.DefaultCategories
import com.example.data.local.seed.StarterCollegeTemplates
import com.example.data.preferences.PreferencesManager
import com.example.data.remote.buildTemplateCreateMap
import com.example.data.repository.BackupRepository
import com.example.data.repository.LedgerRepository
import com.example.ui.viewmodel.LedgerSnackbarEvent
import com.example.ui.viewmodel.LedgerViewModel
import com.example.ui.viewmodel.UndoActionType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StarterCollegeTemplatesTest {

    @Test
    fun `starter college presets satisfy firestore rules and category references`() {
        val defaults = StarterCollegeTemplates.defaults(1_797_729_000_000L)
        val validIds = DefaultCategories.all.map { it.id }.toSet()
        val idRegex = Regex("^[a-zA-Z0-9_\\-]+$")
        val allowedKeys = setOf(
            "userId", "templateName", "categoryId", "subcategoryId",
            "defaultAmountPaise", "paymentMethod", "startingLocation",
            "destination", "createdAtEpochMillis", "updatedAtEpochMillis",
            "createdAt", "updatedAt"
        )

        assertEquals(7, defaults.size)
        assertEquals(StarterCollegeTemplates.allIds, defaults.map { it.id }.toSet())

        defaults.forEach { tpl ->
            assertTrue("Invalid Firestore ID: ${tpl.id}", idRegex.matches(tpl.id) && tpl.id.length in 1..128)
            assertTrue("Invalid name length: ${tpl.templateName}", tpl.templateName.length in 1..80)
            assertTrue("Invalid amount: ${tpl.defaultAmountPaise}", tpl.defaultAmountPaise in 1L..100_000_000_000L)
            assertTrue("Missing main category ${tpl.categoryId}", tpl.categoryId in validIds)
            tpl.subcategoryId?.let { subId ->
                assertTrue("Missing subcategory $subId", subId in validIds)
            }
            val payload = buildTemplateCreateMap("uid_test", tpl)
            assertTrue("Unexpected keys in Firestore payload: ${payload.keys - allowedKeys}", allowedKeys.containsAll(payload.keys))
        }
    }

    @Test
    fun `restoreMissingStarterTemplates seeds once and preserves user customizations`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            val firstAdded = repo.restoreMissingStarterTemplates(1_797_729_000_000L)
            assertEquals(7, firstAdded.size)
            assertEquals(7, repo.getAllTemplates().size)

            // Customize Mess Fee amount and delete Printing & Xerox.
            val messFee = repo.getAllTemplates().first { it.id == StarterCollegeTemplates.ID_MESS_FEE }
            repo.saveTemplate(messFee.copy(defaultAmountPaise = 420_000L))
            repo.deleteTemplate(StarterCollegeTemplates.ID_PRINTING_XEROX)

            // Restoring should bring back only Printing & Xerox and keep Mess Fee at ₹4,200.
            val restored = repo.restoreMissingStarterTemplates(1_797_730_000_000L)
            assertEquals(listOf(StarterCollegeTemplates.ID_PRINTING_XEROX), restored.map { it.id })
            val updatedMessFee = repo.getAllTemplates().first { it.id == StarterCollegeTemplates.ID_MESS_FEE }
            assertEquals(420_000L, updatedMessFee.defaultAmountPaise)
            assertEquals(7, repo.getAllTemplates().size)
        } finally {
            db.close()
        }
    }

    @Test
    fun `buildExpenseFromTemplate applies snapshots and optional long-press overrides`() {
        val catsById = DefaultCategories.all.associateBy { it.id }
        val canteen = StarterCollegeTemplates.defaults().first { it.id == StarterCollegeTemplates.ID_CANTEEN_SNACKS }

        val defaultExpense = StarterCollegeTemplates.buildExpenseFromTemplate(
            template = canteen,
            categoriesById = catsById,
            nowMillis = 1_797_729_000_000L,
            expenseId = "exp-default"
        )
        assertTrue(defaultExpense.createdFromTemplate)
        assertEquals(4_000L, defaultExpense.amountPaise)
        assertEquals("INR", defaultExpense.currencyCode)
        assertEquals("Food", defaultExpense.categoryNameSnapshot)
        assertEquals("Snacks", defaultExpense.subcategoryNameSnapshot)
        assertEquals("Canteen Snacks", defaultExpense.description)
        assertEquals("UPI", defaultExpense.paymentMethod)

        val overridden = StarterCollegeTemplates.buildExpenseFromTemplate(
            template = canteen,
            categoriesById = catsById,
            overrideAmountPaise = 7_500L,
            overridePaymentMethod = "Cash",
            overrideNote = "Samosa and puff with friends",
            nowMillis = 1_797_729_005_000L,
            expenseId = "exp-override"
        )
        assertEquals(7_500L, overridden.amountPaise)
        assertEquals("Cash", overridden.paymentMethod)
        assertEquals("Samosa and puff with friends", overridden.description)
        assertTrue(overridden.createdFromTemplate)
    }

    @Test
    fun `one-tap log emits DELETE_LOGGED Undo snackbar and undoLoggedExpense removes row`() = runBlocking {
        val mainExecutor = Executors.newSingleThreadExecutor()
        val mainDispatcher = mainExecutor.asCoroutineDispatcher()
        Dispatchers.setMain(mainDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = PocketLedgerDatabase.buildInMemory(context)
        try {
            val repo = LedgerRepository(db)
            val backupRepo = BackupRepository(db)
            val prefs = PreferencesManager(context)
            prefs.setStarterTemplatesSeeded(false)
            val vm = LedgerViewModel(repo, backupRepo, prefs, cloudRepository = null)

            // Wait for starter preset seeding to populate Room.
            val seeded = withTimeout(5_000L) {
                vm.templates.first { it.size == 7 }
            }
            val printing = seeded.first { it.id == StarterCollegeTemplates.ID_PRINTING_XEROX }

            val undoEventDeferred = CompletableDeferred<LedgerSnackbarEvent>()
            val collector = launch(mainDispatcher) {
                vm.snackbarEvents.collect { evt ->
                    if (evt.undoActionType == UndoActionType.DELETE_LOGGED && !undoEventDeferred.isCompleted) {
                        undoEventDeferred.complete(evt)
                    }
                }
            }

            val localDone = CompletableDeferred<Boolean>()
            vm.logExpenseFromTemplate(printing) { ok, _ -> localDone.complete(ok) }
            assertTrue(withTimeout(5_000L) { localDone.await() })

            val evt = withTimeout(5_000L) { undoEventDeferred.await() }
            collector.cancel()

            assertEquals(UndoActionType.DELETE_LOGGED, evt.undoActionType)
            assertNotNull(evt.undoExpense)
            val logged = evt.undoExpense!!
            assertTrue(logged.createdFromTemplate)
            assertEquals(2_000L, logged.amountPaise)
            assertNotNull(repo.getExpenseById(logged.id))

            // Execute Undo and verify row is removed cleanly from Room.
            val undoneDeferred = CompletableDeferred<String>()
            val undoCollector = launch(mainDispatcher) {
                vm.snackbarEvents.collect { e ->
                    if (e.message.startsWith("Undone") && !undoneDeferred.isCompleted) {
                        undoneDeferred.complete(e.message)
                    }
                }
            }
            vm.undoLoggedExpense(logged)
            val undoneMsg = withTimeout(5_000L) { undoneDeferred.await() }
            undoCollector.cancel()

            assertFalse(undoneMsg.isBlank())
            assertNull(repo.getExpenseById(logged.id))
            assertTrue(db.expenseDao().getAll().isEmpty())
        } finally {
            db.close()
            Dispatchers.resetMain()
            mainExecutor.shutdown()
        }
    }
}
