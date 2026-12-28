package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.PocketLedgerDatabase
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.domain.DateTimeUtils
import com.example.domain.MoneyUtils
import org.json.JSONArray
import org.json.JSONObject
import java.util.TimeZone

enum class RestoreMode {
    MERGE,
    REPLACE
}

data class BackupPayload(
    val schemaVersion: Int,
    val exportedAtEpochMillis: Long,
    val categories: List<CategoryEntity>,
    val expenses: List<ExpenseEntity>,
    val budgets: List<BudgetEntity>,
    val templates: List<ExpenseTemplateEntity>
)

data class RestorePreview(
    val schemaVersion: Int,
    val exportedAtEpochMillis: Long,
    val totalCategories: Int,
    val totalExpenses: Int,
    val duplicateExpenseCount: Int,
    val totalBudgets: Int,
    val totalTemplates: Int,
    val payload: BackupPayload
)

data class RestoreResult(
    val mode: RestoreMode,
    val categoriesInserted: Int,
    val expensesInserted: Int,
    val expensesSkippedDuplicates: Int,
    val budgetsInserted: Int,
    val templatesInserted: Int
)

/**
 * Pure CSV & versioned JSON backup/restore engine using org.json (no extra deps, API 24+ safe).
 * Includes full validation, duplicate ID detection, and atomic Room transactions.
 */
class BackupRepository(private val database: PocketLedgerDatabase) {

    companion object {
        const val CURRENT_SCHEMA_VERSION = 2
        private val PERIOD_ID_REGEX = Regex("^[0-9]{4}-[0-9]{2}$")
        private val CSV_FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')
        private val CSV_HEADER = listOf(
            "id", "date", "time", "timezone", "currency", "amount_inr", "amount_paise",
            "category", "subcategory", "payment_method", "description",
            "journey_type", "starting_location", "destination", "arrival_time",
            "created_from_template"
        ).joinToString(",")
    }

