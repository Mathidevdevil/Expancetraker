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
    val isExceeded: Boolean
)

data class LoanOverviewCardState(
    val totalOutstandingPaise: Long,
    val totalMonthlyEmiPaise: Long,
    val nextDueDate: String?,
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
        // Automatically sync latest cloud data when opening the dashboard
        viewModelScope.launch {
            repository.syncFromCloud()
        }

        // Check for over-the-air app updates on launch
        checkForAppUpdates()

        val calendar = Calendar.getInstance()
        val currentMonth = calendar.get(Calendar.MONTH) + 1
        val currentYear = calendar.get(Calendar.YEAR)

        viewModelScope.launch {
            combine(
                repository.transactionsWithDetails,
                repository.allCategories,
                repository.allTrips,
                repository.getBudgetsForMonth(currentMonth, currentYear),
                repository.userProfile
            ) { txs, cats, trips, budgets, profile ->
                var balance = 0.0
                var income = 0.0
                var expense = 0.0
                val catSpendMap = mutableMapOf<String, Double>()

                for (item in txs) {
                    val t = item.transaction
                    if (t.type == "income") {
                        balance += t.amount
                    } else {
                        balance -= t.amount
                    }

                    // Check if current month
                    // Expected format: YYYY-MM-DD
                    val parts = t.date.split("-")
                    if (parts.size == 3) {
                        val m = parts[1].toIntOrNull()
                        val y = parts[0].toIntOrNull()
                        if (m == currentMonth && y == currentYear) {
                            if (t.type == "income") {
                                income += t.amount
                            } else {
                                expense += t.amount
                                t.categoryId?.let { cId ->
                                    catSpendMap[cId] = (catSpendMap[cId] ?: 0.0) + t.amount
                                }
                            }
                        }
                    }
                }

                val catMap = cats.associateBy { it.id }
                val topCats = catSpendMap.map { (catId, amt) ->
                    CategorySpend(
                        category = catMap[catId],
                        amount = amt,
                        percentage = if (expense > 0) ((amt / expense) * 100).toFloat() else 0f
                    )
                }.sortedByDescending { it.amount }.take(5)

                // Budget alerts at 80% and 100%
                val alerts = mutableListOf<BudgetAlert>()
                for (b in budgets) {
                    val spent = catSpendMap[b.categoryId] ?: 0.0
                    val pct = if (b.amount > 0) ((spent / b.amount) * 100).toFloat() else 0f
                    if (pct >= 80f) {
                        alerts.add(
                            BudgetAlert(
                                categoryName = catMap[b.categoryId]?.name ?: "Category",
                                percent = pct,
                                spent = spent,
                                budget = b.amount,
                                isExceeded = pct >= 100f
                            )
                        )
                    }
                }

                val baseState = DashboardUiState(
                    totalBalance = balance,
                    monthlyIncome = income,
                    monthlyExpense = expense,
                    currencySymbol = repository.selectedCurrencySymbol,
                    recentTransactions = txs.take(6),
                    topCategories = topCats,
                    activeTrips = trips.take(2),
                    budgetAlerts = alerts,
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
                    val today = java.time.LocalDate.now()
                    val paysByLoan = pays.groupBy { it.loanId }
                    val summaries = loans.map { loan ->
                        val loanPays = paysByLoan[loan.id].orEmpty().map {
                            LoanCalcPayment(it.id, it.date, it.amountPaise, it.kind, it.partPaymentMode, it.linkedTransactionId)
                        }
                        LoanCalculator.calculateSummary(
                            loan = LoanCalcInput(
                                id = loan.id,
                                name = loan.name,
                                lender = loan.lender,
                                type = loan.type,
                                principalPaise = loan.principalPaise,
                                interestRateBps = loan.interestRateBps,
                                tenureMonths = loan.tenureMonths,
                                startDate = loan.startDate,
                                emiAmountPaise = loan.emiAmountPaise,
                                isCustomEmi = loan.isCustomEmi,
                                emiDueDay = loan.emiDueDay,
                                status = loan.status,
                                rateChanges = LoansViewModel.decodeRateChanges(loan.rateChangesJson)
                            ),
                            payments = loanPays,
                            today = today
                        )
                    }
                    val activeSummaries = summaries.filter { !it.isClosed }
                    val totalOutstanding = activeSummaries.sumOf { it.outstandingPaise }
                    val totalEmi = activeSummaries.sumOf { it.effectiveEmiPaise }
                    val nextDue = activeSummaries.mapNotNull { it.nextDueDate }.minOrNull()
                    baseState.copy(
                        loanOverview = LoanOverviewCardState(
                            totalOutstandingPaise = totalOutstanding,
                            totalMonthlyEmiPaise = totalEmi,
                            nextDueDate = nextDue,
                            loanCount = loans.size
                        )
                    )
                }
            }.collect { state ->
                _uiState.value = state
            }
        }
    }

    fun initLoansSideEffects(appContext: android.content.Context) {
        viewModelScope.launch {
            repository.autoMarkDueEmisIfEnabled()
            val loans = repository.allLoans.first()
            if (loans.any { it.reminderEnabled }) {
                LoanReminderWorker.scheduleDaily9Am(appContext)
            }
        }
    }

    val themeMode: StateFlow<String> = repository.themeMode
    val voiceLanguage: StateFlow<String> = repository.voiceLanguage

    val isLoggedIn: Boolean
        get() = repository.isLoggedIn

    fun logout() {
        repository.logout()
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
            updateManager.downloadAndInstallApk(update.apkUrl)
        }
    }

    fun dismissUpdate() {
        _availableUpdate.value = null
        updateManager.resetState()
    }
}
