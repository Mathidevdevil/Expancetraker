package com.spendwise.app.util

import com.spendwise.app.data.model.BudgetAlertLogEntity
import com.spendwise.app.data.model.BudgetEntity
import com.spendwise.app.data.model.MonthlyBudgetPlanEntity
import com.spendwise.app.data.model.SyncStatus
import com.spendwise.app.data.model.TransactionEntity
import java.time.Instant
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToLong

enum class BudgetEditScope {
    THIS_MONTH_ONLY,
    THIS_AND_FUTURE_MONTHS
}

data class MonthlyBudgetComputation(
    val budget: BudgetEntity,
    val limit: Double,
    val spent: Double,
    val remaining: Double, // limit - spent (negative if over)
    val overAmount: Double, // > 0 when spent > limit
    val percent: Float,
    val isWarning: Boolean, // 80 <= pct < 100
    val isExceeded: Boolean, // pct >= 100
    val isOverBudget: Boolean // spent > limit
)

data class MonthlyBudgetsAggregate(
    val items: List<MonthlyBudgetComputation>,
    val totalLimit: Double,
    val totalSpent: Double,
    val totalRemaining: Double,
    val totalOverAmount: Double,
    val overallPercent: Float,
    val planTotal: Double = totalLimit,
    val assignedTotal: Double = totalLimit,
    val unassigned: Double = 0.0,
    val totalSpentAllExpenses: Double = totalSpent,
    val spentOutsideBudgeted: Double = 0.0,
    val planRemaining: Double = planTotal - totalSpentAllExpenses,
    val planOverAmount: Double = if (totalSpentAllExpenses > planTotal) totalSpentAllExpenses - planTotal else 0.0,
    val planPercent: Float = if (planTotal > 0.0) ((totalSpentAllExpenses / planTotal) * 100.0).toFloat() else 0f
)

enum class BudgetPlannerStatus {
    EMPTY,
    PARTLY_ASSIGNED,
    FULLY_ASSIGNED,
    OVER_TOTAL
}

data class BudgetPlannerRowDraft(
    val categoryId: String,
    val amountPaise: Long,
    val repeatMonthly: Boolean = true
)

data class BudgetPlannerSummary(
    val totalPaise: Long,
    val assignedPaise: Long,
    val leftToAssignPaise: Long,
    val overTotalPaise: Long,
    val assignedCount: Int,
    val status: BudgetPlannerStatus,
    val canSave: Boolean,
    val isTotalValid: Boolean,
    val hasCategoryOverLimit: Boolean
)

data class CopiedMonthBudgetValue(
    val amount: Double,
    val repeatMonthly: Boolean
)

data class ThreeMonthAvgBudgetResult(
    val limitsByCategory: Map<String, Double>,
    val totalAmount: Double
)

data class PendingBudgetThresholdAlert(
    val categoryId: String,
    val monthStart: String,
    val threshold: Int, // 80 or 100
    val percent: Float,
    val spent: Double,
    val limit: Double
)

data class FinanceTotals(
    val income: Double,
    val expense: Double,
    val net: Double
)

data class DashboardMathSummary(
    val totalBalance: Double,
    val monthlyIncome: Double,
    val monthlyExpense: Double,
    val categorySpendById: Map<String, Double>
)

data class MonthlyCashflowBucket(
    val yearMonthKey: String, // YYYY-MM
    val monthLabel: String,   // e.g. Dec
    val income: Double,
    val expense: Double
)

/**
 * Shared integer-paise financial calculation engine ensuring Overview, Activity, Budgets,
 * Travel, and Analytics always compute identical, timezone-safe, deduplicated totals.
 */
object FinanceCalculator {

    val IST_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")
    private val isoDatePrefixRegex = Regex("""^(\d{4})-(\d{2})-(\d{2})""")
    private val isoTimezoneSuffixRegex = Regex("""T.*([Zz]|[+-]\d{2}:?\d{2})$""")

    fun currentIstYearMonth(instant: Instant = Instant.now()): YearMonth =
        YearMonth.from(instant.atZone(IST_ZONE))

