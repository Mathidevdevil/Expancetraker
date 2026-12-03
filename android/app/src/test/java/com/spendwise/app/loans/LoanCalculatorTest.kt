package com.spendwise.app.loans

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LoanCalculatorTest {

    @Test
    fun calculatesStandardAndZeroRateEmisAccurately() {
        // ₹10,00,000 at 9% p.a. for 20 years (240 months) -> ~₹8,997
        val emi10L = LoanCalculator.calculateEmiPaise(
            principalPaise = 10_00_000_00L,
            interestRateBps = 900,
            tenureMonths = 240
        )
        val emi10LRupees = emi10L / 100.0
        assertEquals(8997.0, emi10LRupees, 2.0)

        // ₹5,00,000 at 12% p.a. for 12 months -> ~₹44,424
        val emi5L = LoanCalculator.calculateEmiPaise(
            principalPaise = 5_00_000_00L,
            interestRateBps = 1200,
            tenureMonths = 12
        )
        val emi5LRupees = emi5L / 100.0
        assertEquals(44424.0, emi5LRupees, 2.0)

        // 0% interest rate -> exact principal / tenure
        val zeroRateEmi = LoanCalculator.calculateEmiPaise(
            principalPaise = 1_20_000_00L,
            interestRateBps = 0,
            tenureMonths = 12
        )
        assertEquals(10_000_00L, zeroRateEmi)
    }

    @Test
    fun amortizationScheduleClosesAtZeroAndPreservesPrincipalSum() {
        val loan = LoanCalcInput(
            id = "l1",
            name = "Home loan",
            lender = "HDFC",
            principalPaise = 10_00_000_00L,
            interestRateBps = 900,
            tenureMonths = 240,
            startDate = "2026-01-05",
            emiDueDay = 5
        )
        val summary = LoanCalculator.calculateSummary(loan, emptyList(), LocalDate.of(2026, 1, 10))
        assertEquals(240, summary.schedule.size)
        assertEquals(0L, summary.schedule.last().closingBalancePaise)

        val principalSum = summary.schedule.sumOf { it.principalPaise }
        assertEquals(loan.principalPaise, principalSum)
        assertTrue(summary.schedule.all { it.interestPaise >= 0L })
    }

    @Test
    fun zeroRateSchedulePrincipalSumMatchesUnevenDivision() {
        val loan = LoanCalcInput(
            id = "l0",
            name = "Friend loan",
            lender = "Family",
            principalPaise = 1_00_000_00L,
            interestRateBps = 0,
            tenureMonths = 7,
            startDate = "2026-01-10",
            emiDueDay = 10
        )
        val summary = LoanCalculator.calculateSummary(loan, emptyList(), LocalDate.of(2026, 1, 15))
        assertEquals(7, summary.schedule.size)
        assertEquals(0L, summary.schedule.last().closingBalancePaise)
        assertEquals(loan.principalPaise, summary.schedule.sumOf { it.principalPaise })
        assertTrue(summary.schedule.all { it.interestPaise == 0L })
    }

    @Test
    fun partPaymentReducesTenureOrReducesEmiAndSavesInterest() {
        val loan = LoanCalcInput(
            id = "l2",
            name = "Car loan",
            lender = "ICICI",
            principalPaise = 5_00_000_00L,
            interestRateBps = 1200,
            tenureMonths = 24,
            startDate = "2026-01-05",
            emiDueDay = 5
        )
        val reduceTenurePreview = LoanCalculator.previewPartPayment(
            loan = loan,
            existingPayments = emptyList(),
            partPaymentAmountPaise = 1_50_000_00L,
            partPaymentDate = "2026-02-01",
            mode = PartPaymentMode.REDUCE_TENURE
        )
        assertTrue(reduceTenurePreview.monthsSaved > 0)
        assertTrue(reduceTenurePreview.newTotalMonths < 24)
        assertTrue(reduceTenurePreview.interestSavedPaise > 0L)

        val reduceEmiPreview = LoanCalculator.previewPartPayment(
            loan = loan,
            existingPayments = emptyList(),
            partPaymentAmountPaise = 1_50_000_00L,
            partPaymentDate = "2026-02-01",
            mode = PartPaymentMode.REDUCE_EMI
        )
        val baseline = LoanCalculator.calculateSummary(loan, emptyList(), LocalDate.of(2026, 1, 10))
        assertTrue(reduceEmiPreview.newEmiPaise < baseline.effectiveEmiPaise)
        assertEquals(24, reduceEmiPreview.newTotalMonths)
        assertTrue(reduceEmiPreview.interestSavedPaise > 0L)
    }

    @Test
    fun dueDay31ClampsCleanlyInFebruaryAndShortMonths() {
        val febNonLeap = LoanCalculator.dueDateForInstallment("2026-01-31", 31, 1)
        assertEquals(LocalDate.of(2026, 2, 28), febNonLeap)

        val febLeap = LoanCalculator.dueDateForInstallment("2024-01-31", 31, 1)
        assertEquals(LocalDate.of(2024, 2, 29), febLeap)

        val april = LoanCalculator.dueDateForInstallment("2026-01-31", 31, 3)
        assertEquals(LocalDate.of(2026, 4, 30), april)
    }

    @Test
    fun floatingRateChangeCustomEmiPastStartAndClosedLoanHandledCleanly() {
        val loan = LoanCalcInput(
            id = "l3",
            name = "Floating Home Loan",
            lender = "SBI",
            principalPaise = 5_00_000_00L,
            interestRateBps = 900,
            tenureMonths = 12,
            startDate = "2025-01-10",
            emiDueDay = 10,
            rateChanges = listOf(RateChange("2025-04-01", 1050))
        )
        val summary = LoanCalculator.calculateSummary(loan, emptyList(), LocalDate.of(2026, 12, 1))
        assertEquals(900, summary.schedule.first().appliedRateBps)
        assertEquals(1050, summary.schedule[3].appliedRateBps)
        assertTrue(summary.isOverdue)
        assertEquals(0L, summary.schedule.last().closingBalancePaise)

        // Custom EMI override
        val customLoan = loan.copy(isCustomEmi = true, emiAmountPaise = 46_000_00L, rateChanges = emptyList())
        val customSummary = LoanCalculator.calculateSummary(customLoan, emptyList(), LocalDate.of(2025, 1, 15))
        assertEquals(46_000_00L, customSummary.effectiveEmiPaise)
        assertEquals(0L, customSummary.schedule.last().closingBalancePaise)
        assertEquals(customLoan.principalPaise, customSummary.schedule.sumOf { it.principalPaise })

        // Closed loan
        val closedSummary = LoanCalculator.calculateSummary(loan.copy(status = "Closed"), emptyList(), LocalDate.of(2026, 12, 1))
        assertEquals(0L, closedSummary.outstandingPaise)
        assertTrue(closedSummary.isClosed)
    }

    @Test
    fun formatsIndianDigitsAndReadableDates() {
        assertEquals("₹10,00,000", LoanCalculator.formatInrPaise(10_00_000_00L))
        assertEquals("20 Nov 2026", LoanCalculator.formatDateDisplay("2026-11-20"))
    }

    @Test
    fun markEmiPaidReducesBalanceAndUndoRestoresExactBalance() {
        val loan = LoanCalcInput(
            id = "loan-mark-1",
            name = "Home loan",
            lender = "HDFC Bank",
            principalPaise = 10_00_000_00L,
            interestRateBps = 900,
            tenureMonths = 240,
            startDate = "2026-01-05",
            emiDueDay = 5
        )
        val initialSummary = LoanCalculator.calculateSummary(loan, emptyList(), LocalDate.of(2026, 2, 5))
        assertEquals(10_00_000_00L, initialSummary.outstandingPaise)

        // Simulate Mark EMI paid linked to expense transaction tx-101
        val emiPayment = LoanCalcPayment(
            id = "lp-1",
            date = "2026-02-05",
            amountPaise = initialSummary.effectiveEmiPaise,
            kind = "EMI",
            linkedTransactionId = "tx-101"
        )
        val afterMark = LoanCalculator.calculateSummary(loan, listOf(emiPayment), LocalDate.of(2026, 2, 5))
        assertTrue(afterMark.outstandingPaise < initialSummary.outstandingPaise)
        assertEquals(1, afterMark.paidInstallmentsCount)

        // Simulate deleting linked transaction tx-101 -> removes payment link and restores balance
        val afterUndoPayments = listOf(emiPayment).filterNot { it.linkedTransactionId == "tx-101" }
        val afterUndo = LoanCalculator.calculateSummary(loan, afterUndoPayments, LocalDate.of(2026, 2, 5))
        assertEquals(initialSummary.outstandingPaise, afterUndo.outstandingPaise)
        assertEquals(0, afterUndo.paidInstallmentsCount)
    }

    @Test
    fun simpleLoanSummaryTracksTotalPaidAndRemainingWithoutEmi() {
        val total = 5_00_000_00L
        val pays = listOf(
            LoanCalcPayment(id = "p1", date = "2026-03-01", amountPaise = 1_25_000_00L, kind = "Part-payment"),
            LoanCalcPayment(id = "p2", date = "2026-04-01", amountPaise = 75_000_00L, kind = "Part-payment")
        )
        val partial = LoanCalculator.calculateSimpleSummary(total, "Active", pays)
        assertEquals(5_00_000_00L, partial.totalAmountPaise)
        assertEquals(2_00_000_00L, partial.paidPaise)
        assertEquals(3_00_000_00L, partial.remainingPaise)
        assertFalse(partial.isClosed)

        val closedByStatus = LoanCalculator.calculateSimpleSummary(total, "Closed", emptyList())
        assertTrue(closedByStatus.isClosed)
        assertEquals(0L, closedByStatus.remainingPaise)
        assertEquals(5_00_000_00L, closedByStatus.paidPaise)

        val paidInFull = LoanCalculator.calculateSimpleSummary(
            total,
            "Active",
            listOf(LoanCalcPayment(id = "p3", date = "2026-05-01", amountPaise = 5_50_000_00L, kind = "Part-payment"))
        )
        assertTrue(paidInFull.isClosed)
        assertEquals(0L, paidInFull.remainingPaise)
        assertEquals(5_00_000_00L, paidInFull.paidPaise)
    }
}
