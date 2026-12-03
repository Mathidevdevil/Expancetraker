package com.spendwise.app.loans

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

enum class PartPaymentMode(val wireValue: String, val label: String) {
    REDUCE_TENURE("reduce_tenure", "Reduce tenure"),
    REDUCE_EMI("reduce_emi", "Reduce EMI");

    companion object {
        fun fromWire(value: String?): PartPaymentMode =
            entries.firstOrNull { it.wireValue == value } ?: REDUCE_TENURE
    }
}

data class RateChange(
    val effectiveDate: String, // YYYY-MM-DD
    val rateBps: Int
)

data class LoanCalcInput(
    val id: String = "",
    val name: String = "",
    val lender: String = "",
    val type: String = "Personal",
    val principalPaise: Long,
    val interestRateBps: Int, // 9.00% = 900
    val tenureMonths: Int,
    val startDate: String, // YYYY-MM-DD
    val emiAmountPaise: Long? = null,
    val isCustomEmi: Boolean = false,
    val emiDueDay: Int = 5,
    val status: String = "Active",
    val rateChanges: List<RateChange> = emptyList()
)

data class LoanCalcPayment(
    val id: String,
    val date: String, // YYYY-MM-DD
    val amountPaise: Long,
    val kind: String, // "EMI", "Part-payment", "Foreclosure"
    val partPaymentMode: String? = null,
    val linkedTransactionId: String? = null
)

data class AmortizationRow(
    val installmentNumber: Int,
    val dueDate: String, // YYYY-MM-DD
    val formattedDueDate: String, // "20 Nov 2026"
    val openingBalancePaise: Long,
    val interestPaise: Long,
    val principalPaise: Long,
    val emiPaise: Long,
    val closingBalancePaise: Long,
    val isPaid: Boolean,
    val isNextDue: Boolean,
    val appliedRateBps: Int
)

data class LoanSummary(
    val calculatedEmiPaise: Long,
    val effectiveEmiPaise: Long,
    val outstandingPaise: Long,
    val principalPaidPaise: Long,
    val interestPaidPaise: Long,
    val totalInterestPayablePaise: Long,
    val totalPayablePaise: Long,
    val progressFraction: Float,
    val nextDueDate: String?, // YYYY-MM-DD
    val nextDueAmountPaise: Long,
    val isOverdue: Boolean,
    val isClosed: Boolean,
    val loanFreeDate: String?, // YYYY-MM-DD
    val paidInstallmentsCount: Int,
    val totalInstallmentsCount: Int,
    val schedule: List<AmortizationRow>
)

data class SimpleLoanSummary(
    val totalAmountPaise: Long,
    val paidPaise: Long,
    val remainingPaise: Long,
    val progressFraction: Float,
    val isClosed: Boolean
)

data class PartPaymentPreview(
    val newEmiPaise: Long,
    val newTotalMonths: Int,
    val monthsSaved: Int,
    val interestSavedPaise: Long,
    val newLoanFreeDate: String?
)

object LoanCalculator {