    fun formatMonthStart(year: Int, month: Int): String =
        "%04d-%02d-01".format(Locale.US, year, month)

    fun resolveMonthStart(budget: BudgetEntity): String {
        val raw = budget.monthStart.trim()
        val match = isoDatePrefixRegex.find(raw)
        if (match != null) {
            val y = match.groupValues[1].toIntOrNull()
            val m = match.groupValues[2].toIntOrNull()
            if (y != null && m != null && m in 1..12) {
                return formatMonthStart(y, m)
            }
        }
        return formatMonthStart(budget.year, budget.month.coerceIn(1, 12))
    }

    fun normalizeType(rawType: String?): String? {
        val norm = rawType?.trim()?.lowercase(Locale.US) ?: return null
        return when (norm) {
            "income" -> "income"
            "expense" -> "expense"
            else -> null
        }
    }

    fun toPaise(amount: Double): Long {
        if (!amount.isFinite() || amount <= 0.0) return 0L
        return (amount * 100.0).roundToLong()
    }

    fun fromPaise(paise: Long): Double = paise / 100.0

    /**
     * Parses a transaction date string into (year, month) in India Standard Time (Asia/Kolkata).
     * - Date-only strings ("YYYY-MM-DD") are interpreted directly as IST calendar dates.
     * - Full ISO timestamps with offset/Z (e.g. "2026-11-30T18:30:00Z" or "2026-11-30T23:59:00+05:30")
     *   are converted to Asia/Kolkata so 00:00 IST belongs cleanly to the new month.
     */
    fun parseYearMonth(rawDate: String?): Pair<Int, Int>? {
        if (rawDate.isNullOrBlank()) return null
        val trimmed = rawDate.trim()
        if (isoTimezoneSuffixRegex.containsMatchIn(trimmed)) {
            val zoned = runCatching {
                OffsetDateTime.parse(trimmed).atZoneSameInstant(IST_ZONE)
            }.getOrNull() ?: runCatching {
                Instant.parse(trimmed).atZone(IST_ZONE)
            }.getOrNull()
            if (zoned != null) {
                return zoned.year to zoned.monthValue
            }
        }
        val match = isoDatePrefixRegex.find(trimmed) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        if (month !in 1..12) return null
        return year to month
    }

    fun deduplicateById(transactions: List<TransactionEntity>): List<TransactionEntity> {
        if (transactions.isEmpty()) return emptyList()
        val unique = LinkedHashMap<String, TransactionEntity>(transactions.size)
        for (tx in transactions) {
            if (tx.id.isNotBlank()) {
                unique[tx.id] = tx
            }
        }
        return unique.values.toList()
    }

    fun computeTotals(transactions: List<TransactionEntity>): FinanceTotals {
        var incomePaise = 0L
        var expensePaise = 0L
        for (tx in deduplicateById(transactions)) {
            val type = normalizeType(tx.type) ?: continue
            val paise = toPaise(tx.amount)
            if (paise <= 0L) continue
            if (type == "income") incomePaise += paise else expensePaise += paise
        }
        return FinanceTotals(
            income = fromPaise(incomePaise),
            expense = fromPaise(expensePaise),
            net = fromPaise(incomePaise - expensePaise)
        )
    }

    fun computeDashboardSummary(
        transactions: List<TransactionEntity>,
        targetYear: Int,
        targetMonth: Int
    ): DashboardMathSummary {
        var totalIncomePaise = 0L
        var totalExpensePaise = 0L
        var monthIncomePaise = 0L
        var monthExpensePaise = 0L
        val catPaiseMap = LinkedHashMap<String, Long>()

        for (tx in deduplicateById(transactions)) {
            val type = normalizeType(tx.type) ?: continue
            val paise = toPaise(tx.amount)
            if (paise <= 0L) continue

            if (type == "income") totalIncomePaise += paise else totalExpensePaise += paise

            val ym = parseYearMonth(tx.date)
            if (ym != null && ym.first == targetYear && ym.second == targetMonth) {
                if (type == "income") {
                    monthIncomePaise += paise
                } else {
                    monthExpensePaise += paise
                    tx.categoryId?.let { cId ->
                        catPaiseMap[cId] = (catPaiseMap[cId] ?: 0L) + paise
                    }
                }
            }
        }

        return DashboardMathSummary(
            totalBalance = fromPaise(totalIncomePaise - totalExpensePaise),
            monthlyIncome = fromPaise(monthIncomePaise),
            monthlyExpense = fromPaise(monthExpensePaise),
            categorySpendById = catPaiseMap.mapValues { (_, p) -> fromPaise(p) }
        )
    }

