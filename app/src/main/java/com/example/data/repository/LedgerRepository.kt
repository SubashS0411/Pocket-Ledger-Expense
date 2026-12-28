package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.local.seed.StarterCollegeTemplates
import com.example.domain.MoneyUtils
import kotlinx.coroutines.flow.Flow
import java.util.UUID

sealed interface DeleteCategoryResult {
    data object Deleted : DeleteCategoryResult
    data object ArchivedBecauseInUse : DeleteCategoryResult
    data object CannotDeleteDefault : DeleteCategoryResult
}

data class DirectDbCounts(
    val expenses: Int,
    val categories: Int,
    val budgets: Int,
    val templates: Int
)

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

    suspend fun getDirectTableCounts(): DirectDbCounts = DirectDbCounts(
        expenses = expenseDao.getAll().size,
        categories = categoryDao.countAll(),
        budgets = budgetDao.getAll().size,
        templates = templateDao.getAll().size
    )

    // ---- Expenses ----

    suspend fun getExpenseById(id: String): ExpenseEntity? = expenseDao.getById(id)

    suspend fun saveExpense(expense: ExpenseEntity): ExpenseEntity {
        require(expense.amountPaise in 1L..MoneyUtils.MAX_AMOUNT_PAISE) {
            "Expense amount must be between ₹0.01 and ₹100,00,00,000."
        }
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
        return expenseDao.getById(enriched.id)
            ?: throw IllegalStateException("Local Room read-back failed for expense ${enriched.id}.")
    }

    /**
     * Atomically saves an expense and optional preset template in a single Room transaction
     * so a template write failure never leaves an orphan expense behind.
     */
    suspend fun saveExpenseWithTemplate(
        expense: ExpenseEntity,
        template: ExpenseTemplateEntity?
    ): ExpenseEntity {
        return database.withTransaction {
            val saved = saveExpense(expense)
            if (template != null) {
                saveTemplate(template)
            }
            saved
        }
    }

    suspend fun deleteExpense(expense: ExpenseEntity) {
        expenseDao.delete(expense)
    }

    suspend fun deleteExpenseById(id: String) {
        expenseDao.deleteById(id)
    }

    // ---- Categories ----

    suspend fun getCategoryById(id: String): CategoryEntity? = categoryDao.getById(id)

    suspend fun getAllCategoriesList(): List<CategoryEntity> = categoryDao.getAll()

    suspend fun createCustomCategory(
        name: String,
        icon: String = "category",
        parentCategoryId: String = DefaultCategories.OTHER
    ): Result<CategoryEntity> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Category name cannot be empty."))
        }
        if (trimmed.length > 80) {
            return Result.failure(IllegalArgumentException("Category name must be 80 characters or fewer."))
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
            isArchived = false,
            updatedAt = System.currentTimeMillis()
        )
        categoryDao.upsert(category)
        return Result.success(category)
    }

    suspend fun updateCategoryName(id: String, newName: String): Result<CategoryEntity> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Category name cannot be empty."))
        }
        if (trimmed.length > 80) {
            return Result.failure(IllegalArgumentException("Category name must be 80 characters or fewer."))
        }
        val current = categoryDao.getById(id)
            ?: return Result.failure(IllegalArgumentException("Category not found."))
        val duplicate = categoryDao.getAll().any {
            it.id != id && it.parentCategoryId == current.parentCategoryId && it.name.equals(trimmed, ignoreCase = true)
        }
        if (duplicate) {
            return Result.failure(IllegalArgumentException("A category named \"$trimmed\" already exists."))
        }
        val updated = current.copy(name = trimmed, updatedAt = System.currentTimeMillis())
        categoryDao.update(updated)
        return Result.success(updated)
    }

    suspend fun setCategoryArchived(id: String, archived: Boolean): CategoryEntity? {
        val now = System.currentTimeMillis()
        categoryDao.setArchived(id, archived, now)
        return categoryDao.getById(id)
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
                categoryDao.setArchived(id, true, System.currentTimeMillis())
                DeleteCategoryResult.ArchivedBecauseInUse
            } else {
                categoryDao.deleteById(id)
                DeleteCategoryResult.Deleted
            }
        }
    }

    // ---- Budgets ----

    suspend fun getBudgetById(id: String): BudgetEntity? = budgetDao.getById(id)

    suspend fun getBudgetForMonthAndCategory(year: Int, month: Int, categoryId: String?): BudgetEntity? =
        budgetDao.getForMonthAndCategory(year, month, categoryId)

    suspend fun saveBudget(
        year: Int,
        month: Int,
        categoryId: String?,
        budgetAmountPaise: Long
    ): Result<BudgetEntity> {
        if (budgetAmountPaise !in 1L..MoneyUtils.MAX_AMOUNT_PAISE) {
            return Result.failure(IllegalArgumentException("Budget limit must be between ₹0.01 and ₹100,00,00,000."))
        }
        if (year !in 2000..2100) {
            return Result.failure(IllegalArgumentException("Budget year must be between 2000 and 2100."))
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
        val verified = budgetDao.getForMonthAndCategory(year, month, categoryId)
            ?: return Result.failure(IllegalStateException("Local Room read-back failed for budget $periodId."))
        return Result.success(verified)
    }

    suspend fun copyBudgetsFromMonth(
        sourceYear: Int,
        sourceMonth: Int,
        targetYear: Int,
        targetMonth: Int,
        overwriteExisting: Boolean
    ): Result<List<Pair<BudgetEntity, Boolean>>> {
        return try {
            val sourceCount = budgetDao.getAll().count { it.year == sourceYear && it.month == sourceMonth }
            val copied = database.withTransaction {
                val all = budgetDao.getAll()
                val sourceBudgets = all
                    .filter { it.year == sourceYear && it.month == sourceMonth }
                    .groupBy { it.categoryId }
                    .values
                    .map { list -> list.maxWith(compareBy<BudgetEntity> { it.updatedAt }.thenBy { it.id }) }
                if (sourceBudgets.isEmpty()) {
                    return@withTransaction emptyList<Pair<BudgetEntity, Boolean>>()
                }
                val now = System.currentTimeMillis()
                val periodId = BudgetEntity.formatPeriodId(targetYear, targetMonth)
                val results = mutableListOf<Pair<BudgetEntity, Boolean>>()
                sourceBudgets.forEach { src ->
                    val existing = budgetDao.getForMonthAndCategory(targetYear, targetMonth, src.categoryId)
                    when {
                        existing == null -> {
                            val entity = BudgetEntity(
                                id = UUID.randomUUID().toString(),
                                categoryId = src.categoryId,
                                year = targetYear,
                                month = targetMonth,
                                budgetAmountPaise = src.budgetAmountPaise,
                                createdAt = now,
                                updatedAt = now,
                                periodId = periodId
                            )
                            budgetDao.upsert(entity)
                            results.add(entity to false)
                        }
                        overwriteExisting -> {
                            val updated = existing.copy(
                                budgetAmountPaise = src.budgetAmountPaise,
                                updatedAt = now,
                                periodId = periodId
                            )
                            budgetDao.upsert(updated)
                            results.add(updated to true)
                        }
                    }
                }
                results
            }
            when {
                sourceCount == 0 -> Result.failure(IllegalStateException("No budgets to copy for this month."))
                copied.isEmpty() -> Result.failure(
                    IllegalStateException(
                        "All limits from ${BudgetEntity.formatPeriodId(sourceYear, sourceMonth)} already exist in ${BudgetEntity.formatPeriodId(targetYear, targetMonth)}."
                    )
                )
                else -> Result.success(copied)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun deleteBudget(id: String) {
        budgetDao.deleteById(id)
    }

    suspend fun upsertBudgetFromCloud(budget: BudgetEntity) {
        budgetDao.upsert(budget)
    }

    // ---- Expense Templates (one-tap quick log + long-press override) ----

    suspend fun getAllTemplates(): List<ExpenseTemplateEntity> = templateDao.getAll()

    suspend fun getTemplateById(id: String): ExpenseTemplateEntity? = templateDao.getById(id)

    suspend fun saveTemplate(template: ExpenseTemplateEntity) {
        val trimmedName = template.templateName.trim()
        require(trimmedName.isNotEmpty()) { "Template name cannot be empty." }
        require(trimmedName.length <= 80) { "Template name must be 80 characters or fewer." }
        require(template.defaultAmountPaise in 1L..MoneyUtils.MAX_AMOUNT_PAISE) {
            "Template amount must be between ₹0.01 and ₹100,00,00,000."
        }
        val normalized = template.copy(
            templateName = trimmedName,
            startingLocation = template.startingLocation?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
            destination = template.destination?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
            paymentMethod = template.paymentMethod?.trim()?.takeIf { it.isNotEmpty() }?.take(40)
        )
        templateDao.upsert(normalized)
        templateDao.getById(normalized.id)
            ?: throw IllegalStateException("Local Room read-back failed for template ${normalized.id}.")
    }

    /**
     * Inserts only starter college preset templates whose IDs are not already stored locally.
     * Never overwrites user-customized starter templates.
     * Returns the list of newly inserted templates so the caller can sync them to Firestore.
     */
    suspend fun restoreMissingStarterTemplates(
        nowMillis: Long = System.currentTimeMillis()
    ): List<ExpenseTemplateEntity> {
        ensureDefaultCategoriesSeeded()
        val existingIds = templateDao.getAll().map { it.id }.toSet()
        val missing = StarterCollegeTemplates.defaults(nowMillis).filter { it.id !in existingIds }
        if (missing.isNotEmpty()) {
            templateDao.insertAllIgnore(missing)
        }
        return missing
    }

    suspend fun deleteTemplate(id: String) {
        templateDao.deleteById(id)
    }
}
