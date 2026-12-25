package com.example.data.local.seed

import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.domain.DateTimeUtils
import java.util.UUID

object StarterCollegeTemplates {
    const val ID_MESS_FEE = "tpl_mess_fee"
    const val ID_MESS_MEAL = "tpl_mess_meal"
    const val ID_CANTEEN_SNACKS = "tpl_canteen_snacks"
    const val ID_CHAI_COFFEE = "tpl_chai_coffee"
    const val ID_PRINTING_XEROX = "tpl_printing_xerox"
    const val ID_STATIONERY_LAB = "tpl_stationery_lab"
    const val ID_LOCAL_BUS_AUTO = "tpl_local_bus_auto"

    /**
     * Deterministic starter presets for everyday college and hostel spending.
     * Ordered logically using descending staggered timestamps so Room's
     * `ORDER BY createdAt DESC, templateName ASC` shows the most frequent campus costs first.
     */
    fun defaults(baseTimestampMillis: Long = 1_700_000_000_000L): List<ExpenseTemplateEntity> {
        val safeBase = baseTimestampMillis.coerceAtLeast(100_000L)
        return listOf(
            ExpenseTemplateEntity(
                id = ID_MESS_FEE,
                templateName = "Mess Fee",
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.LUNCH,
                defaultAmountPaise = 350_000L, // ₹3,500
                paymentMethod = "UPI",
                createdAt = safeBase - 1_000L,
                updatedAt = safeBase - 1_000L
            ),
            ExpenseTemplateEntity(
                id = ID_MESS_MEAL,
                templateName = "Mess Meal",
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.LUNCH,
                defaultAmountPaise = 8_000L, // ₹80
                paymentMethod = "Cash",
                createdAt = safeBase - 2_000L,
                updatedAt = safeBase - 2_000L
            ),
            ExpenseTemplateEntity(
                id = ID_CANTEEN_SNACKS,
                templateName = "Canteen Snacks",
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.SNACKS,
                defaultAmountPaise = 4_000L, // ₹40
                paymentMethod = "UPI",
                createdAt = safeBase - 3_000L,
                updatedAt = safeBase - 3_000L
            ),
            ExpenseTemplateEntity(
                id = ID_CHAI_COFFEE,
                templateName = "Chai / Coffee",
                categoryId = DefaultCategories.FOOD,
                subcategoryId = DefaultCategories.SNACKS,
                defaultAmountPaise = 1_500L, // ₹15
                paymentMethod = "Cash",
                createdAt = safeBase - 4_000L,
                updatedAt = safeBase - 4_000L
            ),
            ExpenseTemplateEntity(
                id = ID_PRINTING_XEROX,
                templateName = "Printing & Xerox",
                categoryId = DefaultCategories.EDUCATION,
                subcategoryId = DefaultCategories.PRINTING,
                defaultAmountPaise = 2_000L, // ₹20
                paymentMethod = "Cash",
                createdAt = safeBase - 5_000L,
                updatedAt = safeBase - 5_000L
            ),
            ExpenseTemplateEntity(
                id = ID_STATIONERY_LAB,
                templateName = "Stationery & Lab",
                categoryId = DefaultCategories.EDUCATION,
                subcategoryId = DefaultCategories.STATIONERY,
                defaultAmountPaise = 6_000L, // ₹60
                paymentMethod = "UPI",
                createdAt = safeBase - 6_000L,
                updatedAt = safeBase - 6_000L
            ),
            ExpenseTemplateEntity(
                id = ID_LOCAL_BUS_AUTO,
                templateName = "Local Bus / Auto",
                categoryId = DefaultCategories.TRANSPORT,
                subcategoryId = DefaultCategories.OTHER_TRAVEL,
                defaultAmountPaise = 2_000L, // ₹20
                paymentMethod = "Cash",
                createdAt = safeBase - 7_000L,
                updatedAt = safeBase - 7_000L
            )
        )
    }

    val allIds: Set<String> = setOf(
        ID_MESS_FEE,
        ID_MESS_MEAL,
        ID_CANTEEN_SNACKS,
        ID_CHAI_COFFEE,
        ID_PRINTING_XEROX,
        ID_STATIONERY_LAB,
        ID_LOCAL_BUS_AUTO
    )

    /**
     * Builds a new ExpenseEntity ready for immediate Room + Firestore persistence
     * from a saved template, optionally applying long-press overrides.
     */
    fun buildExpenseFromTemplate(
        template: ExpenseTemplateEntity,
        categoriesById: Map<String, CategoryEntity>,
        overrideAmountPaise: Long? = null,
        overridePaymentMethod: String? = null,
        overrideNote: String? = null,
        defaultPaymentMethod: String = "UPI",
        nowMillis: Long = System.currentTimeMillis(),
        expenseId: String = UUID.randomUUID().toString()
    ): ExpenseEntity {
        val amountPaise = overrideAmountPaise ?: template.defaultAmountPaise
        require(amountPaise > 0L) { "Amount must be greater than zero." }

        val paymentMethod = overridePaymentMethod?.trim()?.takeIf { it.isNotEmpty() }
            ?: template.paymentMethod?.trim()?.takeIf { it.isNotEmpty() }
            ?: defaultPaymentMethod.ifBlank { "UPI" }

        val note = overrideNote?.trim()?.takeIf { it.isNotEmpty() }
            ?: template.templateName.trim()

        val catName = categoriesById[template.categoryId]?.name
        val subName = template.subcategoryId?.let { categoriesById[it]?.name }

        return ExpenseEntity(
            id = expenseId,
            amountPaise = amountPaise,
            currencyCode = "INR",
            categoryId = template.categoryId,
            categoryNameSnapshot = catName,
            subcategoryId = template.subcategoryId,
            subcategoryNameSnapshot = subName,
            spentAtEpochMillis = nowMillis,
            timeZoneId = DateTimeUtils.currentTimeZoneId(),
            createdAtEpochMillis = nowMillis,
            updatedAtEpochMillis = nowMillis,
            paymentMethod = paymentMethod.take(40),
            description = note.take(500),
            journeyType = if (template.categoryId == DefaultCategories.TRANSPORT) {
                template.subcategoryId?.let { categoriesById[it]?.name }
            } else null,
            startingLocation = template.startingLocation?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
            destination = template.destination?.trim()?.takeIf { it.isNotEmpty() }?.take(120),
            createdFromTemplate = true
        )
    }
}
