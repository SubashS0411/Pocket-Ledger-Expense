package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "expense_templates",
    indices = [
        Index("categoryId"),
        Index("subcategoryId")
    ]
)
data class ExpenseTemplateEntity(
    @PrimaryKey val id: String,
    val templateName: String,
    val categoryId: String,
    val subcategoryId: String? = null,
    val defaultAmountPaise: Long,
    val paymentMethod: String? = null,
    val startingLocation: String? = null,
    val destination: String? = null,
    val createdAt: Long,
    val updatedAt: Long = createdAt
)
