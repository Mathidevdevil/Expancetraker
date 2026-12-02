package com.spendwise.app.ui.budgets

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spendwise.app.data.model.BudgetEntity
import com.spendwise.app.data.model.CategoryEntity
import com.spendwise.app.data.model.MonthlyBudgetPlanEntity
import com.spendwise.app.data.model.TransactionEntity
import com.spendwise.app.data.repository.FinanceRepository
import com.spendwise.app.ui.components.CategoryIconView
import com.spendwise.app.ui.components.glass.GlassCard
import com.spendwise.app.ui.components.glass.GlassDeleteConfirmDialog
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.components.glass.GlassRow
import com.spendwise.app.ui.components.glass.GlassSecondaryButton
import com.spendwise.app.ui.theme.DEFAULT_CATEGORY_COLOR_HEX
import com.spendwise.app.ui.theme.spendwiseColors
import com.spendwise.app.util.BudgetEditScope
import com.spendwise.app.util.BudgetPlannerRowDraft
import com.spendwise.app.util.BudgetPlannerStatus
import com.spendwise.app.util.CurrencyFormatter
import com.spendwise.app.util.FinanceCalculator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.*
import javax.inject.Inject
import kotlin.math.roundToInt

private val PREFERRED_EXPENSE_CATEGORY_ORDER = listOf(
    "cat-bills",
    "cat-groc",
    "cat-food",
    "cat-shop",
    "cat-trans",
    "cat-edu",
    "cat-ent",
    "cat-health",
    "cat-loans-emi",
    "cat-travel",
    "cat-other-exp"
)

data class BudgetItemUi(
    val budget: BudgetEntity,
    val category: CategoryEntity?,
    val displayName: String,
    val isCategoryRemoved: Boolean,
    val spent: Double,
    val remaining: Double,
    val overAmount: Double,
    val percent: Float,
    val isWarning: Boolean,
    val isExceeded: Boolean,
    val isOverBudget: Boolean
)

data class BudgetsUiState(
    val items: List<BudgetItemUi> = emptyList(),
    val planTotal: Double = 0.0,
    val assignedTotal: Double = 0.0,
    val unassigned: Double = 0.0,
    val totalBudget: Double = 0.0,
    val totalSpent: Double = 0.0,
    val totalSpentAllExpenses: Double = 0.0,
    val spentOutsideBudgeted: Double = 0.0,
    val totalRemaining: Double = 0.0,
    val planRemaining: Double = 0.0,
    val totalOverAmount: Double = 0.0,
    val planOverAmount: Double = 0.0,
    val overallPercent: Float = 0f,
    val planPercent: Float = 0f,
    val selectedMonth: Int = FinanceCalculator.currentIstYearMonth().monthValue,
    val selectedYear: Int = FinanceCalculator.currentIstYearMonth().year,
    val monthName: String = "",
    val currencySymbol: String = "₹",
    val hasExplicitPlanOrBudgets: Boolean = false
)

data class PlannerCategoryTemplate(
    val categoryId: String,
    val name: String,
    val icon: String,
    val colorHex: String,
    val isCategoryRemoved: Boolean,
    val initialAmount: Double,
    val initialRepeatMonthly: Boolean
)

data class PlannerMonthContext(
    val year: Int,
    val month: Int,
    val monthName: String,
    val existingTotalAmount: Double?,
    val monthIncome: Double,
    val rows: List<PlannerCategoryTemplate>,
    val hasExistingSavedData: Boolean
)

