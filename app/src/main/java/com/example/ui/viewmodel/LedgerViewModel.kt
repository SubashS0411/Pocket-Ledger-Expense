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

sealed interface CloudSyncState {
    data object Idle : CloudSyncState
    data object Syncing : CloudSyncState
    data class Synced(val message: String) : CloudSyncState
    data class Error(val message: String) : CloudSyncState
}

data class LedgerSnackbarEvent(
    val message: String,
    val undoExpense: ExpenseEntity? = null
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
        DashboardSummary(0L, 0L, 0L, emptyList(), null)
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
            repository.ensureDefaultCategoriesSeeded()
            if (cloudRepository != null) {
                syncNow(silent = true)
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
                    val summary = "Synced · ↑${res.pushedExpenses} ↓${res.pulledExpenses} expenses"
                    _cloudSyncState.value = CloudSyncState.Synced(summary)
                    if (!silent) emitMessage(summary)
                }
                .onFailure { err ->
                    val msg = err.localizedMessage ?: "Cloud sync failed"
                    _cloudSyncState.value = CloudSyncState.Error(msg)
                    if (!silent) emitMessage(msg)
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

    fun saveExpense(expense: ExpenseEntity, isEdit: Boolean) {
        viewModelScope.launch {
            repository.saveExpense(expense)
            emitMessage(if (isEdit) "Expense updated" else "Expense saved")
            cloudRepository?.upsertExpense(expense)?.onFailure {
                _cloudSyncState.value = CloudSyncState.Error(it.localizedMessage ?: "Sync error")
            }
        }
    }

    fun deleteExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            repository.deleteExpense(expense)
            _snackbarEvents.emit(LedgerSnackbarEvent("Expense deleted", undoExpense = expense))
            cloudRepository?.deleteExpense(expense.id)?.onFailure {
                _cloudSyncState.value = CloudSyncState.Error(it.localizedMessage ?: "Sync error")
            }
        }
    }

    fun restoreDeletedExpense(expense: ExpenseEntity) {
        viewModelScope.launch {
            repository.saveExpense(expense)
            emitMessage("Expense restored")
            cloudRepository?.upsertExpense(expense)
        }
    }

    // ---- Categories ----

    fun addCustomCategory(name: String, icon: String, onResult: (Result<CategoryEntity>) -> Unit) {
        viewModelScope.launch {
            val res = repository.createCustomCategory(name = name, icon = icon)
            res.onSuccess { cat ->
                emitMessage("Added category \"${cat.name}\"")
                cloudRepository?.upsertCategory(cat)
            }
            onResult(res)
        }
    }

    fun renameCategory(id: String, newName: String, onResult: (Result<Unit>) -> Unit) {
        viewModelScope.launch {
            val res = repository.updateCategoryName(id, newName)
            res.onSuccess {
                emitMessage("Category updated")
                categories.value.firstOrNull { it.id == id }?.let { updated ->
                    cloudRepository?.upsertCategory(updated.copy(name = newName.trim()))
                }
            }
            onResult(res)
        }
    }

    fun setCategoryArchived(id: String, archived: Boolean) {
        viewModelScope.launch {
            repository.setCategoryArchived(id, archived)
            emitMessage(if (archived) "Category archived" else "Category restored")
            categories.value.firstOrNull { it.id == id }?.let { cat ->
                cloudRepository?.upsertCategory(cat.copy(isArchived = archived))
            }
        }
    }

    fun deleteOrArchiveCategory(id: String) {
        viewModelScope.launch {
            when (repository.deleteOrArchiveCategory(id)) {
                DeleteCategoryResult.Deleted -> {
                    emitMessage("Category deleted")
                    cloudRepository?.deleteCategory(id)
                }
                DeleteCategoryResult.ArchivedBecauseInUse -> {
                    emitMessage("Category has expenses — archived to protect history")
                    categories.value.firstOrNull { it.id == id }?.let { cat ->
                        cloudRepository?.upsertCategory(cat.copy(isArchived = true))
                    }
                }
                DeleteCategoryResult.CannotDeleteDefault -> emitMessage("Default categories cannot be deleted")
            }
        }
    }

    // ---- Budgets ----

    fun saveBudget(
        year: Int,
        month: Int,
        categoryId: String?,
        amountPaise: Long,
        onDone: (Result<BudgetEntity>) -> Unit = {}
    ) {
        viewModelScope.launch {
            val res = repository.saveBudget(year, month, categoryId, amountPaise)
            res.onSuccess { bud ->
                emitMessage("Budget saved")
                cloudRepository?.upsertBudget(bud)
            }
            onDone(res)
        }
    }

    fun deleteBudget(id: String) {
        viewModelScope.launch {
            repository.deleteBudget(id)
            emitMessage("Budget removed")
            cloudRepository?.deleteBudget(id)
        }
    }

    // ---- Templates ----

    fun saveTemplate(template: ExpenseTemplateEntity) {
        viewModelScope.launch {
            repository.saveTemplate(template)
            emitMessage("Template saved")
            cloudRepository?.upsertTemplate(template)
        }
    }

    fun deleteTemplate(id: String) {
        viewModelScope.launch {
            repository.deleteTemplate(id)
            emitMessage("Template deleted")
            cloudRepository?.deleteTemplate(id)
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
            val result = backupRepository.restoreBackup(preview.payload, mode)
            _restorePreview.value = null
            val msg = when (mode) {
                RestoreMode.MERGE -> "Merged ${result.expensesInserted} expenses (${result.expensesSkippedDuplicates} duplicates skipped)"
                RestoreMode.REPLACE -> "Restored ${result.expensesInserted} expenses, ${result.budgetsInserted} budgets, ${result.templatesInserted} templates"
            }
            emitMessage(msg)
            onDone(result)
        }
    }

    fun emitMessage(message: String) {
        viewModelScope.launch {
            _snackbarEvents.emit(LedgerSnackbarEvent(message))
        }
    }
}
