package com.spendwise.app.ui.loans

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.spendwise.app.data.model.LoanEntity
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.ui.components.glass.GlassCard
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.components.glass.GlassIconButton
import com.spendwise.app.ui.theme.spendwiseColors
import java.util.Locale

@Composable
fun LoansScreen(
    viewModel: LoansViewModel,
    onBack: () -> Unit,
    onOpenLoanDetail: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val colors = MaterialTheme.spendwiseColors
    val isDark = colors.isDark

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
                                text = "Loans",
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
                            text = "TOTAL LOAN REMAINING",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = LoanCalculator.formatInrPaise(state.totalRemainingPaise),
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
                                    text = "Total Loan",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                                Text(
                                    text = LoanCalculator.formatInrPaise(state.totalLoanAmountPaise),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.textPrimary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Total Paid",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                                Text(
                                    text = LoanCalculator.formatInrPaise(state.totalPaidPaise),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.income
                                )
                            }
                        }
                    }
                }
            }

            // Remaining by Loan Stacked Breakdown
            val activeLoans = state.items.filter { !it.summary.isClosed && it.summary.remainingPaise > 0L }
            if (activeLoans.isNotEmpty() && state.totalRemainingPaise > 0L) {
                item {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        isDark = isDark
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Remaining by Loan",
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
                                val total = state.totalRemainingPaise.toFloat().coerceAtLeast(1f)
                                var currentX = 0f
                                activeLoans.forEachIndexed { idx, item ->
                                    val sliceW = (item.summary.remainingPaise.toFloat() / total) * size.width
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
                                val share = (item.summary.remainingPaise * 100.0) / state.totalRemainingPaise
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
                                        text = "${LoanCalculator.formatInrPaise(item.summary.remainingPaise)} (${String.format(Locale.US, "%.0f%%", share)})",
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

            // Action Button
            item {
                GlassGradientButton(
                    text = "+ Add loan",
                    onClick = {
                        editingLoan = null
                        showAddSheet = true
                    },
                    isDark = isDark,
                    modifier = Modifier.fillMaxWidth()
                )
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
                                text = "Add your loans to see how much loan is remaining and record payments.",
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
            onDismiss = { showAddSheet = false },
            onSave = { savedLoan ->
                viewModel.saveLoan(savedLoan)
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
    val subtitle = item.entity.lender.trim()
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
                        color = colors.primary.copy(alpha = 0.16f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.AccountBalance,
                                contentDescription = item.entity.name,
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
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (summary.isClosed) {
                        colors.income.copy(alpha = 0.18f)
                    } else {
                        colors.accentGoldText.copy(alpha = 0.14f)
                    }
                ) {
                    Text(
                        text = if (summary.isClosed) "Paid Off" else "Active",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (summary.isClosed) colors.income else colors.accentGoldText,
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
                        text = "Total Loan",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = LoanCalculator.formatInrPaise(summary.totalAmountPaise),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Paid",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = LoanCalculator.formatInrPaise(summary.paidPaise),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.income
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Remaining",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                    Text(
                        text = LoanCalculator.formatInrPaise(summary.remainingPaise),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (summary.isClosed) colors.income else colors.accentGoldText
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
                trackColor = colors.surfaceBorder
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "$pct% paid",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
                Text(
                    text = "${LoanCalculator.formatInrPaise(summary.paidPaise)} / ${LoanCalculator.formatInrPaise(summary.totalAmountPaise)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}