@HiltViewModel
class BudgetsViewModel @Inject constructor(
    private val repository: FinanceRepository
) : ViewModel() {

    private val _selectedYearMonth = MutableStateFlow(FinanceCalculator.currentIstYearMonth())

    private val allBudgetsState = repository.allBudgets
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val allPlansState = repository.allMonthlyBudgetPlans
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val allCategoriesState = repository.allCategories
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private val allTransactionsState = repository.transactionsWithDetails
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            repository.ensureLegacyBudgetsMigrated12Months()
            val ym = _selectedYearMonth.value
            repository.ensureMonthBudgetsInitialized(ym.year, ym.monthValue)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<BudgetsUiState> = _selectedYearMonth.flatMapLatest { ym ->
        val monthStart = FinanceCalculator.formatMonthStart(ym.year, ym.monthValue)
        combine(
            repository.getBudgetsForMonth(ym.monthValue, ym.year),
            repository.getMonthlyBudgetPlan(monthStart),
            repository.allCategories,
            repository.transactionsWithDetails
        ) { budgets, plan, categories, txs ->
            val catMap = categories.associateBy { it.id }

            val resolvedTxs = txs.map { item ->
                val resolvedCatId = item.category?.id ?: item.transaction.categoryId
                if (resolvedCatId != item.transaction.categoryId) {
                    item.transaction.copy(categoryId = resolvedCatId)
                } else {
                    item.transaction
                }
            }
            val txCategoryFallbackName = LinkedHashMap<String, String>()
            txs.forEach { item ->
                val c = item.category
                if (c != null && !txCategoryFallbackName.containsKey(c.id)) {
                    txCategoryFallbackName[c.id] = c.name
                }
            }

            val agg = FinanceCalculator.computeMonthlyBudgets(
                budgets = budgets,
                transactions = resolvedTxs,
                targetYear = ym.year,
                targetMonth = ym.monthValue,
                explicitPlanTotal = plan?.totalAmount
            )

            val budgetItems = agg.items.map { item ->
                val activeCat = catMap[item.budget.categoryId]
                val isRemoved = activeCat == null
                val resolvedName = activeCat?.name
                    ?: txCategoryFallbackName[item.budget.categoryId]
                    ?: "Category"
                BudgetItemUi(
                    budget = item.budget,
                    category = activeCat,
                    displayName = resolvedName,
                    isCategoryRemoved = isRemoved,
                    spent = item.spent,
                    remaining = item.remaining,
                    overAmount = item.overAmount,
                    percent = item.percent,
                    isWarning = item.isWarning,
                    isExceeded = item.isExceeded,
                    isOverBudget = item.isOverBudget
                )
            }

            val monthDisplay = "${ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${ym.year}"

            BudgetsUiState(
                items = budgetItems,
                planTotal = agg.planTotal,
                assignedTotal = agg.assignedTotal,
                unassigned = agg.unassigned,
                totalBudget = agg.totalLimit,
                totalSpent = agg.totalSpent,
                totalSpentAllExpenses = agg.totalSpentAllExpenses,
                spentOutsideBudgeted = agg.spentOutsideBudgeted,
                totalRemaining = agg.totalRemaining,
                planRemaining = agg.planRemaining,
                totalOverAmount = agg.totalOverAmount,
                planOverAmount = agg.planOverAmount,
                overallPercent = agg.overallPercent,
                planPercent = agg.planPercent,
                selectedMonth = ym.monthValue,
                selectedYear = ym.year,
                monthName = monthDisplay,
                currencySymbol = repository.selectedCurrencySymbol,
                hasExplicitPlanOrBudgets = plan != null || budgetItems.isNotEmpty()
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BudgetsUiState())

    fun previousMonth() {
        val nextYm = _selectedYearMonth.value.minusMonths(1)
        _selectedYearMonth.value = nextYm
        viewModelScope.launch {
            repository.ensureMonthBudgetsInitialized(nextYm.year, nextYm.monthValue)
        }
    }

    fun nextMonth() {
        val nextYm = _selectedYearMonth.value.plusMonths(1)
        _selectedYearMonth.value = nextYm
        viewModelScope.launch {
            repository.ensureMonthBudgetsInitialized(nextYm.year, nextYm.monthValue)
        }
    }

    fun selectMonth(year: Int, month: Int) {
        val ym = YearMonth.of(year, month)
        _selectedYearMonth.value = ym
        viewModelScope.launch {
            repository.ensureMonthBudgetsInitialized(ym.year, ym.monthValue)
        }
    }

    suspend fun preparePlannerContext(year: Int, month: Int): PlannerMonthContext {
        repository.ensureMonthBudgetsInitialized(year, month)
        val monthStart = FinanceCalculator.formatMonthStart(year, month)
        val allBudgets = repository.allBudgets.first()
        val allPlans = repository.allMonthlyBudgetPlans.first()
        val categories = repository.allCategories.first()
        val txsWithDetails = repository.transactionsWithDetails.first()

        val resolvedTxs: List<TransactionEntity> = txsWithDetails.map { item ->
            val resolvedCatId = item.category?.id ?: item.transaction.categoryId
            if (resolvedCatId != item.transaction.categoryId) {
                item.transaction.copy(categoryId = resolvedCatId)
            } else {
                item.transaction
            }
        }
        val txCatNameMap = txsWithDetails.mapNotNull { it.category }.associate { it.id to it.name }

        val monthBudgets = allBudgets
            .filter { FinanceCalculator.resolveMonthStart(it) == monthStart }
            .map { b ->
                val canonical = repository.resolveCanonicalCategoryId(b.categoryId) ?: b.categoryId
                if (canonical != b.categoryId) b.copy(categoryId = canonical) else b
            }
            .distinctBy { it.categoryId }
        val monthBudgetByCat = monthBudgets.associateBy { it.categoryId }
        val plan = allPlans.firstOrNull { it.month == monthStart }

        val expenseCats = categories
            .filter { it.type.equals("expense", ignoreCase = true) }
            .sortedWith(
                compareBy<CategoryEntity> { cat ->
                    val idx = PREFERRED_EXPENSE_CATEGORY_ORDER.indexOf(cat.id)
                    if (idx >= 0) idx else Int.MAX_VALUE
                }.thenBy { it.name.lowercase(Locale.getDefault()) }
            )

        val seenIds = HashSet<String>()
        val rows = mutableListOf<PlannerCategoryTemplate>()
        for (cat in expenseCats) {
            seenIds.add(cat.id)
            val b = monthBudgetByCat[cat.id]
            rows.add(
                PlannerCategoryTemplate(
                    categoryId = cat.id,
                    name = cat.name,
                    icon = cat.icon,
                    colorHex = cat.color,
                    isCategoryRemoved = false,
                    initialAmount = b?.amount ?: 0.0,
                    initialRepeatMonthly = b?.repeatMonthly ?: true
                )
            )
        }
        // Preserve any removed/hidden category budget rows with fallback name
        for (b in monthBudgets) {
            if (seenIds.add(b.categoryId)) {
                rows.add(
                    PlannerCategoryTemplate(
                        categoryId = b.categoryId,
                        name = txCatNameMap[b.categoryId] ?: "Category",
                        icon = "Tag",
                        colorHex = DEFAULT_CATEGORY_COLOR_HEX,
                        isCategoryRemoved = true,
                        initialAmount = b.amount,
                        initialRepeatMonthly = b.repeatMonthly
                    )
                )
            }
        }

        val ym = YearMonth.of(year, month)
        val monthDisplay = "${ym.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${ym.year}"
        val sumLimits = monthBudgets.sumOf { it.amount }
        val initialPlanTotal = when {
            plan != null -> plan.totalAmount
            sumLimits > 0.0 -> sumLimits
            else -> null
        }

        return PlannerMonthContext(
            year = year,
            month = month,
            monthName = monthDisplay,
            existingTotalAmount = initialPlanTotal,
            monthIncome = FinanceCalculator.computeMonthIncomeTotal(resolvedTxs, year, month),
            rows = rows,
            hasExistingSavedData = plan != null || monthBudgets.isNotEmpty()
        )
    }

    fun copyLastMonth(year: Int, month: Int): Map<String, com.spendwise.app.util.CopiedMonthBudgetValue> {
        return FinanceCalculator.copyLastMonthBudgetRows(allBudgetsState.value, year, month)
    }

    fun computeThreeMonthAverage(
        year: Int,
        month: Int,
        categoryIds: List<String>
    ): com.spendwise.app.util.ThreeMonthAvgBudgetResult {
        val resolvedTxs = allTransactionsState.value.map { item ->
            val resolvedCatId = item.category?.id ?: item.transaction.categoryId
            if (resolvedCatId != item.transaction.categoryId) item.transaction.copy(categoryId = resolvedCatId)
            else item.transaction
        }
        return FinanceCalculator.computeThreeMonthAverageBudgets(resolvedTxs, categoryIds, year, month)
    }

    fun saveMonthlyPlan(
        year: Int,
        month: Int,
        totalPaise: Long,
        rows: List<BudgetPlannerRowDraft>,
        scope: BudgetEditScope,
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            try {
                repository.saveMonthlyBudgetPlanAndAllocations(
                    targetYear = year,
                    targetMonth = month,
                    totalPaise = totalPaise,
                    rows = rows,
                    scope = scope
                )
            } finally {
                onComplete()
            }
        }
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch {
            repository.deleteBudget(budgetId)
        }
    }
}

private fun formatEditableAmount(amount: Double): String {
    if (amount <= 0.0) return ""
    val paise = FinanceCalculator.toPaise(amount)
    return if (paise % 100L == 0L) (paise / 100L).toString()
    else "%.2f".format(Locale.US, paise / 100.0)
}

private fun formatEditablePaise(paise: Long): String {
    if (paise <= 0L) return ""
    return if (paise % 100L == 0L) (paise / 100L).toString()
    else "%.2f".format(Locale.US, paise / 100.0)
}

private fun parseSafeColor(hex: String, fallback: Color): Color {
    return runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
}

@Composable
fun BudgetsScreen(
    viewModel: BudgetsViewModel,
    isDark: Boolean = isSystemInDarkTheme()
) {
    val state by viewModel.uiState.collectAsState()
    val swColors = MaterialTheme.spendwiseColors
    var isPlannerOpen by remember { mutableStateOf(false) }
    var plannerInitialFocusCategoryId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteBudget by remember { mutableStateOf<BudgetItemUi?>(null) }
    val haptic = LocalHapticFeedback.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 18.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Budgets",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = swColors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Monthly budget plan & category limits for ${state.monthName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = swColors.textMuted
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                GlassSecondaryButton(
                    text = if (state.hasExplicitPlanOrBudgets) "Edit budget" else "Set budget",
                    leadingIcon = {
                        Icon(
                            if (state.hasExplicitPlanOrBudgets) Icons.Default.Edit else Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = swColors.accent
                        )
                    },
                    isDark = isDark,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        plannerInitialFocusCategoryId = null
                        isPlannerOpen = true
                    }
                )
            }
        }

        // Month Switcher
        item {
            GlassRow(
                isDark = isDark,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.previousMonth()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Default.ChevronLeft,
                            contentDescription = "Previous Month",
                            tint = swColors.textPrimary
                        )
                    }
                    Text(
                        text = state.monthName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = swColors.textPrimary
                    )
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.nextMonth()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Next Month",
                            tint = swColors.textPrimary
                        )
                    }
                }
            }
        }

        // Top Monthly Budget Summary Card
        item {
            GlassCard(
                shape = RoundedCornerShape(24.dp),
                isDark = isDark,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val overallPct = state.planPercent.toInt()
                    val isTotalOver = state.planOverAmount > 0.0
                    val progressColor = if (isTotalOver || overallPct >= 100) swColors.expense else if (overallPct >= 80) swColors.warning else swColors.income

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "MONTHLY BUDGET SUMMARY",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                            color = swColors.accent
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = progressColor.copy(alpha = if (isDark) 0.25f else 0.15f)
                        ) {
                            Text(
                                text = "$overallPct% used",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = progressColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    // Total Budget vs Spent So Far
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = "Spent so far",
                                style = MaterialTheme.typography.labelSmall,
                                color = swColors.textMuted
                            )
                            Text(
                                text = CurrencyFormatter.format(state.totalSpentAllExpenses, state.currencySymbol, false),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Black,
                                color = swColors.textPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Total budget",
                                style = MaterialTheme.typography.labelSmall,
                                color = swColors.textMuted
                            )
                            Text(
                                text = CurrencyFormatter.format(state.planTotal, state.currencySymbol, false),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = swColors.textPrimary
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { (state.planPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = progressColor,
                        trackColor = swColors.surfaceBorder
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isTotalOver) {
                                "Over by: ${CurrencyFormatter.format(state.planOverAmount, state.currencySymbol, false)}"
                            } else {
                                "Remaining: ${CurrencyFormatter.format(state.planRemaining.coerceAtLeast(0.0), state.currencySymbol, false)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isTotalOver) swColors.expense else swColors.income
                        )

                        if (state.unassigned > 0.0) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = swColors.surfaceBorder.copy(alpha = 0.45f)
                            ) {
                                Text(
                                    text = "Unassigned ${CurrencyFormatter.format(state.unassigned, state.currencySymbol, false)}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = swColors.accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (state.spentOutsideBudgeted > 0.0) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = swColors.warning.copy(alpha = if (isDark) 0.18f else 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = swColors.warning,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Spent outside budgeted categories: ${CurrencyFormatter.format(state.spentOutsideBudgeted, state.currencySymbol, false)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = swColors.warning
                                )
                            }
                        }
                    }
                }
            }
        }

        // Category Budgets Header
        item {
            Text(
                text = "CATEGORY BUDGETS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = swColors.textMuted,
                modifier = Modifier.padding(start = 4.dp, top = 4.dp)
            )
        }

        // Category Budgets List
        if (state.items.isEmpty()) {
            item {
                GlassRow(
                    isDark = isDark,
                    shape = RoundedCornerShape(20.dp),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        plannerInitialFocusCategoryId = null
                        isPlannerOpen = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.AccountBalanceWallet,
                                contentDescription = null,
                                tint = swColors.accent,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "No budgets configured for this month",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = swColors.textMuted
                            )
                            Text(
                                text = "Tap \"Set budget\" above to plan and divide your month",
                                style = MaterialTheme.typography.bodySmall,
                                color = swColors.accent
                            )
                        }
                    }
                }
            }
        } else {
            items(state.items, key = { it.budget.id }) { item ->
                val statusColor = if (item.isExceeded || item.isOverBudget) swColors.expense else if (item.isWarning) swColors.warning else swColors.income

                GlassRow(
                    isDark = isDark,
                    shape = RoundedCornerShape(22.dp),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        plannerInitialFocusCategoryId = item.budget.categoryId
                        isPlannerOpen = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                CategoryIconView(
                                    iconName = item.category?.icon ?: "Tag",
                                    colorHex = item.category?.color ?: DEFAULT_CATEGORY_COLOR_HEX,
                                    size = 40.dp
                                )
                                Column {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = item.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = swColors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (item.isCategoryRemoved) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = swColors.warning.copy(alpha = 0.18f)
                                            ) {
                                                Text(
                                                    text = "Category removed",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = swColors.warning,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (item.budget.repeatMonthly) "Repeats every month" else "This month only",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = swColors.textMuted
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "${item.percent.toInt()}%",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = statusColor
                                )

                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        plannerInitialFocusCategoryId = item.budget.categoryId
                                        isPlannerOpen = true
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Edit Budget",
                                        tint = swColors.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        pendingDeleteBudget = item
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = swColors.textMuted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }

                        LinearProgressIndicator(
                            progress = { (item.percent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = statusColor,
                            trackColor = swColors.surfaceBorder
                        )

                        // Three clearly labelled numbers: Limit | Spent | Left / Over by
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Limit",
                                    fontSize = 11.sp,
                                    color = swColors.textMuted
                                )
                                Text(
                                    text = CurrencyFormatter.format(item.budget.amount, state.currencySymbol, false),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = swColors.textPrimary
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "Spent",
                                    fontSize = 11.sp,
                                    color = swColors.textMuted
                                )
                                Text(
                                    text = CurrencyFormatter.format(item.spent, state.currencySymbol, false),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = swColors.textPrimary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (item.isOverBudget) "Over by" else "Left",
                                    fontSize = 11.sp,
                                    color = if (item.isOverBudget) swColors.expense else swColors.textMuted
                                )
                                Text(
                                    text = if (item.isOverBudget) {
                                        CurrencyFormatter.format(item.overAmount, state.currencySymbol, false)
                                    } else {
                                        CurrencyFormatter.format(item.remaining.coerceAtLeast(0.0), state.currencySymbol, false)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (item.isOverBudget) swColors.expense else swColors.income
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (isPlannerOpen) {
        MonthlyBudgetPlannerSheet(
            viewModel = viewModel,
            initialYear = state.selectedYear,
            initialMonth = state.selectedMonth,
            focusCategoryId = plannerInitialFocusCategoryId,
            currencySymbol = state.currencySymbol,
            isDark = isDark,
            onDismiss = { isPlannerOpen = false }
        )
    }

    pendingDeleteBudget?.let { item ->
        val formattedBudget = CurrencyFormatter.format(item.budget.amount, state.currencySymbol, false)
        GlassDeleteConfirmDialog(
            title = "Delete Budget?",
            message = "Are you sure you want to remove the monthly budget of $formattedBudget for \"${item.displayName}\"? This action cannot be undone.",
            confirmText = "Delete",
            cancelText = "Cancel",
            onConfirm = {
                viewModel.deleteBudget(item.budget.id)
                pendingDeleteBudget = null
            },
            onDismiss = {
                pendingDeleteBudget = null
            },
            isDark = isDark
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MonthlyBudgetPlannerSheet(
    viewModel: BudgetsViewModel,
    initialYear: Int,
    initialMonth: Int,
    focusCategoryId: String?,
    currencySymbol: String,
    isDark: Boolean,
    onDismiss: () -> Unit
) {
    val swColors = MaterialTheme.spendwiseColors
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    var plannerYm by remember { mutableStateOf(YearMonth.of(initialYear, initialMonth)) }
    var plannerContext by remember { mutableStateOf<PlannerMonthContext?>(null) }
    var totalText by remember { mutableStateOf("") }
    val amountTextByCat = remember { mutableStateMapOf<String, String>() }
    val repeatByCat = remember { mutableStateMapOf<String, Boolean>() }
    var avgHintText by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var showScopePrompt by remember { mutableStateOf(false) }

    LaunchedEffect(plannerYm) {
        val ctx = viewModel.preparePlannerContext(plannerYm.year, plannerYm.monthValue)
        plannerContext = ctx
        totalText = ctx.existingTotalAmount?.let { formatEditableAmount(it) } ?: ""
        amountTextByCat.clear()
        repeatByCat.clear()
        ctx.rows.forEach { row ->
            amountTextByCat[row.categoryId] = formatEditableAmount(row.initialAmount)
            repeatByCat[row.categoryId] = row.initialRepeatMonthly
        }
        avgHintText = null
    }

    LaunchedEffect(plannerContext, focusCategoryId) {
        val ctx = plannerContext ?: return@LaunchedEffect
        if (focusCategoryId != null) {
            val idx = ctx.rows.indexOfFirst { it.categoryId == focusCategoryId }
            if (idx >= 0) {
                listState.animateScrollToItem(idx + 3)
            }
        }
    }

    val rows = plannerContext?.rows ?: emptyList()
    val totalPaise = FinanceCalculator.parseBudgetAmountPaise(totalText)
    val rowDrafts = rows.map { row ->
        BudgetPlannerRowDraft(
            categoryId = row.categoryId,
            amountPaise = FinanceCalculator.parseBudgetAmountPaise(amountTextByCat[row.categoryId] ?: ""),
            repeatMonthly = repeatByCat[row.categoryId] ?: true
        )
    }
    val summary = FinanceCalculator.computeBudgetPlannerSummary(totalPaise, rowDrafts)

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = swColors.inputFill,
        unfocusedContainerColor = swColors.inputFill,
        focusedBorderColor = swColors.accent,
        unfocusedBorderColor = swColors.inputBorder,
        focusedTextColor = swColors.textPrimary,
        unfocusedTextColor = swColors.textPrimary
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = swColors.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Bar + Month Switcher
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = swColors.textPrimary
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(swColors.surface)
                            .border(1.dp, swColors.surfaceBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        IconButton(
                            onClick = { plannerYm = plannerYm.minusMonths(1) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Default.ChevronLeft,
                                contentDescription = "Previous month",
                                tint = swColors.textPrimary
                            )
                        }
                        Text(
                            text = plannerContext?.monthName ?: "",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = swColors.textPrimary
                        )
                        IconButton(
                            onClick = { plannerYm = plannerYm.plusMonths(1) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Default.ChevronRight,
                                contentDescription = "Next month",
                                tint = swColors.textPrimary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(48.dp))
                }

                // Scrollable Planner Steps with Sticky Summary Card
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Step 1: Monthly Budget Total
                    item(key = "step1") {
                        GlassRow(
                            isDark = isDark,
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "STEP 1 · MONTHLY BUDGET",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp,
                                    color = swColors.accent
                                )
                                Text(
                                    text = "How much do you plan to spend this month?",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = swColors.textPrimary
                                )
                                OutlinedTextField(
                                    value = totalText,
                                    onValueChange = { raw ->
                                        totalText = FinanceCalculator.sanitizeBudgetAmountInput(raw)
                                    },
                                    prefix = { Text("$currencySymbol ", fontWeight = FontWeight.Bold, color = swColors.accent) },
                                    placeholder = { Text("e.g. 31,000", color = swColors.textMuted) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    isError = totalPaise > FinanceCalculator.MAX_MONTHLY_BUDGET_PAISE,
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (totalPaise > FinanceCalculator.MAX_MONTHLY_BUDGET_PAISE) {
                                    Text(
                                        text = "Maximum monthly budget allowed is $currencySymbol 1,00,00,000",
                                        fontSize = 12.sp,
                                        color = swColors.expense,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                val incomeAmt = plannerContext?.monthIncome ?: 0.0
                                if (incomeAmt > 0.0) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Your income this month: ${CurrencyFormatter.format(incomeAmt, currencySymbol, false)}",
                                            fontSize = 12.sp,
                                            color = swColors.textMuted,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = swColors.primary.copy(alpha = 0.16f),
                                            modifier = Modifier.clickable {
                                                totalText = formatEditableAmount(incomeAmt)
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        ) {
                                            Text(
                                                text = "Use my income",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = swColors.accent,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Sticky Live Summary Card
                    stickyHeader(key = "sticky_summary") {
                        Surface(
                            color = swColors.background,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp)
                        ) {
                            GlassCard(
                                isDark = isDark,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column {
                                            Text("Total budget", fontSize = 11.sp, color = swColors.textMuted)
                                            Text(
                                                CurrencyFormatter.format(FinanceCalculator.fromPaise(summary.totalPaise), currencySymbol, false),
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 15.sp,
                                                color = swColors.textPrimary
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("Assigned", fontSize = 11.sp, color = swColors.textMuted)
                                            Text(
                                                CurrencyFormatter.format(FinanceCalculator.fromPaise(summary.assignedPaise), currencySymbol, false),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = swColors.textPrimary
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("Left to assign", fontSize = 11.sp, color = swColors.textMuted)
                                            val leftText = when (summary.status) {
                                                BudgetPlannerStatus.FULLY_ASSIGNED -> "Fully assigned"
                                                BudgetPlannerStatus.OVER_TOTAL -> "${CurrencyFormatter.format(FinanceCalculator.fromPaise(summary.overTotalPaise), currencySymbol, false)} over the total"
                                                else -> CurrencyFormatter.format(FinanceCalculator.fromPaise(summary.leftToAssignPaise.coerceAtLeast(0L)), currencySymbol, false)
                                            }
                                            val leftColor = if (summary.status == BudgetPlannerStatus.OVER_TOTAL) swColors.expense else swColors.income
                                            Text(
                                                text = leftText,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 14.sp,
                                                color = leftColor
                                            )
                                        }
                                    }

                                    // Segmented Category Share Bar
                                    val barTotal = maxOf(summary.totalPaise, summary.assignedPaise).coerceAtLeast(1L)
                                    val assignedSlices = rowDrafts.mapIndexedNotNull { index, draft ->
                                        if (draft.amountPaise <= 0L) null
                                        else {
                                            val catColorHex = rows[index].colorHex
                                            val color = parseSafeColor(
                                                catColorHex,
                                                swColors.chartColors[index % swColors.chartColors.size]
                                            )
                                            color to draft.amountPaise
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(swColors.surfaceBorder),
                                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                                    ) {
                                        assignedSlices.forEach { (sliceColor, amtPaise) ->
                                            val frac = (amtPaise.toFloat() / barTotal.toFloat()).coerceAtLeast(0.01f)
                                            Box(
                                                modifier = Modifier
                                                    .weight(frac)
                                                    .fillMaxHeight()
                                                    .background(
                                                        if (summary.status == BudgetPlannerStatus.OVER_TOTAL) swColors.expense.copy(alpha = 0.85f)
                                                        else sliceColor
                                                    )
                                            )
                                        }
                                        if (summary.leftToAssignPaise > 0L) {
                                            val leftFrac = (summary.leftToAssignPaise.toFloat() / barTotal.toFloat()).coerceAtLeast(0.01f)
                                            Box(
                                                modifier = Modifier
                                                    .weight(leftFrac)
                                                    .fillMaxHeight()
                                                    .background(Color.Transparent)
                                            )
                                        }
                                    }
                                    if (summary.leftToAssignPaise > 0L && summary.totalPaise > 0L) {
                                        Text(
                                            text = "Empty bar section = Left to assign (${CurrencyFormatter.format(FinanceCalculator.fromPaise(summary.leftToAssignPaise), currencySymbol, false)})",
                                            fontSize = 11.sp,
                                            color = swColors.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Step 2 Header + Helpers
                    item(key = "helpers") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "STEP 2 · DIVIDE IT INTO CATEGORIES",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                color = swColors.accent
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = swColors.surface,
                                    modifier = Modifier
                                        .border(1.dp, swColors.surfaceBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            val copied = viewModel.copyLastMonth(plannerYm.year, plannerYm.monthValue)
                                            rows.forEach { r ->
                                                val v = copied[r.categoryId]
                                                amountTextByCat[r.categoryId] = v?.let { formatEditableAmount(it.amount) } ?: ""
                                                if (v != null) repeatByCat[r.categoryId] = v.repeatMonthly
                                            }
                                            avgHintText = if (copied.isEmpty()) "No budgets found in previous month" else null
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                ) {
                                    Text(
                                        text = "Copy last month",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = swColors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = swColors.surface,
                                    modifier = Modifier
                                        .border(1.dp, swColors.surfaceBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            val avg = viewModel.computeThreeMonthAverage(
                                                plannerYm.year,
                                                plannerYm.monthValue,
                                                rows.map { it.categoryId }
                                            )
                                            rows.forEach { r ->
                                                val v = avg.limitsByCategory[r.categoryId]
                                                amountTextByCat[r.categoryId] = v?.let { formatEditableAmount(it) } ?: ""
                                            }
                                            avgHintText = if (avg.totalAmount > 0.0) {
                                                "3-month average total: ${CurrencyFormatter.format(avg.totalAmount, currencySymbol, false)}"
                                            } else {
                                                "No prior 3-month spending data found"
                                            }
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                ) {
                                    Text(
                                        text = "Use my average spending",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = swColors.textPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }

                                val emptyCats = rowDrafts.filter { it.amountPaise <= 0L }.map { it.categoryId }
                                val canSplit = summary.leftToAssignPaise > 0L && emptyCats.isNotEmpty()
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = swColors.surface.copy(alpha = if (canSplit) 1f else 0.45f),
                                    modifier = Modifier
                                        .border(1.dp, swColors.surfaceBorder, RoundedCornerShape(12.dp))
                                        .clickable(enabled = canSplit) {
                                            val split = FinanceCalculator.splitRemainingEvenly(summary.leftToAssignPaise, emptyCats)
                                            split.forEach { (catId, share) ->
                                                amountTextByCat[catId] = formatEditableAmount(share)
                                            }
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                ) {
                                    Text(
                                        text = "Split evenly the remaining amount",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (canSplit) swColors.accent else swColors.textMuted,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }

                            if (!avgHintText.isNullOrBlank()) {
                                Text(
                                    text = avgHintText!!,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = swColors.accent
                                )
                            }
                        }
                    }

                    // Category Limit Rows
                    items(rows, key = { it.categoryId }) { row ->
                        val catAmtText = amountTextByCat[row.categoryId] ?: ""
                        val catPaise = FinanceCalculator.parseBudgetAmountPaise(catAmtText)
                        val sharePct = if (summary.totalPaise > 0L && catPaise > 0L) {
                            ((catPaise.toDouble() / summary.totalPaise.toDouble()) * 100.0).roundToInt()
                        } else 0
                        val exceedsTotal = summary.totalPaise > 0L && catPaise > summary.totalPaise
                        val isRepeat = repeatByCat[row.categoryId] ?: true

                        GlassRow(
                            isDark = isDark,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        CategoryIconView(
                                            iconName = row.icon,
                                            colorHex = row.colorHex,
                                            size = 36.dp
                                        )
                                        Column {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = row.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = swColors.textPrimary
                                                )
                                                if (row.isCategoryRemoved) {
                                                    Surface(
                                                        shape = RoundedCornerShape(6.dp),
                                                        color = swColors.warning.copy(alpha = 0.18f)
                                                    ) {
                                                        Text(
                                                            text = "Category removed",
                                                            fontSize = 10.sp,
                                                            color = swColors.warning,
                                                            fontWeight = FontWeight.SemiBold,
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = "$sharePct% of total",
                                                fontSize = 11.sp,
                                                color = swColors.textMuted
                                            )
                                        }
                                    }

                                    OutlinedTextField(
                                        value = catAmtText,
                                        onValueChange = { raw ->
                                            amountTextByCat[row.categoryId] = FinanceCalculator.sanitizeBudgetAmountInput(raw)
                                        },
                                        prefix = { Text(currencySymbol, fontSize = 13.sp, color = swColors.textMuted) },
                                        placeholder = { Text("0", color = swColors.textMuted) },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        singleLine = true,
                                        isError = exceedsTotal,
                                        shape = RoundedCornerShape(12.dp),
                                        colors = fieldColors,
                                        modifier = Modifier.width(138.dp)
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Repeat every month",
                                        fontSize = 12.sp,
                                        color = swColors.textMuted
                                    )
                                    Switch(
                                        checked = isRepeat,
                                        onCheckedChange = { repeatByCat[row.categoryId] = it },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = swColors.onPrimary,
                                            checkedTrackColor = swColors.primary
                                        )
                                    )
                                }
                            }
                        }
                    }

                    item(key = "bottom_pad") {
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                // Bottom Save Bar & Over-Total Blocker
                Surface(
                    color = swColors.solidSurface,
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, swColors.surfaceBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (summary.status == BudgetPlannerStatus.OVER_TOTAL) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = swColors.expense.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, swColors.expense.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${CurrencyFormatter.format(FinanceCalculator.fromPaise(summary.overTotalPaise), currencySymbol, false)} over the total. Choose an option before saving:",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = swColors.expense
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                totalText = formatEditablePaise(summary.assignedPaise)
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = "Increase total to ${CurrencyFormatter.format(FinanceCalculator.fromPaise(summary.assignedPaise), currencySymbol, false)}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = swColors.textPrimary
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text(
                                                text = "Fix amounts",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = swColors.accent
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        GlassGradientButton(
                            text = if (isSaving) "Saving..." else "Save budget",
                            isDark = isDark,
                            enabled = summary.canSave && !isSaving,
                            onClick = {
                                if (!summary.canSave || isSaving) return@GlassGradientButton
                                if (plannerContext?.hasExistingSavedData == true) {
                                    showScopePrompt = true
                                } else {
                                    isSaving = true
                                    viewModel.saveMonthlyPlan(
                                        year = plannerYm.year,
                                        month = plannerYm.monthValue,
                                        totalPaise = summary.totalPaise,
                                        rows = rowDrafts,
                                        scope = BudgetEditScope.THIS_MONTH_ONLY
                                    ) {
                                        isSaving = false
                                        viewModel.selectMonth(plannerYm.year, plannerYm.monthValue)
                                        onDismiss()
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showScopePrompt) {
        AlertDialog(
            onDismissRequest = { showScopePrompt = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = swColors.solidSurface,
            modifier = Modifier.border(1.dp, swColors.glassBorderBrush, RoundedCornerShape(24.dp)),
            title = {
                Text(
                    "Apply budget changes to",
                    fontWeight = FontWeight.Bold,
                    color = swColors.textPrimary
                )
            },
            text = {
                Text(
                    "Choose whether to update only ${plannerContext?.monthName} or apply this plan and repeating category limits to future months too.",
                    style = MaterialTheme.typography.bodySmall,
                    color = swColors.textMuted
                )
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassGradientButton(
                        text = "This month only (${plannerContext?.monthName})",
                        isDark = isDark,
                        onClick = {
                            showScopePrompt = false
                            isSaving = true
                            viewModel.saveMonthlyPlan(
                                year = plannerYm.year,
                                month = plannerYm.monthValue,
                                totalPaise = summary.totalPaise,
                                rows = rowDrafts,
                                scope = BudgetEditScope.THIS_MONTH_ONLY
                            ) {
                                isSaving = false
                                viewModel.selectMonth(plannerYm.year, plannerYm.monthValue)
                                onDismiss()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            showScopePrompt = false
                            isSaving = true
                            viewModel.saveMonthlyPlan(
                                year = plannerYm.year,
                                month = plannerYm.monthValue,
                                totalPaise = summary.totalPaise,
                                rows = rowDrafts,
                                scope = BudgetEditScope.THIS_AND_FUTURE_MONTHS
                            ) {
                                isSaving = false
                                viewModel.selectMonth(plannerYm.year, plannerYm.monthValue)
                                onDismiss()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            "This month and all future months",
                            fontWeight = FontWeight.SemiBold,
                            color = swColors.accent
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showScopePrompt = false }) {
                    Text("Cancel", color = swColors.textMuted)
                }
            }
        )
    }
}
