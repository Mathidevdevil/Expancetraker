package com.spendwise.app.ui.loans

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spendwise.app.data.model.LoanEntity
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.ui.components.glass.GlassCard
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.components.glass.GlassIconButton
import com.spendwise.app.ui.components.glass.GlassSecondaryButton
import com.spendwise.app.ui.theme.*
import java.util.Locale

@Composable
fun LoansScreen(
    viewModel: LoansViewModel,
    onBack: () -> Unit,
    onOpenLoanDetail: (String) -> Unit,
    onOpenCalculator: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val colors = MaterialTheme.spendwiseColors
    val isDark = colors.isDark
    val context = LocalContext.current

    var showAddSheet by remember { mutableStateOf(false) }
    var editingLoan by remember { mutableStateOf<LoanEntity?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackgroundBrush)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassIconButton(
                            onClick = onBack,
                            size = 48.dp,
                            isDark = isDark
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.textPrimary
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "EMI & Loans",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${state.activeLoanCount} active ${if (state.activeLoanCount == 1) "loan" else "loans"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassIconButton(
                            onClick = onOpenCalculator,
                            size = 48.dp,
                            isDark = isDark
                        ) {
                            Icon(
                                imageVector = Icons.Default.Calculate,
                                contentDescription = "EMI Calculator",
                                tint = colors.accentGoldText
                            )
                        }
                        GlassIconButton(
                            onClick = {
                                editingLoan = null
                                showAddSheet = true
                            },
                            size = 48.dp,
                            isDark = isDark
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add loan",
                                tint = colors.accentGoldText
                            )
                        }
                    }
                }
            }

            // Hero Summary Card
            item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    isDark = isDark,
                    isHeroCard = true,
                    isElevated = true
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "TOTAL OUTSTANDING PRINCIPAL",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = LoanCalculator.formatInrPaise(state.totalOutstandingPaise),
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = colors.textPrimary
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Monthly EMI",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                                Text(
                                    text = LoanCalculator.formatInrPaise(state.totalMonthlyEmiPaise),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.accentGoldText
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Active Loans",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                                Text(
                                    text = "${state.activeLoanCount}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        val ratioText = state.emiToIncomePercent?.let { pct ->
                            String.format(Locale.US, "EMI is %.1f%% of this month's income", pct)
                        } ?: "EMI is - of this month's income"
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isDark) Plum800.copy(alpha = 0.65f) else Cream200.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Insights,
                                    contentDescription = "Income ratio",
                                    tint = colors.accentGoldText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = ratioText,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                            }
                        }
                    }
                }
            }

            // Outstanding by Loan Stacked Breakdown
            val activeLoans = state.items.filter { !it.summary.isClosed && it.summary.outstandingPaise > 0L }
            if (activeLoans.isNotEmpty() && state.totalOutstandingPaise > 0L) {
                item {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        isDark = isDark
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Outstanding by Loan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(7.dp))
                            ) {
                                val total = state.totalOutstandingPaise.toFloat().coerceAtLeast(1f)
                                var currentX = 0f
                                activeLoans.forEachIndexed { idx, item ->
                                    val sliceW = (item.summary.outstandingPaise.toFloat() / total) * size.width
                                    val barColor = colors.categoryColors[idx % colors.categoryColors.size]
                                    drawRoundRect(
                                        color = barColor,
                                        topLeft = Offset(currentX, 0f),
                                        size = Size(sliceW.coerceAtLeast(4f), size.height),
                                        cornerRadius = CornerRadius(4f, 4f)
                                    )
                                    currentX += sliceW
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            activeLoans.forEachIndexed { idx, item ->
                                val barColor = colors.categoryColors[idx % colors.categoryColors.size]
                                val share = (item.summary.outstandingPaise * 100.0) / state.totalOutstandingPaise
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(barColor)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = item.entity.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "${LoanCalculator.formatInrPaise(item.summary.outstandingPaise)} (${String.format(Locale.US, "%.0f%%", share)})",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Upcoming EMIs (next 30 days)
            if (state.upcomingEmis.isNotEmpty()) {
                item {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        isDark = isDark
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Upcoming EMIs (Next 30 Days)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            state.upcomingEmis.forEachIndexed { idx, upcoming ->
                                if (idx > 0) {
                                    HorizontalDivider(
                                        color = if (isDark) Gold500.copy(alpha = 0.14f) else Taupe100,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clickable { onOpenLoanDetail(upcoming.loan.id) },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = upcoming.loan.name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (upcoming.isOverdue) {
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = colors.expense.copy(alpha = 0.18f)
                                                ) {
                                                    Text(
                                                        text = "Overdue",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = colors.expense,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = "Due ${LoanCalculator.formatDateDisplay(upcoming.dueDate)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (upcoming.isOverdue) colors.expense else colors.textSecondary
                                        )
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = LoanCalculator.formatInrPaise(upcoming.amountPaise),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        TextButton(
                                            onClick = {
                                                viewModel.markEmiPaid(
                                                    loan = upcoming.loan,
                                                    amountPaise = upcoming.amountPaise,
                                                    date = upcoming.dueDate
                                                )
                                            },
                                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                        ) {
                                            Text(
                                                text = "Mark Paid",
                                                color = colors.accentGoldText,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Action Buttons Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlassGradientButton(
                        text = "+ Add loan",
                        onClick = {
                            editingLoan = null
                            showAddSheet = true
                        },
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                    GlassSecondaryButton(
                        text = "Calculator",
                        onClick = onOpenCalculator,
                        isDark = isDark,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Empty State or Loan Cards
            if (state.items.isEmpty()) {
                item {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        isDark = isDark
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalance,
                                contentDescription = "No loans",
                                tint = colors.accentGoldText,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No loans tracked yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Add your home, car, personal or credit card EMIs to track schedules, part-payments and interest saved.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            } else {
                item {
                    Text(
                        text = "Your Loans",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(state.items, key = { it.entity.id }) { item ->
                    LoanSummaryCard(
                        item = item,
                        isDark = isDark,
                        onClick = { onOpenLoanDetail(item.entity.id) }
                    )
                }
            }
        }
    }

    if (showAddSheet) {
        AddEditLoanSheet(
            initialLoan = editingLoan,
            isFirstReminderCandidate = state.items.none { it.entity.reminderEnabled },
            onDismiss = { showAddSheet = false },
            onSave = { savedLoan ->
                viewModel.saveLoan(savedLoan, context.applicationContext)
                showAddSheet = false
            }
        )
    }
}

@Composable
private fun LoanSummaryCard(
    item: LoanItemUi,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.spendwiseColors
    val summary = item.summary
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        isDark = isDark,
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isDark) Gold500.copy(alpha = 0.16f) else Plum700.copy(alpha = 0.10f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AccountBalance,
                                contentDescription = item.entity.type,
                                tint = colors.accentGoldText
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = item.entity.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.entity.lender} · ${item.entity.type}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = when {
                        summary.isClosed -> colors.income.copy(alpha = 0.18f)
                        summary.isOverdue -> colors.expense.copy(alpha = 0.18f)
                        else -> colors.accentGoldText.copy(alpha = 0.14f)
                    }
                ) {
                    Text(
                        text = when {
                            summary.isClosed -> "Closed"
                            summary.isOverdue -> "Overdue"
                            else -> "Active"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            summary.isClosed -> colors.income
                            summary.isOverdue -> colors.expense
                            else -> colors.accentGoldText
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "Outstanding",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = LoanCalculator.formatInrPaise(summary.outstandingPaise),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Monthly EMI",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = LoanCalculator.formatInrPaise(summary.effectiveEmiPaise),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.accentGoldText
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (summary.isClosed) "Closed on" else "Next due",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = (if (summary.isClosed) summary.loanFreeDate else summary.nextDueDate)
                            ?.let { LoanCalculator.formatDateDisplay(it) } ?: "-",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (summary.isOverdue) colors.expense else colors.textPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            val pct = (summary.progressFraction * 100f).toInt().coerceIn(0, 100)
            LinearProgressIndicator(
                progress = { summary.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (summary.isClosed) colors.income else colors.accentGoldText,
                trackColor = if (isDark) Plum800 else Cream200
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$pct% principal repaid",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                Text(
                    text = "${LoanCalculator.formatInrPaise(summary.principalPaidPaise)} / ${LoanCalculator.formatInrPaise(item.entity.principalPaise)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}