    fun computeMonthlyFlow6Months(
        transactions: List<TransactionEntity>,
        anchorYearMonth: YearMonth = YearMonth.now()
    ): List<MonthlyCashflowBucket> {
        val incomeMap = LinkedHashMap<String, Long>()
        val expenseMap = LinkedHashMap<String, Long>()
        val labelMap = LinkedHashMap<String, String>()

        for (i in 5L downTo 0L) {
            val ym = anchorYearMonth.minusMonths(i)
            val key = "%04d-%02d".format(Locale.US, ym.year, ym.monthValue)
            incomeMap[key] = 0L
            expenseMap[key] = 0L
            labelMap[key] = ym.month.getDisplayName(TextStyle.SHORT, Locale.getDefault())
        }

        for (tx in deduplicateById(transactions)) {
            val type = normalizeType(tx.type) ?: continue
            val paise = toPaise(tx.amount)
            if (paise <= 0L) continue
            val ym = parseYearMonth(tx.date) ?: continue
            val key = "%04d-%02d".format(Locale.US, ym.first, ym.second)
            if (!incomeMap.containsKey(key)) continue
            if (type == "income") {
                incomeMap[key] = (incomeMap[key] ?: 0L) + paise
            } else {
                expenseMap[key] = (expenseMap[key] ?: 0L) + paise
            }
        }

        return incomeMap.keys.map { key ->
            MonthlyCashflowBucket(
                yearMonthKey = key,
                monthLabel = labelMap[key] ?: key,
                income = fromPaise(incomeMap[key] ?: 0L),
                expense = fromPaise(expenseMap[key] ?: 0L)
            )
        }
    }

    fun computeBudgetSpentByCategory(
        transactions: List<TransactionEntity>,
        targetYear: Int,
        targetMonth: Int
    ): Map<String, Double> {
        val paiseMap = LinkedHashMap<String, Long>()
        for (tx in deduplicateById(transactions)) {
            if (normalizeType(tx.type) != "expense" || tx.categoryId == null) continue
            val paise = toPaise(tx.amount)
            if (paise <= 0L) continue
            val ym = parseYearMonth(tx.date) ?: continue
            if (ym.first == targetYear && ym.second == targetMonth) {
                paiseMap[tx.categoryId] = (paiseMap[tx.categoryId] ?: 0L) + paise
            }
        }
        return paiseMap.mapValues { (_, p) -> fromPaise(p) }
    }

    fun computeTripSpent(transactions: List<TransactionEntity>, tripId: String): Double {
        var paiseSum = 0L
        for (tx in deduplicateById(transactions)) {
            if (tx.tripId == tripId && normalizeType(tx.type) == "expense") {
                paiseSum += toPaise(tx.amount)
            }
        }
        return fromPaise(paiseSum)
    }

