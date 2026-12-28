package com.example.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object CategoryType {
    const val MAIN = "MAIN"
    const val SUBCATEGORY = "SUBCATEGORY"
}

@Entity(
    tableName = "categories",
    indices = [
        Index("parentCategoryId"),
        Index("categoryType"),
        Index("isArchived")
    ]
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val icon: String,
    val categoryType: String,
    val parentCategoryId: String? = null,
    val isDefault: Boolean = false,
    val isArchived: Boolean = false,
    @ColumnInfo(defaultValue = "0")
    val updatedAt: Long = 0L
)
