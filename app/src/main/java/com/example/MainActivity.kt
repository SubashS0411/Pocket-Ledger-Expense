package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalContext
import androidx.credentials.CredentialManager
import com.example.ai.configureAppCheck
import com.example.auth.signOut
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.preferences.PreferencesManager
import com.example.data.preferences.ThemeMode
import com.example.data.remote.FirestoreCloudRepository
import com.example.data.repository.BackupRepository
import com.example.data.repository.LedgerRepository
import com.example.data.local.seed.DefaultCategories
import com.example.ui.screens.AddEditExpenseScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BusTravelScreen
import com.example.ui.screens.FoodEntryScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ManageBudgetsDialog
import com.example.ui.screens.ManageCategoriesDialog
import com.example.ui.screens.ManageTemplatesDialog
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.RestoreBackupDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.PocketLedgerTheme
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.LedgerViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

enum class MainTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    HISTORY("history", R.string.nav_history, Icons.Filled.History, Icons.Outlined.History),
    REPORTS("reports", R.string.nav_reports, Icons.Filled.BarChart, Icons.Outlined.BarChart),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
}

private data class ExpenseFormRequest(
    val existingExpense: ExpenseEntity? = null,
    val initialTemplate: ExpenseTemplateEntity? = null,
    val initialFoodSubcategoryId: String? = null,
    val initialCategoryId: String? = null,
    val initialSubcategoryId: String? = null
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Must run before setContent, ViewModels, or any Firebase AI Logic access.
        configureAppCheck(this, intent)
        enableEdgeToEdge()

        val db = PocketLedgerDatabase.getInstance(applicationContext)
        val repository = LedgerRepository(db)
        val backupRepository = BackupRepository(db)
        val prefsManager = PreferencesManager(applicationContext)
        val firestore = FirebaseFirestore.getInstance(
            applicationContext.getString(R.string.firestore_database_id)
        )
        val cloudRepository = FirestoreCloudRepository(firestore)

        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LedgerViewModel(repository, backupRepository, prefsManager, cloudRepository) as T
            }
        }

        setContent {
            val themeMode by prefsManager.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            // Keep status bar and navigation bar icons crisp in both Light and Dark mode
            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (effectiveDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (effectiveDark) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            PocketLedgerTheme(themeMode = themeMode) {
                var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                    }
                    Firebase.auth.addAuthStateListener(listener)
                    onDispose { Firebase.auth.removeAuthStateListener(listener) }
                }

                val user = currentUser
                if (user == null) {
                    AuthScreen(
                        onAuthSuccess = { currentUser = Firebase.auth.currentUser }
                    )
                } else {
                    val uid = user.uid
                    key(uid) {
                        val viewModel: LedgerViewModel = viewModel(key = uid, factory = factory)
                        val aiViewModel: AiAssistantViewModel = viewModel(key = uid)
                        PocketLedgerApp(
                            viewModel = viewModel,
                            aiViewModel = aiViewModel,
                            userEmail = user.email ?: user.displayName ?: "Signed in",
                            databaseId = applicationContext.getString(R.string.firestore_database_id)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PocketLedgerApp(
    viewModel: LedgerViewModel,
    aiViewModel: AiAssistantViewModel,
    userEmail: String,
    databaseId: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val defaultPaymentMethod by viewModel.defaultPaymentMethod.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val budgets by viewModel.budgets.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val dashboardSummary by viewModel.dashboardSummary.collectAsStateWithLifecycle()
    val reportsSummary by viewModel.reportsSummary.collectAsStateWithLifecycle()
    val selectedReportMonth by viewModel.selectedReportMonth.collectAsStateWithLifecycle()
    val restorePreview by viewModel.restorePreview.collectAsStateWithLifecycle()
    val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()

    val chatMessages by aiViewModel.messages.collectAsStateWithLifecycle()
    val isChatBusy by aiViewModel.isChatBusy.collectAsStateWithLifecycle()
    val healthState by aiViewModel.healthState.collectAsStateWithLifecycle()
    val categorizeState by aiViewModel.categorizeState.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var formRequest by remember { mutableStateOf<ExpenseFormRequest?>(null) }
    var showAssistantScreen by remember { mutableStateOf(false) }
    var showBusScreen by remember { mutableStateOf(false) }
    var foodScreenInitialSubId by remember { mutableStateOf<String?>(null) }
    var showFoodScreen by remember { mutableStateOf(false) }

    var showBudgetsDialog by remember { mutableStateOf(false) }
    var showCategoriesDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var isSavingExpense by remember { mutableStateOf(false) }
    var saveFormError by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { event ->
            val undo = event.undoExpense
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = if (undo != null) "Undo" else null,
                duration = if (event.isError) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && undo != null) {
                viewModel.restoreDeletedExpense(undo)
            }
        }
    }

    val activeForm = formRequest
    if (showAssistantScreen) {
        AiAssistantScreen(
            messages = chatMessages,
            isBusy = isChatBusy,
            dashboardSummary = dashboardSummary,
            onSendMessage = { msg -> aiViewModel.sendChatMessage(msg, dashboardSummary) },
            onClearChat = { aiViewModel.clearChat() },
            onBack = { showAssistantScreen = false }
        )
    } else if (showBusScreen) {
        BusTravelScreen(
            categories = categories,
            templates = templates,
            externalError = saveFormError,
            isSaving = isSavingExpense,
            onSave = { expense, tpl ->
                isSavingExpense = true
                saveFormError = null
                viewModel.saveExpenseWithTemplate(expense, tpl) { savedLocally, errMsg ->
                    isSavingExpense = false
                    if (savedLocally) {
                        saveFormError = null
                        showBusScreen = false
                    } else {
                        saveFormError = errMsg ?: "Could not save bus expense."
                    }
                }
            },
            onNavigateBack = {
                saveFormError = null
                isSavingExpense = false
                showBusScreen = false
            }
        )
    } else if (showFoodScreen) {
        FoodEntryScreen(
            categories = categories,
            initialSubcategoryId = foodScreenInitialSubId,
            externalError = saveFormError,
            isSaving = isSavingExpense,
            onSave = { expense, tpl ->
                isSavingExpense = true
                saveFormError = null
                viewModel.saveExpenseWithTemplate(expense, tpl) { savedLocally, errMsg ->
                    isSavingExpense = false
                    if (savedLocally) {
                        saveFormError = null
                        showFoodScreen = false
                        foodScreenInitialSubId = null
                    } else {
                        saveFormError = errMsg ?: "Could not save meal expense."
                    }
                }
            },
            onNavigateBack = {
                saveFormError = null
                isSavingExpense = false
                showFoodScreen = false
                foodScreenInitialSubId = null
            }
        )
    } else if (activeForm != null) {
        AddEditExpenseScreen(
            categories = categories,
            templates = templates,
            defaultPaymentMethod = defaultPaymentMethod,
            existingExpense = activeForm.existingExpense,
            initialTemplate = activeForm.initialTemplate,
            initialFoodSubcategoryId = activeForm.initialFoodSubcategoryId,
            initialCategoryId = activeForm.initialCategoryId,
            initialSubcategoryId = activeForm.initialSubcategoryId,
            categorizeState = categorizeState,
            externalError = saveFormError,
            isSaving = isSavingExpense,
            onSmartCategorize = { note -> aiViewModel.suggestCategoryForExpense(note, categories) },
            onResetCategorize = { aiViewModel.resetCategorizeState() },
            onSave = { entity, isEdit ->
                isSavingExpense = true
                saveFormError = null
                viewModel.saveExpense(entity, isEdit) { savedLocally, errMsg ->
                    isSavingExpense = false
                    if (savedLocally) {
                        saveFormError = null
                        aiViewModel.resetCategorizeState()
                        formRequest = null
                    } else {
                        saveFormError = errMsg ?: "Could not save expense."
                    }
                }
            },
            onDelete = activeForm.existingExpense?.let {
                { expense ->
                    saveFormError = null
                    isSavingExpense = false
                    viewModel.deleteExpense(expense)
                    aiViewModel.resetCategorizeState()
                    formRequest = null
                }
            },
            onBack = {
                saveFormError = null
                isSavingExpense = false
                aiViewModel.resetCategorizeState()
                formRequest = null
            }
        )
    } else {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                floatingActionButton = {
                    if (useNavigationRail) {
                        FloatingActionButton(
                            onClick = {
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest()
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = CircleShape,
                            modifier = Modifier.testTag("fab_add_expense")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = stringResource(R.string.cd_add_expense)
                            )
                        }
                    }
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        CenteredActionBottomBar(
                            currentTab = currentTab,
                            onSelectTab = { currentTab = it },
                            onAddClick = {
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest()
                            }
                        )
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag("rail_${tab.route}")
                                )
                            }
                        }
                    }

                    when (currentTab) {
                        MainTab.HOME -> HomeScreen(
                            summary = dashboardSummary,
                            expenses = expenses,
                            categories = categories,
                            templates = templates,
                            onAddExpense = {
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest()
                            },
                            onAddBusExpense = { showBusScreen = true },
                            onAddFoodScreen = { subId ->
                                foodScreenInitialSubId = subId
                                showFoodScreen = true
                            },
                            onAddXeroxExpense = {
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest(
                                    initialCategoryId = DefaultCategories.EDUCATION,
                                    initialSubcategoryId = DefaultCategories.XEROX
                                )
                            },
                            onUseTemplate = { tpl ->
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest(initialTemplate = tpl)
                            },
                            onEditExpense = { exp ->
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest(existingExpense = exp)
                            },
                            onSeeAllHistory = { currentTab = MainTab.HISTORY },
                            onOpenBudgetSettings = { showBudgetsDialog = true },
                            onOpenAssistant = { showAssistantScreen = true }
                        )

                        MainTab.HISTORY -> HistoryScreen(
                            expenses = expenses,
                            categories = categories,
                            onEditExpense = { exp ->
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest(existingExpense = exp)
                            },
                            onDeleteExpense = { viewModel.deleteExpense(it) }
                        )

                        MainTab.REPORTS -> ReportsScreen(
                            summary = reportsSummary,
                            onSelectMonth = { viewModel.selectReportMonth(it) },
                            onManageBudgets = { showBudgetsDialog = true },
                            healthState = healthState,
                            onRunHealthCheck = { aiViewModel.evaluateSpendingHealth(reportsSummary) },
                            onOpenAssistant = { showAssistantScreen = true }
                        )

                        MainTab.SETTINGS -> SettingsScreen(
                            themeMode = themeMode,
                            expenseCount = expenses.size,
                            customCategoryCount = categories.count { !it.isDefault },
                            budgetCount = budgets.size,
                            templateCount = templates.size,
                            onSelectThemeMode = { viewModel.setThemeMode(it) },
                            onOpenBudgets = { showBudgetsDialog = true },
                            onOpenCategories = { showCategoriesDialog = true },
                            onOpenTemplates = { showTemplatesDialog = true },
                            onGenerateCsv = { viewModel.generateCsvContent() },
                            onGenerateJsonBackup = { viewModel.generateJsonBackupContent() },
                            onInspectJsonRestore = { viewModel.inspectJsonBackup(it) },
                            onNotify = { viewModel.emitMessage(it) },
                            userEmail = userEmail,
                            databaseId = databaseId,
                            syncState = cloudSyncState,
                            onSyncNow = { viewModel.syncNow(silent = false) },
                            onSignOut = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showBudgetsDialog) {
        ManageBudgetsDialog(
            budgets = budgets,
            categories = categories,
            initialMonth = selectedReportMonth,
            onSaveBudget = { year, month, catId, paise, onDone, onStatus ->
                viewModel.saveBudget(year, month, catId, paise, onDone, onStatus)
            },
            onDeleteBudget = { id, onStatus -> viewModel.deleteBudget(id, onStatus) },
            onDismiss = { showBudgetsDialog = false }
        )
    }

    if (showCategoriesDialog) {
        ManageCategoriesDialog(
            categories = categories,
            onAddCategory = { name, icon, cb, onStatus ->
                viewModel.addCustomCategory(name, icon, cb, onStatus)
            },
            onRenameCategory = { id, name, cb, onStatus ->
                viewModel.renameCategory(id, name, cb, onStatus)
            },
            onToggleArchive = { id, archived, onStatus ->
                viewModel.setCategoryArchived(id, archived, onStatus)
            },
            onDeleteOrArchive = { id, onStatus ->
                viewModel.deleteOrArchiveCategory(id, onStatus)
            },
            onDismiss = { showCategoriesDialog = false }
        )
    }

    if (showTemplatesDialog) {
        ManageTemplatesDialog(
            templates = templates,
            categories = categories,
            onSaveTemplate = { tpl, onStatus -> viewModel.saveTemplate(tpl, onStatus) },
            onDeleteTemplate = { id, onStatus -> viewModel.deleteTemplate(id, onStatus) },
            onDismiss = { showTemplatesDialog = false }
        )
    }

    restorePreview?.let { preview ->
        RestoreBackupDialog(
            preview = preview,
            onConfirmRestore = { mode -> viewModel.confirmRestore(mode) },
            onDismiss = { viewModel.dismissRestorePreview() }
        )
    }
}

/**
 * Sleek bottom navigation bar featuring a centered forest-teal circular '+' button
 * flanked symmetrically by Home/History and Reports/Settings.
 */
@Composable
private fun CenteredActionBottomBar(
    currentTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    onAddClick: () -> Unit
) {
    val isDark = LocalLedgerColors.current.isDark
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (!isDark) {
                    Modifier.shadow(
                        elevation = 12.dp,
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        ambientColor = Color(0x12192923),
                        spotColor = Color(0x16192923)
                    )
                } else Modifier
            ),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        tonalElevation = if (isDark) 4.dp else 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomTabItem(
                tab = MainTab.HOME,
                selected = currentTab == MainTab.HOME,
                onClick = { onSelectTab(MainTab.HOME) },
                modifier = Modifier.weight(1f)
            )
            BottomTabItem(
                tab = MainTab.HISTORY,
                selected = currentTab == MainTab.HISTORY,
                onClick = { onSelectTab(MainTab.HISTORY) },
                modifier = Modifier.weight(1f)
            )

            // Centered elevated '+' Add Expense button
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .offset(y = (-6).dp)
                    .size(54.dp)
                    .shadow(
                        elevation = 10.dp,
                        shape = CircleShape,
                        ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                        spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                    )
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onAddClick)
                    .testTag("fab_add_expense"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Add,
                    contentDescription = stringResource(R.string.cd_add_expense),
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }

            BottomTabItem(
                tab = MainTab.REPORTS,
                selected = currentTab == MainTab.REPORTS,
                onClick = { onSelectTab(MainTab.REPORTS) },
                modifier = Modifier.weight(1f)
            )
            BottomTabItem(
                tab = MainTab.SETTINGS,
                selected = currentTab == MainTab.SETTINGS,
                onClick = { onSelectTab(MainTab.SETTINGS) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BottomTabItem(
    tab: MainTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .testTag("nav_${tab.route}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
            contentDescription = stringResource(tab.labelRes),
            tint = if (selected) activeColor else inactiveColor,
            modifier = Modifier.size(23.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = stringResource(tab.labelRes),
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) activeColor else inactiveColor,
            maxLines = 1
        )
    }
}
