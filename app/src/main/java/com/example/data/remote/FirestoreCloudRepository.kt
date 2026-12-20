package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.repository.LedgerRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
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

data class CloudSyncResult(
    val pushedExpenses: Int = 0,
    val pulledExpenses: Int = 0,
    val syncedCategories: Int = 0,
    val syncedBudgets: Int = 0,
    val syncedTemplates: Int = 0
)

/**
 * Manages authenticated per-user Firestore cloud backup & sync under /users/{uid}/...
 * Uses the provisioned named database ID (never parameterless Firebase.firestore).
 */
class FirestoreCloudRepository(private val db: FirebaseFirestore) {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun sanitizeId(raw: String): String = raw.takeIf { it.isNotEmpty() && it.length <= 128 && VALID_ID_REGEX.matches(it) }
        ?: throw IllegalArgumentException("Invalid document ID format.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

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

    suspend fun upsertExpense(expense: ExpenseEntity): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses/${expense.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeId(expense.id)
            require(expense.amountPaise in 1L..100_000_000_000L) { "Amount out of bounds." }
            val ref = userDoc(uid).collection("expenses").document(id)
            docPath = ref.path
            val existingSnap = ref.get().await()

            val payload = buildMap<String, Any?> {
                put("userId", uid)
                put("amountPaise", expense.amountPaise)
                put("categoryId", sanitizeId(expense.categoryId))
                put("subcategoryId", expense.subcategoryId?.takeIf { VALID_ID_REGEX.matches(it) })
                put("spentAtEpochMillis", expense.spentAtEpochMillis.coerceAtLeast(1L))
                put("timeZoneId", expense.timeZoneId.ifBlank { "Asia/Kolkata" }.take(64))
                put("updatedAtEpochMillis", expense.updatedAtEpochMillis.coerceAtLeast(expense.createdAtEpochMillis))
                put("paymentMethod", expense.paymentMethod?.trim()?.takeIf { it.isNotEmpty() }?.take(40))
                put("description", expense.description?.trim()?.takeIf { it.isNotEmpty() }?.take(500))
                put("journeyType", expense.journeyType?.trim()?.takeIf { it.isNotEmpty() }?.take(60))
                put(
                    "arrivalAtEpochMillis",
                    expense.arrivalAtEpochMillis?.takeIf { it >= expense.spentAtEpochMillis }
                )
                put("startingLocation", expense.startingLocation?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
                put("destination", expense.destination?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
                put("updatedAt", FieldValue.serverTimestamp())
            }.filterValues { it != null }

            if (existingSnap.exists()) {
                val updateMap = payload.filterKeys { it != "userId" }
                ref.update(updateMap).await()
            } else {
                val createMap = payload + mapOf(
                    "createdAtEpochMillis" to expense.createdAtEpochMillis.coerceAtLeast(1L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                ref.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteExpense(expenseId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/expenses/$expenseId"
        return try {
            val uid = requireUserId()
            val id = sanitizeId(expenseId)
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

    suspend fun upsertCategory(category: CategoryEntity): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/categories/${category.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeId(category.id)
            val ref = userDoc(uid).collection("categories").document(id)
            docPath = ref.path
            val existingSnap = ref.get().await()

            val payload = buildMap<String, Any?> {
                put("userId", uid)
                put("name", category.name.trim().ifEmpty { "Category" }.take(80))
                put("icon", category.icon.trim().ifEmpty { "category" }.take(60))
                put("categoryType", category.categoryType)
                put("parentCategoryId", category.parentCategoryId?.takeIf { VALID_ID_REGEX.matches(it) })
                put("archived", category.isArchived)
                put("updatedAt", FieldValue.serverTimestamp())
            }.filterValues { it != null }

            if (existingSnap.exists()) {
                val updateMap = payload.filterKeys { it != "userId" }
                ref.update(updateMap).await()
            } else {
                val createMap = payload + mapOf(
                    "defaultCategory" to category.isDefault,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                ref.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteCategory(categoryId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/categories/$categoryId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("categories").document(sanitizeId(categoryId))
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

    suspend fun upsertBudget(budget: BudgetEntity): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/budgets/${budget.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeId(budget.id)
            require(budget.budgetAmountPaise in 1L..100_000_000_000L) { "Budget amount out of bounds." }
            val ref = userDoc(uid).collection("budgets").document(id)
            docPath = ref.path
            val existingSnap = ref.get().await()

            val payload = buildMap<String, Any?> {
                put("userId", uid)
                put("categoryId", budget.categoryId?.takeIf { VALID_ID_REGEX.matches(it) })
                put("year", budget.year.coerceIn(2000, 2100))
                put("month", budget.month.coerceIn(1, 12))
                put("budgetAmountPaise", budget.budgetAmountPaise)
                put("updatedAtEpochMillis", budget.updatedAt.coerceAtLeast(budget.createdAt))
                put("updatedAt", FieldValue.serverTimestamp())
            }.filterValues { it != null }

            if (existingSnap.exists()) {
                val updateMap = payload.filterKeys { it != "userId" }
                ref.update(updateMap).await()
            } else {
                val createMap = payload + mapOf(
                    "createdAtEpochMillis" to budget.createdAt.coerceAtLeast(1L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                ref.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteBudget(budgetId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/budgets/$budgetId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("budgets").document(sanitizeId(budgetId))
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

    suspend fun upsertTemplate(template: ExpenseTemplateEntity): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/templates/${template.id}"
        return try {
            val uid = requireUserId()
            val id = sanitizeId(template.id)
            require(template.defaultAmountPaise in 1L..100_000_000_000L) { "Template amount out of bounds." }
            val ref = userDoc(uid).collection("templates").document(id)
            docPath = ref.path
            val existingSnap = ref.get().await()

            val payload = buildMap<String, Any?> {
                put("userId", uid)
                put("templateName", template.templateName.trim().ifEmpty { "Template" }.take(80))
                put("categoryId", sanitizeId(template.categoryId))
                put("subcategoryId", template.subcategoryId?.takeIf { VALID_ID_REGEX.matches(it) })
                put("defaultAmountPaise", template.defaultAmountPaise)
                put("paymentMethod", template.paymentMethod?.trim()?.takeIf { it.isNotEmpty() }?.take(40))
                put("startingLocation", template.startingLocation?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
                put("destination", template.destination?.trim()?.takeIf { it.isNotEmpty() }?.take(120))
                put("updatedAt", FieldValue.serverTimestamp())
            }.filterValues { it != null }

            if (existingSnap.exists()) {
                val updateMap = payload.filterKeys { it != "userId" }
                ref.update(updateMap).await()
            } else {
                val createMap = payload + mapOf(
                    "createdAtEpochMillis" to template.createdAt.coerceAtLeast(1L),
                    "createdAt" to FieldValue.serverTimestamp()
                )
                ref.set(createMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTemplate(templateId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/templates/$templateId"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid).collection("templates").document(sanitizeId(templateId))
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

    // ---- Full bidirectional sync between local Room and Firestore ----

    suspend fun syncWithRoom(ledgerRepository: LedgerRepository): Result<CloudSyncResult> {
        var currentPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            ledgerRepository.ensureDefaultCategoriesSeeded()

            // 1. Categories first (so Room FK constraints are always satisfied on expense pull)
            currentPath = "users/$uid/categories"
            val remoteCategories = userDoc(uid).collection("categories").get().await()
                .toObjects(CategoryCloudDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .map { it.toEntity() }
            val localCategories = ledgerRepository.allCategories.first()
            val localCatIds = localCategories.map { it.id }.toSet()
            var syncedCats = 0
            remoteCategories.forEach { remoteCat ->
                if (remoteCat.id !in localCatIds) {
                    ledgerRepository.upsertCategoryFromCloud(remoteCat)
                    syncedCats++
                }
            }
            localCategories.filter { !it.isDefault }.forEach { localCat ->
                upsertCategory(localCat).getOrThrow()
                syncedCats++
            }

            // 2. Expenses (latest updatedAtEpochMillis wins)
            currentPath = "users/$uid/expenses"
            val remoteExpenses = userDoc(uid).collection("expenses").get().await()
                .toObjects(ExpenseCloudDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .map { it.toEntity() }
            val localExpenses = ledgerRepository.allExpenses.first()
            val localById = localExpenses.associateBy { it.id }
            val remoteById = remoteExpenses.associateBy { it.id }

            var pulled = 0
            var pushed = 0
            remoteExpenses.forEach { remote ->
                val local = localById[remote.id]
                if (local == null || remote.updatedAtEpochMillis > local.updatedAtEpochMillis) {
                    ledgerRepository.saveExpense(remote)
                    pulled++
                }
            }
            localExpenses.forEach { local ->
                val remote = remoteById[local.id]
                if (remote == null || local.updatedAtEpochMillis > remote.updatedAtEpochMillis) {
                    upsertExpense(local).getOrThrow()
                    pushed++
                }
            }

            // 3. Budgets
            currentPath = "users/$uid/budgets"
            val remoteBudgets = userDoc(uid).collection("budgets").get().await()
                .toObjects(BudgetCloudDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .map { it.toEntity() }
            val localBudgets = ledgerRepository.allBudgets.first()
            val localBudById = localBudgets.associateBy { it.id }
            val remoteBudById = remoteBudgets.associateBy { it.id }
            var syncedBudgets = 0
            remoteBudgets.forEach { remote ->
                val local = localBudById[remote.id]
                if (local == null || remote.updatedAt > local.updatedAt) {
                    ledgerRepository.upsertBudgetFromCloud(remote)
                    syncedBudgets++
                }
            }
            localBudgets.forEach { local ->
                val remote = remoteBudById[local.id]
                if (remote == null || local.updatedAt > remote.updatedAt) {
                    upsertBudget(local).getOrThrow()
                    syncedBudgets++
                }
            }

            // 4. Templates
            currentPath = "users/$uid/templates"
            val remoteTemplates = userDoc(uid).collection("templates").get().await()
                .toObjects(TemplateCloudDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .map { it.toEntity() }
            val localTemplates = ledgerRepository.allTemplates.first()
            val localTplIds = localTemplates.map { it.id }.toSet()
            val remoteTplIds = remoteTemplates.map { it.id }.toSet()
            var syncedTemplates = 0
            remoteTemplates.forEach { remote ->
                if (remote.id !in localTplIds) {
                    ledgerRepository.saveTemplate(remote)
                    syncedTemplates++
                }
            }
            localTemplates.forEach { local ->
                if (local.id !in remoteTplIds) {
                    upsertTemplate(local).getOrThrow()
                    syncedTemplates++
                }
            }

            Result.success(CloudSyncResult(pushed, pulled, syncedCats, syncedBudgets, syncedTemplates))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }
}
