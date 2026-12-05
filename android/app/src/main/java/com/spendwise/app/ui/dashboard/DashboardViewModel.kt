package com.spendwise.app.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spendwise.app.data.model.*
import com.spendwise.app.data.remote.AppUpdateInfo
import com.spendwise.app.data.remote.SupabaseClientProvider
import com.spendwise.app.data.remote.UpdateDownloadState
import com.spendwise.app.data.remote.UpdateManager
import com.spendwise.app.data.repository.FinanceRepository
import com.spendwise.app.data.repository.UserProfile
import com.spendwise.app.loans.LoanCalcInput
import com.spendwise.app.loans.LoanCalcPayment
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.loans.LoanReminderWorker
import com.spendwise.app.ui.loans.LoansViewModel
import com.spendwise.app.ui.theme.AppThemeId
import com.spendwise.app.util.FinanceCalculator
import com.spendwise.app.voice.ParsedVoiceTransaction
import com.spendwise.app.voice.VoiceTransactionParser
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.jan.supabase.gotrue.auth
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.*
import javax.inject.Inject

data class CategorySpend(
    val category: CategoryEntity?,
    val amount: Double,
    val percentage: Float
)

data class BudgetAlert(
    val categoryName: String,
    val percent: Float,
    val spent: Double,
    val budget: Double,
    val overAmount: Double,
    val isExceeded: Boolean
)

data class OverviewBudgetSummaryState(
    val totalLimit: Double = 0.0,
    val totalSpent: Double = 0.0,
    val totalRemaining: Double = 0.0,
    val totalOverAmount: Double = 0.0,
    val overallPercent: Float = 0f,
    val budgetCount: Int = 0
)

data class LoanOverviewCardState(
    val totalLoanPaise: Long,
    val totalPaidPaise: Long,
    val totalRemainingPaise: Long,
    val activeLoanCount: Int,
    val loanCount: Int
)