    /**
     * Computes full reactive per-month budget items, remaining, over-budget amounts, and aggregate totals.
     * Spent is never stored; it is always derived in integer paise from matching IST-month expense transactions.
     */
    fun computeMonthlyBudgets(
        budgets: List<BudgetEntity>,
        transactions: List<TransactionEntity>,
        targetYear: Int,
        targetMonth: Int,
        explicitPlanTotal: Double? = null
    ): MonthlyBudgetsAggregate {
        val targetStart = formatMonthStart(targetYear, targetMonth)
        val monthBudgets = budgets
            .filter { resolveMonthStart(it) == targetStart }
            .distinctBy { it.categoryId }

        val spentByCat = computeBudgetSpentByCategory(
            transactions = transactions,
            targetYear = targetYear,
            targetMonth = targetMonth
        )
        val totalAllExpensesPaise = computeMonthAllExpensesPaise(
            transactions = transactions,
            targetYear = targetYear,
            targetMonth = targetMonth
        )

        var totalLimitPaise = 0L
        var totalBudgetedSpentPaise = 0L

        val items = monthBudgets.map { b ->
            val limitPaise = toPaise(b.amount)
            val spentDouble = spentByCat[b.categoryId] ?: 0.0
            val spentPaise = toPaise(spentDouble)
            val remainingPaise = limitPaise - spentPaise
            val overPaise = if (spentPaise > limitPaise) spentPaise - limitPaise else 0L
            val pct = if (limitPaise > 0L) ((spentPaise.toDouble() / limitPaise.toDouble()) * 100.0).toFloat() else 0f
            val isOverBudget = spentPaise > limitPaise
            val isExceeded = pct >= 100f
            val isWarning = !isExceeded && pct >= 80f

            totalLimitPaise += limitPaise
            totalBudgetedSpentPaise += spentPaise

            MonthlyBudgetComputation(
                budget = b,
                limit = fromPaise(limitPaise),
                spent = fromPaise(spentPaise),
                remaining = fromPaise(remainingPaise),
                overAmount = fromPaise(overPaise),
                percent = pct,
                isWarning = isWarning,
                isExceeded = isExceeded,
                isOverBudget = isOverBudget
            )
        }

        val totalRemainingPaise = totalLimitPaise - totalBudgetedSpentPaise
        val totalOverPaise = if (totalBudgetedSpentPaise > totalLimitPaise) totalBudgetedSpentPaise - totalLimitPaise else 0L
        val overallPct = if (totalLimitPaise > 0L) {
            ((totalBudgetedSpentPaise.toDouble() / totalLimitPaise.toDouble()) * 100.0).toFloat()
        } else 0f

        val explicitPlanPaise = explicitPlanTotal?.let { toPaise(it) } ?: 0L
        val planTotalPaise = if (explicitPlanPaise > 0L) explicitPlanPaise else totalLimitPaise
        val unassignedPaise = if (planTotalPaise > totalLimitPaise) planTotalPaise - totalLimitPaise else 0L
        val spentOutsidePaise = if (totalAllExpensesPaise > totalBudgetedSpentPaise) totalAllExpensesPaise - totalBudgetedSpentPaise else 0L
        val planRemainingPaise = planTotalPaise - totalAllExpensesPaise
        val planOverPaise = if (totalAllExpensesPaise > planTotalPaise) totalAllExpensesPaise - planTotalPaise else 0L
        val planPct = if (planTotalPaise > 0L) {
            ((totalAllExpensesPaise.toDouble() / planTotalPaise.toDouble()) * 100.0).toFloat()
        } else 0f

        return MonthlyBudgetsAggregate(
            items = items,
            totalLimit = fromPaise(totalLimitPaise),
            totalSpent = fromPaise(totalBudgetedSpentPaise),
            totalRemaining = fromPaise(totalRemainingPaise),
            totalOverAmount = fromPaise(totalOverPaise),
            overallPercent = overallPct,
            planTotal = fromPaise(planTotalPaise),
            assignedTotal = fromPaise(totalLimitPaise),
            unassigned = fromPaise(unassignedPaise),
            totalSpentAllExpenses = fromPaise(totalAllExpensesPaise),
            spentOutsideBudgeted = fromPaise(spentOutsidePaise),
            planRemaining = fromPaise(planRemainingPaise),
            planOverAmount = fromPaise(planOverPaise),
            planPercent = planPct
        )
    }

    const val MAX_MONTHLY_BUDGET_RUPEES: Long = 10_000_000L
    const val MAX_MONTHLY_BUDGET_PAISE: Long = 1_000_000_000L

