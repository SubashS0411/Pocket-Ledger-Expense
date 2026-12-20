package com.example.data.local.seed

import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType

object DefaultCategories {
    // Main Category IDs
    const val TRANSPORT = "cat_transport"
    const val FOOD = "cat_food"
    const val EDUCATION = "cat_education"
    const val PERSONAL = "cat_personal"
    const val OTHER = "cat_other"

    // Transport Subcategories
    const val MORNING_BUS = "sub_morning_bus"
    const val EVENING_BUS = "sub_evening_bus"
    const val OTHER_TRAVEL = "sub_other_travel"

    // Food Subcategories
    const val BREAKFAST = "sub_breakfast"
    const val LUNCH = "sub_lunch"
    const val SNACKS = "sub_snacks"
    const val DINNER = "sub_dinner"

    // Education Subcategories
    const val XEROX = "sub_xerox"
    const val PRINTING = "sub_printing"
    const val STATIONERY = "sub_stationery"
    const val OTHER_EDUCATION = "sub_other_education"

    // Personal Subcategories
    const val SHOPPING = "sub_shopping"
    const val RECHARGE = "sub_recharge"
    const val OTHER_PERSONAL = "sub_other_personal"

    val all: List<CategoryEntity> = listOf(
        // Main categories
        CategoryEntity(TRANSPORT, "Transport", "bus", CategoryType.MAIN, null, isDefault = true, isArchived = false),
        CategoryEntity(FOOD, "Food", "food", CategoryType.MAIN, null, isDefault = true, isArchived = false),
        CategoryEntity(EDUCATION, "Education", "school", CategoryType.MAIN, null, isDefault = true, isArchived = false),
        CategoryEntity(PERSONAL, "Personal", "bag", CategoryType.MAIN, null, isDefault = true, isArchived = false),
        CategoryEntity(OTHER, "Other", "category", CategoryType.MAIN, null, isDefault = true, isArchived = false),

        // Transport subcategories
        CategoryEntity(MORNING_BUS, "Morning Bus", "bus", CategoryType.SUBCATEGORY, TRANSPORT, isDefault = true, isArchived = false),
        CategoryEntity(EVENING_BUS, "Evening Bus", "bus", CategoryType.SUBCATEGORY, TRANSPORT, isDefault = true, isArchived = false),
        CategoryEntity(OTHER_TRAVEL, "Other Travel", "commute", CategoryType.SUBCATEGORY, TRANSPORT, isDefault = true, isArchived = false),

        // Food subcategories
        CategoryEntity(BREAKFAST, "Breakfast", "breakfast", CategoryType.SUBCATEGORY, FOOD, isDefault = true, isArchived = false),
        CategoryEntity(LUNCH, "Lunch", "lunch", CategoryType.SUBCATEGORY, FOOD, isDefault = true, isArchived = false),
        CategoryEntity(SNACKS, "Snacks", "snacks", CategoryType.SUBCATEGORY, FOOD, isDefault = true, isArchived = false),
        CategoryEntity(DINNER, "Dinner", "dinner", CategoryType.SUBCATEGORY, FOOD, isDefault = true, isArchived = false),

        // Education subcategories
        CategoryEntity(XEROX, "Xerox", "copy", CategoryType.SUBCATEGORY, EDUCATION, isDefault = true, isArchived = false),
        CategoryEntity(PRINTING, "Printing", "print", CategoryType.SUBCATEGORY, EDUCATION, isDefault = true, isArchived = false),
        CategoryEntity(STATIONERY, "Stationery", "edit", CategoryType.SUBCATEGORY, EDUCATION, isDefault = true, isArchived = false),
        CategoryEntity(OTHER_EDUCATION, "Other Education", "school", CategoryType.SUBCATEGORY, EDUCATION, isDefault = true, isArchived = false),

        // Personal subcategories
        CategoryEntity(SHOPPING, "Shopping", "bag", CategoryType.SUBCATEGORY, PERSONAL, isDefault = true, isArchived = false),
        CategoryEntity(RECHARGE, "Recharge", "phone", CategoryType.SUBCATEGORY, PERSONAL, isDefault = true, isArchived = false),
        CategoryEntity(OTHER_PERSONAL, "Other Personal Expenses", "wallet", CategoryType.SUBCATEGORY, PERSONAL, isDefault = true, isArchived = false)
    )

    val foodQuickSubcategoryIds = listOf(BREAKFAST, LUNCH, SNACKS, DINNER)
}
