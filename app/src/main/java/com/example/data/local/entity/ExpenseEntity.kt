package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "expenses",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["subcategoryId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index("categoryId"),
        Index("subcategoryId"),
        Index("spentAtEpochMillis")
    ]
)
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val amountPaise: Long,
    val categoryId: String,
    val subcategoryId: String? = null,
    /**
     * Exact epoch millis when the expense occurred.
     * For bus/transport expenses, this represents the actual journey departure time.
     */
    val spentAtEpochMillis: Long,
    val timeZoneId: String,
    val createdAtEpochMillis: Long,
    val updatedAtEpochMillis: Long,
    val paymentMethod: String? = null,
    val description: String? = null,
    val journeyType: String? = null,
    val arrivalAtEpochMillis: Long? = null,
    val startingLocation: String? = null,
    val destination: String? = null,
    val currencyCode: String = "INR",
    val categoryNameSnapshot: String? = null,
    val subcategoryNameSnapshot: String? = null,
    val createdFromTemplate: Boolean = false
)