    /**
     * Sanitizes rupee numeric text (strips commas, currency symbol, whitespace, minus signs),
     * permitting digits and up to 2 fractional digits.
     */
    fun sanitizeBudgetAmountInput(raw: String): String {
        val cleaned = raw.replace(",", "").replace("₹", "").replace("-", "").trim()
        val sb = StringBuilder()
        var seenDot = false
        var decimalsAfterDot = 0
        for (ch in cleaned) {
            if (ch.isDigit()) {
                if (seenDot) {
                    if (decimalsAfterDot < 2) {
                        sb.append(ch)
                        decimalsAfterDot++
                    }
                } else {
                    sb.append(ch)
                }
            } else if (ch == '.' && !seenDot) {
                seenDot = true
                if (sb.isEmpty()) sb.append('0')
                sb.append('.')
            }
        }
        return sb.toString()
    }

    fun parseBudgetAmountPaise(raw: String): Long {
        val sanitized = sanitizeBudgetAmountInput(raw)
        if (sanitized.isBlank()) return 0L
        val parsed = sanitized.toDoubleOrNull() ?: return 0L
        return toPaise(parsed).coerceAtLeast(0L)
    }

    fun computeMonthIncomeTotal(
        transactions: List<TransactionEntity>,
        targetYear: Int,
        targetMonth: Int
    ): Double {
        var paiseSum = 0L
        for (tx in deduplicateById(transactions)) {
            if (normalizeType(tx.type) != "income") continue
            val paise = toPaise(tx.amount)
            if (paise <= 0L) continue
            val ym = parseYearMonth(tx.date) ?: continue
            if (ym.first == targetYear && ym.second == targetMonth) {
                paiseSum += paise
            }
        }
        return fromPaise(paiseSum)
    }

    fun computeMonthAllExpensesPaise(
        transactions: List<TransactionEntity>,
        targetYear: Int,
        targetMonth: Int
    ): Long {
        var paiseSum = 0L
        for (tx in deduplicateById(transactions)) {
            if (normalizeType(tx.type) != "expense") continue
            val paise = toPaise(tx.amount)
            if (paise <= 0L) continue
            val ym = parseYearMonth(tx.date) ?: continue
            if (ym.first == targetYear && ym.second == targetMonth) {
                paiseSum += paise
            }
        }
        return paiseSum
    }

    fun computeBudgetPlannerSummary(
        totalPaise: Long,
        rows: List<BudgetPlannerRowDraft>
    ): BudgetPlannerSummary {
        var assignedPaise = 0L
        var assignedCount = 0
        var hasCategoryOverLimit = false
        for (row in rows) {
            if (row.amountPaise > 0L) {
                assignedPaise += row.amountPaise
                assignedCount++
                if (totalPaise > 0L && row.amountPaise > totalPaise) {
                    hasCategoryOverLimit = true
                }
            }
        }
        val isTotalValid = totalPaise in 1L..MAX_MONTHLY_BUDGET_PAISE
        val leftToAssignPaise = totalPaise - assignedPaise
        val overTotalPaise = if (leftToAssignPaise < 0L) -leftToAssignPaise else 0L
        val status = when {
            !isTotalValid || assignedCount == 0 -> BudgetPlannerStatus.EMPTY
            leftToAssignPaise < 0L -> BudgetPlannerStatus.OVER_TOTAL
            leftToAssignPaise == 0L -> BudgetPlannerStatus.FULLY_ASSIGNED
            else -> BudgetPlannerStatus.PARTLY_ASSIGNED
        }
        val canSave = isTotalValid && assignedCount > 0 && leftToAssignPaise >= 0L
        return BudgetPlannerSummary(
            totalPaise = totalPaise,
            assignedPaise = assignedPaise,
            leftToAssignPaise = leftToAssignPaise,
            overTotalPaise = overTotalPaise,
            assignedCount = assignedCount,
            status = status,
            canSave = canSave,
            isTotalValid = isTotalValid,
            hasCategoryOverLimit = hasCategoryOverLimit
        )
    }

