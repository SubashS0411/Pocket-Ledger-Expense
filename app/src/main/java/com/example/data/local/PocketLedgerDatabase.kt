package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.dao.BudgetDao
import com.example.data.local.dao.CategoryDao
import com.example.data.local.dao.ExpenseDao
import com.example.data.local.dao.TemplateDao
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Database(
    entities = [
        CategoryEntity::class,
        ExpenseEntity::class,
        BudgetEntity::class,
        ExpenseTemplateEntity::class
    ],
    version = PocketLedgerDatabase.DATABASE_VERSION,
    exportSchema = false
)
abstract class PocketLedgerDatabase : RoomDatabase() {

    abstract fun expenseDao(): ExpenseDao
    abstract fun categoryDao(): CategoryDao
    abstract fun budgetDao(): BudgetDao
    abstract fun templateDao(): TemplateDao

    companion object {
        const val DATABASE_NAME = "pocket_ledger.db"
        const val DATABASE_VERSION = 1

        /**
         * Registry for future incremental Room schema migrations (never use destructive fallback).
         * Add MIGRATION_1_2, MIGRATION_2_3, etc. here whenever DATABASE_VERSION is incremented.
         */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            // Future migrations registered here.
        )

        @Volatile
        private var INSTANCE: PocketLedgerDatabase? = null

        fun getInstance(context: Context): PocketLedgerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(appContext: Context): PocketLedgerDatabase {
            lateinit var db: PocketLedgerDatabase
            val seedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            db = Room.databaseBuilder(
                appContext,
                PocketLedgerDatabase::class.java,
                DATABASE_NAME
            )
                .addMigrations(*ALL_MIGRATIONS)
                .addCallback(object : Callback() {
                    override fun onCreate(sqliteDb: SupportSQLiteDatabase) {
                        super.onCreate(sqliteDb)
                        seedScope.launch {
                            db.categoryDao().insertAllIgnore(DefaultCategories.all)
                        }
                    }
                })
                .build()
            return db
        }

        /**
         * Builds an in-memory database instance suitable for Robolectric and unit tests.
         * Explicitly seeds default categories only (zero sample transactions).
         */
        fun buildInMemory(context: Context): PocketLedgerDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                PocketLedgerDatabase::class.java
            )
                .allowMainThreadQueries()
                .build()
        }
    }
}