    private val displayDateFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH)
    private val shortDateFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)
    private val mc = MathContext(34, RoundingMode.HALF_UP)

    fun formatDateDisplay(isoDate: String): String {
        return runCatching {
            LocalDate.parse(isoDate).format(displayDateFormatter)
        }.getOrDefault(isoDate)
    }

    fun formatDateShort(isoDate: String): String {
        return runCatching {
            LocalDate.parse(isoDate).format(shortDateFormatter)
        }.getOrDefault(isoDate)
    }

    fun formatInrPaise(paise: Long, includeDecimals: Boolean = false): String {
        val absPaise = kotlin.math.abs(paise)
        val wholeRupees = if (includeDecimals) absPaise / 100L else (absPaise + 50L) / 100L
        val dec = (absPaise % 100L).toInt()
        val intStr = wholeRupees.toString()
        val grouped = if (intStr.length <= 3) {
            intStr
        } else {
            val last3 = intStr.takeLast(3)
            val rest = intStr.dropLast(3)
            val sb = StringBuilder()
            var i = rest.length
            while (i > 0) {
                val start = maxOf(0, i - 2)
                if (sb.isNotEmpty()) sb.insert(0, ",")
                sb.insert(0, rest.substring(start, i))
                i -= 2
            }
            "$sb,$last3"
        }
        val sign = if (paise < 0) "-" else ""
        return if (includeDecimals && dec != 0) {
            "$sign₹$grouped.${dec.toString().padStart(2, '0')}"
        } else {
            "$sign₹$grouped"
        }
    }

    /**
     * Exact reducing-balance monthly EMI in paise using BigDecimal.
     * For 0% interest rate, returns rounded P / n.
     */
    fun calculateEmiPaise(principalPaise: Long, interestRateBps: Int, tenureMonths: Int): Long {
        if (principalPaise <= 0L || tenureMonths <= 0) return 0L
        val p = BigDecimal(principalPaise)
        val n = tenureMonths
        if (interestRateBps <= 0) {
            return p.divide(BigDecimal(n), 0, RoundingMode.HALF_UP).toLong().coerceAtLeast(1L)
        }
        // monthly rate r = (rateBps / 100) / 12 / 100 = rateBps / 120000
        val r = BigDecimal(interestRateBps).divide(BigDecimal(120_000L), mc)
        val onePlusR = BigDecimal.ONE.add(r, mc)
        val factor = onePlusR.pow(n, mc)
        val numerator = p.multiply(r, mc).multiply(factor, mc)
        val denominator = factor.subtract(BigDecimal.ONE, mc)
        if (denominator <= BigDecimal.ZERO) {
            return p.divide(BigDecimal(n), 0, RoundingMode.HALF_UP).toLong().coerceAtLeast(1L)
        }
        return numerator.divide(denominator, 0, RoundingMode.HALF_UP).toLong().coerceAtLeast(1L)
    }

    /**
     * Computes due date for installment index (1-based) clamping day 29..31 to month length
     * (e.g., 31 in Feb -> 28 or 29).
     */
    fun dueDateForInstallment(startDateIso: String, emiDueDay: Int, installmentIndex1Based: Int): LocalDate {
        val start = runCatching { LocalDate.parse(startDateIso) }.getOrElse { LocalDate.now() }
        val clampedDueDay = emiDueDay.coerceIn(1, 31)
        val ym = YearMonth.from(start).plusMonths(installmentIndex1Based.toLong())
        val actualDay = min(clampedDueDay, ym.lengthOfMonth())
        return ym.atDay(actualDay)
    }

    fun calculateSummary(
        loan: LoanCalcInput,
        payments: List<LoanCalcPayment> = emptyList(),
        today: LocalDate = LocalDate.now()
    ): LoanSummary {
        val calcEmi = calculateEmiPaise(loan.principalPaise, loan.interestRateBps, loan.tenureMonths)
        val baseEmi = if (loan.isCustomEmi && (loan.emiAmountPaise ?: 0L) > 0L) {
            loan.emiAmountPaise!!
        } else {
            calcEmi
        }

        if (loan.status.equals("Closed", ignoreCase = true)) {
            val closedSchedule = buildScheduleInternal(loan, payments, baseEmi, forceClosed = true, today = today)
            val totalInterest = closedSchedule.sumOf { it.interestPaise }
            val totalPaidInterest = closedSchedule.filter { it.isPaid }.sumOf { it.interestPaise }
            return LoanSummary(
                calculatedEmiPaise = calcEmi,
                effectiveEmiPaise = baseEmi,
                outstandingPaise = 0L,
                principalPaidPaise = loan.principalPaise,
                interestPaidPaise = if (payments.any { it.kind == "Foreclosure" }) totalInterest else totalPaidInterest,
                totalInterestPayablePaise = totalInterest,
                totalPayablePaise = loan.principalPaise + totalInterest,
                progressFraction = 1f,
                nextDueDate = null,
                nextDueAmountPaise = 0L,
                isOverdue = false,
                isClosed = true,
                loanFreeDate = payments.maxByOrNull { it.date }?.date ?: loan.startDate,
                paidInstallmentsCount = closedSchedule.count { it.isPaid },
                totalInstallmentsCount = closedSchedule.size,
                schedule = closedSchedule
            )
        }

        val rows = buildScheduleInternal(loan, payments, baseEmi, forceClosed = false, today = today)
        val totalInterestPayable = rows.sumOf { it.interestPaise }
        val paidRows = rows.filter { it.isPaid }
        val paidInterest = paidRows.sumOf { it.interestPaise }

        val hasForeclosure = payments.any { it.kind.equals("Foreclosure", ignoreCase = true) }
        val lastPaidClosing = paidRows.lastOrNull()?.closingBalancePaise
        val totalExtraPrincipal = payments
            .filter { it.kind.equals("Part-payment", ignoreCase = true) }
            .sumOf { it.amountPaise }

        val computedOutstanding = when {
            hasForeclosure -> 0L
            rows.isEmpty() -> 0L
            paidRows.isNotEmpty() -> {
                val paidAfterLastEmiDate = paidRows.last().dueDate
                val trailingPartPayments = payments
                    .filter { it.kind.equals("Part-payment", ignoreCase = true) && it.date > paidAfterLastEmiDate }
                    .sumOf { it.amountPaise }
                max(0L, (lastPaidClosing ?: 0L) - trailingPartPayments)
            }
            else -> max(0L, loan.principalPaise - totalExtraPrincipal)
        }

        val principalPaid = max(0L, loan.principalPaise - computedOutstanding)
        val nextRow = rows.firstOrNull { !it.isPaid && it.closingBalancePaise >= 0L }
        val nextDueIso = nextRow?.dueDate
        val nextDueParsed = nextDueIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val isOverdue = nextDueParsed != null && nextDueParsed.isBefore(today) && computedOutstanding > 0L
        val loanFreeDate = rows.lastOrNull()?.dueDate ?: loan.startDate
        val progress = if (loan.principalPaise > 0L) {
            (principalPaid.toFloat() / loan.principalPaise.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }

        return LoanSummary(
            calculatedEmiPaise = calcEmi,
            effectiveEmiPaise = baseEmi,
            outstandingPaise = computedOutstanding,
            principalPaidPaise = principalPaid,
            interestPaidPaise = paidInterest,
            totalInterestPayablePaise = totalInterestPayable,
            totalPayablePaise = loan.principalPaise + totalInterestPayable,
            progressFraction = progress,
            nextDueDate = if (computedOutstanding <= 0L) null else nextDueIso,
            nextDueAmountPaise = if (computedOutstanding <= 0L) 0L else (nextRow?.emiPaise ?: 0L),
            isOverdue = isOverdue,
            isClosed = computedOutstanding <= 0L || hasForeclosure,
            loanFreeDate = loanFreeDate,
            paidInstallmentsCount = paidRows.size,
            totalInstallmentsCount = rows.size,
            schedule = rows
        )
    }

    private fun buildScheduleInternal(
        loan: LoanCalcInput,
        payments: List<LoanCalcPayment>,
        initialEmiPaise: Long,
        forceClosed: Boolean,
        today: LocalDate
    ): List<AmortizationRow> {
        val sortedPayments = payments.sortedBy { it.date }
        val emiPaymentsRemaining = sortedPayments
            .count { it.kind.equals("EMI", ignoreCase = true) }
        var emiPaidRemaining = emiPaymentsRemaining

        val partPayments = sortedPayments
            .filter { it.kind.equals("Part-payment", ignoreCase = true) }
            .toMutableList()
        val foreclosurePayment = sortedPayments
            .firstOrNull { it.kind.equals("Foreclosure", ignoreCase = true) }

        val sortedRateChanges = loan.rateChanges.sortedBy { it.effectiveDate }

        var remaining = loan.principalPaise
        var activeEmi = max(1L, initialEmiPaise)
        var currentRateBps = loan.interestRateBps.coerceIn(0, 6000)

        val rows = mutableListOf<AmortizationRow>()
        val maxMonthsCap = max(loan.tenureMonths, 600)
        var prevPeriodEndIso = loan.startDate
        var nextDueMarked = false

        var m = 1
        while (remaining > 0L && m <= maxMonthsCap) {
            val dueDateObj = dueDateForInstallment(loan.startDate, loan.emiDueDay, m)
            val dueDateIso = dueDateObj.toString()

            if (foreclosurePayment != null && foreclosurePayment.date <= dueDateIso) {
                break
            }

            // Apply floating rate changes effective on or before dueDateIso
            val applicableRate = sortedRateChanges.lastOrNull { it.effectiveDate <= dueDateIso }
            if (applicableRate != null && applicableRate.rateBps != currentRateBps) {
                currentRateBps = applicableRate.rateBps.coerceIn(0, 6000)
                if (!loan.isCustomEmi) {
                    val remainingTenure = max(1, loan.tenureMonths - (m - 1))
                    activeEmi = calculateEmiPaise(remaining, currentRateBps, remainingTenure)
                }
            }

            // Apply part-payments occurring strictly after previous cycle up to this due date
            val dueParts = partPayments.filter { it.date <= dueDateIso && (m == 1 || it.date > prevPeriodEndIso) }
            if (dueParts.isNotEmpty()) {
                partPayments.removeAll(dueParts)
                for (pp in dueParts) {
                    val deduction = min(remaining, pp.amountPaise)
                    remaining -= deduction
                    if (remaining <= 0L) break
                    val mode = PartPaymentMode.fromWire(pp.partPaymentMode)
                    if (mode == PartPaymentMode.REDUCE_EMI) {
                        val remainingTenure = max(1, loan.tenureMonths - (m - 1))
                        activeEmi = calculateEmiPaise(remaining, currentRateBps, remainingTenure)
                    }
                }
                if (remaining <= 0L) break
            }

            val opening = remaining
            val monthlyInterest = if (currentRateBps <= 0) {
                0L
            } else {
                BigDecimal(opening)
                    .multiply(BigDecimal(currentRateBps), mc)
                    .divide(BigDecimal(120_000L), 0, RoundingMode.HALF_UP)
                    .toLong()
                    .coerceAtLeast(0L)
            }

            val isLastScheduledMonth = m == loan.tenureMonths && !loan.isCustomEmi &&
                partPayments.isEmpty() && sortedRateChanges.none { it.effectiveDate > dueDateIso }

            val canSettleNow = opening + monthlyInterest <= activeEmi || isLastScheduledMonth || m == maxMonthsCap
            val principalPart: Long
            val emiForMonth: Long
            if (canSettleNow) {
                principalPart = opening
                emiForMonth = opening + monthlyInterest
            } else {
                val rawPrincipal = activeEmi - monthlyInterest
                principalPart = max(0L, min(opening, rawPrincipal))
                emiForMonth = monthlyInterest + principalPart
            }

            val closing = max(0L, opening - principalPart)
            val isPaid = if (forceClosed) {
                true
            } else if (emiPaidRemaining > 0) {
                emiPaidRemaining--
                true
            } else {
                false
            }

            val isNextDue = !isPaid && !nextDueMarked
            if (isNextDue) {
                nextDueMarked = true
            }

            rows.add(
                AmortizationRow(
                    installmentNumber = m,
                    dueDate = dueDateIso,
                    formattedDueDate = dueDateObj.format(displayDateFormatter),
                    openingBalancePaise = opening,
                    interestPaise = monthlyInterest,
                    principalPaise = principalPart,
                    emiPaise = emiForMonth,
                    closingBalancePaise = closing,
                    isPaid = isPaid,
                    isNextDue = isNextDue,
                    appliedRateBps = currentRateBps
                )
            )

            remaining = closing
            prevPeriodEndIso = dueDateIso
            m++
        }

        return rows
    }

    fun previewPartPayment(
        loan: LoanCalcInput,
        existingPayments: List<LoanCalcPayment>,
        partPaymentAmountPaise: Long,
        partPaymentDate: String,
        mode: PartPaymentMode
    ): PartPaymentPreview {
        val baseline = calculateSummary(loan, existingPayments)
        if (partPaymentAmountPaise <= 0L || baseline.outstandingPaise <= 0L) {
            return PartPaymentPreview(
                newEmiPaise = baseline.effectiveEmiPaise,
                newTotalMonths = baseline.schedule.size,
                monthsSaved = 0,
                interestSavedPaise = 0L,
                newLoanFreeDate = baseline.loanFreeDate
            )
        }

        val simulatedPayments = existingPayments + LoanCalcPayment(
            id = "sim-pp",
            date = partPaymentDate,
            amountPaise = partPaymentAmountPaise,
            kind = "Part-payment",
            partPaymentMode = mode.wireValue
        )
        val after = calculateSummary(loan, simulatedPayments)
        val lastAppliedEmi = after.schedule.lastOrNull { !it.isPaid }?.emiPaise
            ?: after.effectiveEmiPaise
        val reducedEmi = if (mode == PartPaymentMode.REDUCE_EMI && after.schedule.any { !it.isPaid }) {
            after.schedule.first { !it.isPaid }.emiPaise
        } else {
            lastAppliedEmi
        }

        return PartPaymentPreview(
            newEmiPaise = reducedEmi,
            newTotalMonths = after.schedule.size,
            monthsSaved = max(0, baseline.schedule.size - after.schedule.size),
            interestSavedPaise = max(0L, baseline.totalInterestPayablePaise - after.totalInterestPayablePaise),
            newLoanFreeDate = after.loanFreeDate
        )
    }

    fun calculateRemainingMonthsAfterEmi(loan: LoanCalcInput, today: LocalDate = LocalDate.now()): Int {
        val firstDue = dueDateForInstallment(loan.startDate, loan.emiDueDay, 1)
        return if (firstDue.isAfter(today)) loan.tenureMonths else max(1, loan.tenureMonths)
    }

    fun rupeesToPaise(rupees: Double): Long {
        if (!rupees.isFinite() || rupees <= 0.0) return 0L
        return kotlin.math.round(rupees * 100.0).toLong()
    }

    fun paiseToRupees(paise: Long): Double = paise / 100.0

    /**
     * Simple loan summary tracking only total loan amount, amount paid, and remaining balance.
     */
    fun calculateSimpleSummary(
        totalAmountPaise: Long,
        status: String,
        payments: List<LoanCalcPayment>
    ): SimpleLoanSummary {
        val total = max(0L, totalAmountPaise)
        val rawPaid = payments.sumOf { max(0L, it.amountPaise) }
        val statusClosed = status.equals("Closed", ignoreCase = true)
        val isClosed = statusClosed || (total > 0L && rawPaid >= total)
        val remaining = if (isClosed) 0L else max(0L, total - rawPaid)
        val effectivePaid = if (statusClosed && rawPaid < total) total else min(total, rawPaid)
        val progress = if (total > 0L) {
            (effectivePaid.toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        return SimpleLoanSummary(
            totalAmountPaise = total,
            paidPaise = effectivePaid,
            remainingPaise = remaining,
            progressFraction = progress,
            isClosed = isClosed
        )
    }
}
