package com.example

import android.Manifest
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.example.ai.configureAppCheck
import com.example.auth.signOut
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.preferences.PreferencesManager
import com.example.data.preferences.ThemeMode
import com.example.data.remote.FirestoreCloudRepository
import com.example.data.repository.BackupRepository
import com.example.data.repository.LedgerRepository
import com.example.domain.YearMonthKey
import com.example.notifications.BudgetAlertNotifier
import com.example.ui.components.ForestTealAtmosphereBackground
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.QuickTemplateOverrideSheet
import com.example.ui.screens.AddEditExpenseScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BudgetScreen
import com.example.ui.screens.BusTravelScreen
import com.example.ui.screens.FoodEntryScreen
import com.example.ui.screens.HistoryFilterRequest
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ManageBudgetsDialog
import com.example.ui.screens.ManageCategoriesDialog
import com.example.ui.screens.ManageTemplatesDialog
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.RestoreBackupDialog
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.PocketLedgerTheme
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.LedgerViewModel
import com.example.ui.viewmodel.UndoActionType
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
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
    BUDGET("budget", R.string.nav_budget, Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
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

        val prefsManager = PreferencesManager(applicationContext)
        val databaseId = applicationContext.getString(R.string.firestore_database_id)
        val firebaseInitialized = FirebaseApp.getApps(applicationContext).isNotEmpty()

        setContent {
            val themeMode by prefsManager.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            PocketLedgerTheme(themeMode = themeMode) {
                if (!firebaseInitialized) {
                    SideEffect {
                        enableEdgeToEdge(
                            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                        )
                    }
                    FirebaseConfigMissingScreen(
                        isDarkTheme = effectiveDark,
                        packageName = applicationContext.packageName,
                        databaseId = databaseId
                    )
                    return@PocketLedgerTheme
                }

                var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
                DisposableEffect(Unit) {
                    val listener = FirebaseAuth.AuthStateListener { auth ->
                        currentUser = auth.currentUser
                    }
                    Firebase.auth.addAuthStateListener(listener)
                    onDispose { Firebase.auth.removeAuthStateListener(listener) }
                }

            val user = currentUser
            val authScope = rememberCoroutineScope()
            // Keep status bar icons crisp against the deep forest teal login backdrop
            SideEffect {
                val useDarkSystemBar = if (user == null) true else effectiveDark
                enableEdgeToEdge(
                    statusBarStyle = if (useDarkSystemBar) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (useDarkSystemBar) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            if (user == null) {
                AuthScreen(
                    onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                    isDarkTheme = effectiveDark,
                    onToggleTheme = { dark ->
                        authScope.launch {
                            prefsManager.setThemeMode(if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
                        }
                    }
                )
            } else {
                    val uid = user.uid
                    var ownerResolution by remember(uid) { mutableStateOf<Boolean?>(null) }
                    LaunchedEffect(uid) {
                        ownerResolution = prefsManager.resolveIsPrimaryLocalOwner(uid)
                    }
                    val isPrimaryOwner = ownerResolution
                    if (isPrimaryOwner != null) {
                        val userFactory = remember(uid, isPrimaryOwner) {
                            val dbName = PocketLedgerDatabase.databaseNameForUser(uid, isPrimaryOwner)
                            val userDb = PocketLedgerDatabase.getInstance(applicationContext, dbName)
                            val repository = LedgerRepository(userDb)
                            val backupRepository = BackupRepository(userDb)
                            val userCloudRepository = FirestoreCloudRepository(
                                db = FirebaseFirestore.getInstance(databaseId),
                                expectedUserId = uid
                            )
                            object : ViewModelProvider.Factory {
                                @Suppress("UNCHECKED_CAST")
                                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                    return LedgerViewModel(
                                        repository = repository,
                                        backupRepository = backupRepository,
                                        preferencesManager = prefsManager,
                                        cloudRepository = userCloudRepository,
                                        databaseId = databaseId,
                                        userId = uid,
                                        isPrimaryOwner = isPrimaryOwner
                                    ) as T
                                }
                            }
                        }
                        key(uid) {
                            val viewModel: LedgerViewModel = viewModel(key = uid, factory = userFactory)
                            val aiViewModel: AiAssistantViewModel = viewModel(key = uid)
                            PocketLedgerApp(
                                viewModel = viewModel,
                                aiViewModel = aiViewModel,
                                userEmail = user.email ?: user.displayName ?: "Signed in",
                                databaseId = databaseId
                            )
                        }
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
    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val onToggleTheme: (Boolean) -> Unit = { enableDark ->
        viewModel.setThemeMode(if (enableDark) ThemeMode.DARK else ThemeMode.LIGHT)
    }
    val defaultPaymentMethod by viewModel.defaultPaymentMethod.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val budgets by viewModel.budgets.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val dashboardSummary by viewModel.dashboardSummary.collectAsStateWithLifecycle()
    val reportsSummary by viewModel.reportsSummary.collectAsStateWithLifecycle()
    val budgetDashboardSummary by viewModel.budgetDashboardSummary.collectAsStateWithLifecycle()
    val currentMonthBudgetSummary by viewModel.currentMonthBudgetSummary.collectAsStateWithLifecycle()
    val budgetNotificationsEnabled by viewModel.budgetNotificationsEnabled.collectAsStateWithLifecycle()
    val storageDiagnostics by viewModel.storageDiagnostics.collectAsStateWithLifecycle()
    val selectedReportMonth by viewModel.selectedReportMonth.collectAsStateWithLifecycle()
    val restorePreview by viewModel.restorePreview.collectAsStateWithLifecycle()
    val cloudSyncState by viewModel.cloudSyncState.collectAsStateWithLifecycle()
    val activeLoggingTemplateId by viewModel.activeLoggingTemplateId.collectAsStateWithLifecycle()

    val chatMessages by aiViewModel.messages.collectAsStateWithLifecycle()
    val isChatBusy by aiViewModel.isChatBusy.collectAsStateWithLifecycle()
    val healthState by aiViewModel.healthState.collectAsStateWithLifecycle()
    val categorizeState by aiViewModel.categorizeState.collectAsStateWithLifecycle()

    val alertNotifier = remember(context) { BudgetAlertNotifier(context.applicationContext) }
    var hasNotificationPermission by remember { mutableStateOf(alertNotifier.hasNotificationPermission()) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted || alertNotifier.hasNotificationPermission()
        if (granted) {
            viewModel.setBudgetNotificationsEnabled(true)
            viewModel.emitMessage("Budget alert notifications enabled")
        } else {
            viewModel.emitMessage("In-app budget banners stay active (notifications denied)", isError = false)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, alertNotifier) {
        viewModel.attachAlertNotifier(alertNotifier)
        hasNotificationPermission = alertNotifier.hasNotificationPermission()
    }
    DisposableEffect(lifecycleOwner, alertNotifier) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = alertNotifier.hasNotificationPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val handleToggleBudgetNotifications: (Boolean) -> Unit = { enable ->
        if (enable) {
            viewModel.setBudgetNotificationsEnabled(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !alertNotifier.hasNotificationPermission()) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                hasNotificationPermission = alertNotifier.hasNotificationPermission()
            }
        } else {
            viewModel.setBudgetNotificationsEnabled(false)
        }
    }

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var formRequest by remember { mutableStateOf<ExpenseFormRequest?>(null) }
    var showAssistantScreen by remember { mutableStateOf(false) }
    var showBusScreen by remember { mutableStateOf(false) }
    var foodScreenInitialSubId by remember { mutableStateOf<String?>(null) }
    var showFoodScreen by remember { mutableStateOf(false) }

    var showBudgetsDialog by remember { mutableStateOf(false) }
    var showCategoriesDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var quickEditTemplate by remember { mutableStateOf<ExpenseTemplateEntity?>(null) }
    var pendingHistoryFilter by remember { mutableStateOf<HistoryFilterRequest?>(null) }
    val openFilteredHistory: (String, YearMonthKey) -> Unit = { categoryId, month ->
        pendingHistoryFilter = HistoryFilterRequest(
            categoryId = categoryId,
            month = month,
            token = System.nanoTime()
        )
        currentTab = MainTab.HISTORY
    }
    var isSavingExpense by remember { mutableStateOf(false) }
    var saveFormError by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { event ->
            val undo = event.undoExpense
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = if (undo != null) "Undo" else null,
                duration = if (event.isError || undo != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && undo != null) {
                when (event.undoActionType) {
                    UndoActionType.DELETE_LOGGED -> viewModel.undoLoggedExpense(undo)
                    UndoActionType.RESTORE_DELETED -> viewModel.restoreDeletedExpense(undo)
                }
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
            onClearError = { saveFormError = null },
            onSave = { expense, tpl ->
                isSavingExpense = true
                saveFormError = null
                viewModel.saveExpenseWithTemplate(expense, tpl) { savedLocally, errMsg ->
                    if (!showBusScreen) return@saveExpenseWithTemplate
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
            onClearError = { saveFormError = null },
            onSave = { expense, tpl ->
                isSavingExpense = true
                saveFormError = null
                viewModel.saveExpenseWithTemplate(expense, tpl) { savedLocally, errMsg ->
                    if (!showFoodScreen) return@saveExpenseWithTemplate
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
            onClearError = { saveFormError = null },
            onSmartCategorize = { note -> aiViewModel.suggestCategoryForExpense(note, categories) },
            onResetCategorize = { aiViewModel.resetCategorizeState() },
            onSave = { entity, isEdit ->
                val submittedForm = activeForm
                isSavingExpense = true
                saveFormError = null
                viewModel.saveExpense(entity, isEdit) { savedLocally, errMsg ->
                    if (formRequest !== submittedForm) return@saveExpense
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
                    FloatingActionButton(
                        onClick = {
                            saveFormError = null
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
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            MainTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            maxLines = 1,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                            )
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
                        }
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
                            budgetAlertCount = currentMonthBudgetSummary.activeAlerts.size,
                            hasExceededBudget = currentMonthBudgetSummary.exceededCount > 0,
                            onAddExpense = {
                                saveFormError = null
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest()
                            },
                            onAddBusExpense = {
                                saveFormError = null
                                showBusScreen = true
                            },
                            onAddFoodScreen = { subId ->
                                saveFormError = null
                                foodScreenInitialSubId = subId
                                showFoodScreen = true
                            },
                            onAddXeroxExpense = {
                                saveFormError = null
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest(
                                    initialCategoryId = DefaultCategories.EDUCATION,
                                    initialSubcategoryId = DefaultCategories.XEROX
                                )
                            },
                            onUseTemplate = { tpl ->
                                viewModel.logExpenseFromTemplate(tpl)
                            },
                            onLongPressTemplate = { tpl ->
                                quickEditTemplate = tpl
                            },
                            onManageTemplates = {
                                showTemplatesDialog = true
                            },
                            activeLoggingTemplateId = activeLoggingTemplateId,
                            onEditExpense = { exp ->
                                saveFormError = null
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest(existingExpense = exp)
                            },
                            onSeeAllHistory = { currentTab = MainTab.HISTORY },
                            onOpenReports = { currentTab = MainTab.REPORTS },
                            onViewCategoryInHistory = openFilteredHistory,
                            onOpenBudgetSettings = { currentTab = MainTab.BUDGET },
                            onOpenAssistant = { showAssistantScreen = true },
                            syncState = cloudSyncState,
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = onToggleTheme
                        )

                        MainTab.HISTORY -> HistoryScreen(
                            expenses = expenses,
                            categories = categories,
                            onEditExpense = { exp ->
                                saveFormError = null
                                aiViewModel.resetCategorizeState()
                                formRequest = ExpenseFormRequest(existingExpense = exp)
                            },
                            onDeleteExpense = { viewModel.deleteExpense(it) },
                            pendingFilterRequest = pendingHistoryFilter,
                            onFilterRequestConsumed = { pendingHistoryFilter = null },
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = onToggleTheme
                        )

                        MainTab.BUDGET -> BudgetScreen(
                            summary = budgetDashboardSummary,
                            categories = categories,
                            notificationsEnabled = budgetNotificationsEnabled,
                            hasNotificationPermission = hasNotificationPermission,
                            onSelectMonth = { viewModel.selectReportMonth(it) },
                            onToggleNotifications = handleToggleBudgetNotifications,
                            onSaveBudget = { year, month, catId, paise, onStatus ->
                                viewModel.saveBudget(year, month, catId, paise, onStatus = onStatus)
                            },
                            onDeleteBudget = { id, onStatus -> viewModel.deleteBudget(id, onStatus) },
                            onCopyPreviousMonth = { overwrite, onStatus ->
                                viewModel.copyPreviousMonthBudgets(overwrite, onStatus)
                            },
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = onToggleTheme
                        )

                        MainTab.REPORTS -> ReportsScreen(
                            summary = reportsSummary,
                            onSelectMonth = { viewModel.selectReportMonth(it) },
                            onManageBudgets = { currentTab = MainTab.BUDGET },
                            onViewCategoryInHistory = openFilteredHistory,
                            healthState = healthState,
                            onRunHealthCheck = { aiViewModel.evaluateSpendingHealth(reportsSummary) },
                            onOpenAssistant = { showAssistantScreen = true },
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = onToggleTheme
                        )

                        MainTab.SETTINGS -> SettingsScreen(
                            themeMode = themeMode,
                            defaultPaymentMethod = defaultPaymentMethod,
                            expenseCount = expenses.size,
                            customCategoryCount = categories.count { !it.isDefault },
                            budgetCount = budgets.size,
                            templateCount = templates.size,
                            onSelectThemeMode = { viewModel.setThemeMode(it) },
                            onSelectDefaultPaymentMethod = { viewModel.setDefaultPaymentMethod(it) },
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
                            },
                            budgetNotificationsEnabled = budgetNotificationsEnabled,
                            hasNotificationPermission = hasNotificationPermission,
                            onToggleBudgetNotifications = handleToggleBudgetNotifications,
                            storageDiagnostics = storageDiagnostics,
                            onRefreshDiagnostics = { viewModel.refreshDiagnostics() },
                            onRunStorageSelfTest = { viewModel.runStorageSelfTest() },
                            isDarkTheme = isDarkTheme,
                            onToggleTheme = onToggleTheme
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
            onRestoreStarterTemplates = { onStatus -> viewModel.restoreStarterTemplates(onStatus) },
            onDismiss = { showTemplatesDialog = false }
        )
    }

    quickEditTemplate?.let { tpl ->
        val categoriesById = remember(categories) { categories.associateBy { it.id } }
        QuickTemplateOverrideSheet(
            template = tpl,
            categoriesById = categoriesById,
            defaultPaymentMethod = defaultPaymentMethod,
            isSaving = activeLoggingTemplateId == tpl.id,
            onLogOnce = { amountPaise, paymentMethod, note ->
                viewModel.logExpenseFromTemplate(
                    template = tpl,
                    overrideAmountPaise = amountPaise,
                    overridePaymentMethod = paymentMethod,
                    overrideNote = note
                ) { savedLocally, _ ->
                    if (savedLocally) {
                        quickEditTemplate = null
                    }
                }
            },
            onUpdateDefault = { updated ->
                viewModel.saveTemplate(updated) { _, isErr ->
                    if (!isErr) {
                        quickEditTemplate = null
                    }
                }
            },
            onDismiss = { quickEditTemplate = null }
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

@Composable
private fun FirebaseConfigMissingScreen(
    isDarkTheme: Boolean,
    packageName: String,
    databaseId: String
) {
    ForestTealAtmosphereBackground(isDark = isDarkTheme) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            GlassSurfaceCard(
                shape = RoundedCornerShape(26.dp),
                topAlpha = 0.20f,
                bottomAlpha = 0.10f,
                borderAlpha = 0.30f,
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = Color(0xFFFCD34D),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "Firebase Setup Required",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Add your real google-services.json file to app/google-services.json and rebuild to enable Google Sign-In and Cloud Firestore sync.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFD2ECE5),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    GlassSurfaceCard(
                        shape = RoundedCornerShape(16.dp),
                        topAlpha = 0.14f,
                        bottomAlpha = 0.08f,
                        borderAlpha = 0.22f,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Project ID: gen-lang-client-0697794394",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFA7F3D0)
                            )
                            Text(
                                text = "Package: $packageName",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFFE6F6F2)
                            )
                            Text(
                                text = "Database: $databaseId",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCDE9E1)
                            )
                        }
                    }
                }
            }
        }
    }
}
