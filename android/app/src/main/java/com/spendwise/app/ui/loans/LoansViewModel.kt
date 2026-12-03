package com.spendwise.app.ui.loans

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.spendwise.app.data.model.LoanEntity
import com.spendwise.app.data.model.LoanPaymentEntity
import com.spendwise.app.data.repository.FinanceRepository
import com.spendwise.app.loans.LoanCalcPayment
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.loans.SimpleLoanSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class LoanItemUi(
    val entity: LoanEntity,
    val payments: List<LoanPaymentEntity>,
    val summary: SimpleLoanSummary
)

data class LoansUiState(
    val items: List<LoanItemUi> = emptyList(),
    val totalLoanAmountPaise: Long = 0L,
    val totalPaidPaise: Long = 0L,
    val totalRemainingPaise: Long = 0L,
    val activeLoanCount: Int = 0
)

@HiltViewModel
class LoansViewModel @Inject constructor(
    private val repository: FinanceRepository
) : ViewModel() {

    val uiState: StateFlow<LoansUiState> = combine(
        repository.allLoans,
        repository.allLoanPayments
    ) { loans, payments ->
        val paymentsByLoan = payments.groupBy { it.loanId }
        val items = loans.map { loan ->
            val pays = paymentsByLoan[loan.id].orEmpty().sortedByDescending { it.date }
            val summary = LoanCalculator.calculateSimpleSummary(
                totalAmountPaise = loan.principalPaise,
                status = loan.status,
                payments = pays.map {
                    LoanCalcPayment(
                        id = it.id,
                        date = it.date,
                        amountPaise = it.amountPaise,
                        kind = it.kind,
                        partPaymentMode = it.partPaymentMode,
                        linkedTransactionId = it.linkedTransactionId
                    )
                }
            )
            LoanItemUi(entity = loan, payments = pays, summary = summary)
        }.sortedWith(
            compareBy<LoanItemUi> { it.summary.isClosed }
                .thenByDescending { it.summary.remainingPaise }
        )

        val activeItems = items.filter { !it.summary.isClosed }
        val totalLoan = items.sumOf { it.summary.totalAmountPaise }
        val totalPaid = items.sumOf { it.summary.paidPaise }
        val totalRemaining = activeItems.sumOf { it.summary.remainingPaise }

        LoansUiState(
            items = items,
            totalLoanAmountPaise = totalLoan,
            totalPaidPaise = totalPaid,
            totalRemainingPaise = totalRemaining,
            activeLoanCount = activeItems.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LoansUiState())

    fun saveLoan(loan: LoanEntity) {
        viewModelScope.launch {
            repository.upsertLoan(loan)
        }
    }

    fun deleteLoan(id: String) {
        viewModelScope.launch {
            repository.deleteLoan(id)
        }
    }

    fun recordPayment(
        loan: LoanEntity,
        amountPaise: Long,
        date: String = LocalDate.now().toString(),
        recordExpense: Boolean = true
    ) {
        if (amountPaise <= 0L) return
        viewModelScope.launch {
            repository.recordSimpleLoanPayment(
                loan = loan,
                amountPaise = amountPaise,
                date = date,
                recordExpense = recordExpense
            )
        }
    }

    fun markSettled(
        loan: LoanEntity,
        remainingPaise: Long,
        date: String = LocalDate.now().toString()
    ) {
        viewModelScope.launch {
            repository.markLoanSettled(loan = loan, remainingPaise = remainingPaise, date = date)
        }
    }

    fun deleteLoanPayment(paymentId: String, loanId: String) {
        viewModelScope.launch {
            repository.deleteLoanPayment(paymentId, loanId)
        }
    }
}

class LoansViewModelFactory(private val repository: FinanceRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LoansViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return LoansViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
