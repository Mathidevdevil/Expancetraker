package com.spendwise.app.ui.loans

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spendwise.app.data.model.LoanEntity
import com.spendwise.app.data.model.LoanPaymentEntity
import com.spendwise.app.data.repository.FinanceRepository
import com.spendwise.app.loans.LoanCalcInput
import com.spendwise.app.loans.LoanCalcPayment
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.loans.LoanReminderWorker
import com.spendwise.app.loans.LoanSummary
import com.spendwise.app.loans.PartPaymentMode
import com.spendwise.app.loans.RateChange
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import javax.inject.Inject

data class LoanItemUi(
    val entity: LoanEntity,
    val calcInput: LoanCalcInput,
    val payments: List<LoanPaymentEntity>,
    val summary: LoanSummary
)

data class UpcomingEmiItem(
    val loan: LoanEntity,
    val dueDate: String,
    val amountPaise: Long,
    val isOverdue: Boolean
)

data class LoansUiState(
    val items: List<LoanItemUi> = emptyList(),
    val totalOutstandingPaise: Long = 0L,
    val totalMonthlyEmiPaise: Long = 0L,
    val activeLoanCount: Int = 0,
    val monthlyIncomePaise: Long = 0L,
    val emiToIncomePercent: Double? = null,
    val upcomingEmis: List<UpcomingEmiItem> = emptyList(),
    val autoMarkEmiPaid: Boolean = false
)

