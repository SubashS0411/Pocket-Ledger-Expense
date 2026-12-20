package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import kotlinx.coroutines.flow.Flow
import java.util.UUID

sealed interface DeleteCategoryResult {
    data object Deleted : DeleteCategoryResult
    data object ArchivedBecauseInUse : DeleteCategoryResult
    data object CannotDeleteDefault : DeleteCategoryResult
}

class LedgerRepository(private val database: PocketLedgerDatabase) {

    private val expenseDao = database.expenseDao()
    private val categoryDao = database.categoryDao()
    private val budgetDao = database.budgetDao()
    private val templateDao = database.templateDao()

    val allExpenses: Flow<List<ExpenseEntity>> = expenseDao.observeAll()
    val allCategories: Flow<List<CategoryEntity>> = categoryDao.observeAll()
    val allBudgets: Flow<List<BudgetEntity>> = budgetDao.observeAll()
    val allTemplates: Flow<List<ExpenseTemplateEntity>> = templateDao.observeAll()

    suspend fun ensureDefaultCategoriesSeeded() {
        categoryDao.insertAllIgnore(DefaultCategories.all)
    }

    // ---- Expenses ----

    suspend fun getExpenseById(id: String): ExpenseEntity? = expenseDao.getById(id)

    suspend fun saveExpense(expense: ExpenseEntity): ExpenseEntity {
        ensureDefaultCategoriesSeeded()
        val enriched = if (expense.categoryNameSnapshot.isNullOrBlank() || (expense.subcategoryId != null && expense.subcategoryNameSnapshot.isNullOrBlank())) {
            val cats = categoryDao.getAll().associateBy { it.id }
            expense.copy(
                currencyCode = expense.currencyCode.ifBlank { "INR" },
                categoryNameSnapshot = expense.categoryNameSnapshot?.takeIf { it.isNotBlank() } ?: cats[expense.categoryId]?.name,
                subcategoryNameSnapshot = expense.subcategoryNameSnapshot?.takeIf { it.isNotBlank() } ?: expense.subcategoryId?.let { cats[it]?.name }
            )
        } else {
            expense.copy(currencyCode = expense.currencyCode.ifBlank { "INR" })
        }
        expenseDao.upsert(enriched)
        return enriched
    }

    suspend fun deleteExpense(expense: ExpenseEntity) {
        expenseDao.delete(expense)
    }

    suspend fun deleteExpenseById(id: String) {
        expenseDao.deleteById(id)
    }

    // ---- Categories ----

    suspend fun createCustomCategory(
        name: String,
        icon: String = "category",
        parentCategoryId: String = DefaultCategories.OTHER
    ): Result<CategoryEntity> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Category name cannot be empty."))
        }
        val existing = categoryDao.getAll()
        if (existing.any { it.name.equals(trimmed, ignoreCase = true) && it.parentCategoryId == parentCategoryId }) {
            return Result.failure(IllegalArgumentException("A category named \"$trimmed\" already exists."))
        }
        val category = CategoryEntity(
            id = "custom_${UUID.randomUUID()}",
            name = trimmed,
            icon = icon,
            categoryType = CategoryType.SUBCATEGORY,
            parentCategoryId = parentCategoryId,
            isDefault = false,
            isArchived = false
        )
        categoryDao.upsert(category)
        return Result.success(category)
    }

    suspend fun updateCategoryName(id: String, newName: String): Result<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Category name cannot be empty."))
        }
        val current = categoryDao.getById(id)
            ?: return Result.failure(IllegalArgumentException("Category not found."))
        val duplicate = categoryDao.getAll().any {
            it.id != id && it.parentCategoryId == current.parentCategoryId && it.name.equals(trimmed, ignoreCase = true)
        }
        if (duplicate) {
            return Result.failure(IllegalArgumentException("A category named \"$trimmed\" already exists."))
        }
        categoryDao.update(current.copy(name = trimmed))
        return Result.success(Unit)
    }

    suspend fun setCategoryArchived(id: String, archived: Boolean) {
        categoryDao.setArchived(id, archived)
    }

    suspend fun upsertCategoryFromCloud(category: CategoryEntity) {
        categoryDao.upsert(category)
    }

    /**
     * Safely removes a custom category. If any expense references it (either as main or sub),
     * it is archived instead so historical records remain accurate.
     */
    suspend fun deleteOrArchiveCategory(id: String): DeleteCategoryResult {
        return database.withTransaction {
            val cat = categoryDao.getById(id) ?: return@withTransaction DeleteCategoryResult.Deleted
            if (cat.isDefault) {
                return@withTransaction DeleteCategoryResult.CannotDeleteDefault
            }
            val refCount = expenseDao.countByCategoryReference(id)
            if (refCount > 0) {
                categoryDao.setArchived(id, true)
                DeleteCategoryResult.ArchivedBecauseInUse
            } else {
                categoryDao.deleteById(id)
                DeleteCategoryResult.Deleted
            }
        }
    }

    // ---- Budgets ----

    suspend fun saveBudget(
        year: Int,
        month: Int,
        categoryId: String?,
        budgetAmountPaise: Long
    ): Result<BudgetEntity> {
        if (budgetAmountPaise <= 0L) {
            return Result.failure(IllegalArgumentException("Budget limit must be greater than ₹0."))
        }
        if (month !in 1..12) {
            return Result.failure(IllegalArgumentException("Invalid month."))
        }
        val now = System.currentTimeMillis()
        val existing = budgetDao.getForMonthAndCategory(year, month, categoryId)
        val periodId = BudgetEntity.formatPeriodId(year, month)
        val entity = if (existing != null) {
            existing.copy(budgetAmountPaise = budgetAmountPaise, updatedAt = now, periodId = periodId)
        } else {
            BudgetEntity(
                id = UUID.randomUUID().toString(),
                categoryId = categoryId,
                year = year,
                month = month,
                budgetAmountPaise = budgetAmountPaise,
                createdAt = now,
                updatedAt = now,
                periodId = periodId
            )
        }
        budgetDao.upsert(entity)
        return Result.success(entity)
    }

    suspend fun deleteBudget(id: String) {
        budgetDao.deleteById(id)
    }

    suspend fun upsertBudgetFromCloud(budget: BudgetEntity) {
        budgetDao.upsert(budget)
    }

    // ---- Expense Templates (prefill-only; never auto-creates transactions) ----

    suspend fun saveTemplate(template: ExpenseTemplateEntity) {
        templateDao.upsert(template)
    }

    suspend fun deleteTemplate(id: String) {
        templateDao.deleteById(id)
    }
}
