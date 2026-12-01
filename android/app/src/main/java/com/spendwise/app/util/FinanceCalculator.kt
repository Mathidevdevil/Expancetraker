package com.spendwise.app.util

import com.spendwise.app.data.model.TransactionEntity
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToLong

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

    private val isoDatePrefixRegex = Regex("""^(\d{4})-(\d{2})-(\d{2})""")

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

    fun parseYearMonth(rawDate: String?): Pair<Int, Int>? {
        if (rawDate.isNullOrBlank()) return null
        val match = isoDatePrefixRegex.find(rawDate.trim()) ?: return null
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
}