@HiltViewModel
class LoansViewModel @Inject constructor(
    private val repository: FinanceRepository
) : ViewModel() {

    val uiState: StateFlow<LoansUiState> = combine(
        repository.allLoans,
        repository.allLoanPayments,
        repository.transactionsWithDetails,
        repository.autoMarkEmiPaid
    ) { loans, payments, txDetails, autoMark ->
        val today = LocalDate.now()
        val monthPrefix = today.toString().substring(0, 7) // yyyy-MM
        val horizonDate = today.plusDays(30).toString()

        val paymentsByLoan = payments.groupBy { it.loanId }
        val items = loans.map { loan ->
            val pays = paymentsByLoan[loan.id].orEmpty().sortedByDescending { it.date }
            val input = loan.toCalcInput()
            val summary = LoanCalculator.calculateSummary(
                loan = input,
                payments = pays.map {
                    LoanCalcPayment(
                        id = it.id,
                        date = it.date,
                        amountPaise = it.amountPaise,
                        kind = it.kind,
                        partPaymentMode = it.partPaymentMode,
                        linkedTransactionId = it.linkedTransactionId
                    )
                },
                today = today
            )
            LoanItemUi(entity = loan, calcInput = input, payments = pays, summary = summary)
        }.sortedWith(compareBy<LoanItemUi> { it.summary.isClosed }.thenBy { it.summary.nextDueDate ?: "9999-99-99" })

        val activeItems = items.filter { !it.summary.isClosed }
        val totalOutstanding = activeItems.sumOf { it.summary.outstandingPaise }
        val totalMonthlyEmi = activeItems.sumOf { it.summary.effectiveEmiPaise }

        val monthlyIncomeRupees = txDetails
            .distinctBy { it.transaction.id }
            .filter {
                it.transaction.type.trim().equals("income", ignoreCase = true) &&
                    it.transaction.date.startsWith(monthPrefix)
            }
            .sumOf { it.transaction.amount }
        val monthlyIncomePaise = Math.round(monthlyIncomeRupees * 100.0)
        val emiPct = if (monthlyIncomePaise > 0L) {
            (totalMonthlyEmi.toDouble() / monthlyIncomePaise.toDouble()) * 100.0
        } else {
            null
        }

        val upcoming = activeItems.mapNotNull { item ->
            val nextDue = item.summary.nextDueDate ?: return@mapNotNull null
            if (nextDue <= horizonDate && item.summary.nextDueAmountPaise > 0L) {
                UpcomingEmiItem(
                    loan = item.entity,
                    dueDate = nextDue,
                    amountPaise = item.summary.nextDueAmountPaise,
                    isOverdue = item.summary.isOverdue
                )
            } else {
                null
            }
        }.sortedBy { it.dueDate }

        LoansUiState(
            items = items,
            totalOutstandingPaise = totalOutstanding,
            totalMonthlyEmiPaise = totalMonthlyEmi,
            activeLoanCount = activeItems.size,
            monthlyIncomePaise = monthlyIncomePaise,
            emiToIncomePercent = emiPct,
            upcomingEmis = upcoming,
            autoMarkEmiPaid = autoMark
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LoansUiState())

    fun saveLoan(loan: LoanEntity, appContext: Context? = null) {
        viewModelScope.launch {
            repository.upsertLoan(loan)
            if (loan.reminderEnabled && appContext != null) {
                LoanReminderWorker.scheduleDaily9Am(appContext)
            }
        }
    }

    fun deleteLoan(id: String) {
        viewModelScope.launch {
            repository.deleteLoan(id)
        }
    }

    private val inFlightPaymentKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun markEmiPaid(
        loan: LoanEntity,
        amountPaise: Long,
        date: String = LocalDate.now().toString(),
        paymentMethod: String = loan.paymentMethod
    ) {
        val key = "${loan.id}|$date|$amountPaise"
        if (!inFlightPaymentKeys.add(key)) return
        viewModelScope.launch {
            try {
                repository.markEmiPaid(loan, amountPaise, date, paymentMethod)
            } finally {
                inFlightPaymentKeys.remove(key)
            }
        }
    }

    fun addPartPayment(
        loan: LoanEntity,
        amountPaise: Long,
        date: String,
        mode: PartPaymentMode
    ) {
        viewModelScope.launch {
            repository.addPartPayment(loan, amountPaise, date, mode)
        }
    }

    fun forecloseLoan(
        loan: LoanEntity,
        amountPaise: Long,
        date: String = LocalDate.now().toString()
    ) {
        viewModelScope.launch {
            repository.forecloseLoan(loan, amountPaise, date)
        }
    }

    fun deleteLoanPayment(paymentId: String, loanId: String) {
        viewModelScope.launch {
            repository.deleteLoanPayment(paymentId, loanId)
        }
    }

    fun setAutoMarkEmiPaid(enabled: Boolean) {
        repository.setAutoMarkEmiPaid(enabled)
        if (enabled) {
            viewModelScope.launch {
                repository.autoMarkDueEmisIfEnabled()
            }
        }
    }

    companion object {
        fun encodeRateChanges(changes: List<RateChange>): String? {
            if (changes.isEmpty()) return null
            val arr = JSONArray()
            changes.forEach { rc ->
                arr.put(JSONObject().apply {
                    put("effectiveDate", rc.effectiveDate)
                    put("rateBps", rc.rateBps)
                })
            }
            return arr.toString()
        }

        fun decodeRateChanges(json: String?): List<RateChange> {
            if (json.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(json)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val d = obj.optString("effectiveDate")
                        val r = obj.optInt("rateBps", -1)
                        if (d.isNotBlank() && r >= 0) add(RateChange(d, r))
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

fun LoanEntity.toCalcInput(): LoanCalcInput = LoanCalcInput(
    id = id,
    name = name,
    lender = lender,
    type = type,
    principalPaise = principalPaise,
    interestRateBps = interestRateBps,
    tenureMonths = tenureMonths,
    startDate = startDate,
    emiAmountPaise = emiAmountPaise,
    isCustomEmi = isCustomEmi,
    emiDueDay = emiDueDay,
    status = status,
    rateChanges = LoansViewModel.decodeRateChanges(rateChangesJson)
)

class LoansViewModelFactory(private val repository: FinanceRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LoansViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return LoansViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
