package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.local.seed.StarterCollegeTemplates
import com.example.data.preferences.PreferencesManager
import com.example.data.preferences.ThemeMode
import com.example.data.remote.FirestoreCloudRepository
import com.example.data.repository.BackupRepository
import com.example.data.repository.DeleteCategoryResult
import com.example.data.repository.DirectDbCounts
import com.example.data.repository.LedgerRepository
import com.example.data.repository.RestoreMode
import com.example.data.repository.RestorePreview
import com.example.data.repository.RestoreResult
import com.example.domain.BudgetDashboardCalculator
import com.example.domain.BudgetDashboardSummary
import com.example.domain.DashboardSummary
import com.example.domain.DateTimeUtils
import com.example.domain.LedgerAnalyticsCalculator
import com.example.domain.MoneyUtils
import com.example.domain.ReportsSummary
import com.example.domain.YearMonthKey
import com.example.notifications.BudgetAlertNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

sealed interface CloudSyncState {
    data object Idle : CloudSyncState
    data object Syncing : CloudSyncState
    data class Synced(val message: String) : CloudSyncState
    data class Error(val message: String) : CloudSyncState
}

enum class UndoActionType {
    RESTORE_DELETED,
    DELETE_LOGGED
}

data class LedgerSnackbarEvent(
    val message: String,
    val undoExpense: ExpenseEntity? = null,
    val undoActionType: UndoActionType = UndoActionType.RESTORE_DELETED,
    val isError: Boolean = false
)

data class StorageDiagnostics(
    val roomVersion: Int = PocketLedgerDatabase.DATABASE_VERSION,
    val directDbCounts: DirectDbCounts = DirectDbCounts(0, 0, 0, 0),
    val flowExpenseCount: Int = 0,
    val authUid: String? = null,
    val databaseId: String = "",
    val lastLocalWriteStatus: String = "No writes yet",
    val lastLocalWriteAtMillis: Long? = null,
    val lastCloudWriteStatus: String = "No cloud writes yet",
    val lastCloudWriteAtMillis: Long? = null,
    val isRunningSelfTest: Boolean = false,
    val selfTestResult: String? = null,
    val selfTestIsError: Boolean = false
)

