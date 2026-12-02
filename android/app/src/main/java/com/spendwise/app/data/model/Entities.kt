package com.spendwise.app.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.util.UUID

enum class SyncStatus {
    SYNCED,
    PENDING_INSERT,
    PENDING_UPDATE,
    PENDING_DELETE
}

@Serializable
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @SerialName("user_id") val userId: String? = null,
    val name: String,
    val type: String, // "expense" | "income"
    val icon: String = "Tag",
    val color: String = "#6366F1",
    @SerialName("is_default") val isDefault: Boolean = false,
    @SerialName("created_at") val createdAt: String = "",
    @Transient val syncStatus: SyncStatus = SyncStatus.SYNCED
)

@Serializable
@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @SerialName("user_id") val userId: String,
    val destination: String,
    @SerialName("start_date") val startDate: String, // YYYY-MM-DD
    @SerialName("end_date") val endDate: String,   // YYYY-MM-DD
    val budget: Double = 0.0,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @Transient val syncStatus: SyncStatus = SyncStatus.SYNCED
)

@Serializable
@Entity(tableName = "transactions")
data class TransactionEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @SerialName("user_id") val userId: String,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("trip_id") val tripId: String? = null,
    val type: String, // "expense" | "income"
    val amount: Double,
    val date: String, // YYYY-MM-DD
    val note: String? = null,
    @SerialName("payment_method") val paymentMethod: String = "upi", // cash, upi, card, bank_transfer, net_banking
    @SerialName("created_at") val createdAt: String = "",
    @Transient val syncStatus: SyncStatus = SyncStatus.SYNCED
)

@Serializable
@Entity(
    tableName = "budgets",
    indices = [
        Index(
            name = "index_budgets_user_cat_month_start",
            value = ["userId", "categoryId", "monthStart"],
            unique = true
        )
    ]
)
data class BudgetEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @SerialName("user_id") val userId: String,
    @SerialName("category_id") val categoryId: String,
    val month: Int, // 1-12
    val year: Int,
    @SerialName("month_start") val monthStart: String = "", // YYYY-MM-01
    @SerialName("repeat_monthly") val repeatMonthly: Boolean = true,
    val amount: Double = 0.0,
    @SerialName("created_at") val createdAt: String = "",
    @Transient val syncStatus: SyncStatus = SyncStatus.SYNCED
)

@Serializable
@Entity(
    tableName = "monthly_budget_plans",
    indices = [
        Index(
            name = "index_monthly_budget_plans_user_month",
            value = ["userId", "month"],
            unique = true
        )
    ]
)
data class MonthlyBudgetPlanEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @SerialName("user_id") val userId: String,
    val month: String, // YYYY-MM-01
    @SerialName("total_amount_paise") val totalAmountPaise: Long = 0L,
    @SerialName("created_at") val createdAt: String = "",
    @Transient val syncStatus: SyncStatus = SyncStatus.SYNCED
) {
    val totalAmount: Double
        get() = totalAmountPaise / 100.0
}

@Serializable
data class MonthlyBudgetPlanRemoteDto(
    val id: String,
    @SerialName("user_id") val userId: String,
    val month: String,
    @SerialName("total_amount") val totalAmount: Double,
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
@Entity(
    tableName = "budget_alert_logs",
    indices = [
        Index(
            name = "index_budget_alert_logs_unique",
            value = ["userId", "categoryId", "monthStart", "threshold"],
            unique = true
        )
    ]
)
data class BudgetAlertLogEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @SerialName("user_id") val userId: String,
    @SerialName("category_id") val categoryId: String,
    @SerialName("month_start") val monthStart: String, // YYYY-MM-01
    val threshold: Int, // 80 or 100
    @SerialName("triggered_at") val triggeredAt: String = "",
    @Transient val syncStatus: SyncStatus = SyncStatus.SYNCED
)

data class TransactionWithDetails(
    val transaction: TransactionEntity,
    val category: CategoryEntity?,
    val trip: TripEntity?
)

@Serializable
@Entity(tableName = "loans")
data class LoanEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @SerialName("user_id") val userId: String,
    val name: String,
    val lender: String,
    val type: String = "Personal", // Home, Car, Personal, Education, Credit card EMI, Gold, Other
    @SerialName("principal_paise") val principalPaise: Long,
    @SerialName("interest_rate_bps") val interestRateBps: Int,
    @SerialName("tenure_months") val tenureMonths: Int,
    @SerialName("start_date") val startDate: String, // YYYY-MM-DD
    @SerialName("emi_amount_paise") val emiAmountPaise: Long,
    @SerialName("is_custom_emi") val isCustomEmi: Boolean = false,
    @SerialName("emi_due_day") val emiDueDay: Int = 5,
    @SerialName("payment_method") val paymentMethod: String = "bank_transfer",
    val status: String = "Active", // Active | Closed
    @SerialName("reminder_enabled") val reminderEnabled: Boolean = false,
    @SerialName("auto_mark_paid") val autoMarkPaid: Boolean = false,
    @SerialName("rate_changes_json") val rateChangesJson: String? = null,
    val notes: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @Transient val syncStatus: SyncStatus = SyncStatus.SYNCED
)

@Serializable
@Entity(tableName = "loan_payments")
data class LoanPaymentEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    @SerialName("user_id") val userId: String,
    @SerialName("loan_id") val loanId: String,
    val date: String, // YYYY-MM-DD
    @SerialName("amount_paise") val amountPaise: Long,
    val kind: String = "EMI", // EMI | Part-payment | Foreclosure
    @SerialName("part_payment_mode") val partPaymentMode: String? = null, // reduce_tenure | reduce_emi
    @SerialName("linked_transaction_id") val linkedTransactionId: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @Transient val syncStatus: SyncStatus = SyncStatus.SYNCED
)
