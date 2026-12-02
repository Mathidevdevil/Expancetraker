package com.spendwise.app.ui.budgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.spendwise.app.data.model.BudgetEntity
import com.spendwise.app.data.model.CategoryEntity
import com.spendwise.app.data.repository.FinanceRepository
import com.spendwise.app.ui.components.CategoryIconView
import com.spendwise.app.ui.components.glass.GlassCard
import com.spendwise.app.ui.components.glass.GlassDeleteConfirmDialog
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.components.glass.GlassRow
import com.spendwise.app.ui.components.glass.GlassSecondaryButton
import com.spendwise.app.ui.theme.*
import com.spendwise.app.util.BudgetEditScope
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

data class BudgetItemUi(
    val budget: BudgetEntity,
    val category: CategoryEntity?,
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
    val totalBudget: Double = 0.0,
    val totalSpent: Double = 0.0,
    val totalRemaining: Double = 0.0,
    val totalOverAmount: Double = 0.0,
    val overallPercent: Float = 0f,
    val selectedMonth: Int = FinanceCalculator.currentIstYearMonth().monthValue,
    val selectedYear: Int = FinanceCalculator.currentIstYearMonth().year,
    val monthName: String = "",
    val currencySymbol: String = "₹",
    val availableCategories: List<CategoryEntity> = emptyList()
)