class LedgerViewModel(
    val repository: LedgerRepository,
    val backupRepository: BackupRepository,
    private val preferencesManager: PreferencesManager,
    private val cloudRepository: FirestoreCloudRepository? = null,
    private val databaseId: String = "",
    private val userId: String? = null,
    private val isPrimaryOwner: Boolean = true
) : ViewModel() {

    private val isFullSyncRunning = AtomicBoolean(false)
    private val pendingExpenseCloudDeletes = ConcurrentHashMap<String, CompletableDeferred<Unit>>()

    private var alertNotifier: BudgetAlertNotifier? = null

    fun attachAlertNotifier(notifier: BudgetAlertNotifier) {
        alertNotifier = notifier
    }

    private val _selectedReportMonth = MutableStateFlow(DateTimeUtils.yearMonthOf(System.currentTimeMillis()))
    val selectedReportMonth: StateFlow<YearMonthKey> = _selectedReportMonth.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<LedgerSnackbarEvent>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<LedgerSnackbarEvent> = _snackbarEvents.asSharedFlow()

    private val _restorePreview = MutableStateFlow<RestorePreview?>(null)
    val restorePreview: StateFlow<RestorePreview?> = _restorePreview.asStateFlow()

    private val _cloudSyncState = MutableStateFlow<CloudSyncState>(CloudSyncState.Idle)
    val cloudSyncState: StateFlow<CloudSyncState> = _cloudSyncState.asStateFlow()

    private val _activeLoggingTemplateId = MutableStateFlow<String?>(null)
    val activeLoggingTemplateId: StateFlow<String?> = _activeLoggingTemplateId.asStateFlow()

    private val _storageDiagnostics = MutableStateFlow(
        StorageDiagnostics(
            authUid = cloudRepository?.currentUserId(),
            databaseId = databaseId
        )
    )
    val storageDiagnostics: StateFlow<StorageDiagnostics> = _storageDiagnostics.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = preferencesManager.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val defaultPaymentMethod: StateFlow<String> = preferencesManager.defaultPaymentMethod
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "UPI")

    val budgetNotificationsEnabled: StateFlow<Boolean> = preferencesManager.budgetNotificationsEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val expenses: StateFlow<List<ExpenseEntity>> = repository.allExpenses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = repository.allCategories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val budgets: StateFlow<List<BudgetEntity>> = repository.allBudgets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val templates: StateFlow<List<ExpenseTemplateEntity>> = repository.allTemplates
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dashboardSummary: StateFlow<DashboardSummary> = combine(
        expenses,
        categories,
        budgets
    ) { expList, catList, budgetList ->
        LedgerAnalyticsCalculator.buildDashboardSummary(
            expenses = expList,
            categoriesById = catList.associateBy { it.id },
            budgets = budgetList,
            nowMillis = System.currentTimeMillis()
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        DashboardSummary(0L, 0L, 0L, 0L, emptyList(), null)
    )

    val reportsSummary: StateFlow<ReportsSummary> = combine(
        expenses,
        categories,
        budgets,
        selectedReportMonth
    ) { expList, catList, budgetList, ym ->
        LedgerAnalyticsCalculator.buildReportsSummary(
            expenses = expList,
            categoriesById = catList.associateBy { it.id },
            budgets = budgetList,
            selectedMonth = ym,
            nowMillis = System.currentTimeMillis()
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        LedgerAnalyticsCalculator.buildReportsSummary(
            emptyList(),
            emptyMap(),
            emptyList(),
            DateTimeUtils.yearMonthOf(System.currentTimeMillis()),
            System.currentTimeMillis()
        )
    )

    val budgetDashboardSummary: StateFlow<BudgetDashboardSummary> = combine(
        expenses,
        categories,
        budgets,
        selectedReportMonth
    ) { expList, catList, budgetList, ym ->
        BudgetDashboardCalculator.buildSummary(
            expenses = expList,
            categories = catList,
            budgets = budgetList,
            selectedMonth = ym,
            nowMillis = System.currentTimeMillis()
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        BudgetDashboardCalculator.buildSummary(
            emptyList(),
            emptyList(),
            emptyList(),
            DateTimeUtils.yearMonthOf(System.currentTimeMillis()),
            System.currentTimeMillis()
        )
    )

    /** Current calendar month budget alerts so Home never displays stale alerts from another selected month. */
    val currentMonthBudgetSummary: StateFlow<BudgetDashboardSummary> = combine(
        expenses,
        categories,
        budgets
    ) { expList, catList, budgetList ->
        val now = System.currentTimeMillis()
        BudgetDashboardCalculator.buildSummary(
            expenses = expList,
            categories = catList,
            budgets = budgetList,
            selectedMonth = DateTimeUtils.yearMonthOf(now),
            nowMillis = now
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        BudgetDashboardCalculator.buildSummary(
            emptyList(),
            emptyList(),
            emptyList(),
            DateTimeUtils.yearMonthOf(System.currentTimeMillis()),
            System.currentTimeMillis()
        )
    )

    init {
        viewModelScope.launch {
            try {
                repository.ensureDefaultCategoriesSeeded()
                ensureStarterTemplatesSeededInternal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitMessage("Database init error: ${friendlyError(e)}", isError = true)
            }
            refreshDiagnosticsInternal()
            if (cloudRepository != null) {
                syncNow(silent = true)
            }
        }
    }

    private suspend fun ensureStarterTemplatesSeededInternal() {
        val alreadySeeded = preferencesManager.getStarterTemplatesSeeded(userId, isPrimaryOwner)
        if (!alreadySeeded) {
            repository.restoreMissingStarterTemplates()
            preferencesManager.setStarterTemplatesSeeded(true, userId, isPrimaryOwner)
        }
    }

    private fun friendlyError(error: Throwable): String =
        (error.localizedMessage ?: error.message ?: error::class.simpleName ?: "Unknown error")
            .take(160)

    /**
     * Runs a cloud write asynchronously without losing errors or hanging indefinitely offline.
     * Returns the user-facing status message describing local + cloud outcome.
     */
    private suspend fun executeCloudWrite(
        localSavedMessage: String,
        actionLabel: String,
        operation: suspend (FirestoreCloudRepository) -> Result<Unit>
    ): String {
        val cloud = cloudRepository ?: return localSavedMessage
        val deferred = CompletableDeferred<Result<Unit>>()
        // 0 = waiting inline, 1 = returned inline, 2 = timed out waiting for ACK
        val handoffState = AtomicInteger(0)
        viewModelScope.launch {
            val result = try {
                operation(cloud)
            } catch (e: CancellationException) {
                deferred.cancel(e)
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            deferred.complete(result)
            val wasTimedOut = handoffState.get() == 2
            result.onSuccess {
                _cloudSyncState.value = CloudSyncState.Synced("$actionLabel synced")
                recordCloudWrite("$actionLabel synced OK")
            }.onFailure { err ->
                val reason = friendlyError(err)
                _cloudSyncState.value = CloudSyncState.Error(reason)
                recordCloudWrite("$actionLabel failed: $reason")
                if (wasTimedOut) {
                    emitMessage("Cloud sync failed for $actionLabel: $reason", isError = true)
                }
            }
        }

        val immediate = withTimeoutOrNull(CLOUD_ACK_TIMEOUT_MS) { deferred.await() }
        return if (immediate == null && handoffState.compareAndSet(0, 2)) {
            _cloudSyncState.value = CloudSyncState.Syncing
            recordCloudWrite("$actionLabel pending (timed out waiting for ACK)")
            "$localSavedMessage · cloud sync pending"
        } else {
            handoffState.compareAndSet(0, 1)
            val settled = immediate ?: deferred.await()
            if (settled.isSuccess) {
                "$localSavedMessage & synced"
            } else {
                val reason = friendlyError(settled.exceptionOrNull() ?: IllegalStateException("Sync failed"))
                "$localSavedMessage · cloud sync failed: $reason"
            }
        }
    }

    fun syncNow(silent: Boolean = false) {
        val cloud = cloudRepository ?: return
        if (!isFullSyncRunning.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                _cloudSyncState.value = CloudSyncState.Syncing
                cloud.syncWithRoom(repository)
                    .onSuccess { res ->
                        if (res.failedItems > 0) {
                            val msg = "Partial sync (${res.failedItems} failed): ${res.firstErrorMessage ?: "Unknown error"}"
                            _cloudSyncState.value = CloudSyncState.Error(msg)
                            if (!silent) emitMessage(msg, isError = true)
                        } else {
                            val summary = "Synced · ↑${res.pushedExpenses} ↓${res.pulledExpenses} expenses · " +
                                "${res.syncedBudgets} budgets · ${res.syncedTemplates} templates"
                            _cloudSyncState.value = CloudSyncState.Synced(summary)
                            if (!silent) emitMessage(summary)
                        }
                        refreshDiagnosticsInternal()
                    }
                    .onFailure { err ->
                        val msg = friendlyError(err)
                        _cloudSyncState.value = CloudSyncState.Error(msg)
                        if (!silent) emitMessage("Cloud sync failed: $msg", isError = true)
                    }
            } finally {
                isFullSyncRunning.set(false)
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesManager.setThemeMode(mode) }
    }

    fun setDefaultPaymentMethod(method: String) {
        viewModelScope.launch { preferencesManager.setDefaultPaymentMethod(method) }
    }

    fun setBudgetNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesManager.setBudgetNotificationsEnabled(enabled) }
    }

    fun selectReportMonth(month: YearMonthKey) {
        _selectedReportMonth.value = month
    }

    private fun recordLocalWrite(status: String) {
        _storageDiagnostics.update {
            it.copy(
                lastLocalWriteStatus = status,
                lastLocalWriteAtMillis = System.currentTimeMillis()
            )
        }
    }

    private fun recordCloudWrite(status: String) {
        _storageDiagnostics.update {
            it.copy(
                authUid = cloudRepository?.currentUserId() ?: it.authUid,
                lastCloudWriteStatus = status,
                lastCloudWriteAtMillis = System.currentTimeMillis()
            )
        }
    }

    private suspend fun refreshDiagnosticsInternal() {
        val counts = try {
            repository.getDirectTableCounts()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _storageDiagnostics.value.directDbCounts
        }
        _storageDiagnostics.update {
            it.copy(
                roomVersion = PocketLedgerDatabase.DATABASE_VERSION,
                directDbCounts = counts,
                flowExpenseCount = expenses.value.size,
                authUid = cloudRepository?.currentUserId() ?: it.authUid,
                databaseId = databaseId
            )
        }
    }

    fun refreshDiagnostics() {
        viewModelScope.launch { refreshDiagnosticsInternal() }
    }

    fun runStorageSelfTest() {
        if (_storageDiagnostics.value.isRunningSelfTest) return
        viewModelScope.launch {
            _storageDiagnostics.update {
                it.copy(isRunningSelfTest = true, selfTestResult = "Running Room & Firestore probes...", selfTestIsError = false)
            }
            val now = System.currentTimeMillis()
            val probeId = "room_selftest_$now"
            var roomStatus: String
            var roomOk = false
            try {
                repository.ensureDefaultCategoriesSeeded()
                val probe = ExpenseEntity(
                    id = probeId,
                    amountPaise = 100L,
                    categoryId = DefaultCategories.OTHER,
                    spentAtEpochMillis = now,
                    timeZoneId = DateTimeUtils.currentTimeZoneId(),
                    createdAtEpochMillis = now,
                    updatedAtEpochMillis = now,
                    paymentMethod = "Cash",
                    description = "Room diagnostic probe",
                    currencyCode = "INR",
                    categoryNameSnapshot = "Other",
                    createdFromTemplate = false
                )
                val readBack = repository.saveExpense(probe)
                repository.deleteExpenseById(probeId)
                val afterDelete = repository.getExpenseById(probeId)
                if (readBack.amountPaise == 100L && afterDelete == null) {
                    roomOk = true
                    roomStatus = "Room OK (insert + read-back + delete verified)"
                } else {
                    roomStatus = "Room probe mismatch (read=${readBack.amountPaise}, deleted=${afterDelete == null})"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                roomStatus = "Room FAILED: ${friendlyError(e)}"
            }

            val cloud = cloudRepository
            val cloudOk: Boolean
            val cloudStatus: String
            if (cloud == null) {
                cloudOk = true
                cloudStatus = "Cloud: not configured in this session"
            } else {
                val res = try {
                    cloud.runSelfTestProbe()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                if (res.isSuccess) {
                    cloudOk = true
                    cloudStatus = res.getOrDefault("Firestore OK")
                } else {
                    cloudOk = false
                    cloudStatus = "Firestore FAILED: ${friendlyError(res.exceptionOrNull() ?: IllegalStateException("Probe failed"))}"
                }
            }

            refreshDiagnosticsInternal()
            val allOk = roomOk && cloudOk
            val combined = "$roomStatus\n$cloudStatus"
            _storageDiagnostics.update {
                it.copy(
                    isRunningSelfTest = false,
                    selfTestResult = combined,
                    selfTestIsError = !allOk
                )
            }
            emitMessage(
                message = if (allOk) "Storage self-test passed" else "Storage self-test found an issue",
                isError = !allOk
            )
        }
    }

    private suspend fun evaluateAndNotifyBudgetAlerts(month: YearMonthKey) {
        try {
            val expList = repository.allExpenses.first()
            val catList = repository.allCategories.first()
            val budList = repository.allBudgets.first()
            val summary = BudgetDashboardCalculator.buildSummary(
                expenses = expList,
                categories = catList,
                budgets = budList,
                selectedMonth = month,
                nowMillis = System.currentTimeMillis()
            )
            val fired = preferencesManager.getFiredBudgetAlertKeys(userId, isPrimaryOwner)
            val eval = BudgetDashboardCalculator.evaluateAlertCrossings(summary, fired)
            val notifyEnabled = preferencesManager.budgetNotificationsEnabled.first()
            if (eval.keysToRemove.isNotEmpty()) {
                preferencesManager.updateFiredBudgetAlertKeys(emptySet(), eval.keysToRemove, userId, isPrimaryOwner)
            }
            if (notifyEnabled && eval.notificationsToPost.isNotEmpty()) {
                val postedDedupKeys = alertNotifier?.notifyAlerts(eval.notificationsToPost).orEmpty()
                if (postedDedupKeys.isNotEmpty()) {
                    val keysToPersist = mutableSetOf<String>()
                    keysToPersist.addAll(postedDedupKeys)
                    // When a 100% alert posts directly, also mark its paired 80% key so dropping back to 80..99% doesn't re-alert.
                    postedDedupKeys.filter { it.endsWith("|100") }.forEach { key100 ->
                        keysToPersist.add(key100.removeSuffix("|100") + "|80")
                    }
                    preferencesManager.updateFiredBudgetAlertKeys(keysToPersist, emptySet(), userId, isPrimaryOwner)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Never block persistence flows on alert bookkeeping
        }
    }

    fun saveExpense(
        expense: ExpenseEntity,
        isEdit: Boolean,
        onLocalResult: (savedLocally: Boolean, errorMessage: String?) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val saved = try {
                repository.saveExpense(expense)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not save expense: ${friendlyError(e)}"
                _cloudSyncState.value = CloudSyncState.Error(msg)
                recordLocalWrite("Expense write FAILED: ${friendlyError(e)}")
                emitMessage(msg, isError = true)
                onLocalResult(false, msg)
                return@launch
            }
            recordLocalWrite("Saved expense (${saved.id.take(8)})")
            refreshDiagnosticsInternal()
            onLocalResult(true, null)
            evaluateAndNotifyBudgetAlerts(DateTimeUtils.yearMonthOf(saved.spentAtEpochMillis))
            val status = executeCloudWrite(
                localSavedMessage = if (isEdit) "Expense updated" else "Expense saved",
                actionLabel = "expense"
            ) { cloud -> cloud.upsertExpense(saved, isUpdate = isEdit) }
            emitMessage(status, isError = status.contains("failed", ignoreCase = true))
        }
    }

    fun saveExpenseWithTemplate(
        expense: ExpenseEntity,
        template: ExpenseTemplateEntity?,
        onLocalResult: (savedLocally: Boolean, errorMessage: String?) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val templateExistedBefore = if (template != null) {
                try {
                    repository.getTemplateById(template.id) != null
                } catch (_: Exception) {
                    false
                }
            } else {
                false
            }
            val savedExpense = try {
                repository.saveExpenseWithTemplate(expense, template)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not save expense: ${friendlyError(e)}"
                _cloudSyncState.value = CloudSyncState.Error(msg)
                recordLocalWrite("Expense write FAILED: ${friendlyError(e)}")
                emitMessage(msg, isError = true)
                onLocalResult(false, msg)
                return@launch
            }
            recordLocalWrite(if (template != null) "Saved expense & template" else "Saved expense (${savedExpense.id.take(8)})")
            refreshDiagnosticsInternal()
            onLocalResult(true, null)
            evaluateAndNotifyBudgetAlerts(DateTimeUtils.yearMonthOf(savedExpense.spentAtEpochMillis))

            val baseLabel = if (template != null) "Saved expense & template" else "Expense saved"
            val status = executeCloudWrite(
                localSavedMessage = baseLabel,
                actionLabel = if (template != null) "expense & template" else "expense"
            ) { cloud ->
                val expRes = cloud.upsertExpense(savedExpense, isUpdate = false)
                val tplRes = if (template != null) {
                    cloud.upsertTemplate(template, isUpdate = templateExistedBefore)
                } else {
                    Result.success(Unit)
                }
                when {
                    expRes.isFailure -> expRes
                    tplRes.isFailure -> tplRes
                    else -> Result.success(Unit)
                }
            }
            emitMessage(status, isError = status.contains("failed", ignoreCase = true))
        }
    }

    fun deleteExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            try {
                repository.deleteExpense(expense)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitMessage("Could not delete expense: ${friendlyError(e)}", isError = true)
                return@launch
            }
            recordLocalWrite("Deleted expense (${expense.id.take(8)})")
            refreshDiagnosticsInternal()
            evaluateAndNotifyBudgetAlerts(DateTimeUtils.yearMonthOf(expense.spentAtEpochMillis))
            _snackbarEvents.emit(LedgerSnackbarEvent("Expense deleted", undoExpense = expense))
            cloudRepository?.let { cloud ->
                val deleteDone = CompletableDeferred<Unit>()
                val previous = pendingExpenseCloudDeletes.put(expense.id, deleteDone)
                try {
                    previous?.await()
                    cloud.deleteExpense(expense.id)
                        .onSuccess {
                            _cloudSyncState.value = CloudSyncState.Synced("expense deleted")
                            recordCloudWrite("expense delete OK")
                        }
                        .onFailure { err ->
                            val reason = friendlyError(err)
                            _cloudSyncState.value = CloudSyncState.Error(reason)
                            recordCloudWrite("expense delete failed: $reason")
                            emitMessage("Deleted locally · cloud delete failed: $reason", isError = true)
                        }
                } finally {
                    deleteDone.complete(Unit)
                    pendingExpenseCloudDeletes.remove(expense.id, deleteDone)
                }
            }
        }
    }

    fun restoreDeletedExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            val saved = try {
                repository.saveExpense(expense)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitMessage("Could not restore expense: ${friendlyError(e)}", isError = true)
                return@launch
            }
            recordLocalWrite("Restored expense (${saved.id.take(8)})")
            refreshDiagnosticsInternal()
            evaluateAndNotifyBudgetAlerts(DateTimeUtils.yearMonthOf(saved.spentAtEpochMillis))
            val status = executeCloudWrite(
                localSavedMessage = "Expense restored",
                actionLabel = "expense restore"
            ) { cloud ->
                // Serialize behind any in-flight cloud delete for this ID so Undo never races server deletion.
                pendingExpenseCloudDeletes[saved.id]?.await()
                cloud.upsertExpense(saved, isUpdate = false)
            }
            emitMessage(status, isError = status.contains("failed", ignoreCase = true))
        }
    }

    fun logExpenseFromTemplate(
        template: ExpenseTemplateEntity,
        overrideAmountPaise: Long? = null,
        overridePaymentMethod: String? = null,
        overrideNote: String? = null,
        onResult: (savedLocally: Boolean, errorMessage: String?) -> Unit = { _, _ -> }
    ) {
        if (_activeLoggingTemplateId.value == template.id) {
            return
        }
        viewModelScope.launch {
            _activeLoggingTemplateId.value = template.id
            val saved = try {
                val categoriesById = categories.value
                    .takeIf { it.isNotEmpty() }
                    ?.associateBy { it.id }
                    ?: repository.getAllCategoriesList().associateBy { it.id }
                val expense = StarterCollegeTemplates.buildExpenseFromTemplate(
                    template = template,
                    categoriesById = categoriesById,
                    overrideAmountPaise = overrideAmountPaise,
                    overridePaymentMethod = overridePaymentMethod,
                    overrideNote = overrideNote,
                    defaultPaymentMethod = defaultPaymentMethod.value
                )
                repository.saveExpense(expense)
            } catch (e: CancellationException) {
                _activeLoggingTemplateId.value = null
                throw e
            } catch (e: Exception) {
                _activeLoggingTemplateId.value = null
                val msg = "Could not log ${template.templateName}: ${friendlyError(e)}"
                recordLocalWrite("Quick-log FAILED: ${friendlyError(e)}")
                emitMessage(msg, isError = true)
                onResult(false, msg)
                return@launch
            }
            recordLocalWrite("Quick-logged ${template.templateName} (${saved.id.take(8)})")
            refreshDiagnosticsInternal()
            evaluateAndNotifyBudgetAlerts(DateTimeUtils.yearMonthOf(saved.spentAtEpochMillis))
            _activeLoggingTemplateId.value = null
            onResult(true, null)

            val amountLabel = MoneyUtils.formatInr(saved.amountPaise, includeDecimals = false)
            _snackbarEvents.emit(
                LedgerSnackbarEvent(
                    message = "Logged ${template.templateName} · $amountLabel",
                    undoExpense = saved,
                    undoActionType = UndoActionType.DELETE_LOGGED
                )
            )

            // Sync asynchronously so the Undo snackbar appears instantaneously.
            cloudRepository?.let { cloud ->
                val result = try {
                    cloud.upsertExpense(saved, isUpdate = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                result.onSuccess {
                    _cloudSyncState.value = CloudSyncState.Synced("expense synced")
                    recordCloudWrite("quick-log synced OK")
                }.onFailure { err ->
                    val reason = friendlyError(err)
                    _cloudSyncState.value = CloudSyncState.Error(reason)
                    recordCloudWrite("quick-log failed: $reason")
                    emitMessage("Saved locally · cloud sync failed: $reason", isError = true)
                }
            }
        }
    }

    fun undoLoggedExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            try {
                repository.deleteExpenseById(expense.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitMessage("Could not undo expense: ${friendlyError(e)}", isError = true)
                return@launch
            }
            recordLocalWrite("Undid quick-log (${expense.id.take(8)})")
            refreshDiagnosticsInternal()
            evaluateAndNotifyBudgetAlerts(DateTimeUtils.yearMonthOf(expense.spentAtEpochMillis))
            val label = expense.description?.takeIf { it.isNotBlank() } ?: "expense"
            cloudRepository?.let { cloud ->
                val deleteDone = CompletableDeferred<Unit>()
                val previous = pendingExpenseCloudDeletes.put(expense.id, deleteDone)
                try {
                    previous?.await()
                    cloud.deleteExpense(expense.id)
                        .onSuccess {
                            _cloudSyncState.value = CloudSyncState.Synced("undo delete synced")
                            recordCloudWrite("undo delete OK")
                        }
                        .onFailure { err ->
                            val reason = friendlyError(err)
                            _cloudSyncState.value = CloudSyncState.Error(reason)
                            recordCloudWrite("undo delete failed: $reason")
                            emitMessage("Undone locally · cloud delete failed: $reason", isError = true)
                            return@launch
                        }
                } finally {
                    deleteDone.complete(Unit)
                    pendingExpenseCloudDeletes.remove(expense.id, deleteDone)
                }
            }
            emitMessage("Undone $label")
        }
    }

    // ---- Categories ----

    fun addCustomCategory(
        name: String,
        icon: String,
        onResult: (Result<CategoryEntity>) -> Unit = {},
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val res = try {
                repository.createCustomCategory(name = name, icon = icon)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            res.onSuccess { cat ->
                recordLocalWrite("Added category (${cat.name})")
                refreshDiagnosticsInternal()
                val status = executeCloudWrite(
                    localSavedMessage = "Added \"${cat.name}\"",
                    actionLabel = "category"
                ) { cloud -> cloud.upsertCategory(cat, isUpdate = false) }
                val hasError = status.contains("failed", ignoreCase = true)
                onStatus(status, hasError)
                emitMessage(status, isError = hasError)
            }.onFailure { err ->
                val msg = friendlyError(err)
                onStatus(msg, true)
            }
            onResult(res)
        }
    }

    fun renameCategory(
        id: String,
        newName: String,
        onResult: (Result<Unit>) -> Unit = {},
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val res = try {
                repository.updateCategoryName(id, newName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            res.onSuccess { updated ->
                recordLocalWrite("Renamed category (${updated.name})")
                refreshDiagnosticsInternal()
                val status = executeCloudWrite(
                    localSavedMessage = "Category updated",
                    actionLabel = "category"
                ) { cloud -> cloud.upsertCategory(updated, isUpdate = true) }
                val hasError = status.contains("failed", ignoreCase = true)
                onStatus(status, hasError)
                emitMessage(status, isError = hasError)
            }.onFailure { err ->
                onStatus(friendlyError(err), true)
            }
            onResult(res.map { })
        }
    }

    fun setCategoryArchived(
        id: String,
        archived: Boolean,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val updated = try {
                repository.setCategoryArchived(id, archived)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not update category: ${friendlyError(e)}"
                onStatus(msg, true)
                emitMessage(msg, isError = true)
                return@launch
            }
            recordLocalWrite(if (archived) "Archived category" else "Restored category")
            refreshDiagnosticsInternal()
            val baseMsg = if (archived) "Category archived" else "Category restored"
            val status = if (updated != null) {
                executeCloudWrite(baseMsg, "category") { cloud -> cloud.upsertCategory(updated, isUpdate = true) }
            } else {
                baseMsg
            }
            val hasError = status.contains("failed", ignoreCase = true)
            onStatus(status, hasError)
            emitMessage(status, isError = hasError)
        }
    }

    fun deleteOrArchiveCategory(
        id: String,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val outcome = try {
                repository.deleteOrArchiveCategory(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not delete category: ${friendlyError(e)}"
                onStatus(msg, true)
                emitMessage(msg, isError = true)
                return@launch
            }
            when (outcome) {
                DeleteCategoryResult.Deleted -> {
                    recordLocalWrite("Deleted category")
                    refreshDiagnosticsInternal()
                    val status = executeCloudWrite("Category deleted", "category") { cloud ->
                        cloud.deleteCategory(id)
                    }
                    val hasError = status.contains("failed", ignoreCase = true)
                    onStatus(status, hasError)
                    emitMessage(status, isError = hasError)
                }
                DeleteCategoryResult.ArchivedBecauseInUse -> {
                    val updated = repository.getCategoryById(id)
                    recordLocalWrite("Archived in-use category")
                    refreshDiagnosticsInternal()
                    val baseMsg = "Category has expenses — archived to protect history"
                    val status = if (updated != null) {
                        executeCloudWrite(baseMsg, "category") { cloud -> cloud.upsertCategory(updated, isUpdate = true) }
                    } else {
                        baseMsg
                    }
                    val hasError = status.contains("failed", ignoreCase = true)
                    onStatus(status, hasError)
                    emitMessage(status, isError = hasError)
                }
                DeleteCategoryResult.CannotDeleteDefault -> {
                    val msg = "Default categories cannot be deleted"
                    onStatus(msg, true)
                    emitMessage(msg, isError = true)
                }
            }
        }
    }

    // ---- Budgets ----

    fun saveBudget(
        year: Int,
        month: Int,
        categoryId: String?,
        amountPaise: Long,
        onDone: (Result<BudgetEntity>) -> Unit = {},
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val existedBefore = try {
                repository.getBudgetForMonthAndCategory(year, month, categoryId) != null
            } catch (_: Exception) {
                false
            }
            val res = try {
                repository.saveBudget(year, month, categoryId, amountPaise)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            res.onSuccess { bud ->
                recordLocalWrite("Saved budget (${bud.periodId})")
                refreshDiagnosticsInternal()
                evaluateAndNotifyBudgetAlerts(YearMonthKey(year, month))
                val status = executeCloudWrite(
                    localSavedMessage = "Budget saved",
                    actionLabel = "budget"
                ) { cloud -> cloud.upsertBudget(bud, isUpdate = existedBefore || bud.updatedAt > bud.createdAt) }
                onStatus(status, status.contains("failed", ignoreCase = true))
                emitMessage(status, isError = status.contains("failed", ignoreCase = true))
            }.onFailure { err ->
                val msg = "Could not save budget: ${friendlyError(err)}"
                recordLocalWrite("Budget write FAILED: ${friendlyError(err)}")
                onStatus(msg, true)
                emitMessage(msg, isError = true)
            }
            onDone(res)
        }
    }

    fun copyPreviousMonthBudgets(
        overwriteExisting: Boolean,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        val target = selectedReportMonth.value
        val source = target.previousMonth()
        viewModelScope.launch {
            val res = repository.copyBudgetsFromMonth(
                sourceYear = source.year,
                sourceMonth = source.month,
                targetYear = target.year,
                targetMonth = target.month,
                overwriteExisting = overwriteExisting
            )
            res.onSuccess { copied ->
                recordLocalWrite("Copied ${copied.size} budget(s) to ${target.shortLabel()}")
                refreshDiagnosticsInternal()
                evaluateAndNotifyBudgetAlerts(target)
                val status = executeCloudWrite(
                    localSavedMessage = "Copied ${copied.size} limit${if (copied.size == 1) "" else "s"}",
                    actionLabel = "copied budgets"
                ) { cloud ->
                    var firstFailure: Result<Unit>? = null
                    for ((bud, isUpdate) in copied) {
                        val r = cloud.upsertBudget(bud, isUpdate = isUpdate)
                        if (r.isFailure && firstFailure == null) {
                            firstFailure = r
                        }
                    }
                    firstFailure ?: Result.success(Unit)
                }
                val isErr = status.contains("failed", ignoreCase = true)
                onStatus(status, isErr)
                emitMessage(status, isError = isErr)
            }.onFailure { err ->
                val msg = friendlyError(err)
                onStatus(msg, true)
                emitMessage(msg, isError = true)
            }
        }
    }

    fun deleteBudget(
        id: String,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val existingMonth = try {
                repository.getBudgetById(id)?.let { YearMonthKey(it.year, it.month) }
            } catch (_: Exception) {
                null
            }
            try {
                repository.deleteBudget(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not remove budget: ${friendlyError(e)}"
                onStatus(msg, true)
                emitMessage(msg, isError = true)
                return@launch
            }
            recordLocalWrite("Deleted budget (${id.take(8)})")
            refreshDiagnosticsInternal()
            if (existingMonth != null) evaluateAndNotifyBudgetAlerts(existingMonth)
            val status = executeCloudWrite("Budget removed", "budget") { cloud ->
                cloud.deleteBudget(id)
            }
            onStatus(status, status.contains("failed", ignoreCase = true))
            emitMessage(status, isError = status.contains("failed", ignoreCase = true))
        }
    }

    // ---- Templates ----

    fun saveTemplate(
        template: ExpenseTemplateEntity,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val isUpdate = try {
                repository.getTemplateById(template.id) != null
            } catch (_: Exception) {
                false
            }
            try {
                repository.saveTemplate(template)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not save template: ${friendlyError(e)}"
                recordLocalWrite("Template write FAILED: ${friendlyError(e)}")
                onStatus(msg, true)
                emitMessage(msg, isError = true)
                return@launch
            }
            recordLocalWrite("Saved template (${template.id.take(8)})")
            refreshDiagnosticsInternal()
            val status = executeCloudWrite("Template saved", "template") { cloud ->
                cloud.upsertTemplate(template, isUpdate = isUpdate)
            }
            onStatus(status, status.contains("failed", ignoreCase = true))
            emitMessage(status, isError = status.contains("failed", ignoreCase = true))
        }
    }

    fun deleteTemplate(
        id: String,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            try {
                repository.deleteTemplate(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not delete template: ${friendlyError(e)}"
                onStatus(msg, true)
                emitMessage(msg, isError = true)
                return@launch
            }
            recordLocalWrite("Deleted template (${id.take(8)})")
            refreshDiagnosticsInternal()
            val status = executeCloudWrite("Template deleted", "template") { cloud ->
                cloud.deleteTemplate(id)
            }
            val hasError = status.contains("failed", ignoreCase = true)
            onStatus(status, hasError)
            emitMessage(status, isError = hasError)
        }
    }

    fun restoreStarterTemplates(
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val restored = try {
                val added = repository.restoreMissingStarterTemplates()
                preferencesManager.setStarterTemplatesSeeded(true, userId, isPrimaryOwner)
                added
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not restore presets: ${friendlyError(e)}"
                onStatus(msg, true)
                emitMessage(msg, isError = true)
                return@launch
            }
            if (restored.isEmpty()) {
                val msg = "All ${StarterCollegeTemplates.allIds.size} college presets are already saved."
                onStatus(msg, false)
                emitMessage(msg)
                return@launch
            }
            recordLocalWrite("Restored ${restored.size} starter presets")
            refreshDiagnosticsInternal()
            val plural = if (restored.size == 1) "" else "s"
            val status = executeCloudWrite(
                localSavedMessage = "Restored ${restored.size} college preset$plural",
                actionLabel = "starter presets"
            ) { cloud ->
                var firstError: Result<Unit>? = null
                restored.forEach { tpl ->
                    val res = cloud.upsertTemplate(tpl, isUpdate = false)
                    if (res.isFailure && firstError == null) {
                        firstError = res
                    }
                }
                firstError ?: Result.success(Unit)
            }
            val isErr = status.contains("failed", ignoreCase = true)
            onStatus(status, isErr)
            emitMessage(status, isError = isErr)
        }
    }

    // ---- Backup & Restore ----

    suspend fun generateCsvContent(): String = backupRepository.exportCsv()

    suspend fun generateJsonBackupContent(): String = backupRepository.exportJsonBackup()

    fun inspectJsonBackup(rawJson: String) {
        viewModelScope.launch {
            backupRepository.inspectBackup(rawJson)
                .onSuccess { _restorePreview.value = it }
                .onFailure { emitMessage("Invalid backup: ${it.message}") }
        }
    }

    fun dismissRestorePreview() {
        _restorePreview.value = null
    }

    fun confirmRestore(mode: RestoreMode, onDone: (RestoreResult) -> Unit = {}) {
        val preview = _restorePreview.value ?: return
        viewModelScope.launch {
            try {
                val result = backupRepository.restoreBackup(preview.payload, mode)
                _restorePreview.value = null
                recordLocalWrite("Restored backup (${mode.name}, ${result.expensesInserted} exp)")
                refreshDiagnosticsInternal()
                evaluateAndNotifyBudgetAlerts(DateTimeUtils.yearMonthOf(System.currentTimeMillis()))
                val msg = when (mode) {
                    RestoreMode.MERGE -> "Merged ${result.expensesInserted} expenses (${result.expensesSkippedDuplicates} duplicates skipped)"
                    RestoreMode.REPLACE -> "Restored locally: ${result.expensesInserted} expenses, ${result.budgetsInserted} budgets, ${result.templatesInserted} templates"
                }
                emitMessage(msg)
                if (mode == RestoreMode.MERGE && cloudRepository != null) {
                    syncNow(silent = true)
                }
                onDone(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _restorePreview.value = null
                emitMessage("Restore failed: ${friendlyError(e)}", isError = true)
            }
        }
    }

    fun emitMessage(message: String, isError: Boolean = false) {
        viewModelScope.launch {
            _snackbarEvents.emit(LedgerSnackbarEvent(message = message, isError = isError))
        }
    }

    companion object {
        private const val CLOUD_ACK_TIMEOUT_MS = 3_500L
    }
}