    suspend fun exportCsv(): String {
        val categories = database.categoryDao().getAll().associateBy { it.id }
        val expenses = database.expenseDao().getAll()
        val sb = StringBuilder()
        sb.appendLine(CSV_HEADER)
        for (e in expenses) {
            val tz = TimeZone.getTimeZone(e.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
            val dateStr = DateTimeUtils.formatDate(e.spentAtEpochMillis, tz)
            val timeStr = DateTimeUtils.formatTime(e.spentAtEpochMillis, tz)
            val arrivalStr = e.arrivalAtEpochMillis?.let { DateTimeUtils.formatTime(it, tz) }.orEmpty()
            val row = listOf(
                e.id,
                dateStr,
                timeStr,
                e.timeZoneId,
                e.currencyCode.ifBlank { "INR" },
                MoneyUtils.paiseToPlainInput(e.amountPaise),
                e.amountPaise.toString(),
                sanitizeCsvText(categories[e.categoryId]?.name ?: e.categoryNameSnapshot ?: e.categoryId),
                sanitizeCsvText(e.subcategoryId?.let { categories[it]?.name } ?: e.subcategoryNameSnapshot.orEmpty()),
                sanitizeCsvText(e.paymentMethod.orEmpty()),
                sanitizeCsvText(e.description.orEmpty()),
                sanitizeCsvText(e.journeyType.orEmpty()),
                sanitizeCsvText(e.startingLocation.orEmpty()),
                sanitizeCsvText(e.destination.orEmpty()),
                arrivalStr,
                e.createdFromTemplate.toString()
            ).joinToString(",") { escapeCsv(it) }
            sb.appendLine(row)
        }
        return sb.toString()
    }

    suspend fun exportJsonBackup(): String {
        val categories = database.categoryDao().getAll()
        val expenses = database.expenseDao().getAll()
        val budgets = database.budgetDao().getAll()
        val templates = database.templateDao().getAll()
        return encodeBackupJson(
            BackupPayload(
                schemaVersion = CURRENT_SCHEMA_VERSION,
                exportedAtEpochMillis = System.currentTimeMillis(),
                categories = categories,
                expenses = expenses,
                budgets = budgets,
                templates = templates
            )
        )
    }

    fun encodeBackupJson(payload: BackupPayload): String {
        val root = JSONObject()
        root.put("app", "Pocket Ledger")
        root.put("schemaVersion", payload.schemaVersion)
        root.put("exportedAtEpochMillis", payload.exportedAtEpochMillis)

        root.put("categories", JSONArray().apply {
            payload.categories.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("name", c.name)
                    put("icon", c.icon)
                    put("categoryType", c.categoryType)
                    putNullable("parentCategoryId", c.parentCategoryId)
                    put("isDefault", c.isDefault)
                    put("isArchived", c.isArchived)
                    put("updatedAt", c.updatedAt)
                })
            }
        })

        root.put("expenses", JSONArray().apply {
            payload.expenses.forEach { e ->
                put(JSONObject().apply {
                    put("id", e.id)
                    put("amountPaise", e.amountPaise)
                    put("currencyCode", e.currencyCode.ifBlank { "INR" })
                    put("categoryId", e.categoryId)
                    putNullable("categoryNameSnapshot", e.categoryNameSnapshot)
                    putNullable("subcategoryId", e.subcategoryId)
                    putNullable("subcategoryNameSnapshot", e.subcategoryNameSnapshot)
                    put("spentAtEpochMillis", e.spentAtEpochMillis)
                    put("timeZoneId", e.timeZoneId)
                    put("createdAtEpochMillis", e.createdAtEpochMillis)
                    put("updatedAtEpochMillis", e.updatedAtEpochMillis)
                    putNullable("paymentMethod", e.paymentMethod)
                    putNullable("description", e.description)
                    putNullable("journeyType", e.journeyType)
                    putNullableLong("arrivalAtEpochMillis", e.arrivalAtEpochMillis)
                    putNullable("startingLocation", e.startingLocation)
                    putNullable("destination", e.destination)
                    put("createdFromTemplate", e.createdFromTemplate)
                })
            }
        })

        root.put("budgets", JSONArray().apply {
            payload.budgets.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    putNullable("categoryId", b.categoryId)
                    put("year", b.year)
                    put("month", b.month)
                    put("periodId", b.periodId.ifBlank { BudgetEntity.formatPeriodId(b.year, b.month) })
                    put("budgetAmountPaise", b.budgetAmountPaise)
                    put("createdAt", b.createdAt)
                    put("updatedAt", b.updatedAt)
                })
            }
        })

        root.put("templates", JSONArray().apply {
            payload.templates.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("templateName", t.templateName)
                    put("categoryId", t.categoryId)
                    putNullable("subcategoryId", t.subcategoryId)
                    put("defaultAmountPaise", t.defaultAmountPaise)
                    putNullable("paymentMethod", t.paymentMethod)
                    putNullable("startingLocation", t.startingLocation)
                    putNullable("destination", t.destination)
                    put("createdAt", t.createdAt)
                    put("updatedAt", t.updatedAt.coerceAtLeast(t.createdAt))
                })
            }
        })

        return root.toString(2)
    }

    fun parseAndValidateBackupJson(rawJson: String): Result<BackupPayload> {
        return try {
            val root = JSONObject(rawJson)
            if (!root.has("schemaVersion")) {
                return Result.failure(IllegalArgumentException("Missing schemaVersion in backup file."))
            }
            val schemaVersion = root.getInt("schemaVersion")
            if (schemaVersion < 1 || schemaVersion > CURRENT_SCHEMA_VERSION) {
                return Result.failure(IllegalArgumentException("Unsupported backup schema version: $schemaVersion."))
            }
            val exportedAt = root.optLong("exportedAtEpochMillis", 0L)

            val categoriesJson = root.optJSONArray("categories") ?: JSONArray()
            val categories = (0 until categoriesJson.length()).map { idx ->
                val obj = categoriesJson.getJSONObject(idx)
                val id = obj.getString("id").trim()
                val name = obj.getString("name").trim()
                require(id.isNotEmpty() && name.isNotEmpty() && name.length <= 80) { "Invalid category entry at index $idx." }
                CategoryEntity(
                    id = id,
                    name = name,
                    icon = obj.optString("icon", "category"),
                    categoryType = obj.optString("categoryType", "SUBCATEGORY"),
                    parentCategoryId = obj.optNullableString("parentCategoryId"),
                    isDefault = obj.optBoolean("isDefault", false),
                    isArchived = obj.optBoolean("isArchived", false),
                    updatedAt = obj.optLong("updatedAt", 0L).coerceAtLeast(0L)
                )
            }

            val knownCategoryIds = (categories.map { it.id } + DefaultCategories.all.map { it.id }).toSet()

            val expensesJson = root.optJSONArray("expenses") ?: JSONArray()
            val expenses = (0 until expensesJson.length()).map { idx ->
                val obj = expensesJson.getJSONObject(idx)
                val id = obj.getString("id").trim()
                val amountPaise = obj.getLong("amountPaise")
                val categoryId = obj.getString("categoryId").trim()
                val subcategoryId = obj.optNullableString("subcategoryId")
                val spentAt = obj.getLong("spentAtEpochMillis")
                val arrivalAt = obj.optNullableLong("arrivalAtEpochMillis")
                require(id.isNotEmpty()) { "Expense missing ID at index $idx." }
                require(amountPaise in 1L..MoneyUtils.MAX_AMOUNT_PAISE) { "Expense $id has invalid amount." }
                require(DateTimeUtils.isValidTimestamp(spentAt)) { "Expense $id has an invalid date." }
                require(arrivalAt == null || arrivalAt >= spentAt) { "Expense $id has arrival before departure." }
                require(categoryId in knownCategoryIds) { "Expense $id references unknown category $categoryId." }
                if (subcategoryId != null) {
                    require(subcategoryId in knownCategoryIds) { "Expense $id references unknown subcategory $subcategoryId." }
                }
                val createdAt = obj.optLong("createdAtEpochMillis", spentAt).let { if (it > 0L) it else spentAt }
                val updatedAt = obj.optLong("updatedAtEpochMillis", createdAt).coerceAtLeast(createdAt)
                ExpenseEntity(
                    id = id,
                    amountPaise = amountPaise,
                    categoryId = categoryId,
                    subcategoryId = subcategoryId,
                    spentAtEpochMillis = spentAt,
                    timeZoneId = obj.optString("timeZoneId", DateTimeUtils.currentTimeZoneId()),
                    createdAtEpochMillis = createdAt,
                    updatedAtEpochMillis = updatedAt,
                    paymentMethod = obj.optNullableString("paymentMethod"),
                    description = obj.optNullableString("description"),
                    journeyType = obj.optNullableString("journeyType"),
                    arrivalAtEpochMillis = arrivalAt,
                    startingLocation = obj.optNullableString("startingLocation"),
                    destination = obj.optNullableString("destination"),
                    currencyCode = obj.optString("currencyCode", "INR").ifBlank { "INR" },
                    categoryNameSnapshot = obj.optNullableString("categoryNameSnapshot"),
                    subcategoryNameSnapshot = obj.optNullableString("subcategoryNameSnapshot"),
                    createdFromTemplate = obj.optBoolean("createdFromTemplate", false)
                )
            }

            val budgetsJson = root.optJSONArray("budgets") ?: JSONArray()
            val budgets = (0 until budgetsJson.length()).map { idx ->
                val obj = budgetsJson.getJSONObject(idx)
                val id = obj.getString("id").trim()
                val amountPaise = obj.getLong("budgetAmountPaise")
                val month = obj.getInt("month")
                val year = obj.getInt("year")
                val budgetCategoryId = obj.optNullableString("categoryId")
                require(id.isNotEmpty() && amountPaise in 1L..MoneyUtils.MAX_AMOUNT_PAISE && month in 1..12 && year in 2000..2100) {
                    "Invalid budget entry at index $idx."
                }
                if (budgetCategoryId != null) {
                    require(budgetCategoryId in knownCategoryIds) { "Budget $id references unknown category $budgetCategoryId." }
                }
                val rawPeriodId = obj.optNullableString("periodId")
                val periodId = rawPeriodId?.takeIf { PERIOD_ID_REGEX.matches(it) }
                    ?: BudgetEntity.formatPeriodId(year, month)
                val now = System.currentTimeMillis()
                val createdAt = obj.optLong("createdAt", now).let { if (it > 0L) it else now }
                val updatedAt = obj.optLong("updatedAt", createdAt).coerceAtLeast(createdAt)
                BudgetEntity(
                    id = id,
                    categoryId = budgetCategoryId,
                    year = year,
                    month = month,
                    budgetAmountPaise = amountPaise,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    periodId = periodId
                )
            }

            val templatesJson = root.optJSONArray("templates") ?: JSONArray()
            val templates = (0 until templatesJson.length()).map { idx ->
                val obj = templatesJson.getJSONObject(idx)
                val id = obj.getString("id").trim()
                val name = obj.getString("templateName").trim()
                val amountPaise = obj.getLong("defaultAmountPaise")
                val categoryId = obj.getString("categoryId").trim()
                val subcategoryId = obj.optNullableString("subcategoryId")
                require(id.isNotEmpty() && name.isNotEmpty() && name.length <= 80 && amountPaise in 1L..MoneyUtils.MAX_AMOUNT_PAISE && categoryId in knownCategoryIds) {
                    "Invalid template entry at index $idx."
                }
                if (subcategoryId != null) {
                    require(subcategoryId in knownCategoryIds) { "Template $id references unknown subcategory $subcategoryId." }
                }
                val now = System.currentTimeMillis()
                val created = obj.optLong("createdAt", now).let { if (it > 0L) it else now }
                val updated = obj.optLong("updatedAt", created).coerceAtLeast(created)
                ExpenseTemplateEntity(
                    id = id,
                    templateName = name,
                    categoryId = categoryId,
                    subcategoryId = subcategoryId,
                    defaultAmountPaise = amountPaise,
                    paymentMethod = obj.optNullableString("paymentMethod"),
                    startingLocation = obj.optNullableString("startingLocation"),
                    destination = obj.optNullableString("destination"),
                    createdAt = created,
                    updatedAt = updated
                )
            }

            Result.success(
                BackupPayload(
                    schemaVersion = schemaVersion,
                    exportedAtEpochMillis = exportedAt,
                    categories = categories,
                    expenses = expenses,
                    budgets = budgets,
                    templates = templates
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException(e.message ?: "Invalid JSON backup file."))
        }
    }

    suspend fun inspectBackup(rawJson: String): Result<RestorePreview> {
        val parsed = parseAndValidateBackupJson(rawJson).getOrElse { return Result.failure(it) }
        val existingExpenseIds = database.expenseDao().getAll().map { it.id }.toSet()
        val duplicates = parsed.expenses.count { it.id in existingExpenseIds }
        return Result.success(
            RestorePreview(
                schemaVersion = parsed.schemaVersion,
                exportedAtEpochMillis = parsed.exportedAtEpochMillis,
                totalCategories = parsed.categories.size,
                totalExpenses = parsed.expenses.size,
                duplicateExpenseCount = duplicates,
                totalBudgets = parsed.budgets.size,
                totalTemplates = parsed.templates.size,
                payload = parsed
            )
        )
    }

    suspend fun restoreBackup(payload: BackupPayload, mode: RestoreMode): RestoreResult {
        return database.withTransaction {
            val categoryDao = database.categoryDao()
            val expenseDao = database.expenseDao()
            val budgetDao = database.budgetDao()
            val templateDao = database.templateDao()

            when (mode) {
                RestoreMode.REPLACE -> {
                    templateDao.deleteAll()
                    budgetDao.deleteAll()
                    expenseDao.deleteAll()
                    categoryDao.deleteAll()

                    categoryDao.insertAllIgnore(DefaultCategories.all)
                    categoryDao.upsertAll(payload.categories)
                    expenseDao.upsertAll(payload.expenses)
                    budgetDao.upsertAll(payload.budgets)
                    templateDao.upsertAll(payload.templates)

                    RestoreResult(
                        mode = RestoreMode.REPLACE,
                        categoriesInserted = payload.categories.size,
                        expensesInserted = payload.expenses.size,
                        expensesSkippedDuplicates = 0,
                        budgetsInserted = payload.budgets.size,
                        templatesInserted = payload.templates.size
                    )
                }

                RestoreMode.MERGE -> {
                    categoryDao.insertAllIgnore(DefaultCategories.all)
                    val existingCatIds = categoryDao.getAll().map { it.id }.toSet()
                    val newCats = payload.categories.filter { it.id !in existingCatIds }
                    categoryDao.upsertAll(newCats)

                    val existingExpIds = expenseDao.getAll().map { it.id }.toSet()
                    val newExpenses = payload.expenses.filter { it.id !in existingExpIds }
                    val skipped = payload.expenses.size - newExpenses.size
                    expenseDao.upsertAll(newExpenses)

                    val existingBudgetIds = budgetDao.getAll().map { it.id }.toSet()
                    val newBudgets = payload.budgets.filter { it.id !in existingBudgetIds }
                    budgetDao.upsertAll(newBudgets)

                    val existingTemplateIds = templateDao.getAll().map { it.id }.toSet()
                    val newTemplates = payload.templates.filter { it.id !in existingTemplateIds }
                    templateDao.upsertAll(newTemplates)

                    RestoreResult(
                        mode = RestoreMode.MERGE,
                        categoriesInserted = newCats.size,
                        expensesInserted = newExpenses.size,
                        expensesSkippedDuplicates = skipped,
                        budgetsInserted = newBudgets.size,
                        templatesInserted = newTemplates.size
                    )
                }
            }
        }
    }

    private fun sanitizeCsvText(value: String): String {
        if (value.isNotEmpty() && value[0] in CSV_FORMULA_PREFIXES) {
            return "'$value"
        }
        return value
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")
        if (!needsQuotes) return value
        return "\"${value.replace("\"", "\"\"")}\""
    }

    private fun JSONObject.putNullable(key: String, value: String?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.putNullableLong(key: String, value: Long?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val s = optString(key)
        return s.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun JSONObject.optNullableLong(key: String): Long? {
        if (!has(key) || isNull(key)) return null
        return optLong(key)
    }
}
