package com.spendwise.app.ui.loans

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.ui.components.glass.GlassCard
import com.spendwise.app.ui.components.glass.GlassDeleteConfirmDialog
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.components.glass.GlassIconButton
import com.spendwise.app.ui.components.glass.GlassSecondaryButton
import com.spendwise.app.ui.theme.spendwiseColors
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanDetailScreen(
    loanId: String,
    viewModel: LoansViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val item = state.items.find { it.entity.id == loanId }
    val colors = MaterialTheme.spendwiseColors
    val isDark = colors.isDark

    var showEditSheet by remember { mutableStateOf(false) }
    var showPaymentSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMarkPaidOffConfirm by remember { mutableStateOf(false) }

    if (item == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.pageBackgroundBrush),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Loan not found", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                Spacer(modifier = Modifier.height(12.dp))
                GlassSecondaryButton(text = "Go back", onClick = onBack, isDark = isDark)
            }
        }
        return
    }

    val loan = item.entity
    val summary = item.summary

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
            // Top Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        GlassIconButton(onClick = onBack, size = 48.dp, isDark = isDark) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = loan.name,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (loan.lender.isNotBlank()) {
                                Text(
                                    text = loan.lender,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassIconButton(onClick = { showEditSheet = true }, size = 48.dp, isDark = isDark) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit loan", tint = colors.accentGoldText)
                        }
                        GlassIconButton(onClick = { showDeleteConfirm = true }, size = 48.dp, isDark = isDark) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete loan", tint = colors.expense)
                        }
                    }
                }
            }

            // Progress Ring + Core Stats Card
            item {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    isDark = isDark,
                    isHeroCard = true,
                    isElevated = true
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(104.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val pct = (summary.progressFraction * 100f).toInt().coerceIn(0, 100)
                                val ringTrack = colors.surfaceBorder
                                val ringFill = if (summary.isClosed) colors.income else colors.accentGoldText
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val stroke = 10.dp.toPx()
                                    drawArc(
                                        color = ringTrack,
                                        startAngle = -90f,
                                        sweepAngle = 360f,
                                        useCenter = false,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                    drawArc(
                                        color = ringFill,
                                        startAngle = -90f,
                                        sweepAngle = 360f * summary.progressFraction.coerceIn(0f, 1f),
                                        useCenter = false,
                                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                                    )
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = if (summary.isClosed) "paid off" else "paid",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(18.dp))

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column {
                                    Text("Remaining", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                    Text(
                                        text = LoanCalculator.formatInrPaise(summary.remainingPaise),
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (summary.isClosed) colors.income else colors.textPrimary
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column {
                                        Text("Total Loan", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                        Text(
                                            text = LoanCalculator.formatInrPaise(summary.totalAmountPaise),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.textPrimary
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Paid", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                        Text(
                                            text = LoanCalculator.formatInrPaise(summary.paidPaise),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.income
                                        )
                                    }
                                }
                            }
                        }

                        if (!loan.notes.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            HorizontalDivider(color = colors.surfaceBorder)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = loan.notes,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }

            // Quick Actions
            if (!summary.isClosed) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassGradientButton(
                            text = "Record Payment",
                            onClick = { showPaymentSheet = true },
                            isDark = isDark,
                            modifier = Modifier.weight(1f)
                        )
                        GlassSecondaryButton(
                            text = "Mark Paid Off",
                            onClick = { showMarkPaidOffConfirm = true },
                            isDark = isDark,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Payment History
            item {
                Text(
                    text = "Payments",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
            }

            if (item.payments.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark) {
                        Text(
                            text = "No payments recorded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(item.payments, key = { it.id }) { pay ->
                    GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = LoanCalculator.formatDateDisplay(pay.date),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Payment recorded",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = LoanCalculator.formatInrPaise(pay.amountPaise),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.income
                                )
                                IconButton(
                                    onClick = { viewModel.deleteLoanPayment(pay.id, loan.id) }
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "Delete payment",
                                        tint = colors.expense
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditSheet) {
        AddEditLoanSheet(
            initialLoan = loan,
            onDismiss = { showEditSheet = false },
            onSave = { updated ->
                viewModel.saveLoan(updated)
                showEditSheet = false
            }
        )
    }

    if (showPaymentSheet) {
        RecordPaymentSheet(
            remainingPaise = summary.remainingPaise,
            onDismiss = { showPaymentSheet = false },
            onConfirm = { amountPaise, date, recordExpense ->
                viewModel.recordPayment(
                    loan = loan,
                    amountPaise = amountPaise,
                    date = date,
                    recordExpense = recordExpense
                )
                showPaymentSheet = false
            }
        )
    }

    if (showDeleteConfirm) {
        GlassDeleteConfirmDialog(
            title = "Delete Loan",
            message = "Delete ${loan.name}? Existing transactions will stay in your history.",
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                viewModel.deleteLoan(loan.id)
                showDeleteConfirm = false
                onBack()
            }
        )
    }

    if (showMarkPaidOffConfirm) {
        AlertDialog(
            onDismissRequest = { showMarkPaidOffConfirm = false },
            title = { Text("Mark Loan Paid Off", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Record ${LoanCalculator.formatInrPaise(summary.remainingPaise)} and mark ${loan.name} as paid off?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.markSettled(loan = loan, remainingPaise = summary.remainingPaise)
                        showMarkPaidOffConfirm = false
                    }
                ) {
                    Text("Mark Paid Off", color = colors.income, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMarkPaidOffConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordPaymentSheet(
    remainingPaise: Long,
    onDismiss: () -> Unit,
    onConfirm: (amountPaise: Long, date: String, recordExpense: Boolean) -> Unit
) {
    val colors = MaterialTheme.spendwiseColors
    val isDark = colors.isDark
    var amountText by remember {
        mutableStateOf(
            if (remainingPaise > 0L) LoanCalculator.paiseToRupees(remainingPaise).toLong().toString() else ""
        )
    }
    var dateText by remember { mutableStateOf(LocalDate.now().toString()) }
    var recordExpense by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Record Payment",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    amountText = it.replace(",", "").filter { ch -> ch.isDigit() || ch == '.' }
                    error = null
                },
                label = { Text("Amount Paid (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it; error = null },
                label = { Text("Date (YYYY-MM-DD)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Also log as an expense",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Adds a matching expense transaction in Activity",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                }
                Switch(
                    checked = recordExpense,
                    onCheckedChange = { recordExpense = it }
                )
            }
            if (error != null) {
                Text(error!!, style = MaterialTheme.typography.bodySmall, color = colors.expense)
            }
            GlassGradientButton(
                text = "Save Payment",
                onClick = {
                    val amt = amountText.toDoubleOrNull() ?: 0.0
                    val pPaise = LoanCalculator.rupeesToPaise(amt)
                    if (pPaise <= 0L) {
                        error = "Enter a valid amount."
                    } else {
                        onConfirm(pPaise, dateText.ifBlank { LocalDate.now().toString() }, recordExpense)
                    }
                },
                isDark = isDark,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