data class DashboardUiState(
    val totalBalance: Double = 0.0,
    val monthlyIncome: Double = 0.0,
    val monthlyExpense: Double = 0.0,
    val currencySymbol: String = "₹",
    val recentTransactions: List<TransactionWithDetails> = emptyList(),
    val topCategories: List<CategorySpend> = emptyList(),
    val activeTrips: List<TripEntity> = emptyList(),
    val budgetAlerts: List<BudgetAlert> = emptyList(),
    val budgetSummary: OverviewBudgetSummaryState? = null,
    val categories: List<CategoryEntity> = emptyList(),
    val userProfile: UserProfile = UserProfile(),
    val loanOverview: LoanOverviewCardState? = null
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repository: FinanceRepository,
    private val updateManager: UpdateManager,
    private val supabaseProvider: SupabaseClientProvider
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val availableUpdate: StateFlow<AppUpdateInfo?> = _availableUpdate.asStateFlow()

    val updateDownloadState: StateFlow<UpdateDownloadState> = updateManager.downloadState

    init {
        val currentIst = FinanceCalculator.currentIstYearMonth()
        val currentMonth = currentIst.monthValue
        val currentYear = currentIst.year

        // Push pending local edits first, then pull and reconcile remote data & carry over monthly budgets
        viewModelScope.launch {
            repository.syncPendingToCloud()
            repository.ensureLegacyBudgetsMigrated12Months()
            repository.ensureMonthBudgetsInitialized(currentYear, currentMonth)
            repository.evaluateAndLogCurrentMonthBudgetAlerts()
        }

        // Check for over-the-air app updates on launch
        checkForAppUpdates()

        viewModelScope.launch {
            combine(
                repository.transactionsWithDetails,
                repository.allCategories,
                repository.allTrips,
                repository.getBudgetsForMonth(currentMonth, currentYear),
                repository.userProfile
            ) { txs, cats, trips, budgets, profile ->
                val resolvedTxs = txs.map { item ->
                    val resolvedCatId = item.category?.id ?: item.transaction.categoryId
                    if (resolvedCatId != item.transaction.categoryId) {
                        item.transaction.copy(categoryId = resolvedCatId)
                    } else {
                        item.transaction
                    }
                }
                val dashMath = FinanceCalculator.computeDashboardSummary(
                    transactions = resolvedTxs,
                    targetYear = currentYear,
                    targetMonth = currentMonth
                )
                val balance = dashMath.totalBalance
                val income = dashMath.monthlyIncome
                val expense = dashMath.monthlyExpense
                val catSpendMap = dashMath.categorySpendById

                val catMap = cats.associateBy { it.id }
                val topCats = catSpendMap.map { (catId, amt) ->
                    CategorySpend(
                        category = catMap[catId],
                        amount = amt,
                        percentage = if (expense > 0) ((amt / expense) * 100).toFloat() else 0f
                    )
                }.sortedByDescending { it.amount }.take(5)

                val budgetAgg = FinanceCalculator.computeMonthlyBudgets(
                    budgets = budgets,
                    transactions = resolvedTxs,
                    targetYear = currentYear,
                    targetMonth = currentMonth
                )

                // Current IST month budget threshold alerts (80% warning & 100%+ over)
                val alerts = budgetAgg.items
                    .filter { it.isWarning || it.isExceeded || it.isOverBudget }
                    .map { item ->
                        BudgetAlert(
                            categoryName = catMap[item.budget.categoryId]?.name ?: "Category",
                            percent = item.percent,
                            spent = item.spent,
                            budget = item.limit,
                            overAmount = item.overAmount,
                            isExceeded = item.isExceeded || item.isOverBudget
                        )
                    }

                val budgetSummary = if (budgetAgg.items.isNotEmpty()) {
                    OverviewBudgetSummaryState(
                        totalLimit = budgetAgg.totalLimit,
                        totalSpent = budgetAgg.totalSpent,
                        totalRemaining = budgetAgg.totalRemaining,
                        totalOverAmount = budgetAgg.totalOverAmount,
                        overallPercent = budgetAgg.overallPercent,
                        budgetCount = budgetAgg.items.size
                    )
                } else null

                val baseState = DashboardUiState(
                    totalBalance = balance,
                    monthlyIncome = income,
                    monthlyExpense = expense,
                    currencySymbol = repository.selectedCurrencySymbol,
                    recentTransactions = txs.take(6),
                    topCategories = topCats,
                    activeTrips = trips.take(2),
                    budgetAlerts = alerts,
                    budgetSummary = budgetSummary,
                    categories = cats,
                    userProfile = profile
                )
                baseState
            }.combine(
                combine(repository.allLoans, repository.allLoanPayments) { loans, pays -> loans to pays }
            ) { baseState, (loans, pays) ->
                if (loans.isEmpty()) {
                    baseState.copy(loanOverview = null)
                } else {
                    val paysByLoan = pays.groupBy { it.loanId }
                    val summaries = loans.map { loan ->
                        val loanPays = paysByLoan[loan.id].orEmpty().map {
                            LoanCalcPayment(it.id, it.date, it.amountPaise, it.kind, it.partPaymentMode, it.linkedTransactionId)
                        }
                        LoanCalculator.calculateSimpleSummary(
                            totalAmountPaise = loan.principalPaise,
                            status = loan.status,
                            payments = loanPays
                        )
                    }
                    val activeSummaries = summaries.filter { !it.isClosed }
                    val totalLoan = summaries.sumOf { it.totalAmountPaise }
                    val totalPaid = summaries.sumOf { it.paidPaise }
                    val totalRemaining = activeSummaries.sumOf { it.remainingPaise }
                    baseState.copy(
                        loanOverview = LoanOverviewCardState(
                            totalLoanPaise = totalLoan,
                            totalPaidPaise = totalPaid,
                            totalRemainingPaise = totalRemaining,
                            activeLoanCount = activeSummaries.size,
                            loanCount = loans.size
                        )
                    )
                }
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    fun initLoansSideEffects(@Suppress("UNUSED_PARAMETER") appContext: android.content.Context) {
        // Simplified Loan Tracker does not run automatic EMI expenses or EMI reminders.
    }

    val themeId: StateFlow<AppThemeId> = repository.themeId
    val themeMode: StateFlow<String> = repository.themeMode
    val voiceLanguage: StateFlow<String> = repository.voiceLanguage

    val isLoggedIn: Boolean
        get() = repository.isLoggedIn

    fun logout() {
        repository.logout()
    }

    fun setThemeId(themeId: AppThemeId) {
        repository.setThemeId(themeId)
    }

    fun setThemeMode(mode: String) {
        repository.setThemeMode(mode)
    }

    fun setVoiceLanguage(languageTag: String) {
        repository.setVoiceLanguage(languageTag)
    }

    suspend fun parseVoiceTranscript(transcript: String): ParsedVoiceTransaction {
        val accessToken = if (supabaseProvider.isConfigured) {
            runCatching { supabaseProvider.getClient().auth.currentSessionOrNull()?.accessToken }.getOrNull()
        } else {
            null
        }
        return VoiceTransactionParser.parseWithOptionalSmartFallback(
            transcript = transcript,
            categories = _uiState.value.categories,
            supabaseUrl = supabaseProvider.supabaseUrl,
            supabaseKey = supabaseProvider.supabaseKey,
            accessToken = accessToken
        )
    }

    fun updateProfile(name: String, email: String, initials: String? = null) {
        repository.updateProfile(name, email, initials)
    }

    fun quickAddExpense(
        amount: Double,
        categoryId: String?,
        tripId: String?,
        paymentMethod: String,
        note: String?,
        date: String = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
        type: String = "expense"
    ) {
        viewModelScope.launch {
            repository.quickAddExpense(amount, categoryId, tripId, paymentMethod, note, date = date, type = type)
        }
    }

    fun updateTransaction(transaction: TransactionEntity) {
        viewModelScope.launch {
            repository.updateTransaction(transaction)
        }
    }

    fun addCategory(name: String, type: String, icon: String, color: String) {
        viewModelScope.launch {
            val cat = CategoryEntity(
                userId = repository.getEffectiveUserId(),
                name = name.trim(),
                type = type,
                icon = icon,
                color = color,
                isDefault = false,
                syncStatus = SyncStatus.PENDING_INSERT
            )
            repository.insertCategory(cat)
        }
    }

    fun checkForAppUpdates() {
        viewModelScope.launch {
            try {
                val update = updateManager.checkForUpdate()
                _availableUpdate.value = update
            } catch (e: Exception) {
                // Silently ignore update check errors on background check
            }
        }
    }

    fun startUpdateDownload() {
        val update = _availableUpdate.value ?: return
        viewModelScope.launch {
            updateManager.downloadAndInstallApk(update.apkUrl, update.sha256)
        }
    }

    fun dismissUpdate() {
        _availableUpdate.value = null
        updateManager.resetState()
    }
}
