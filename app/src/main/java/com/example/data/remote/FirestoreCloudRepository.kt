package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.repository.LedgerRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")
private val PERIOD_ID_REGEX = Regex("^[0-9]{4}-[0-9]{2}$")

private fun normalizedCategoryType(raw: String): String =
    if (raw == CategoryType.MAIN) CategoryType.MAIN else CategoryType.SUBCATEGORY

private fun normalizedPeriodId(raw: String, year: Int, month: Int): String =
    raw.takeIf { PERIOD_ID_REGEX.matches(it) } ?: BudgetEntity.formatPeriodId(year, month)

data class CloudSyncResult(
    val pushedExpenses: Int = 0,
    val pulledExpenses: Int = 0,
    val syncedCategories: Int = 0,
    val syncedBudgets: Int = 0,
    val syncedTemplates: Int = 0,
    val failedItems: Int = 0,
    val firstErrorMessage: String? = null
)

internal fun sanitizeFirestoreId(raw: String): String =
    raw.takeIf { it.isNotEmpty() && it.length <= 128 && VALID_ID_REGEX.matches(it) }
        ?: throw IllegalArgumentException("Invalid document ID format.")

internal fun buildExpenseCreateMap(uid: String, expense: ExpenseEntity): Map<String, Any> {
    require(expense.amountPaise in 1L..100_000_000_000L) { "Amount out of bounds." }
    val createdMs = expense.createdAtEpochMillis.coerceAtLeast(1L)
    val updatedMs = expense.updatedAtEpochMillis.coerceAtLeast(createdMs)
    return buildMap<String, Any?> {
        put("userId", uid)
        put("amountPaise", expense.amountPaise)
        put("currencyCode", expense.currencyCode.ifBlank { "INR" }.take(8))
        put("categoryId", sanitizeFirestoreId(expense.categoryId))
        put("categoryNameSnapshot", expense.categoryNameSnapshot?.trim()?.takeIf { it.isNotEmpty() }?.take(80))
        put("subcategoryId", expense.subcategoryId?.takeIf { VALID_ID_REGEX.matches(it) })
        put("subcategoryNameSnapshot", expense.subcategoryNameSnapshot?.trim()?.takeIf { it.isNotEmpty() }?.take(80))
        put("spentAtEpochMillis", expense.spentAtEpochMillis.coerceAtLeast(1L))
        put("timeZoneId", expense.timeZoneId.ifBlank { "Asia/Kolkata" }.take(64))
        put("createdAtEpochMillis", createdMs)
        put("updatedAtEpochMillis", updatedMs)
        put("paymentMethod", expense.paymentMethod?.trim()?.takeIf { it.isNotEmpty() }?.take(40))
        put("description", expense.description?.trim()?.takeIf { it.isNotEmpty() }?.take(500))
        put("journeyType", expense.journeyType?.trim()?.takeIf { it.isNotEmpty() }?.take(60))
        put(
            "arrivalAtEpochMillis",
            expense.arrivalAtEpochMillis?.takeIf { it >= expense.spentAtEpochMillis }
        )
        put("startingLocation", expense.startingLocation?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
        put("destination", expense.destination?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
        put("createdFromTemplate", expense.createdFromTemplate)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }
}

internal fun buildExpenseUpdateMap(expense: ExpenseEntity): Map<String, Any> {
    require(expense.amountPaise in 1L..100_000_000_000L) { "Amount out of bounds." }
    val createdMs = expense.createdAtEpochMillis.coerceAtLeast(1L)
    val updatedMs = expense.updatedAtEpochMillis.coerceAtLeast(createdMs)
    return mapOf(
        "amountPaise" to expense.amountPaise,
        "currencyCode" to expense.currencyCode.ifBlank { "INR" }.take(8),
        "categoryId" to sanitizeFirestoreId(expense.categoryId),
        "categoryNameSnapshot" to (expense.categoryNameSnapshot?.trim()?.takeIf { it.isNotEmpty() }?.take(80) ?: FieldValue.delete()),
        "subcategoryId" to (expense.subcategoryId?.takeIf { VALID_ID_REGEX.matches(it) } ?: FieldValue.delete()),
        "subcategoryNameSnapshot" to (expense.subcategoryNameSnapshot?.trim()?.takeIf { it.isNotEmpty() }?.take(80) ?: FieldValue.delete()),
        "spentAtEpochMillis" to expense.spentAtEpochMillis.coerceAtLeast(1L),
        "timeZoneId" to expense.timeZoneId.ifBlank { "Asia/Kolkata" }.take(64),
        "updatedAtEpochMillis" to updatedMs,
        "paymentMethod" to (expense.paymentMethod?.trim()?.takeIf { it.isNotEmpty() }?.take(40) ?: FieldValue.delete()),
        "description" to (expense.description?.trim()?.takeIf { it.isNotEmpty() }?.take(500) ?: FieldValue.delete()),
        "journeyType" to (expense.journeyType?.trim()?.takeIf { it.isNotEmpty() }?.take(60) ?: FieldValue.delete()),
        "arrivalAtEpochMillis" to (expense.arrivalAtEpochMillis?.takeIf { it >= expense.spentAtEpochMillis } ?: FieldValue.delete()),
        "startingLocation" to (expense.startingLocation?.trim()?.takeIf { it.isNotEmpty() }?.take(120) ?: FieldValue.delete()),
        "destination" to (expense.destination?.trim()?.takeIf { it.isNotEmpty() }?.take(120) ?: FieldValue.delete()),
        "createdFromTemplate" to expense.createdFromTemplate,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

internal fun buildCategoryCreateMap(uid: String, category: CategoryEntity): Map<String, Any> =
    buildMap<String, Any?> {
        put("userId", uid)
        put("name", category.name.trim().ifEmpty { "Category" }.take(80))
        put("icon", category.icon.trim().ifEmpty { "category" }.take(60))
        put("categoryType", normalizedCategoryType(category.categoryType))
        put("parentCategoryId", category.parentCategoryId?.takeIf { VALID_ID_REGEX.matches(it) })
        put("defaultCategory", category.isDefault)
        put("archived", category.isArchived)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }

internal fun buildCategoryUpdateMap(category: CategoryEntity): Map<String, Any> = mapOf(
    "name" to category.name.trim().ifEmpty { "Category" }.take(80),
    "icon" to category.icon.trim().ifEmpty { "category" }.take(60),
    "categoryType" to normalizedCategoryType(category.categoryType),
    "parentCategoryId" to (category.parentCategoryId?.takeIf { VALID_ID_REGEX.matches(it) } ?: FieldValue.delete()),
    "archived" to category.isArchived,
    "updatedAt" to FieldValue.serverTimestamp()
)

internal fun buildBudgetCreateMap(uid: String, budget: BudgetEntity): Map<String, Any> {
    require(budget.budgetAmountPaise in 1L..100_000_000_000L) { "Budget amount out of bounds." }
    val createdMs = budget.createdAt.coerceAtLeast(1L)
    val updatedMs = budget.updatedAt.coerceAtLeast(createdMs)
    val safeYear = budget.year.coerceIn(2000, 2100)
    val safeMonth = budget.month.coerceIn(1, 12)
    return buildMap<String, Any?> {
        put("userId", uid)
        put("categoryId", budget.categoryId?.takeIf { VALID_ID_REGEX.matches(it) })
        put("year", safeYear)
        put("month", safeMonth)
        put("periodId", normalizedPeriodId(budget.periodId, safeYear, safeMonth))
        put("budgetAmountPaise", budget.budgetAmountPaise)
        put("createdAtEpochMillis", createdMs)
        put("updatedAtEpochMillis", updatedMs)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }
}

internal fun buildBudgetUpdateMap(budget: BudgetEntity): Map<String, Any> {
    require(budget.budgetAmountPaise in 1L..100_000_000_000L) { "Budget amount out of bounds." }
    val createdMs = budget.createdAt.coerceAtLeast(1L)
    val updatedMs = budget.updatedAt.coerceAtLeast(createdMs)
    val safeYear = budget.year.coerceIn(2000, 2100)
    val safeMonth = budget.month.coerceIn(1, 12)
    return mapOf(
        "categoryId" to (budget.categoryId?.takeIf { VALID_ID_REGEX.matches(it) } ?: FieldValue.delete()),
        "year" to safeYear,
        "month" to safeMonth,
        "periodId" to normalizedPeriodId(budget.periodId, safeYear, safeMonth),
        "budgetAmountPaise" to budget.budgetAmountPaise,
        "updatedAtEpochMillis" to updatedMs,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

internal fun buildTemplateCreateMap(uid: String, template: ExpenseTemplateEntity): Map<String, Any> {
    require(template.defaultAmountPaise in 1L..100_000_000_000L) { "Template amount out of bounds." }
    val createdMs = template.createdAt.coerceAtLeast(1L)
    val updatedMs = template.updatedAt.coerceAtLeast(createdMs)
    return buildMap<String, Any?> {
        put("userId", uid)
        put("templateName", template.templateName.trim().ifEmpty { "Template" }.take(80))
        put("categoryId", sanitizeFirestoreId(template.categoryId))
        put("subcategoryId", template.subcategoryId?.takeIf { VALID_ID_REGEX.matches(it) })
        put("defaultAmountPaise", template.defaultAmountPaise)
        put("paymentMethod", template.paymentMethod?.trim()?.takeIf { it.isNotEmpty() }?.take(40))
        put("startingLocation", template.startingLocation?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
        put("destination", template.destination?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
        put("createdAtEpochMillis", createdMs)
        put("updatedAtEpochMillis", updatedMs)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
    }.filterValues { it != null }.mapValues { it.value!! }
}

internal fun buildTemplateUpdateMap(template: ExpenseTemplateEntity): Map<String, Any> {
    require(template.defaultAmountPaise in 1L..100_000_000_000L) { "Template amount out of bounds." }
    val createdMs = template.createdAt.coerceAtLeast(1L)
    val updatedMs = template.updatedAt.coerceAtLeast(createdMs)
    return mapOf(
        "templateName" to template.templateName.trim().ifEmpty { "Template" }.take(80),
        "categoryId" to sanitizeFirestoreId(template.categoryId),
        "subcategoryId" to (template.subcategoryId?.takeIf { VALID_ID_REGEX.matches(it) } ?: FieldValue.delete()),
        "defaultAmountPaise" to template.defaultAmountPaise,
        "paymentMethod" to (template.paymentMethod?.trim()?.takeIf { it.isNotEmpty() }?.take(40) ?: FieldValue.delete()),
        "startingLocation" to (template.startingLocation?.trim()?.takeIf { it.isNotEmpty() }?.take(120) ?: FieldValue.delete()),
        "destination" to (template.destination?.trim()?.takeIf { it.isNotEmpty() }?.take(120) ?: FieldValue.delete()),
        "updatedAtEpochMillis" to updatedMs,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

internal fun validateExpectedUser(currentUid: String?, expectedUid: String?): String {
    if (currentUid.isNullOrBlank()) {
        throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }
    if (expectedUid != null && currentUid != expectedUid) {
        throw CancellationException("Active account changed; aborting stale user operation.")
    }
    return currentUid
}

/**
 * Manages authenticated per-user Firestore cloud backup & sync under /users/{uid}/...
 * Uses the provisioned named database ID (never parameterless Firebase.firestore).
 * When [expectedUserId] is provided, any account switch cancels stale in-flight operations.
 */
class FirestoreCloudRepository(
    private val db: FirebaseFirestore,
    private val expectedUserId: String? = null
) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        expectedUserId = null
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        validateExpectedUser(auth.currentUser?.uid, expectedUserId)

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    /**
     * Writes directly without an extra ref.get() pre-read.
     * - For updates: attempts update first and falls back to set(createMap) if NOT_FOUND.
     * - For creates: writes set(createMap) directly.
     */
    private suspend fun writeDocument(
        ref: DocumentReference,
        isUpdate: Boolean,
        createMap: Map<String, Any>,
        updateMap: Map<String, Any>
    ) {
        if (isUpdate) {
            try {
                ref.update(updateMap).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    ref.set(createMap).await()
                } else {
                    throw e
                }
            }
        } else {
            ref.set(createMap).await()
        }
    }

    // ---- Realtime observation (with two-tier CancellationException unwrapping) ----

    fun observeExpenses(): Flow<List<ExpenseEntity>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/expenses"
        emitAll(
            userDoc(uid).collection("expenses")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ExpenseCloudDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { it.toEntity() }
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val ex = firestoreError ?: (error as? Exception)
                    if (ex != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(ex, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    // ---- Expenses ----

    suspend fun upsertExpense(expense: ExpenseEntity, isUpdate: Boolean = false): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses/${expense.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeFirestoreId(expense.id)
            val ref = userDoc(uid).collection("expenses").document(id)
            docPath = ref.path
            writeDocument(
                ref = ref,
                isUpdate = isUpdate,
                createMap = buildExpenseCreateMap(uid, expense),
                updateMap = buildExpenseUpdateMap(expense)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isUpdate) OperationType.UPDATE else OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(expenseId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses/$expenseId"
        return try {
            val uid = requireUserId()
            val id = sanitizeFirestoreId(expenseId)
            val ref = userDoc(uid).collection("expenses").document(id)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // ---- Categories ----

    suspend fun upsertCategory(category: CategoryEntity, isUpdate: Boolean = false): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/categories/${category.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeFirestoreId(category.id)
            val ref = userDoc(uid).collection("categories").document(id)
            docPath = ref.path
            writeDocument(
                ref = ref,
                isUpdate = isUpdate,
                createMap = buildCategoryCreateMap(uid, category),
                updateMap = buildCategoryUpdateMap(category)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isUpdate) OperationType.UPDATE else OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCategory(categoryId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/categories/$categoryId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("categories").document(sanitizeFirestoreId(categoryId))
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // ---- Budgets ----

    suspend fun upsertBudget(budget: BudgetEntity, isUpdate: Boolean = false): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/budgets/${budget.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeFirestoreId(budget.id)
            val ref = userDoc(uid).collection("budgets").document(id)
            docPath = ref.path
            writeDocument(
                ref = ref,
                isUpdate = isUpdate,
                createMap = buildBudgetCreateMap(uid, budget),
                updateMap = buildBudgetUpdateMap(budget)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isUpdate) OperationType.UPDATE else OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBudget(budgetId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/budgets/$budgetId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("budgets").document(sanitizeFirestoreId(budgetId))
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    // ---- Templates ----

    suspend fun upsertTemplate(template: ExpenseTemplateEntity, isUpdate: Boolean = false): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/templates/${template.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeFirestoreId(template.id)
            val ref = userDoc(uid).collection("templates").document(id)
            docPath = ref.path
            writeDocument(
                ref = ref,
                isUpdate = isUpdate,
                createMap = buildTemplateCreateMap(uid, template),
                updateMap = buildTemplateUpdateMap(template)
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isUpdate) OperationType.UPDATE else OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTemplate(templateId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/templates/$templateId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("templates").document(sanitizeFirestoreId(templateId))
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    /**
     * Syncs a locally restored starter template without failing on immutable createdAt
     * or overwriting a customized remote template with the same deterministic ID.
     */
    suspend fun syncRestoredStarterTemplate(
        template: ExpenseTemplateEntity,
        ledgerRepository: LedgerRepository
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/templates/${template.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeFirestoreId(template.id)
            val ref = userDoc(uid).collection("templates").document(id)
            docPath = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                val remote = snap.toObject(
                    TemplateCloudDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )?.toEntity()
                if (remote != null) {
                    ledgerRepository.saveTemplate(remote)
                }
            } else {
                ref.set(buildTemplateCreateMap(uid, template)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    // ---- Fault-tolerant bidirectional sync between local Room and Firestore ----

    suspend fun syncWithRoom(ledgerRepository: LedgerRepository): Result<CloudSyncResult> {
        var currentPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            ledgerRepository.ensureDefaultCategoriesSeeded()

            var syncedCats = 0
            var pulled = 0
            var pushed = 0
            var syncedBudgets = 0
            var syncedTemplates = 0
            var failedItems = 0
            var firstError: String? = null

            fun recordFailure(err: Throwable) {
                failedItems++
                if (firstError == null) {
                    firstError = err.localizedMessage ?: err.message ?: err::class.simpleName ?: "Sync failed"
                }
            }

            // 1. Categories first (so Room FK constraints are satisfied on expense pull)
            currentPath = "users/$uid/categories"
            try {
                requireUserId()
                val remoteCategories = userDoc(uid).collection("categories").get().await()
                    .toObjects(CategoryCloudDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .map { it.toEntity() }
                requireUserId()
                val remoteCatById = remoteCategories.associateBy { it.id }
                val localCategories = ledgerRepository.allCategories.first()
                val localCatById = localCategories.associateBy { it.id }

                remoteCategories.forEach { remoteCat ->
                    requireUserId()
                    val local = localCatById[remoteCat.id]
                    val differs = local != null && (
                        remoteCat.name != local.name ||
                            remoteCat.icon != local.icon ||
                            remoteCat.isArchived != local.isArchived
                        )
                    val remoteIsNewer = local == null || (differs && remoteCat.updatedAt > local.updatedAt)
                    if (remoteIsNewer) {
                        try {
                            ledgerRepository.upsertCategoryFromCloud(remoteCat)
                            syncedCats++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            recordFailure(e)
                        }
                    }
                }
                localCategories.filter { !it.isDefault }.forEach { localCat ->
                    val remote = remoteCatById[localCat.id]
                    val differs = remote != null && (
                        remote.name != localCat.name ||
                            remote.icon != localCat.icon ||
                            remote.isArchived != localCat.isArchived
                        )
                    val shouldPush = remote == null || (differs && localCat.updatedAt > remote.updatedAt)
                    if (shouldPush) {
                        upsertCategory(localCat, isUpdate = remote != null)
                            .onSuccess { syncedCats++ }
                            .onFailure { recordFailure(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, currentPath)
                recordFailure(e)
            }

            // 2. Expenses (latest updatedAtEpochMillis wins)
            currentPath = "users/$uid/expenses"
            try {
                requireUserId()
                val remoteExpenses = userDoc(uid).collection("expenses").get().await()
                    .toObjects(ExpenseCloudDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .map { it.toEntity() }
                requireUserId()
                val localExpenses = ledgerRepository.allExpenses.first()
                val localById = localExpenses.associateBy { it.id }
                val remoteById = remoteExpenses.associateBy { it.id }

                remoteExpenses.forEach { remote ->
                    requireUserId()
                    val local = localById[remote.id]
                    if (local == null || remote.updatedAtEpochMillis > local.updatedAtEpochMillis) {
                        try {
                            ledgerRepository.saveExpense(remote)
                            pulled++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            recordFailure(e)
                        }
                    }
                }
                localExpenses.forEach { local ->
                    val remote = remoteById[local.id]
                    if (remote == null || local.updatedAtEpochMillis > remote.updatedAtEpochMillis) {
                        upsertExpense(local, isUpdate = remote != null)
                            .onSuccess { pushed++ }
                            .onFailure { recordFailure(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, currentPath)
                recordFailure(e)
            }

            // 3. Budgets (reconcile by both document ID and logical (year, month, categoryId) slot)
            currentPath = "users/$uid/budgets"
            try {
                requireUserId()
                val remoteBudgets = userDoc(uid).collection("budgets").get().await()
                    .toObjects(BudgetCloudDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .map { it.toEntity() }
                requireUserId()
                val localBudgets = ledgerRepository.allBudgets.first()
                val localBudById = localBudgets.associateBy { it.id }
                val remoteBudById = remoteBudgets.associateBy { it.id }
                val localNewestBySlot = localBudgets
                    .groupBy { Triple(it.year, it.month, it.categoryId) }
                    .mapValues { (_, list) -> list.maxWith(compareBy<BudgetEntity> { it.updatedAt }.thenBy { it.id }) }
                val remoteNewestBySlot = remoteBudgets
                    .groupBy { Triple(it.year, it.month, it.categoryId) }
                    .mapValues { (_, list) -> list.maxWith(compareBy<BudgetEntity> { it.updatedAt }.thenBy { it.id }) }

                remoteBudgets.forEach { remote ->
                    requireUserId()
                    val slot = Triple(remote.year, remote.month, remote.categoryId)
                    val remoteSlotWinner = remoteNewestBySlot[slot]
                    if (remoteSlotWinner != null && remoteSlotWinner.id != remote.id) return@forEach
                    val localMatch = localBudById[remote.id] ?: localNewestBySlot[slot]
                    if (localMatch == null || remote.updatedAt > localMatch.updatedAt) {
                        try {
                            if (localMatch != null && localMatch.id != remote.id) {
                                ledgerRepository.deleteBudget(localMatch.id)
                            }
                            ledgerRepository.upsertBudgetFromCloud(remote)
                            syncedBudgets++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            recordFailure(e)
                        }
                    }
                }
                localBudgets.forEach { local ->
                    val slot = Triple(local.year, local.month, local.categoryId)
                    val localSlotWinner = localNewestBySlot[slot]
                    if (localSlotWinner != null && localSlotWinner.id != local.id) return@forEach
                    val remoteMatch = remoteBudById[local.id] ?: remoteNewestBySlot[slot]
                    if (remoteMatch == null || local.updatedAt > remoteMatch.updatedAt) {
                        val budgetToPush = if (remoteMatch != null && remoteMatch.id != local.id) {
                            local.copy(id = remoteMatch.id, createdAt = remoteMatch.createdAt)
                        } else {
                            local
                        }
                        upsertBudget(budgetToPush, isUpdate = remoteMatch != null)
                            .onSuccess { syncedBudgets++ }
                            .onFailure { recordFailure(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, currentPath)
                recordFailure(e)
            }

            // 4. Templates
            currentPath = "users/$uid/templates"
            try {
                requireUserId()
                val remoteTemplates = userDoc(uid).collection("templates").get().await()
                    .toObjects(TemplateCloudDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .map { it.toEntity() }
                requireUserId()
                val localTemplates = ledgerRepository.allTemplates.first()
                val localTplById = localTemplates.associateBy { it.id }
                val remoteTplById = remoteTemplates.associateBy { it.id }

                remoteTemplates.forEach { remote ->
                    requireUserId()
                    val local = localTplById[remote.id]
                    if (local == null || remote.updatedAt > local.updatedAt) {
                        try {
                            ledgerRepository.saveTemplate(remote)
                            syncedTemplates++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            recordFailure(e)
                        }
                    }
                }
                localTemplates.forEach { local ->
                    val remote = remoteTplById[local.id]
                    if (remote == null || local.updatedAt > remote.updatedAt) {
                        upsertTemplate(local, isUpdate = remote != null)
                            .onSuccess { syncedTemplates++ }
                            .onFailure { recordFailure(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.LIST, currentPath)
                recordFailure(e)
            }

            Result.success(
                CloudSyncResult(
                    pushedExpenses = pushed,
                    pulledExpenses = pulled,
                    syncedCategories = syncedCats,
                    syncedBudgets = syncedBudgets,
                    syncedTemplates = syncedTemplates,
                    failedItems = failedItems,
                    firstErrorMessage = firstError
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    fun currentUserId(): String? = auth.currentUser?.uid

    /**
     * Performs a real create -> read-back -> delete probe under the authenticated user's
     * expenses subcollection to verify auth, rules, App Check, and named DB connectivity.
     */
    suspend fun runSelfTestProbe(): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses/selftest"
        return try {
            val uid = requireUserId()
            val now = System.currentTimeMillis()
            val probeId = "selftest_$now"
            val ref = userDoc(uid).collection("expenses").document(probeId)
            docPath = ref.path
            val probeExpense = ExpenseEntity(
                id = probeId,
                amountPaise = 100L,
                categoryId = "cat_other",
                spentAtEpochMillis = now,
                timeZoneId = "Asia/Kolkata",
                createdAtEpochMillis = now,
                updatedAtEpochMillis = now,
                paymentMethod = "Cash",
                description = "Diagnostic probe",
                currencyCode = "INR",
                categoryNameSnapshot = "Other",
                createdFromTemplate = false
            )
            ref.set(buildExpenseCreateMap(uid, probeExpense)).await()
            val updatedProbe = probeExpense.copy(
                amountPaise = 200L,
                updatedAtEpochMillis = now + 1L,
                description = "Diagnostic probe updated"
            )
            ref.update(buildExpenseUpdateMap(updatedProbe)).await()
            val snap = ref.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalStateException("Write succeeded but read-back returned missing document."))
            }
            val readAmount = snap.getLong("amountPaise")
            ref.delete().await()
            if (readAmount != 200L) {
                return Result.failure(IllegalStateException("Read-back amount mismatch: expected 200, got $readAmount."))
            }
            Result.success("Firestore OK (create + update + read-back + delete verified)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }
}
