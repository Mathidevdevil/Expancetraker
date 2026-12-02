package com.spendwise.app.data.local

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.spendwise.app.data.model.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class Converters {
    @TypeConverter
    fun fromSyncStatus(value: SyncStatus): String = value.name

    @TypeConverter
    fun toSyncStatus(value: String): SyncStatus = runCatching {
        SyncStatus.valueOf(value)
    }.getOrDefault(SyncStatus.SYNCED)
}

@Database(
    entities = [
        CategoryEntity::class,
        TransactionEntity::class,
        BudgetEntity::class,
        BudgetAlertLogEntity::class,
        MonthlyBudgetPlanEntity::class,
        TripEntity::class,
        LoanEntity::class,
        LoanPaymentEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao
    abstract fun transactionDao(): TransactionDao
    abstract fun budgetDao(): BudgetDao
    abstract fun budgetAlertLogDao(): BudgetAlertLogDao
    abstract fun monthlyBudgetPlanDao(): MonthlyBudgetPlanDao
    abstract fun tripDao(): TripDao
    abstract fun loanDao(): LoanDao
    abstract fun loanPaymentDao(): LoanPaymentDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loans` (
                        `id` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `lender` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `principalPaise` INTEGER NOT NULL,
                        `interestRateBps` INTEGER NOT NULL,
                        `tenureMonths` INTEGER NOT NULL,
                        `startDate` TEXT NOT NULL,
                        `emiAmountPaise` INTEGER NOT NULL,
                        `isCustomEmi` INTEGER NOT NULL,
                        `emiDueDay` INTEGER NOT NULL,
                        `paymentMethod` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `reminderEnabled` INTEGER NOT NULL,
                        `autoMarkPaid` INTEGER NOT NULL,
                        `rateChangesJson` TEXT,
                        `notes` TEXT,
                        `createdAt` TEXT NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `loan_payments` (
                        `id` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `loanId` TEXT NOT NULL,
                        `date` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `kind` TEXT NOT NULL,
                        `partPaymentMode` TEXT,
                        `linkedTransactionId` TEXT,
                        `createdAt` TEXT NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `categories` (`id`, `userId`, `name`, `type`, `icon`, `color`, `isDefault`, `createdAt`, `syncStatus`)
                    VALUES ('cat-loans-emi', NULL, 'Loans & EMI', 'expense', 'Landmark', '#D4AF6A', 1, '', 'SYNCED')
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `budgets` ADD COLUMN `monthStart` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `budgets` ADD COLUMN `repeatMonthly` INTEGER NOT NULL DEFAULT 1")
                db.execSQL(
                    """
                    UPDATE `budgets`
                    SET `monthStart` = printf('%04d-%02d-01', `year`, `month`)
                    WHERE `monthStart` = '' AND `year` BETWEEN 2000 AND 2100 AND `month` BETWEEN 1 AND 12
                    """.trimIndent()
                )
                // Remove duplicate category/monthStart rows before creating unique index (keep latest rowid)
                db.execSQL(
                    """
                    DELETE FROM `budgets`
                    WHERE rowid NOT IN (
                        SELECT MAX(rowid) FROM `budgets` GROUP BY `userId`, `categoryId`, `monthStart`
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_budgets_user_cat_month_start` ON `budgets` (`userId`, `categoryId`, `monthStart`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `budget_alert_logs` (
                        `id` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `categoryId` TEXT NOT NULL,
                        `monthStart` TEXT NOT NULL,
                        `threshold` INTEGER NOT NULL,
                        `triggeredAt` TEXT NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_budget_alert_logs_unique` ON `budget_alert_logs` (`userId`, `categoryId`, `monthStart`, `threshold`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `monthly_budget_plans` (
                        `id` TEXT NOT NULL,
                        `userId` TEXT NOT NULL,
                        `month` TEXT NOT NULL,
                        `totalAmountPaise` INTEGER NOT NULL,
                        `createdAt` TEXT NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_monthly_budget_plans_user_month` ON `monthly_budget_plans` (`userId`, `month`)"
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `monthly_budget_plans` (`id`, `userId`, `month`, `totalAmountPaise`, `createdAt`, `syncStatus`)
                    SELECT
                        lower(hex(randomblob(16))),
                        `userId`,
                        CASE
                            WHEN `monthStart` != '' THEN `monthStart`
                            ELSE printf('%04d-%02d-01', `year`, `month`)
                        END AS plan_month,
                        MIN(1000000000, CAST(ROUND(SUM(`amount`) * 100.0) AS INTEGER)) AS sum_paise,
                        '',
                        'PENDING_INSERT'
                    FROM `budgets`
                    WHERE `syncStatus` != 'PENDING_DELETE'
                      AND (`monthStart` != '' OR (`year` BETWEEN 2000 AND 2100 AND `month` BETWEEN 1 AND 12))
                    GROUP BY `userId`, plan_month
                    HAVING sum_paise > 0
                    """.trimIndent()
                )
            }
        }

        fun getDatabase(context: Context, scope: CoroutineScope): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "spendwise_db"
                )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .addCallback(DatabaseCallback(scope))
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }

    private class DatabaseCallback(
        private val scope: CoroutineScope
    ) : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            INSTANCE?.let { database ->
                scope.launch(Dispatchers.IO) {
                    // Only populate default expense & income categories.
                    // Transactions, budgets, and trips remain empty for a fresh first-login experience.
                    populateDefaultCategories(database.categoryDao())
                }
            }
        }

        suspend fun populateDefaultCategories(dao: CategoryDao) {
            val defaults = listOf(
                CategoryEntity(id = "cat-food", name = "Food & Dining", type = "expense", icon = "Utensils", color = "#EF4444", isDefault = true),
                CategoryEntity(id = "cat-trans", name = "Transportation", type = "expense", icon = "Car", color = "#F59E0B", isDefault = true),
                CategoryEntity(id = "cat-shop", name = "Shopping", type = "expense", icon = "ShoppingBag", color = "#EC4899", isDefault = true),
                CategoryEntity(id = "cat-ent", name = "Entertainment", type = "expense", icon = "Film", color = "#8B5CF6", isDefault = true),
                CategoryEntity(id = "cat-bills", name = "Bills & Utilities", type = "expense", icon = "Zap", color = "#3B82F6", isDefault = true),
                CategoryEntity(id = "cat-health", name = "Healthcare", type = "expense", icon = "HeartPulse", color = "#10B981", isDefault = true),
                CategoryEntity(id = "cat-travel", name = "Travel", type = "expense", icon = "Plane", color = "#06B6D4", isDefault = true),
                CategoryEntity(id = "cat-groc", name = "Groceries", type = "expense", icon = "ShoppingCart", color = "#84CC16", isDefault = true),
                CategoryEntity(id = "cat-edu", name = "Education", type = "expense", icon = "GraduationCap", color = "#6366F1", isDefault = true),
                CategoryEntity(id = "cat-other-exp", name = "Other Expense", type = "expense", icon = "MoreHorizontal", color = "#64748B", isDefault = true),
                CategoryEntity(id = "cat-sal", name = "Salary", type = "income", icon = "Briefcase", color = "#10B981", isDefault = true),
                CategoryEntity(id = "cat-inv", name = "Investment", type = "income", icon = "TrendingUp", color = "#059669", isDefault = true),
                CategoryEntity(id = "cat-free", name = "Freelance", type = "income", icon = "Laptop", color = "#34D399", isDefault = true),
                CategoryEntity(id = "cat-gift", name = "Gift / Bonus", type = "income", icon = "Gift", color = "#2DD4BF", isDefault = true),
                CategoryEntity(id = "cat-other-inc", name = "Other Income", type = "income", icon = "PlusCircle", color = "#14B8A6", isDefault = true),
                CategoryEntity(id = "cat-loans-emi", name = "Loans & EMI", type = "expense", icon = "Landmark", color = "#D4AF6A", isDefault = true)
            )
            dao.insertAll(defaults)
        }

        suspend fun populateInitialData(txDao: TransactionDao, budgetDao: BudgetDao, tripDao: TripDao) {
            val trip = TripEntity(
                id = "trip-goa-2026",
                userId = "demo-user",
                destination = "Goa Beach Vacation",
                startDate = "2026-11-20",
                endDate = "2026-11-25",
                budget = 35000.0,
                notes = "Resort stay, water sports, beach dining"
            )
            tripDao.insertOrUpdate(trip)

            val budgets = listOf(
                BudgetEntity(id = "budget-1", userId = "demo-user", categoryId = "cat-food", month = 11, year = 2026, amount = 12000.0),
                BudgetEntity(id = "budget-2", userId = "demo-user", categoryId = "cat-groc", month = 11, year = 2026, amount = 8000.0),
                BudgetEntity(id = "budget-3", userId = "demo-user", categoryId = "cat-shop", month = 11, year = 2026, amount = 6000.0),
                BudgetEntity(id = "budget-4", userId = "demo-user", categoryId = "cat-bills", month = 11, year = 2026, amount = 5000.0)
            )
            budgetDao.insertAll(budgets)

            val txs = listOf(
                TransactionEntity(id = "tx-1", userId = "demo-user", categoryId = "cat-sal", type = "income", amount = 95000.0, date = "2026-11-01", note = "Tech Lead Salary", paymentMethod = "bank_transfer"),
                TransactionEntity(id = "tx-2", userId = "demo-user", categoryId = "cat-food", type = "expense", amount = 1450.0, date = "2026-11-03", note = "Royal Bistro Dinner", paymentMethod = "upi"),
                TransactionEntity(id = "tx-3", userId = "demo-user", categoryId = "cat-groc", type = "expense", amount = 3200.0, date = "2026-11-05", note = "Organic Groceries", paymentMethod = "card"),
                TransactionEntity(id = "tx-4", userId = "demo-user", categoryId = "cat-bills", type = "expense", amount = 2499.0, date = "2026-11-07", note = "Fiber Internet & Utilities", paymentMethod = "net_banking"),
                TransactionEntity(id = "tx-5", userId = "demo-user", categoryId = "cat-free", type = "income", amount = 22000.0, date = "2026-11-08", note = "Android Consulting Sprint 1", paymentMethod = "bank_transfer"),
                TransactionEntity(id = "tx-6", userId = "demo-user", categoryId = "cat-shop", type = "expense", amount = 4900.0, date = "2026-11-10", note = "Wireless Headphones", paymentMethod = "upi"),
                TransactionEntity(id = "tx-7", userId = "demo-user", categoryId = "cat-food", tripId = "trip-goa-2026", type = "expense", amount = 6800.0, date = "2026-11-12", note = "Goa Flight Tickets", paymentMethod = "card")
            )
            txDao.insertAll(txs)
        }
    }
}
