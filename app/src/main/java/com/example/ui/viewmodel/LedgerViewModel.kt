package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.preferences.PreferencesManager
import com.example.data.preferences.ThemeMode
import com.example.data.remote.FirestoreCloudRepository
import com.example.data.repository.BackupRepository
import com.example.data.repository.DeleteCategoryResult
import com.example.data.repository.LedgerRepository
import com.example.data.repository.RestoreMode
import com.example.data.repository.RestorePreview
import com.example.data.repository.RestoreResult
import com.example.domain.DashboardSummary
import com.example.domain.DateTimeUtils
import com.example.domain.LedgerAnalyticsCalculator
import com.example.domain.ReportsSummary
import com.example.domain.YearMonthKey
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

sealed interface CloudSyncState {
    data object Idle : CloudSyncState
    data object Syncing : CloudSyncState
    data class Synced(val message: String) : CloudSyncState
    data class Error(val message: String) : CloudSyncState
}

data class LedgerSnackbarEvent(
    val message: String,
    val undoExpense: ExpenseEntity? = null,
    val isError: Boolean = false
)

class LedgerViewModel(
    val repository: LedgerRepository,
    val backupRepository: BackupRepository,
    private val preferencesManager: PreferencesManager,
    private val cloudRepository: FirestoreCloudRepository? = null
) : ViewModel() {

    private val _selectedReportMonth = MutableStateFlow(DateTimeUtils.yearMonthOf(System.currentTimeMillis()))
    val selectedReportMonth: StateFlow<YearMonthKey> = _selectedReportMonth.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<LedgerSnackbarEvent>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<LedgerSnackbarEvent> = _snackbarEvents.asSharedFlow()

    private val _restorePreview = MutableStateFlow<RestorePreview?>(null)
    val restorePreview: StateFlow<RestorePreview?> = _restorePreview.asStateFlow()

    private val _cloudSyncState = MutableStateFlow<CloudSyncState>(CloudSyncState.Idle)
    val cloudSyncState: StateFlow<CloudSyncState> = _cloudSyncState.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = preferencesManager.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.SYSTEM)

    val defaultPaymentMethod: StateFlow<String> = preferencesManager.defaultPaymentMethod
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "UPI")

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

    init {
        viewModelScope.launch {
            try {
                repository.ensureDefaultCategoriesSeeded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitMessage("Database init error: ${friendlyError(e)}", isError = true)
            }
            if (cloudRepository != null) {
                syncNow(silent = true)
            }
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
        val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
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
            result.onSuccess {
                _cloudSyncState.value = CloudSyncState.Synced("$actionLabel synced")
            }.onFailure { err ->
                val reason = friendlyError(err)
                _cloudSyncState.value = CloudSyncState.Error(reason)
                if (timedOut.get()) {
                    emitMessage("Cloud sync failed for $actionLabel: $reason")
                }
            }
        }

        val immediate = withTimeoutOrNull(CLOUD_ACK_TIMEOUT_MS) { deferred.await() }
        return when {
            immediate == null -> {
                timedOut.set(true)
                _cloudSyncState.value = CloudSyncState.Syncing
                "$localSavedMessage · cloud sync pending"
            }
            immediate.isSuccess -> "$localSavedMessage & synced"
            else -> {
                val reason = friendlyError(immediate.exceptionOrNull() ?: IllegalStateException("Sync failed"))
                _cloudSyncState.value = CloudSyncState.Error(reason)
                "$localSavedMessage · cloud sync failed: $reason"
            }
        }
    }

    fun syncNow(silent: Boolean = false) {
        val cloud = cloudRepository ?: return
        if (_cloudSyncState.value is CloudSyncState.Syncing) return
        viewModelScope.launch {
            _cloudSyncState.value = CloudSyncState.Syncing
            cloud.syncWithRoom(repository)
                .onSuccess { res ->
                    if (res.failedItems > 0) {
                        val msg = "Partial sync (${res.failedItems} failed): ${res.firstErrorMessage ?: "Unknown error"}"
                        _cloudSyncState.value = CloudSyncState.Error(msg)
                        if (!silent) emitMessage(msg)
                    } else {
                        val summary = "Synced · ↑${res.pushedExpenses} ↓${res.pulledExpenses} expenses · " +
                            "${res.syncedBudgets} budgets · ${res.syncedTemplates} templates"
                        _cloudSyncState.value = CloudSyncState.Synced(summary)
                        if (!silent) emitMessage(summary)
                    }
                }
                .onFailure { err ->
                    val msg = friendlyError(err)
                    _cloudSyncState.value = CloudSyncState.Error(msg)
                    if (!silent) emitMessage("Cloud sync failed: $msg")
                }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesManager.setThemeMode(mode) }
    }

    fun setDefaultPaymentMethod(method: String) {
        viewModelScope.launch { preferencesManager.setDefaultPaymentMethod(method) }
    }

    fun selectReportMonth(month: YearMonthKey) {
        _selectedReportMonth.value = month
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
                emitMessage(msg, isError = true)
                onLocalResult(false, msg)
                return@launch
            }
            onLocalResult(true, null)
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
            val savedExpense = try {
                val enriched = repository.saveExpense(expense)
                if (template != null) {
                    repository.saveTemplate(template)
                }
                enriched
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not save expense: ${friendlyError(e)}"
                _cloudSyncState.value = CloudSyncState.Error(msg)
                emitMessage(msg, isError = true)
                onLocalResult(false, msg)
                return@launch
            }
            onLocalResult(true, null)

            val baseLabel = if (template != null) "Saved expense & template" else "Expense saved"
            val status = executeCloudWrite(
                localSavedMessage = baseLabel,
                actionLabel = if (template != null) "expense & template" else "expense"
            ) { cloud ->
                val expRes = cloud.upsertExpense(savedExpense, isUpdate = false)
                val tplRes = if (template != null) {
                    cloud.upsertTemplate(template, isUpdate = false)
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
                emitMessage("Could not delete expense: ${friendlyError(e)}")
                return@launch
            }
            _snackbarEvents.emit(LedgerSnackbarEvent("Expense deleted", undoExpense = expense))
            cloudRepository?.let { cloud ->
                cloud.deleteExpense(expense.id).onFailure { err ->
                    val reason = friendlyError(err)
                    _cloudSyncState.value = CloudSyncState.Error(reason)
                    emitMessage("Deleted locally · cloud delete failed: $reason")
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
                emitMessage("Could not restore expense: ${friendlyError(e)}")
                return@launch
            }
            val status = executeCloudWrite(
                localSavedMessage = "Expense restored",
                actionLabel = "expense restore"
            ) { cloud -> cloud.upsertExpense(saved, isUpdate = false) }
            emitMessage(status)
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
                val status = executeCloudWrite(
                    localSavedMessage = "Added \"${cat.name}\"",
                    actionLabel = "category"
                ) { cloud -> cloud.upsertCategory(cat, isUpdate = false) }
                val hasError = status.contains("failed", ignoreCase = true)
                onStatus(status, hasError)
                emitMessage(status)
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
            res.onSuccess {
                val updated = categories.value.firstOrNull { it.id == id }?.copy(name = newName.trim())
                val status = if (updated != null) {
                    executeCloudWrite(
                        localSavedMessage = "Category updated",
                        actionLabel = "category"
                    ) { cloud -> cloud.upsertCategory(updated, isUpdate = true) }
                } else {
                    "Category updated"
                }
                onStatus(status, status.contains("failed", ignoreCase = true))
                emitMessage(status)
            }.onFailure { err ->
                onStatus(friendlyError(err), true)
            }
            onResult(res)
        }
    }

    fun setCategoryArchived(
        id: String,
        archived: Boolean,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            try {
                repository.setCategoryArchived(id, archived)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not update category: ${friendlyError(e)}"
                onStatus(msg, true)
                emitMessage(msg)
                return@launch
            }
            val updated = categories.value.firstOrNull { it.id == id }?.copy(isArchived = archived)
            val baseMsg = if (archived) "Category archived" else "Category restored"
            val status = if (updated != null) {
                executeCloudWrite(baseMsg, "category") { cloud -> cloud.upsertCategory(updated, isUpdate = true) }
            } else {
                baseMsg
            }
            onStatus(status, status.contains("failed", ignoreCase = true))
            emitMessage(status)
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
                emitMessage(msg)
                return@launch
            }
            when (outcome) {
                DeleteCategoryResult.Deleted -> {
                    val status = executeCloudWrite("Category deleted", "category") { cloud ->
                        cloud.deleteCategory(id)
                    }
                    onStatus(status, status.contains("failed", ignoreCase = true))
                    emitMessage(status)
                }
                DeleteCategoryResult.ArchivedBecauseInUse -> {
                    val updated = categories.value.firstOrNull { it.id == id }?.copy(isArchived = true)
                    val baseMsg = "Category has expenses — archived to protect history"
                    val status = if (updated != null) {
                        executeCloudWrite(baseMsg, "category") { cloud -> cloud.upsertCategory(updated, isUpdate = true) }
                    } else {
                        baseMsg
                    }
                    onStatus(status, status.contains("failed", ignoreCase = true))
                    emitMessage(status)
                }
                DeleteCategoryResult.CannotDeleteDefault -> {
                    val msg = "Default categories cannot be deleted"
                    onStatus(msg, true)
                    emitMessage(msg)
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
            val existedBefore = budgets.value.any {
                it.year == year && it.month == month && it.categoryId == categoryId
            }
            val res = try {
                repository.saveBudget(year, month, categoryId, amountPaise)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            res.onSuccess { bud ->
                val status = executeCloudWrite(
                    localSavedMessage = "Budget saved",
                    actionLabel = "budget"
                ) { cloud -> cloud.upsertBudget(bud, isUpdate = existedBefore || bud.updatedAt > bud.createdAt) }
                onStatus(status, status.contains("failed", ignoreCase = true))
                emitMessage(status)
            }.onFailure { err ->
                val msg = "Could not save budget: ${friendlyError(err)}"
                onStatus(msg, true)
                emitMessage(msg)
            }
            onDone(res)
        }
    }

    fun deleteBudget(
        id: String,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            try {
                repository.deleteBudget(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not remove budget: ${friendlyError(e)}"
                onStatus(msg, true)
                emitMessage(msg)
                return@launch
            }
            val status = executeCloudWrite("Budget removed", "budget") { cloud ->
                cloud.deleteBudget(id)
            }
            onStatus(status, status.contains("failed", ignoreCase = true))
            emitMessage(status)
        }
    }

    // ---- Templates ----

    fun saveTemplate(
        template: ExpenseTemplateEntity,
        onStatus: (String, Boolean) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val isUpdate = templates.value.any { it.id == template.id }
            try {
                repository.saveTemplate(template)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = "Could not save template: ${friendlyError(e)}"
                onStatus(msg, true)
                emitMessage(msg)
                return@launch
            }
            val status = executeCloudWrite("Template saved", "template") { cloud ->
                cloud.upsertTemplate(template, isUpdate = isUpdate)
            }
            onStatus(status, status.contains("failed", ignoreCase = true))
            emitMessage(status)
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
                emitMessage(msg)
                return@launch
            }
            val status = executeCloudWrite("Template deleted", "template") { cloud ->
                cloud.deleteTemplate(id)
            }
            onStatus(status, status.contains("failed", ignoreCase = true))
            emitMessage(status)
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
                val msg = when (mode) {
                    RestoreMode.MERGE -> "Merged ${result.expensesInserted} expenses (${result.expensesSkippedDuplicates} duplicates skipped)"
                    RestoreMode.REPLACE -> "Restored ${result.expensesInserted} expenses, ${result.budgetsInserted} budgets, ${result.templatesInserted} templates"
                }
                emitMessage(msg)
                onDone(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _restorePreview.value = null
                emitMessage("Restore failed: ${friendlyError(e)}")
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
