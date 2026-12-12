package com.spendwise.app.data.local

import androidx.room.*
import com.spendwise.app.data.model.*
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories WHERE syncStatus != 'PENDING_DELETE' ORDER BY name ASC")
    fun getAllCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories WHERE id = :id LIMIT 1")
    suspend fun getCategoryById(id: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Query("UPDATE categories SET syncStatus = 'PENDING_DELETE' WHERE id = :id")
    suspend fun markForDeletion(id: String)

    @Query("DELETE FROM categories WHERE (isDefault = 1 AND id NOT LIKE 'cat-%') OR id IN (SELECT c1.id FROM categories c1 JOIN categories c2 ON LOWER(TRIM(c1.name)) = LOWER(TRIM(c2.name)) AND c1.type = c2.type AND c1.id != c2.id WHERE c2.id LIKE 'cat-%' AND c1.id NOT LIKE 'cat-%')")
    suspend fun cleanLegacyCategories()

    @Query("UPDATE budgets SET categoryId = :newId WHERE categoryId = :oldId")
    suspend fun migrateBudgetCategoryIds(oldId: String, newId: String)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM categories WHERE isDefault = 0 AND id NOT LIKE 'cat-%'")
    suspend fun clearCustomCategories()

    @Query("SELECT * FROM categories WHERE syncStatus IN ('PENDING_INSERT', 'PENDING_UPDATE')")
    suspend fun getPendingSyncCategories(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun getPendingDeleteCategories(): List<CategoryEntity>

    @Query("UPDATE categories SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE syncStatus != 'PENDING_DELETE' ORDER BY date DESC, createdAt DESC")
    fun getAllTransactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE syncStatus != 'PENDING_DELETE' AND tripId = :tripId ORDER BY date DESC")
    fun getTransactionsForTrip(tripId: String): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionById(id: String): TransactionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(transaction: TransactionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(transactions: List<TransactionEntity>)

    @Query("UPDATE transactions SET syncStatus = 'PENDING_DELETE' WHERE id = :id")
    suspend fun markForDeletion(id: String)

    @Query("UPDATE transactions SET categoryId = :newId WHERE categoryId = :oldId")
    suspend fun migrateCategoryIds(oldId: String, newId: String)

    @Query("DELETE FROM transactions WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM transactions")
    suspend fun clearAllTransactions()

    @Query("SELECT * FROM transactions WHERE syncStatus IN ('PENDING_INSERT', 'PENDING_UPDATE')")
    suspend fun getPendingSyncTransactions(): List<TransactionEntity>

    @Query("SELECT * FROM transactions WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun getPendingDeleteTransactions(): List<TransactionEntity>

    @Query("SELECT id FROM transactions WHERE syncStatus = 'SYNCED'")
    suspend fun getSyncedIds(): List<String>

    @Query("DELETE FROM transactions WHERE syncStatus = 'SYNCED' AND id IN (:ids)")
    suspend fun deleteSyncedByIds(ids: List<String>)

    @Query("UPDATE transactions SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)
}

@Dao
interface BudgetDao {
    @Query("SELECT * FROM budgets WHERE syncStatus != 'PENDING_DELETE' AND (monthStart = :monthStart OR (monthStart = '' AND month = :month AND year = :year))")
    fun getBudgetsForMonth(month: Int, year: Int, monthStart: String = "%04d-%02d-01".format(java.util.Locale.US, year, month)): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets WHERE syncStatus != 'PENDING_DELETE' AND (monthStart = :monthStart OR (monthStart = '' AND month = :month AND year = :year))")
    suspend fun getBudgetsForMonthOnce(month: Int, year: Int, monthStart: String = "%04d-%02d-01".format(java.util.Locale.US, year, month)): List<BudgetEntity>

    @Query("SELECT * FROM budgets WHERE syncStatus != 'PENDING_DELETE'")
    fun getAllBudgets(): Flow<List<BudgetEntity>>

    @Query("SELECT * FROM budgets WHERE syncStatus != 'PENDING_DELETE'")
    suspend fun getAllBudgetsOnce(): List<BudgetEntity>

    @Query("SELECT * FROM budgets WHERE categoryId = :categoryId AND (monthStart = :monthStart OR (monthStart = '' AND month = :month AND year = :year)) AND syncStatus != 'PENDING_DELETE' LIMIT 1")
    suspend fun getBudgetForCategoryAndPeriod(categoryId: String, month: Int, year: Int, monthStart: String = "%04d-%02d-01".format(java.util.Locale.US, year, month)): BudgetEntity?

    @Query("SELECT * FROM budgets WHERE categoryId = :categoryId AND monthStart > :afterMonthStart AND syncStatus != 'PENDING_DELETE'")
    suspend fun getFutureBudgetsForCategory(categoryId: String, afterMonthStart: String): List<BudgetEntity>

    @Query("SELECT * FROM budgets WHERE monthStart > :afterMonthStart AND syncStatus != 'PENDING_DELETE'")
    suspend fun getFutureBudgetsAfter(afterMonthStart: String): List<BudgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(budget: BudgetEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(budgets: List<BudgetEntity>)

    @Query("UPDATE budgets SET syncStatus = 'PENDING_DELETE' WHERE id = :id")
    suspend fun markForDeletion(id: String)

    @Query("DELETE FROM budgets WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM budgets")
    suspend fun clearAllBudgets()

    @Query("SELECT * FROM budgets WHERE syncStatus IN ('PENDING_INSERT', 'PENDING_UPDATE')")
    suspend fun getPendingSyncBudgets(): List<BudgetEntity>

    @Query("SELECT * FROM budgets WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun getPendingDeleteBudgets(): List<BudgetEntity>

    @Query("SELECT id FROM budgets WHERE syncStatus = 'SYNCED'")
    suspend fun getSyncedIds(): List<String>

    @Query("DELETE FROM budgets WHERE syncStatus = 'SYNCED' AND id IN (:ids)")
    suspend fun deleteSyncedByIds(ids: List<String>)

    @Query("UPDATE budgets SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)
}

@Dao
interface TripDao {
    @Query("SELECT * FROM trips WHERE syncStatus != 'PENDING_DELETE' ORDER BY startDate DESC")
    fun getAllTrips(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :id LIMIT 1")
    suspend fun getTripById(id: String): TripEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(trip: TripEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(trips: List<TripEntity>)

    @Query("UPDATE trips SET syncStatus = 'PENDING_DELETE' WHERE id = :id")
    suspend fun markForDeletion(id: String)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM trips")
    suspend fun clearAllTrips()

    @Query("SELECT * FROM trips WHERE syncStatus IN ('PENDING_INSERT', 'PENDING_UPDATE')")
    suspend fun getPendingSyncTrips(): List<TripEntity>

    @Query("SELECT * FROM trips WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun getPendingDeleteTrips(): List<TripEntity>

    @Query("SELECT id FROM trips WHERE syncStatus = 'SYNCED'")
    suspend fun getSyncedIds(): List<String>

    @Query("DELETE FROM trips WHERE syncStatus = 'SYNCED' AND id IN (:ids)")
    suspend fun deleteSyncedByIds(ids: List<String>)

    @Query("UPDATE trips SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)
}

@Dao
interface LoanDao {
    @Query("SELECT * FROM loans WHERE syncStatus != 'PENDING_DELETE' ORDER BY createdAt DESC")
    fun getAllLoans(): Flow<List<LoanEntity>>

    @Query("SELECT * FROM loans WHERE syncStatus != 'PENDING_DELETE'")
    suspend fun getAllLoansOnce(): List<LoanEntity>

    @Query("SELECT * FROM loans WHERE id = :id LIMIT 1")
    suspend fun getLoanById(id: String): LoanEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(loan: LoanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(loans: List<LoanEntity>)

    @Query("UPDATE loans SET syncStatus = 'PENDING_DELETE' WHERE id = :id")
    suspend fun markForDeletion(id: String)

    @Query("DELETE FROM loans WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM loans")
    suspend fun clearAllLoans()

    @Query("SELECT * FROM loans WHERE syncStatus IN ('PENDING_INSERT', 'PENDING_UPDATE')")
    suspend fun getPendingSyncLoans(): List<LoanEntity>

    @Query("SELECT * FROM loans WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun getPendingDeleteLoans(): List<LoanEntity>

    @Query("SELECT id FROM loans WHERE syncStatus = 'SYNCED'")
    suspend fun getSyncedIds(): List<String>

    @Query("DELETE FROM loans WHERE syncStatus = 'SYNCED' AND id IN (:ids)")
    suspend fun deleteSyncedByIds(ids: List<String>)

    @Query("UPDATE loans SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)
}

@Dao
interface LoanPaymentDao {
    @Query("SELECT * FROM loan_payments WHERE syncStatus != 'PENDING_DELETE' ORDER BY date DESC, createdAt DESC")
    fun getAllLoanPayments(): Flow<List<LoanPaymentEntity>>

    @Query("SELECT * FROM loan_payments WHERE syncStatus != 'PENDING_DELETE' AND loanId = :loanId ORDER BY date ASC, createdAt ASC")
    suspend fun getPaymentsForLoanOnce(loanId: String): List<LoanPaymentEntity>

    @Query("SELECT * FROM loan_payments WHERE linkedTransactionId = :txId LIMIT 1")
    suspend fun getPaymentByLinkedTransactionId(txId: String): LoanPaymentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(payment: LoanPaymentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(payments: List<LoanPaymentEntity>)

    @Query("UPDATE loan_payments SET syncStatus = 'PENDING_DELETE' WHERE id = :id")
    suspend fun markForDeletion(id: String)

    @Query("DELETE FROM loan_payments WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM loan_payments WHERE loanId = :loanId")
    suspend fun deleteByLoanId(loanId: String)

    @Query("DELETE FROM loan_payments")
    suspend fun clearAllLoanPayments()

    @Query("SELECT * FROM loan_payments WHERE syncStatus IN ('PENDING_INSERT', 'PENDING_UPDATE')")
    suspend fun getPendingSyncLoanPayments(): List<LoanPaymentEntity>

    @Query("SELECT * FROM loan_payments WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun getPendingDeleteLoanPayments(): List<LoanPaymentEntity>

    @Query("SELECT id FROM loan_payments WHERE syncStatus = 'SYNCED'")
    suspend fun getSyncedIds(): List<String>

    @Query("DELETE FROM loan_payments WHERE syncStatus = 'SYNCED' AND id IN (:ids)")
    suspend fun deleteSyncedByIds(ids: List<String>)

    @Query("UPDATE loan_payments SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)
}

@Dao
interface BudgetAlertLogDao {
    @Query("SELECT * FROM budget_alert_logs WHERE monthStart = :monthStart")
    fun getAlertLogsForMonth(monthStart: String): Flow<List<BudgetAlertLogEntity>>

    @Query("SELECT * FROM budget_alert_logs WHERE monthStart = :monthStart")
    suspend fun getAlertLogsForMonthOnce(monthStart: String): List<BudgetAlertLogEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(logs: List<BudgetAlertLogEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(log: BudgetAlertLogEntity)

    @Query("SELECT * FROM budget_alert_logs WHERE syncStatus IN ('PENDING_INSERT', 'PENDING_UPDATE')")
    suspend fun getPendingSyncAlertLogs(): List<BudgetAlertLogEntity>

    @Query("UPDATE budget_alert_logs SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)

    @Query("DELETE FROM budget_alert_logs")
    suspend fun clearAllAlertLogs()
}

@Dao
interface MonthlyBudgetPlanDao {
    @Query("SELECT * FROM monthly_budget_plans WHERE syncStatus != 'PENDING_DELETE' AND month = :month LIMIT 1")
    fun getPlanForMonth(month: String): Flow<MonthlyBudgetPlanEntity?>

    @Query("SELECT * FROM monthly_budget_plans WHERE syncStatus != 'PENDING_DELETE' AND month = :month LIMIT 1")
    suspend fun getPlanForMonthOnce(month: String): MonthlyBudgetPlanEntity?

    @Query("SELECT * FROM monthly_budget_plans WHERE syncStatus != 'PENDING_DELETE'")
    fun getAllPlans(): Flow<List<MonthlyBudgetPlanEntity>>

    @Query("SELECT * FROM monthly_budget_plans WHERE syncStatus != 'PENDING_DELETE'")
    suspend fun getAllPlansOnce(): List<MonthlyBudgetPlanEntity>

    @Query("SELECT * FROM monthly_budget_plans WHERE syncStatus != 'PENDING_DELETE' AND month > :afterMonth")
    suspend fun getFuturePlansAfter(afterMonth: String): List<MonthlyBudgetPlanEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(plan: MonthlyBudgetPlanEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(plans: List<MonthlyBudgetPlanEntity>)

    @Query("DELETE FROM monthly_budget_plans WHERE id = :id")
    suspend fun deletePermanently(id: String)

    @Query("DELETE FROM monthly_budget_plans")
    suspend fun clearAllPlans()

    @Query("SELECT * FROM monthly_budget_plans WHERE syncStatus IN ('PENDING_INSERT', 'PENDING_UPDATE')")
    suspend fun getPendingSyncPlans(): List<MonthlyBudgetPlanEntity>

    @Query("SELECT * FROM monthly_budget_plans WHERE syncStatus = 'PENDING_DELETE'")
    suspend fun getPendingDeletePlans(): List<MonthlyBudgetPlanEntity>

    @Query("SELECT id FROM monthly_budget_plans WHERE syncStatus = 'SYNCED'")
    suspend fun getSyncedIds(): List<String>

    @Query("DELETE FROM monthly_budget_plans WHERE syncStatus = 'SYNCED' AND id IN (:ids)")
    suspend fun deleteSyncedByIds(ids: List<String>)

    @Query("UPDATE monthly_budget_plans SET syncStatus = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: String, status: SyncStatus)
}
