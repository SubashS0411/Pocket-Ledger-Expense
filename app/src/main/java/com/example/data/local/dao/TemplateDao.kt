package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.ExpenseTemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TemplateDao {
    @Query("SELECT * FROM expense_templates ORDER BY createdAt DESC, templateName ASC")
    fun observeAll(): Flow<List<ExpenseTemplateEntity>>

    @Query("SELECT * FROM expense_templates ORDER BY createdAt DESC, templateName ASC")
    suspend fun getAll(): List<ExpenseTemplateEntity>

    @Query("SELECT * FROM expense_templates WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ExpenseTemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(template: ExpenseTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(templates: List<ExpenseTemplateEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(templates: List<ExpenseTemplateEntity>)

    @Query("DELETE FROM expense_templates WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM expense_templates")
    suspend fun deleteAll()
}