    fun copyLastMonthBudgetRows(
        allBudgets: List<BudgetEntity>,
        targetYear: Int,
        targetMonth: Int
    ): Map<String, CopiedMonthBudgetValue> {
        val prevYm = YearMonth.of(targetYear, targetMonth).minusMonths(1)
        val prevStart = formatMonthStart(prevYm.year, prevYm.monthValue)
        val out = LinkedHashMap<String, CopiedMonthBudgetValue>()
        for (b in allBudgets) {
            if (resolveMonthStart(b) == prevStart && b.amount > 0.0) {
                out[b.categoryId] = CopiedMonthBudgetValue(
                    amount = b.amount,
                    repeatMonthly = b.repeatMonthly
                )
            }
        }
        return out
    }

    /**
     * Averages each category's expenses across the prior 3 IST calendar months,
     * rounding each average to the nearest ₹100.
     */
    fun computeThreeMonthAverageBudgets(
        transactions: List<TransactionEntity>,
        categoryIds: List<String>,
        targetYear: Int,
        targetMonth: Int
    ): ThreeMonthAvgBudgetResult {
        val anchor = YearMonth.of(targetYear, targetMonth)
        val priorMonthKeys = (1L..3L).map { offset ->
            val ym = anchor.minusMonths(offset)
            "%04d-%02d".format(Locale.US, ym.year, ym.monthValue)
        }.toSet()

        val catSet = categoryIds.toSet()
        val sumPaiseByCat = LinkedHashMap<String, Long>()
        for (tx in deduplicateById(transactions)) {
            if (normalizeType(tx.type) != "expense") continue
            val catId = tx.categoryId ?: continue
            if (!catSet.contains(catId)) continue
            val paise = toPaise(tx.amount)
            if (paise <= 0L) continue
            val ym = parseYearMonth(tx.date) ?: continue
            val key = "%04d-%02d".format(Locale.US, ym.first, ym.second)
            if (!priorMonthKeys.contains(key)) continue
            sumPaiseByCat[catId] = (sumPaiseByCat[catId] ?: 0L) + paise
        }

        val limits = LinkedHashMap<String, Double>()
        var totalPaise = 0L
        for (catId in categoryIds) {
            val sumPaise = sumPaiseByCat[catId] ?: 0L
            if (sumPaise <= 0L) continue
            val avgPaise = sumPaise.toDouble() / 3.0
            // Round to nearest ₹100 (10,000 paise) using standard half-up rounding
            val rounded100Paise = ((avgPaise + 5000.0) / 10000.0).toLong() * 10000L
            if (rounded100Paise > 0L) {
                limits[catId] = fromPaise(rounded100Paise)
                totalPaise += rounded100Paise
            }
        }
        return ThreeMonthAvgBudgetResult(
            limitsByCategory = limits,
            totalAmount = fromPaise(totalPaise)
        )
    }

    /**
     * Evenly distributes leftToAssignPaise across emptyCategoryIds without rounding drift.
     */
    fun splitRemainingEvenly(
        leftToAssignPaise: Long,
        emptyCategoryIds: List<String>
    ): Map<String, Double> {
        if (leftToAssignPaise <= 0L || emptyCategoryIds.isEmpty()) return emptyMap()
        val count = emptyCategoryIds.size.toLong()
        val out = LinkedHashMap<String, Double>()
        if (leftToAssignPaise % 100L == 0L) {
            val totalRupees = leftToAssignPaise / 100L
            val baseRupees = totalRupees / count
            val remRupees = totalRupees % count
            emptyCategoryIds.forEachIndexed { idx, catId ->
                val shareRupees = baseRupees + if (idx < remRupees) 1L else 0L
                out[catId] = shareRupees.toDouble()
            }
        } else {
            val basePaise = leftToAssignPaise / count
            val remPaise = leftToAssignPaise % count
            emptyCategoryIds.forEachIndexed { idx, catId ->
                val sharePaise = basePaise + if (idx < remPaise) 1L else 0L
                out[catId] = fromPaise(sharePaise)
            }
        }
        return out
    }

