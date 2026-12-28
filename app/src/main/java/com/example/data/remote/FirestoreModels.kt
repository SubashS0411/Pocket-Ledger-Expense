package com.example.data.remote

import androidx.annotation.Keep
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class ExpenseCloudDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val amountPaise: Long = 0L,
    val currencyCode: String = "INR",
    val categoryId: String = "",
    val categoryNameSnapshot: String? = null,
    val subcategoryId: String? = null,
    val subcategoryNameSnapshot: String? = null,
    val spentAtEpochMillis: Long = 0L,
    val timeZoneId: String = "Asia/Kolkata",
    val createdAtEpochMillis: Long = 0L,
    val updatedAtEpochMillis: Long = 0L,
    val paymentMethod: String? = null,
    val description: String? = null,
    val journeyType: String? = null,
    val arrivalAtEpochMillis: Long? = null,
    val startingLocation: String? = null,
    val destination: String? = null,
    val createdFromTemplate: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toEntity(): ExpenseEntity = ExpenseEntity(
        id = id,
        amountPaise = amountPaise,
        categoryId = categoryId,
        subcategoryId = subcategoryId,
        spentAtEpochMillis = spentAtEpochMillis,
        timeZoneId = timeZoneId,
        createdAtEpochMillis = createdAtEpochMillis,
        updatedAtEpochMillis = updatedAtEpochMillis,
        paymentMethod = paymentMethod,
        description = description,
        journeyType = journeyType,
        arrivalAtEpochMillis = arrivalAtEpochMillis,
        startingLocation = startingLocation,
        destination = destination,
        currencyCode = currencyCode.ifBlank { "INR" },
        categoryNameSnapshot = categoryNameSnapshot,
        subcategoryNameSnapshot = subcategoryNameSnapshot,
        createdFromTemplate = createdFromTemplate
    )
}

@Keep
@IgnoreExtraProperties
data class CategoryCloudDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val icon: String = "category",
    val categoryType: String = CategoryType.SUBCATEGORY,
    val parentCategoryId: String? = null,
    val defaultCategory: Boolean = false,
    val archived: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toEntity(): CategoryEntity = CategoryEntity(
        id = id,
        name = name,
        icon = icon,
        categoryType = if (categoryType == CategoryType.MAIN) CategoryType.MAIN else CategoryType.SUBCATEGORY,
        parentCategoryId = parentCategoryId,
        isDefault = defaultCategory,
        isArchived = archived,
        updatedAt = updatedAt?.toDate()?.time ?: 0L
    )
}

@Keep
@IgnoreExtraProperties
data class BudgetCloudDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val categoryId: String? = null,
    val year: Int = 2026,
    val month: Int = 1,
    val periodId: String = "",
    val budgetAmountPaise: Long = 0L,
    val createdAtEpochMillis: Long = 0L,
    val updatedAtEpochMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toEntity(): BudgetEntity = BudgetEntity(
        id = id,
        categoryId = categoryId,
        year = year,
        month = month,
        budgetAmountPaise = budgetAmountPaise,
        createdAt = createdAtEpochMillis,
        updatedAt = updatedAtEpochMillis,
        periodId = periodId.ifBlank { BudgetEntity.formatPeriodId(year, month) }
    )
}

@Keep
@IgnoreExtraProperties
data class TemplateCloudDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val templateName: String = "",
    val categoryId: String = "",
    val subcategoryId: String? = null,
    val defaultAmountPaise: Long = 0L,
    val paymentMethod: String? = null,
    val startingLocation: String? = null,
    val destination: String? = null,
    val createdAtEpochMillis: Long = 0L,
    val updatedAtEpochMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toEntity(): ExpenseTemplateEntity = ExpenseTemplateEntity(
        id = id,
        templateName = templateName,
        categoryId = categoryId,
        subcategoryId = subcategoryId,
        defaultAmountPaise = defaultAmountPaise,
        paymentMethod = paymentMethod,
        startingLocation = startingLocation,
        destination = destination,
        createdAt = createdAtEpochMillis,
        updatedAt = if (updatedAtEpochMillis > 0L) updatedAtEpochMillis else createdAtEpochMillis
    )
}
