package com.spendwise.app.util

import com.spendwise.app.data.model.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

class FinanceCalculatorTest {

    @Test
    fun deduplicatesTransactionsAndEliminatesDoubleCounting() {
        val inc = TransactionEntity(
            id = "tx-1",
            userId = "u1",
            categoryId = "cat-sal",
            type = "Income",
            amount = 50000.10,
            date = "2026-12-01"
        )
        val exp = TransactionEntity(
            id = "tx-2",
            userId = "u1",
            categoryId = "cat-food",
            type = "expense",
            amount = 250.55,
            date = "2026-12-01T00:05:00Z"
        )
        val unknownType = TransactionEntity(
            id = "tx-3",
            userId = "u1",
            type = "transfer_unknown",
            amount = 9999.0,
            date = "2026-12-01"
        )

        val totals = FinanceCalculator.computeTotals(listOf(inc, exp, inc.copy(), unknownType))
        assertEquals(50000.10, totals.income, 0.001)
        assertEquals(250.55, totals.expense, 0.001)
        assertEquals(49749.55, totals.net, 0.001)
    }

    @Test
    fun monthlyFlowBucketsByYearAndMonthWithoutPreviousYearCollision() {
        val dec2025 = TransactionEntity(
            id = "old-dec",
            userId = "u1",
            type = "income",
            amount = 10000.0,
            date = "2025-12-15"
        )
        val dec2026 = TransactionEntity(
            id = "new-dec",
            userId = "u1",
            type = "income",
            amount = 50000.0,
            date = "2026-12-01"
        )

        val buckets = FinanceCalculator.computeMonthlyFlow6Months(
            listOf(dec2025, dec2026, dec2026.copy()),
            YearMonth.of(2026, 12)
        )
        val decBucket = buckets.first { it.yearMonthKey == "2026-12" }
        assertEquals(50000.0, decBucket.income, 0.001)
    }

    @Test
    fun overviewBudgetAndTripTotalsAgreeInPaise() {
        val f1 = TransactionEntity(id = "f1", userId = "u1", categoryId = "cat-food", tripId = "tr-1", type = "expense", amount = 0.1, date = "2026-12-01")
        val f2 = TransactionEntity(id = "f2", userId = "u1", categoryId = "cat-food", tripId = "tr-1", type = "expense", amount = 0.2, date = "2026-12-01")
        val inc = TransactionEntity(id = "i1", userId = "u1", categoryId = "cat-sal", type = "income", amount = 1000.0, date = "2026-12-01")

        val dash = FinanceCalculator.computeDashboardSummary(listOf(f1, f2, inc), 2026, 12)
        val budgets = FinanceCalculator.computeBudgetSpentByCategory(listOf(f1, f2, inc), 2026, 12)
        val tripSpent = FinanceCalculator.computeTripSpent(listOf(f1, f2, inc), "tr-1")

        assertEquals(0.3, dash.monthlyExpense, 0.0001)
        assertEquals(0.3, budgets["cat-food"] ?: 0.0, 0.0001)
        assertEquals(0.3, tripSpent, 0.0001)
        assertEquals(999.7, dash.totalBalance, 0.0001)
    }

    @Test
    fun editingTransactionReplacesValuesWithoutDoubleCounting() {
        val original = TransactionEntity(
            id = "tx-edit-1",
            userId = "u1",
            categoryId = "cat-food",
            tripId = "tr-1",
            type = "expense",
            amount = 500.0,
            date = "2026-12-01"
        )
        // Step 1: edit amount & category in-place
        val updatedExpense = original.copy(amount = 800.0, categoryId = "cat-shopping")
        val afterAmountEdit = listOf(updatedExpense)
        val dash1 = FinanceCalculator.computeDashboardSummary(afterAmountEdit, 2026, 12)
        val budgets1 = FinanceCalculator.computeBudgetSpentByCategory(afterAmountEdit, 2026, 12)
        assertEquals(800.0, dash1.monthlyExpense, 0.001)
        assertEquals(0.0, dash1.monthlyIncome, 0.001)
        assertEquals(0.0, budgets1["cat-food"] ?: 0.0, 0.001)
        assertEquals(800.0, budgets1["cat-shopping"] ?: 0.0, 0.001)

        // Step 2: switch type from expense to income and clear tripId
        val switchedToIncome = updatedExpense.copy(type = "income", categoryId = "cat-salary", tripId = null, amount = 1200.0)
        val afterSwitch = listOf(switchedToIncome)
        val dash2 = FinanceCalculator.computeDashboardSummary(afterSwitch, 2026, 12)
        val budgets2 = FinanceCalculator.computeBudgetSpentByCategory(afterSwitch, 2026, 12)
        assertEquals(1200.0, dash2.monthlyIncome, 0.001)
        assertEquals(0.0, dash2.monthlyExpense, 0.001)
        assertEquals(1200.0, dash2.totalBalance, 0.001)
        assertEquals(0.0, budgets2["cat-shopping"] ?: 0.0, 0.001)
        assertEquals(0.0, FinanceCalculator.computeTripSpent(afterSwitch, "tr-1"), 0.001)
    }
}