    fun planLegacyMonthlyBudgetPlans(
        existingBudgets: List<BudgetEntity>,
        existingPlans: List<MonthlyBudgetPlanEntity>,
        userId: String,
        createdAt: String = ""
    ): List<MonthlyBudgetPlanEntity> {
        if (existingBudgets.isEmpty()) return emptyList()
        val existingMonths = existingPlans.map { it.month }.toSet()
        val sumPaiseByMonth = LinkedHashMap<String, Long>()
        var fallbackUserId = userId

        for (b in existingBudgets) {
            val ms = resolveMonthStart(b)
            if (fallbackUserId.isBlank() && b.userId.isNotBlank()) fallbackUserId = b.userId
            val p = toPaise(b.amount)
            if (p > 0L) {
                sumPaiseByMonth[ms] = (sumPaiseByMonth[ms] ?: 0L) + p
            }
        }

        val additions = mutableListOf<MonthlyBudgetPlanEntity>()
        for ((monthStart, sumPaise) in sumPaiseByMonth) {
            if (!existingMonths.contains(monthStart) && sumPaise > 0L) {
                additions.add(
                    MonthlyBudgetPlanEntity(
                        id = UUID.randomUUID().toString(),
                        userId = fallbackUserId,
                        month = monthStart,
                        totalAmountPaise = sumPaise.coerceAtMost(MAX_MONTHLY_BUDGET_PAISE),
                        createdAt = createdAt,
                        syncStatus = SyncStatus.PENDING_INSERT
                    )
                )
            }
        }
        return additions
    }

    /**
     * When opening or starting a month with no budgets yet, copies limits (never spent) from the
     * most recent prior month for budgets with repeatMonthly = true.
     */
    fun planRecurringMonthBudgets(
        allBudgets: List<BudgetEntity>,
        targetYear: Int,
        targetMonth: Int,
        userId: String,
        createdAt: String = ""
    ): List<BudgetEntity> {
        val targetStart = formatMonthStart(targetYear, targetMonth)
        if (allBudgets.any { resolveMonthStart(it) == targetStart }) {
            return emptyList()
        }

        val priorBudgets = allBudgets.filter { resolveMonthStart(it) < targetStart }
        if (priorBudgets.isEmpty()) return emptyList()

        val latestPriorMonthStart = priorBudgets.maxOf { resolveMonthStart(it) }
        val repeatingSources = priorBudgets
            .filter { resolveMonthStart(it) == latestPriorMonthStart && it.repeatMonthly }
            .distinctBy { it.categoryId }

        return repeatingSources.map { src ->
            BudgetEntity(
                id = UUID.randomUUID().toString(),
                userId = userId.ifBlank { src.userId },
                categoryId = src.categoryId,
                month = targetMonth,
                year = targetYear,
                monthStart = targetStart,
                repeatMonthly = true,
                amount = src.amount,
                createdAt = createdAt,
                syncStatus = SyncStatus.PENDING_INSERT
            )
        }
    }

    /**
     * Ensures each existing category budget covers the current IST month + next 11 months (12 months total),
     * preserving existing rows and deleting nothing.
     */
    fun planLegacyBudgets12Months(
        existingBudgets: List<BudgetEntity>,
        currentIstYm: YearMonth = currentIstYearMonth(),
        userId: String,
        createdAt: String = ""
    ): List<BudgetEntity> {
        if (existingBudgets.isEmpty()) return emptyList()
        val existingKeys = existingBudgets
            .map { "${it.categoryId}|${resolveMonthStart(it)}" }
            .toMutableSet()

        val latestByCat = existingBudgets
            .sortedWith(compareBy<BudgetEntity> { resolveMonthStart(it) }.thenBy { it.createdAt })
            .associateBy { it.categoryId }

        val additions = mutableListOf<BudgetEntity>()
        for ((catId, src) in latestByCat) {
            for (offset in 0L..11L) {
                val ym = currentIstYm.plusMonths(offset)
                val monthStart = formatMonthStart(ym.year, ym.monthValue)
                val key = "$catId|$monthStart"
                if (existingKeys.add(key)) {
                    additions.add(
                        BudgetEntity(
                            id = UUID.randomUUID().toString(),
                            userId = userId.ifBlank { src.userId },
                            categoryId = catId,
                            month = ym.monthValue,
                            year = ym.year,
                            monthStart = monthStart,
                            repeatMonthly = src.repeatMonthly,
                            amount = src.amount,
                            createdAt = createdAt,
                            syncStatus = SyncStatus.PENDING_INSERT
                        )
                    )
                }
            }
        }
        return additions
    }