@HiltViewModel
class BudgetsViewModel @Inject constructor(
    private val repository: FinanceRepository
) : ViewModel() {

    private val _selectedYearMonth = MutableStateFlow(FinanceCalculator.currentIstYearMonth())

    init {
        viewModelScope.launch {
            repository.ensureLegacyBudgetsMigrated12Months()
            val ym = _selectedYearMonth.value
            repository.ensureMonthBudgetsInitialized(ym.year, ym.monthValue)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<BudgetsUiState> = _selectedYearMonth.flatMapLatest { ym ->
        combine(
            repository.getBudgetsForMonth(ym.monthValue, ym.year),
            repository.allCategories,
            repository.transactionsWithDetails
        ) { budgets, categories, txs ->
            val catMap = categories.associateBy { it.id }

            // Compute expense in this IST month via shared exact paise engine using resolved canonical category IDs
            val resolvedTxs = txs.map { item ->
                val resolvedCatId = item.category?.id ?: item.transaction.categoryId
                if (resolvedCatId != item.transaction.categoryId) {
                    item.transaction.copy(categoryId = resolvedCatId)
                } else {
                    item.transaction
                }
            }
            val agg = FinanceCalculator.computeMonthlyBudgets(
                budgets = budgets,
                transactions = resolvedTxs,
                targetYear = ym.year,
                targetMonth = ym.monthValue
            )

            val budgetItems = agg.items.map { item ->
                BudgetItemUi(
                    budget = item.budget,
                    category = catMap[item.budget.categoryId],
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
            val budgetedCatIds = agg.items.map { it.budget.categoryId }.toSet()
            val availCats = categories.filter { it.type == "expense" && !budgetedCatIds.contains(it.id) }

            BudgetsUiState(
                items = budgetItems,
                totalBudget = agg.totalLimit,
                totalSpent = agg.totalSpent,
                totalRemaining = agg.totalRemaining,
                totalOverAmount = agg.totalOverAmount,
                overallPercent = agg.overallPercent,
                selectedMonth = ym.monthValue,
                selectedYear = ym.year,
                monthName = monthDisplay,
                currencySymbol = repository.selectedCurrencySymbol,
                availableCategories = availCats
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

    fun saveBudget(categoryId: String, amount: Double, repeatMonthly: Boolean = true) {
        val ym = _selectedYearMonth.value
        viewModelScope.launch {
            repository.setBudget(
                categoryId = categoryId,
                month = ym.monthValue,
                year = ym.year,
                amount = amount,
                repeatMonthly = repeatMonthly,
                scope = BudgetEditScope.THIS_MONTH_ONLY
            )
        }
    }

    fun updateBudget(
        budgetId: String,
        categoryId: String,
        amount: Double,
        repeatMonthly: Boolean,
        scope: BudgetEditScope
    ) {
        val ym = _selectedYearMonth.value
        viewModelScope.launch {
            repository.setBudget(
                categoryId = categoryId,
                month = ym.monthValue,
                year = ym.year,
                amount = amount,
                existingId = budgetId,
                repeatMonthly = repeatMonthly,
                scope = scope
            )
        }
    }

    fun deleteBudget(budgetId: String) {
        viewModelScope.launch {
            repository.deleteBudget(budgetId)
        }
    }
}

@Composable
fun BudgetsScreen(
    viewModel: BudgetsViewModel,
    isDark: Boolean = isSystemInDarkTheme()
) {
    val state by viewModel.uiState.collectAsState()
    val swColors = MaterialTheme.spendwiseColors
    var isAddDialogOpen by remember { mutableStateOf(false) }
    var editingBudget by remember { mutableStateOf<BudgetItemUi?>(null) }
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
                        text = "Category limits & threshold alerts for ${state.monthName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = swColors.textMuted
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                GlassSecondaryButton(
                    text = "Add Target",
                    leadingIcon = {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = swColors.accent
                        )
                    },
                    isDark = isDark,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isAddDialogOpen = true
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

        // Overall Monthly Health Card (Apple Liquid Glass)
        item {
            GlassCard(
                shape = RoundedCornerShape(24.dp),
                isDark = isDark,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                ) {
                    val overallPct = state.overallPercent.toInt()
                    val isTotalOver = state.totalOverAmount > 0.0
                    val progressColor = if (isTotalOver || overallPct >= 100) swColors.expense else if (overallPct >= 80) swColors.warning else swColors.income

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "TOTAL MONTHLY BUDGET",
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
                                text = "$overallPct% Used",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = progressColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Hero Budget Numbers
                    Text(
                        text = "${CurrencyFormatter.format(state.totalSpent, state.currencySymbol, false)} / ${CurrencyFormatter.format(state.totalBudget, state.currencySymbol, false)}",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Black,
                        color = swColors.textPrimary
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = if (isTotalOver) {
                            "${CurrencyFormatter.format(state.totalOverAmount, state.currencySymbol, false)} over budget"
                        } else {
                            "${CurrencyFormatter.format(state.totalRemaining.coerceAtLeast(0.0), state.currencySymbol, false)} remaining"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isTotalOver) swColors.expense else swColors.textMuted
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Slim Progress Bar
                    val pct = (state.overallPercent / 100f).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { pct },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = progressColor,
                        trackColor = swColors.surfaceBorder
                    )
                }
            }
        }

        // Category Budgets Header
        item {
            Text(
                text = "CATEGORY TARGETS",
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
                        editingBudget = item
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
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CategoryIconView(
                                    iconName = item.category?.icon ?: "Tag",
                                    colorHex = item.category?.color ?: DEFAULT_CATEGORY_COLOR_HEX,
                                    size = 40.dp
                                )
                                Column {
                                    Text(
                                        text = item.category?.name ?: "Category",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = swColors.textPrimary
                                    )
                                    Text(
                                        text = if (item.budget.repeatMonthly) {
                                            "Limit: ${CurrencyFormatter.format(item.budget.amount, state.currencySymbol, false)} · Repeats monthly"
                                        } else {
                                            "Limit: ${CurrencyFormatter.format(item.budget.amount, state.currencySymbol, false)} · One month"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = swColors.textMuted
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (item.isExceeded) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = swColors.expense.copy(alpha = if (isDark) 0.25f else 0.15f)
                                    ) {
                                        Text(
                                            text = "Exceeded (100%+)",
                                            color = swColors.expense,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                } else if (item.isWarning) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = swColors.warning.copy(alpha = if (isDark) 0.25f else 0.15f)
                                    ) {
                                        Text(
                                            text = "Warning (80%+)",
                                            color = swColors.warning,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        editingBudget = item
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Edit Target",
                                        tint = swColors.accent,
                                        modifier = Modifier.size(19.dp)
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
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }

                        // Slim Progress Bar
                        LinearProgressIndicator(
                            progress = { (item.percent / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = statusColor,
                            trackColor = swColors.surfaceBorder
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Spent: ${CurrencyFormatter.format(item.spent, state.currencySymbol, false)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = swColors.textMuted
                            )
                            Text(
                                text = if (item.isOverBudget) {
                                    "${CurrencyFormatter.format(item.overAmount, state.currencySymbol, false)} over"
                                } else {
                                    "${CurrencyFormatter.format(item.remaining.coerceAtLeast(0.0), state.currencySymbol, false)} left"
                                },
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.isOverBudget) swColors.expense else swColors.textPrimary
                            )
                            Text(
                                text = "${item.percent.toInt()}%",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDeleteBudget?.let { item ->
        val formattedBudget = CurrencyFormatter.format(item.budget.amount, state.currencySymbol, false)
        val categoryName = item.category?.name ?: "this category"
        GlassDeleteConfirmDialog(
            title = "Delete Budget?",
            message = "Are you sure you want to remove the monthly budget of $formattedBudget for \"$categoryName\"? This action cannot be undone.",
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

    if (isAddDialogOpen) {
        AddBudgetDialog(
            availableCategories = state.availableCategories,
            monthName = state.monthName,
            currencySymbol = state.currencySymbol,
            isDark = isDark,
            onDismiss = { isAddDialogOpen = false },
            onSave = { catId, amt, repeatMonthly ->
                viewModel.saveBudget(catId, amt, repeatMonthly)
                isAddDialogOpen = false
            }
        )
    }

    editingBudget?.let { item ->
        key(item.budget.id) {
            EditBudgetDialog(
                item = item,
                monthName = state.monthName,
                currencySymbol = state.currencySymbol,
                isDark = isDark,
                onDismiss = { editingBudget = null },
                onSave = { newAmount, repeatMonthly, scope ->
                    viewModel.updateBudget(item.budget.id, item.budget.categoryId, newAmount, repeatMonthly, scope)
                    editingBudget = null
                }
            )
        }
    }
}

@Composable
fun EditBudgetDialog(
    item: BudgetItemUi,
    monthName: String,
    currencySymbol: String,
    isDark: Boolean = isSystemInDarkTheme(),
    onDismiss: () -> Unit,
    onSave: (amount: Double, repeatMonthly: Boolean, scope: BudgetEditScope) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val initialAmt = item.budget.amount
    var amountText by remember {
        mutableStateOf(if (initialAmt % 1.0 == 0.0) initialAmt.toLong().toString() else initialAmt.toString())
    }
    var repeatMonthly by remember { mutableStateOf(item.budget.repeatMonthly) }
    var applyScope by remember { mutableStateOf(BudgetEditScope.THIS_MONTH_ONLY) }

    val swColors = MaterialTheme.spendwiseColors
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = swColors.inputFill,
        unfocusedContainerColor = swColors.inputFill,
        focusedBorderColor = swColors.accent,
        unfocusedBorderColor = swColors.inputBorder,
        focusedTextColor = swColors.textPrimary,
        unfocusedTextColor = swColors.textPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(
            1.dp,
            swColors.glassBorderBrush,
            RoundedCornerShape(26.dp)
        ),
        shape = RoundedCornerShape(26.dp),
        containerColor = swColors.solidSurface,
        title = {
            Text(
                "Edit Target",
                fontWeight = FontWeight.Bold,
                color = swColors.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Category Banner
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(swColors.glassFill)
                        .border(1.dp, swColors.glassBorderBrush, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CategoryIconView(
                        iconName = item.category?.icon ?: "Tag",
                        colorHex = item.category?.color ?: DEFAULT_CATEGORY_COLOR_HEX,
                        size = 38.dp
                    )
                    Column {
                        Text(
                            text = item.category?.name ?: "Category",
                            fontWeight = FontWeight.Bold,
                            color = swColors.textPrimary
                        )
                        Text(
                            text = "Currently spent: ${CurrencyFormatter.format(item.spent, currencySymbol, false)}",
                            fontSize = 12.sp,
                            color = swColors.textMuted
                        )
                    }
                }

                // Quick Increment Chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(500, 1000, 2000, 5000).forEach { inc ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(swColors.glassFill)
                                .border(1.dp, swColors.glassBorderBrush, RoundedCornerShape(10.dp))
                                .clickable {
                                    val cur = amountText.toDoubleOrNull() ?: 0.0
                                    amountText = (cur + inc).toLong().toString()
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+$inc",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = swColors.textPrimary
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Monthly Budget Limit ($currencySymbol)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Repeat every month",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = swColors.textPrimary
                        )
                        Text(
                            text = "Copy this limit when a new month opens",
                            style = MaterialTheme.typography.bodySmall,
                            color = swColors.textMuted
                        )
                    }
                    Switch(
                        checked = repeatMonthly,
                        onCheckedChange = { repeatMonthly = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = swColors.onPrimary,
                            checkedTrackColor = swColors.primary
                        )
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Apply changes to",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = swColors.textMuted
                    )
                    listOf(
                        BudgetEditScope.THIS_MONTH_ONLY to "This month only ($monthName)",
                        BudgetEditScope.THIS_AND_FUTURE_MONTHS to "This month and all future months"
                    ).forEach { (scopeOption, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { applyScope = scopeOption }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(
                                selected = applyScope == scopeOption,
                                onClick = { applyScope = scopeOption },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = swColors.accent
                                )
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = swColors.textPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            var isUpdating by remember { mutableStateOf(false) }
            GlassGradientButton(
                text = "Update Target",
                isDark = isDark,
                onClick = {
                    if (isUpdating) return@GlassGradientButton
                    val amt = amountText.toDoubleOrNull()
                    if (amt != null && amt > 0) {
                        isUpdating = true
                        onSave(amt, repeatMonthly, applyScope)
                    }
                },
                enabled = !isUpdating && (amountText.toDoubleOrNull() ?: 0.0) > 0,
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "Cancel",
                    color = swColors.textMuted
                )
            }
        }
    )
}

@Composable
fun AddBudgetDialog(
    availableCategories: List<CategoryEntity>,
    monthName: String,
    currencySymbol: String,
    isDark: Boolean = isSystemInDarkTheme(),
    onDismiss: () -> Unit,
    onSave: (categoryId: String, amount: Double, repeatMonthly: Boolean) -> Unit
) {
    val swColors = MaterialTheme.spendwiseColors
    var selectedCatId by remember { mutableStateOf(availableCategories.firstOrNull()?.id ?: "") }
    var amountText by remember { mutableStateOf("") }
    var repeatMonthly by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(
            1.dp,
            swColors.glassBorderBrush,
            RoundedCornerShape(26.dp)
        ),
        shape = RoundedCornerShape(26.dp),
        containerColor = swColors.solidSurface,
        title = {
            Column {
                Text(
                    "Set Monthly Target",
                    fontWeight = FontWeight.Bold,
                    color = swColors.textPrimary
                )
                Text(
                    monthName,
                    style = MaterialTheme.typography.bodySmall,
                    color = swColors.textMuted
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (availableCategories.isEmpty()) {
                    Text(
                        "All expense categories already have budgets configured.",
                        color = swColors.textMuted
                    )
                } else {
                    Text(
                        "Select Category",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = swColors.textMuted
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        availableCategories.forEach { cat ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { selectedCatId = cat.id }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadioButton(
                                    selected = selectedCatId == cat.id,
                                    onClick = { selectedCatId = cat.id },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = swColors.accent
                                    )
                                )
                                Text(
                                    cat.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = swColors.textPrimary
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Budget Limit ($currencySymbol)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = swColors.inputFill,
                            unfocusedContainerColor = swColors.inputFill,
                            focusedBorderColor = swColors.accent,
                            unfocusedBorderColor = swColors.inputBorder,
                            focusedTextColor = swColors.textPrimary,
                            unfocusedTextColor = swColors.textPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Repeat every month",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = swColors.textPrimary
                            )
                            Text(
                                text = "Auto-copy limit to future months",
                                style = MaterialTheme.typography.bodySmall,
                                color = swColors.textMuted
                            )
                        }
                        Switch(
                            checked = repeatMonthly,
                            onCheckedChange = { repeatMonthly = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = swColors.onPrimary,
                                checkedTrackColor = swColors.primary
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            var isSavingNew by remember { mutableStateOf(false) }
            GlassGradientButton(
                text = "Save Target",
                isDark = isDark,
                onClick = {
                    if (isSavingNew) return@GlassGradientButton
                    val amt = amountText.toDoubleOrNull()
                    if (amt != null && amt > 0 && selectedCatId.isNotEmpty()) {
                        isSavingNew = true
                        onSave(selectedCatId, amt, repeatMonthly)
                    }
                },
                enabled = !isSavingNew && availableCategories.isNotEmpty() && selectedCatId.isNotEmpty() && (amountText.toDoubleOrNull() ?: 0.0) > 0,
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "Cancel",
                    color = swColors.textMuted
                )
            }
        }
    )
}
