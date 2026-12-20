package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "budgets",
    indices = [
        Index(value = ["year", "month", "categoryId"])
    ]
)
data class BudgetEntity(
    @PrimaryKey val id: String,
    /** Null represents the overall monthly budget. */
    val categoryId: String? = null,
    val year: Int,
    val month: Int,
    val budgetAmountPaise: Long,
    val createdAt: Long,
    val updatedAt: Long
)