    /**
     * Evaluates threshold alerts (80% warning & 100% exceeded) for the given month,
     * returning ONLY newly crossed thresholds not yet recorded in existingLogs.
     */
    fun evaluateNewBudgetAlerts(
        budgets: List<BudgetEntity>,
        transactions: List<TransactionEntity>,
        existingLogs: List<BudgetAlertLogEntity>,
        targetYear: Int,
        targetMonth: Int
    ): List<PendingBudgetThresholdAlert> {
        val monthStart = formatMonthStart(targetYear, targetMonth)
        val aggregate = computeMonthlyBudgets(budgets, transactions, targetYear, targetMonth)
        val alreadySent = existingLogs
            .filter { it.monthStart == monthStart }
            .map { "${it.categoryId}|${it.threshold}" }
            .toSet()

        val out = mutableListOf<PendingBudgetThresholdAlert>()
        for (item in aggregate.items) {
            if (item.limit <= 0.0) continue
            val catId = item.budget.categoryId
            if (item.isExceeded) {
                if (!alreadySent.contains("$catId|100")) {
                    out.add(
                        PendingBudgetThresholdAlert(
                            categoryId = catId,
                            monthStart = monthStart,
                            threshold = 100,
                            percent = item.percent,
                            spent = item.spent,
                            limit = item.limit
                        )
                    )
                }
            } else if (item.isWarning) {
                if (!alreadySent.contains("$catId|80")) {
                    out.add(
                        PendingBudgetThresholdAlert(
                            categoryId = catId,
                            monthStart = monthStart,
                            threshold = 80,
                            percent = item.percent,
                            spent = item.spent,
                            limit = item.limit
                        )
                    )
                }
            }
        }
        return out
    }

    /**
     * Applies an edit to (categoryId, selectedYear, selectedMonth) either to that single month
     * or to that month AND all already-created future months for the same category.
     */
    fun applyBudgetEditScope(
        allBudgets: List<BudgetEntity>,
        categoryId: String,
        targetYear: Int,
        targetMonth: Int,
        newAmount: Double,
        repeatMonthly: Boolean,
        scope: BudgetEditScope,
        userId: String,
        existingId: String? = null,
        createdAt: String = ""
    ): List<BudgetEntity> {
        val targetStart = formatMonthStart(targetYear, targetMonth)
        val existingTarget = allBudgets.firstOrNull {
            it.categoryId == categoryId && resolveMonthStart(it) == targetStart
        }
        val updatedTarget = BudgetEntity(
            id = existingId ?: existingTarget?.id ?: UUID.randomUUID().toString(),
            userId = existingTarget?.userId?.takeIf { it.isNotBlank() } ?: userId,
            categoryId = categoryId,
            month = targetMonth,
            year = targetYear,
            monthStart = targetStart,
            repeatMonthly = repeatMonthly,
            amount = newAmount,
            createdAt = existingTarget?.createdAt?.takeIf { it.isNotBlank() } ?: createdAt,
            syncStatus = if (existingTarget != null || existingId != null) SyncStatus.PENDING_UPDATE else SyncStatus.PENDING_INSERT
        )

        if (scope == BudgetEditScope.THIS_MONTH_ONLY) {
            return listOf(updatedTarget)
        }

        val futureUpdates = allBudgets
            .filter { it.categoryId == categoryId && resolveMonthStart(it) > targetStart }
            .map { future ->
                future.copy(
                    monthStart = resolveMonthStart(future),
                    repeatMonthly = repeatMonthly,
                    amount = newAmount,
                    syncStatus = SyncStatus.PENDING_UPDATE
                )
            }
        return listOf(updatedTarget) + futureUpdates
    }
}
