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
}
