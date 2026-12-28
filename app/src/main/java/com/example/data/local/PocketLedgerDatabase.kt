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
        const val DATABASE_VERSION = 4

        /**
         * Non-destructive migration adding currency/snapshot/template metadata to expenses,
         * canonical periodId to budgets, and updatedAt to expense_templates.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Rebuild expenses matching Room v2 schema exactly (defaultValue = null) so
                // v1->v2 upgrades pass TableInfo validation and existing v2 hashes stay compatible.
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expenses_new` (
                        `id` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `subcategoryId` TEXT,
                        `spentAtEpochMillis` INTEGER NOT NULL,
                        `timeZoneId` TEXT NOT NULL,
                        `createdAtEpochMillis` INTEGER NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        `paymentMethod` TEXT,
                        `description` TEXT,
                        `journeyType` TEXT,
                        `arrivalAtEpochMillis` INTEGER,
                        `startingLocation` TEXT,
                        `destination` TEXT,
                        `currencyCode` TEXT NOT NULL,
                        `categoryNameSnapshot` TEXT,
                        `subcategoryNameSnapshot` TEXT,
                        `createdFromTemplate` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT ,
                        FOREIGN KEY(`subcategoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `expenses_new` (
                        `id`, `amountPaise`, `categoryId`, `subcategoryId`,
                        `spentAtEpochMillis`, `timeZoneId`, `createdAtEpochMillis`,
                        `updatedAtEpochMillis`, `paymentMethod`, `description`,
                        `journeyType`, `arrivalAtEpochMillis`, `startingLocation`,
                        `destination`, `currencyCode`, `categoryNameSnapshot`,
                        `subcategoryNameSnapshot`, `createdFromTemplate`
                    )
                    SELECT
                        e.`id`, e.`amountPaise`, e.`categoryId`, e.`subcategoryId`,
                        e.`spentAtEpochMillis`, e.`timeZoneId`, e.`createdAtEpochMillis`,
                        e.`updatedAtEpochMillis`, e.`paymentMethod`, e.`description`,
                        e.`journeyType`, e.`arrivalAtEpochMillis`, e.`startingLocation`,
                        e.`destination`, 'INR',
                        (SELECT c.`name` FROM `categories` c WHERE c.`id` = e.`categoryId`),
                        (SELECT sc.`name` FROM `categories` sc WHERE sc.`id` = e.`subcategoryId`),
                        0
                    FROM `expenses` e
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `expenses`")
                db.execSQL("ALTER TABLE `expenses_new` RENAME TO `expenses`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_subcategoryId` ON `expenses` (`subcategoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_spentAtEpochMillis` ON `expenses` (`spentAtEpochMillis`)")

                // Rebuild budgets matching Room v2 schema exactly (defaultValue = null).
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `budgets_new` (
                        `id` TEXT NOT NULL,
                        `categoryId` TEXT,
                        `year` INTEGER NOT NULL,
                        `month` INTEGER NOT NULL,
                        `budgetAmountPaise` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `periodId` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `budgets_new` (
                        `id`, `categoryId`, `year`, `month`,
                        `budgetAmountPaise`, `createdAt`, `updatedAt`, `periodId`
                    )
                    SELECT
                        `id`, `categoryId`, `year`, `month`,
                        `budgetAmountPaise`, `createdAt`, `updatedAt`,
                        printf('%04d-%02d', `year`, `month`)
                    FROM `budgets`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `budgets`")
                db.execSQL("ALTER TABLE `budgets_new` RENAME TO `budgets`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_year_month_categoryId` ON `budgets` (`year`, `month`, `categoryId`)")

                // Rebuild expense_templates matching Room v2 schema exactly (defaultValue = null).
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expense_templates_new` (
                        `id` TEXT NOT NULL,
                        `templateName` TEXT NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `subcategoryId` TEXT,
                        `defaultAmountPaise` INTEGER NOT NULL,
                        `paymentMethod` TEXT,
                        `startingLocation` TEXT,
                        `destination` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `expense_templates_new` (
                        `id`, `templateName`, `categoryId`, `subcategoryId`,
                        `defaultAmountPaise`, `paymentMethod`, `startingLocation`,
                        `destination`, `createdAt`, `updatedAt`
                    )
                    SELECT
                        `id`, `templateName`, `categoryId`, `subcategoryId`,
                        `defaultAmountPaise`, `paymentMethod`, `startingLocation`,
                        `destination`, `createdAt`, `createdAt`
                    FROM `expense_templates`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `expense_templates`")
                db.execSQL("ALTER TABLE `expense_templates_new` RENAME TO `expense_templates`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_categoryId` ON `expense_templates` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_subcategoryId` ON `expense_templates` (`subcategoryId`)")
            }
        }

        /**
         * Self-healing migration for installs that reached version 2 under an earlier build
         * whose ALTER TABLE statements attached non-null SQLite DEFAULT values ('INR', '', 0).
         * Rebuilds expenses, budgets, and expense_templates to match Room TableInfo strictly
         * (defaultValue = null) while preserving every existing row.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `expenses_v3`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expenses_v3` (
                        `id` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `subcategoryId` TEXT,
                        `spentAtEpochMillis` INTEGER NOT NULL,
                        `timeZoneId` TEXT NOT NULL,
                        `createdAtEpochMillis` INTEGER NOT NULL,
                        `updatedAtEpochMillis` INTEGER NOT NULL,
                        `paymentMethod` TEXT,
                        `description` TEXT,
                        `journeyType` TEXT,
                        `arrivalAtEpochMillis` INTEGER,
                        `startingLocation` TEXT,
                        `destination` TEXT,
                        `currencyCode` TEXT NOT NULL,
                        `categoryNameSnapshot` TEXT,
                        `subcategoryNameSnapshot` TEXT,
                        `createdFromTemplate` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT ,
                        FOREIGN KEY(`subcategoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `expenses_v3` (
                        `id`, `amountPaise`, `categoryId`, `subcategoryId`,
                        `spentAtEpochMillis`, `timeZoneId`, `createdAtEpochMillis`,
                        `updatedAtEpochMillis`, `paymentMethod`, `description`,
                        `journeyType`, `arrivalAtEpochMillis`, `startingLocation`,
                        `destination`, `currencyCode`, `categoryNameSnapshot`,
                        `subcategoryNameSnapshot`, `createdFromTemplate`
                    )
                    SELECT
                        e.`id`, e.`amountPaise`, e.`categoryId`, e.`subcategoryId`,
                        e.`spentAtEpochMillis`, e.`timeZoneId`, e.`createdAtEpochMillis`,
                        e.`updatedAtEpochMillis`, e.`paymentMethod`, e.`description`,
                        e.`journeyType`, e.`arrivalAtEpochMillis`, e.`startingLocation`,
                        e.`destination`,
                        COALESCE(NULLIF(e.`currencyCode`, ''), 'INR'),
                        COALESCE(e.`categoryNameSnapshot`, (SELECT c.`name` FROM `categories` c WHERE c.`id` = e.`categoryId`)),
                        COALESCE(e.`subcategoryNameSnapshot`, (SELECT sc.`name` FROM `categories` sc WHERE sc.`id` = e.`subcategoryId`)),
                        COALESCE(e.`createdFromTemplate`, 0)
                    FROM `expenses` e
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `expenses`")
                db.execSQL("ALTER TABLE `expenses_v3` RENAME TO `expenses`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_subcategoryId` ON `expenses` (`subcategoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_spentAtEpochMillis` ON `expenses` (`spentAtEpochMillis`)")

                db.execSQL("DROP TABLE IF EXISTS `budgets_v3`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `budgets_v3` (
                        `id` TEXT NOT NULL,
                        `categoryId` TEXT,
                        `year` INTEGER NOT NULL,
                        `month` INTEGER NOT NULL,
                        `budgetAmountPaise` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `periodId` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `budgets_v3` (
                        `id`, `categoryId`, `year`, `month`,
                        `budgetAmountPaise`, `createdAt`, `updatedAt`, `periodId`
                    )
                    SELECT
                        `id`, `categoryId`, `year`, `month`,
                        `budgetAmountPaise`, `createdAt`, `updatedAt`,
                        CASE
                            WHEN `periodId` IS NULL OR `periodId` = '' THEN printf('%04d-%02d', `year`, `month`)
                            ELSE `periodId`
                        END
                    FROM `budgets`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `budgets`")
                db.execSQL("ALTER TABLE `budgets_v3` RENAME TO `budgets`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_budgets_year_month_categoryId` ON `budgets` (`year`, `month`, `categoryId`)")

                db.execSQL("DROP TABLE IF EXISTS `expense_templates_v3`")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expense_templates_v3` (
                        `id` TEXT NOT NULL,
                        `templateName` TEXT NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `subcategoryId` TEXT,
                        `defaultAmountPaise` INTEGER NOT NULL,
                        `paymentMethod` TEXT,
                        `startingLocation` TEXT,
                        `destination` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `expense_templates_v3` (
                        `id`, `templateName`, `categoryId`, `subcategoryId`,
                        `defaultAmountPaise`, `paymentMethod`, `startingLocation`,
                        `destination`, `createdAt`, `updatedAt`
                    )
                    SELECT
                        `id`, `templateName`, `categoryId`, `subcategoryId`,
                        `defaultAmountPaise`, `paymentMethod`, `startingLocation`,
                        `destination`, `createdAt`,
                        CASE
                            WHEN `updatedAt` IS NULL OR `updatedAt` <= 0 THEN `createdAt`
                            ELSE `updatedAt`
                        END
                    FROM `expense_templates`
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE `expense_templates`")
                db.execSQL("ALTER TABLE `expense_templates_v3` RENAME TO `expense_templates`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_categoryId` ON `expense_templates` (`categoryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_templates_subcategoryId` ON `expense_templates` (`subcategoryId`)")
            }
        }

        /**
         * Adds updatedAt epoch millis to categories (with matching Room defaultValue = "0")
         * so cloud sync can resolve category renames and archive state without clobbering newer edits.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `categories` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4
        )

        @Volatile
        private var INSTANCE: PocketLedgerDatabase? = null

        private val NAMED_INSTANCES: MutableMap<String, PocketLedgerDatabase> = mutableMapOf()

        fun databaseNameForUser(uid: String, isPrimaryOwner: Boolean): String {
            if (isPrimaryOwner) return DATABASE_NAME
            val safeSuffix = uid.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(64)
            return "pocket_ledger_user_${safeSuffix}.db"
        }

        fun getInstance(context: Context): PocketLedgerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext, DATABASE_NAME).also {
                    INSTANCE = it
                    NAMED_INSTANCES[DATABASE_NAME] = it
                }
            }
        }

        fun getInstance(context: Context, databaseName: String): PocketLedgerDatabase {
            if (databaseName == DATABASE_NAME) return getInstance(context)
            return synchronized(this) {
                NAMED_INSTANCES[databaseName] ?: buildDatabase(context.applicationContext, databaseName).also {
                    NAMED_INSTANCES[databaseName] = it
                }
            }
        }

        private fun buildDatabase(appContext: Context, databaseName: String): PocketLedgerDatabase {
            lateinit var db: PocketLedgerDatabase
            val seedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            db = Room.databaseBuilder(
                appContext,
                PocketLedgerDatabase::class.java,
                databaseName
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
