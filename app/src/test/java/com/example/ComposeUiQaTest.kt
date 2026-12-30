package com.example

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.preferences.ThemeMode
import com.example.domain.BudgetDashboardCalculator
import com.example.domain.LedgerAnalyticsCalculator
import com.example.domain.YearMonthKey
import com.example.ui.screens.AddEditExpenseScreen
import com.example.ui.screens.BudgetScreen
import com.example.ui.screens.BusTravelScreen
import com.example.ui.screens.FoodEntryScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.PocketLedgerTheme
import com.example.ui.viewmodel.CloudSyncState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

/**
 * Automated Jetpack Compose UI verification suite executed on Robolectric SDK 36
 * at a standard Android phone viewport (411x915dp, xxhdpi).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class ComposeUiQaTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val ist = TimeZone.getTimeZone("Asia/Kolkata")
    private val catsById = DefaultCategories.all.associateBy { it.id }
    private val verticalScrollable = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun istMillis(year: Int, month: Int, day: Int, hour: Int = 12, minute: Int = 0): Long =
        Calendar.getInstance(ist).apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month - 1)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }.timeInMillis

    @Test
    fun `home screen renders exact INR totals, txn count, and honest sync state`() {
        val now = istMillis(2026, 12, 20, 19, 0)
        val expenses = listOf(
            ExpenseEntity("e1", 1500L, DefaultCategories.TRANSPORT, DefaultCategories.MORNING_BUS, istMillis(2026, 12, 20, 7, 0), ist.id, now, now),
            ExpenseEntity("e2", 3000L, DefaultCategories.FOOD, DefaultCategories.BREAKFAST, istMillis(2026, 12, 20, 8, 0), ist.id, now, now),
            ExpenseEntity("e3", 1000L, DefaultCategories.EDUCATION, DefaultCategories.XEROX, istMillis(2026, 12, 20, 10, 0), ist.id, now, now)
        )
        val summary = LedgerAnalyticsCalculator.buildDashboardSummary(
            expenses = expenses,
            categoriesById = catsById,
            budgets = listOf(BudgetEntity("b1", null, 2026, 12, 400_000L, now, now, "2026-12")),
            nowMillis = now,
            timeZone = ist
        )

        composeRule.setContent {
            PocketLedgerTheme {
                HomeScreen(
                    summary = summary,
                    expenses = expenses,
                    categories = DefaultCategories.all,
                    templates = emptyList(),
                    onAddExpense = {},
                    onAddBusExpense = {},
                    onAddFoodScreen = {},
                    onAddXeroxExpense = {},
                    onUseTemplate = {},
                    onEditExpense = {},
                    onSeeAllHistory = {},
                    onOpenBudgetSettings = {},
                    syncState = CloudSyncState.Pending("expense queued offline")
                )
            }
        }

        composeRule.onNodeWithTag("home_today_total").assertIsDisplayed().assertTextEquals("₹55.00")
        composeRule.onNodeWithTag("home_week_total").assertIsDisplayed().assertTextEquals("₹55.00")
        composeRule.onNodeWithTag("home_month_total").assertIsDisplayed().assertTextEquals("₹55.00")
        composeRule.onNodeWithText("TODAY'S SPENDING · 3 TXNS").assertIsDisplayed()
        composeRule.onNodeWithText("Pending sync", substring = true).assertIsDisplayed()
    }

    @Test
    fun `home screen shows empty state for new user with zero fake data`() {
        val now = istMillis(2026, 12, 20, 12, 0)
        val summary = LedgerAnalyticsCalculator.buildDashboardSummary(emptyList(), catsById, emptyList(), now, ist)
        composeRule.setContent {
            PocketLedgerTheme {
                HomeScreen(
                    summary = summary,
                    expenses = emptyList(),
                    categories = DefaultCategories.all,
                    templates = emptyList(),
                    onAddExpense = {},
                    onAddBusExpense = {},
                    onAddFoodScreen = {},
                    onAddXeroxExpense = {},
                    onUseTemplate = {},
                    onEditExpense = {},
                    onSeeAllHistory = {},
                    onOpenBudgetSettings = {}
                )
            }
        }
        composeRule.onNodeWithTag("home_today_total").assertIsDisplayed().assertTextEquals("₹0.00")
        composeRule.onNodeWithTag("home_week_total").assertIsDisplayed().assertTextEquals("₹0.00")
        composeRule.onNodeWithTag("home_month_total").assertIsDisplayed().assertTextEquals("₹0.00")
        composeRule.onNode(verticalScrollable).performScrollToNode(hasText("No expenses yet"))
        composeRule.onNodeWithText("No expenses yet").assertIsDisplayed()
        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("empty_add_expense_button"))
        composeRule.onNodeWithTag("empty_add_expense_button").assertIsDisplayed()
    }

    @Test
    fun `add expense screen rejects zero amount and saves valid 15 INR expense`() {
        var savedExpense: ExpenseEntity? = null
        composeRule.setContent {
            PocketLedgerTheme {
                AddEditExpenseScreen(
                    categories = DefaultCategories.all,
                    templates = emptyList(),
                    defaultPaymentMethod = "Cash",
                    onSave = { entity, _ -> savedExpense = entity },
                    onBack = {}
                )
            }
        }

        // Invalid empty save
        composeRule.onNodeWithTag("save_expense_button").performScrollTo().performClick()
        assertNull(savedExpense)
        composeRule.onNodeWithTag("save_expense_error_banner").performScrollTo().assertIsDisplayed()

        // Valid ₹15 save
        composeRule.onNodeWithTag("expense_amount_input").performScrollTo().performTextInput("15")
        composeRule.onNodeWithTag("save_expense_button").performScrollTo().performClick()
        val saved = requireNotNull(savedExpense)
        assertEquals(1500L, saved.amountPaise)
        assertEquals("Cash", saved.paymentMethod)
    }

    @Test
    fun `bus travel screen applies preset and saves morning bus journey`() {
        var savedBus: ExpenseEntity? = null
        composeRule.setContent {
            PocketLedgerTheme {
                BusTravelScreen(
                    categories = DefaultCategories.all,
                    templates = emptyList(),
                    onSave = { entity, _ -> savedBus = entity },
                    onNavigateBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("bus_type_${DefaultCategories.MORNING_BUS}").performClick()
        composeRule.onNodeWithTag("bus_preset_0").performClick()
        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("bus_amount_input"))
        composeRule.onNodeWithTag("bus_amount_input").performTextInput("15")
        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("bus_save_button"))
        composeRule.onNodeWithTag("bus_save_button").performClick()
        val saved = requireNotNull(savedBus)
        assertEquals(1500L, saved.amountPaise)
        assertEquals(DefaultCategories.TRANSPORT, saved.categoryId)
        assertEquals(DefaultCategories.MORNING_BUS, saved.subcategoryId)
        assertEquals("Home", saved.startingLocation)
        assertEquals("College", saved.destination)
    }

    @Test
    fun `food entry screen saves quick breakfast without requiring description`() {
        var savedFood: ExpenseEntity? = null
        composeRule.setContent {
            PocketLedgerTheme {
                FoodEntryScreen(
                    categories = DefaultCategories.all,
                    onSave = { entity, _ -> savedFood = entity },
                    onNavigateBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("food_meal_${DefaultCategories.BREAKFAST}").performClick()
        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("food_amount_input"))
        composeRule.onNodeWithTag("food_amount_input").performTextInput("30")
        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("food_save_button"))
        composeRule.onNodeWithTag("food_save_button").performClick()
        val saved = requireNotNull(savedFood)
        assertEquals(3000L, saved.amountPaise)
        assertEquals(DefaultCategories.FOOD, saved.categoryId)
        assertEquals(DefaultCategories.BREAKFAST, saved.subcategoryId)
        assertNull(saved.description)
    }

    @Test
    fun `history screen filters by main category and subcategory chips`() {
        val now = istMillis(2026, 12, 20, 12, 0)
        val expenses = listOf(
            ExpenseEntity("f-brk", 3000L, DefaultCategories.FOOD, DefaultCategories.BREAKFAST, now, ist.id, now, now),
            ExpenseEntity("f-lun", 6000L, DefaultCategories.FOOD, DefaultCategories.LUNCH, now + 1000L, ist.id, now, now)
        )
        composeRule.setContent {
            PocketLedgerTheme {
                HistoryScreen(
                    expenses = expenses,
                    categories = DefaultCategories.all,
                    onEditExpense = {},
                    onDeleteExpense = {}
                )
            }
        }

        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("expense_row_f-brk"))
        composeRule.onNodeWithTag("expense_row_f-brk").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_row_f-lun").assertIsDisplayed()

        // Filter Food -> Breakfast
        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("history_cat_${DefaultCategories.FOOD}"))
        composeRule.onNodeWithTag("history_cat_${DefaultCategories.FOOD}").performClick()
        composeRule.onNodeWithTag("history_sub_${DefaultCategories.BREAKFAST}").performClick()
        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("expense_row_f-brk"))
        composeRule.onNodeWithTag("expense_row_f-brk").assertIsDisplayed()
        composeRule.onNodeWithTag("expense_row_f-lun").assertDoesNotExist()
    }

    @Test
    fun `budget screen displays 4000 limit, 2450 spent, and 1550 remaining`() {
        val dec = YearMonthKey(2026, 12)
        val now = istMillis(2026, 12, 20, 12, 0)
        val summary = BudgetDashboardCalculator.buildSummary(
            expenses = listOf(ExpenseEntity("e1", 245_000L, DefaultCategories.FOOD, DefaultCategories.LUNCH, now, ist.id, now, now)),
            categories = DefaultCategories.all,
            budgets = listOf(BudgetEntity("b1", null, 2026, 12, 400_000L, now, now, "2026-12")),
            selectedMonth = dec,
            nowMillis = now,
            timeZone = ist
        )
        composeRule.setContent {
            PocketLedgerTheme {
                BudgetScreen(
                    summary = summary,
                    categories = DefaultCategories.all,
                    notificationsEnabled = true,
                    hasNotificationPermission = true,
                    onSelectMonth = {},
                    onToggleNotifications = {},
                    onSaveBudget = { _, _, _, _, _ -> },
                    onDeleteBudget = { _, _ -> },
                    onCopyPreviousMonth = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithText("₹2,450").assertIsDisplayed()
        composeRule.onNodeWithText("of ₹4,000 limit").assertIsDisplayed()
        composeRule.onNodeWithText("Budget Remaining: ₹1,550").assertIsDisplayed()
    }

    @Test
    fun `reports screen handles empty month and switches chart modes safely`() {
        val dec = YearMonthKey(2026, 12)
        val now = istMillis(2026, 12, 20, 12, 0)
        val report = LedgerAnalyticsCalculator.buildReportsSummary(emptyList(), catsById, emptyList(), dec, now, ist)
        composeRule.setContent {
            PocketLedgerTheme {
                ReportsScreen(
                    summary = report,
                    onSelectMonth = {},
                    onManageBudgets = {}
                )
            }
        }
        composeRule.onNodeWithText("No category spending in Dec 2026 yet").assertIsDisplayed()
        composeRule.onNodeWithTag("chart_mode_timeline").performClick()
        composeRule.onNodeWithText("No spending recorded in this period").assertIsDisplayed()
        composeRule.onNodeWithTag("chart_mode_3d bars").performClick()
        composeRule.onNodeWithText("Add expenses to explore 3D category bars").assertIsDisplayed()
    }

    @Test
    fun `settings screen shows pending sync state and updates default payment method`() {
        var chosenPayment = "UPI"
        composeRule.setContent {
            PocketLedgerTheme {
                SettingsScreen(
                    themeMode = ThemeMode.SYSTEM,
                    defaultPaymentMethod = chosenPayment,
                    expenseCount = 7,
                    customCategoryCount = 0,
                    budgetCount = 1,
                    templateCount = 7,
                    onSelectThemeMode = {},
                    onSelectDefaultPaymentMethod = { chosenPayment = it },
                    onOpenBudgets = {},
                    onOpenCategories = {},
                    onOpenTemplates = {},
                    onGenerateCsv = { "" },
                    onGenerateJsonBackup = { "" },
                    onInspectJsonRestore = {},
                    onNotify = {},
                    userEmail = "test@example.com",
                    databaseId = "test-db",
                    syncState = CloudSyncState.Pending("expense queued offline")
                )
            }
        }
        composeRule.onNodeWithText("Pending offline: expense queued offline").assertIsDisplayed()
        composeRule.onNode(verticalScrollable).performScrollToNode(hasTestTag("default_payment_cash"))
        composeRule.onNodeWithTag("default_payment_cash").performClick()
        assertEquals("Cash", chosenPayment)
    }
}
