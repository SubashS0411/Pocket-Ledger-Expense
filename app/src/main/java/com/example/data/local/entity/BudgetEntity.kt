package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.util.Locale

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
    val updatedAt: Long,
    val periodId: String = formatPeriodId(year, month)
) {
    companion object {
        fun formatPeriodId(year: Int, month: Int): String =
            String.format(Locale.US, "%04d-%02d", year, month)
    }
}
