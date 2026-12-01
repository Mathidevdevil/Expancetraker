package com.spendwise.app.util

import com.spendwise.app.data.model.BudgetAlertLogEntity
import com.spendwise.app.data.model.BudgetEntity
import com.spendwise.app.data.model.TransactionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun monthlyBudgetsIsolationEditDeleteMoveAndIstBoundaries() {
        val novBills = BudgetEntity(id = "b-nov", userId = "u1", categoryId = "cat-bills", month = 11, year = 2026, monthStart = "2026-11-01", repeatMonthly = true, amount = 5000.0)
        val decBills = BudgetEntity(id = "b-dec", userId = "u1", categoryId = "cat-bills", month = 12, year = 2026, monthStart = "2026-12-01", repeatMonthly = true, amount = 5000.0)
        val tx300 = TransactionEntity(id = "tx-b1", userId = "u1", categoryId = "cat-bills", type = "expense", amount = 300.0, date = "2026-12-05")

        // Add ₹300 in December -> Dec drops by 300, Nov unchanged
        val decAdd = FinanceCalculator.computeMonthlyBudgets(listOf(novBills, decBills), listOf(tx300), 2026, 12)
        val novStay = FinanceCalculator.computeMonthlyBudgets(listOf(novBills, decBills), listOf(tx300), 2026, 11)
        assertEquals(300.0, decAdd.items[0].spent, 0.001)
        assertEquals(4700.0, decAdd.items[0].remaining, 0.001)
        assertEquals(0.0, novStay.items[0].spent, 0.001)
        assertEquals(5000.0, novStay.items[0].remaining, 0.001)

        // Delete restores remaining; edit ₹300 -> ₹500 updates remaining
        assertEquals(5000.0, FinanceCalculator.computeMonthlyBudgets(listOf(decBills), emptyList(), 2026, 12).items[0].remaining, 0.001)
        val decEdit = FinanceCalculator.computeMonthlyBudgets(listOf(decBills), listOf(tx300.copy(amount = 500.0)), 2026, 12)
        assertEquals(4500.0, decEdit.items[0].remaining, 0.001)

        // Move expense from Nov 30 to Dec 1 shifts spent cleanly across months
        val txNov30 = TransactionEntity(id = "move-1", userId = "u1", categoryId = "cat-bills", type = "expense", amount = 750.0, date = "2026-11-30")
        assertEquals(750.0, FinanceCalculator.computeMonthlyBudgets(listOf(novBills, decBills), listOf(txNov30), 2026, 11).items[0].spent, 0.001)
        assertEquals(0.0, FinanceCalculator.computeMonthlyBudgets(listOf(novBills, decBills), listOf(txNov30), 2026, 12).items[0].spent, 0.001)
        val txDec1 = txNov30.copy(date = "2026-12-01")
        assertEquals(0.0, FinanceCalculator.computeMonthlyBudgets(listOf(novBills, decBills), listOf(txDec1), 2026, 11).items[0].spent, 0.001)
        assertEquals(750.0, FinanceCalculator.computeMonthlyBudgets(listOf(novBills, decBills), listOf(txDec1), 2026, 12).items[0].spent, 0.001)

        // 23:59 IST Nov 30 stays November; 00:00 IST Dec 1 (and UTC equivalent 2026-11-30T18:30:00Z) counts in December
        val tx2359 = TransactionEntity(id = "ist-1", userId = "u1", categoryId = "cat-bills", type = "expense", amount = 200.0, date = "2026-11-30T23:59:00+05:30")
        val tx1829Utc = TransactionEntity(id = "ist-2", userId = "u1", categoryId = "cat-bills", type = "expense", amount = 100.0, date = "2026-11-30T18:29:00Z")
        val tx0000Ist = TransactionEntity(id = "ist-3", userId = "u1", categoryId = "cat-bills", type = "expense", amount = 400.0, date = "2026-12-01T00:00:00+05:30")
        val tx1830Utc = TransactionEntity(id = "ist-4", userId = "u1", categoryId = "cat-bills", type = "expense", amount = 150.0, date = "2026-11-30T18:30:00Z")
        val istList = listOf(tx2359, tx1829Utc, tx0000Ist, tx1830Utc)
        assertEquals(300.0, FinanceCalculator.computeMonthlyBudgets(listOf(novBills, decBills), istList, 2026, 11).items[0].spent, 0.001)
        assertEquals(550.0, FinanceCalculator.computeMonthlyBudgets(listOf(novBills, decBills), istList, 2026, 12).items[0].spent, 0.001)
    }

    @Test
    fun recurringCarryOverEditScopesOverStateAndOncePerMonthAlerts() {
        val novBills = BudgetEntity(id = "b-nov", userId = "u1", categoryId = "cat-bills", month = 11, year = 2026, monthStart = "2026-11-01", repeatMonthly = true, amount = 5000.0)
        val novNoRepeat = BudgetEntity(id = "b-nov-nr", userId = "u1", categoryId = "cat-shop", month = 11, year = 2026, monthStart = "2026-11-01", repeatMonthly = false, amount = 2000.0)

        val janCopies = FinanceCalculator.planRecurringMonthBudgets(listOf(novBills, novNoRepeat), 2027, 1, "u1")
        assertEquals(1, janCopies.size)
        assertEquals("cat-bills", janCopies[0].categoryId)
        assertEquals(5000.0, janCopies[0].amount, 0.001)
        assertEquals(0.0, FinanceCalculator.computeMonthlyBudgets(janCopies, emptyList(), 2027, 1).items[0].spent, 0.001)

        // Legacy 12-month seed creates 11 future months preserving existing month
        val decBills = novBills.copy(id = "b-dec", month = 12, year = 2026, monthStart = "2026-12-01")
        assertEquals(11, FinanceCalculator.planLegacyBudgets12Months(listOf(decBills), YearMonth.of(2026, 12), "u1").size)

        // Edit scope: THIS_MONTH_ONLY vs THIS_AND_FUTURE_MONTHS
        val janBills = decBills.copy(id = "b-jan", month = 1, year = 2027, monthStart = "2027-01-01")
        val singleEdit = FinanceCalculator.applyBudgetEditScope(
            allBudgets = listOf(novBills, decBills, janBills),
            categoryId = "cat-bills",
            targetYear = 2026,
            targetMonth = 12,
            newAmount = 6000.0,
            repeatMonthly = true,
            scope = BudgetEditScope.THIS_MONTH_ONLY,
            userId = "u1"
        )
        assertEquals(1, singleEdit.size)
        assertEquals("2026-12-01", singleEdit[0].monthStart)

        val futureEdit = FinanceCalculator.applyBudgetEditScope(
            allBudgets = listOf(novBills, decBills, janBills),
            categoryId = "cat-bills",
            targetYear = 2026,
            targetMonth = 12,
            newAmount = 7000.0,
            repeatMonthly = true,
            scope = BudgetEditScope.THIS_AND_FUTURE_MONTHS,
            userId = "u1"
        )
        assertEquals(2, futureEdit.size)
        assertTrue(futureEdit.all { it.amount == 7000.0 && it.monthStart != "2026-11-01" })

        // Unbudgeted category ignored cleanly; over-budget & once-per-month alerts
        val unbudgeted = TransactionEntity(id = "unb", userId = "u1", categoryId = "cat-ent", type = "expense", amount = 9000.0, date = "2026-12-10")
        val txOver = TransactionEntity(id = "tx-over", userId = "u1", categoryId = "cat-bills", type = "expense", amount = 5400.0, date = "2026-12-12")
        val overRes = FinanceCalculator.computeMonthlyBudgets(listOf(decBills), listOf(txOver, unbudgeted), 2026, 12)
        assertEquals(1, overRes.items.size)
        assertTrue(overRes.items[0].isOverBudget)
        assertEquals(400.0, overRes.items[0].overAmount, 0.001)

        val txWarn = txOver.copy(id = "tx-warn", amount = 4200.0)
        val first80 = FinanceCalculator.evaluateNewBudgetAlerts(listOf(decBills), listOf(txWarn), emptyList(), 2026, 12)
        assertEquals(1, first80.size)
        assertEquals(80, first80[0].threshold)
        val log80 = BudgetAlertLogEntity(id = "l-80", userId = "u1", categoryId = "cat-bills", monthStart = "2026-12-01", threshold = 80)
        assertEquals(0, FinanceCalculator.evaluateNewBudgetAlerts(listOf(decBills), listOf(txWarn), listOf(log80), 2026, 12).size)
        val first100 = FinanceCalculator.evaluateNewBudgetAlerts(listOf(decBills), listOf(txOver), listOf(log80), 2026, 12)
        assertEquals(1, first100.size)
        assertEquals(100, first100[0].threshold)
        // New month resets alerts
        val janWarn = txWarn.copy(date = "2027-01-12")
        assertEquals(1, FinanceCalculator.evaluateNewBudgetAlerts(listOf(janBills), listOf(janWarn), listOf(log80), 2027, 1).size)
    }
}
