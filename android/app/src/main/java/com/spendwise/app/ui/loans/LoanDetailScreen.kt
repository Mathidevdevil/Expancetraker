package com.spendwise.app.ui.loans

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.loans.PartPaymentMode
import com.spendwise.app.ui.components.glass.GlassCard
import com.spendwise.app.ui.components.glass.GlassDeleteConfirmDialog
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.components.glass.GlassIconButton
import com.spendwise.app.ui.components.glass.GlassSecondaryButton
import com.spendwise.app.ui.theme.*
import java.time.LocalDate
import java.util.Locale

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
    val context = LocalContext.current

    var showEditSheet by remember { mutableStateOf(false) }
    var showPartPaymentSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showForecloseConfirm by remember { mutableStateOf(false) }
    var showAllSchedule by remember { mutableStateOf(false) }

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
                            Text(
                                text = "${loan.lender} · ${loan.type} · ${String.format(Locale.US, "%.2f", loan.interestRateBps / 100.0)}% p.a.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                                val ringTrack = if (isDark) Plum800 else Cream200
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
                                        text = "Paid",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textSecondary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                DetailMetricRow("Outstanding", LoanCalculator.formatInrPaise(summary.outstandingPaise), colors.textPrimary, true)
                                DetailMetricRow("Monthly EMI", LoanCalculator.formatInrPaise(summary.effectiveEmiPaise), colors.accentGoldText, true)
                                DetailMetricRow("Loan-free Date", summary.loanFreeDate?.let { LoanCalculator.formatDateDisplay(it) } ?: "-", colors.textPrimary, false)
                            }
                        }

                        HorizontalDivider(
                            color = if (isDark) Gold500.copy(alpha = 0.16f) else Taupe100,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("Principal Paid", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                Text(LoanCalculator.formatInrPaise(summary.principalPaidPaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.income)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Interest Paid", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                Text(LoanCalculator.formatInrPaise(summary.interestPaidPaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Total Interest", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                                Text(LoanCalculator.formatInrPaise(summary.totalInterestPayablePaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.expense)
                            }
                        }
                    }
                }
            }

            // Action Buttons (Active loans only)
            if (!summary.isClosed) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassGradientButton(
                            text = "Mark EMI Paid (${LoanCalculator.formatInrPaise(summary.nextDueAmountPaise.takeIf { it > 0 } ?: summary.effectiveEmiPaise)})",
                            onClick = {
                                val amt = summary.nextDueAmountPaise.takeIf { it > 0 } ?: summary.effectiveEmiPaise
                                val due = summary.nextDueDate ?: LocalDate.now().toString()
                                viewModel.markEmiPaid(loan, amt, due, loan.paymentMethod)
                            },
                            isDark = isDark,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            GlassSecondaryButton(
                                text = "Part-payment",
                                onClick = { showPartPaymentSheet = true },
                                isDark = isDark,
                                modifier = Modifier.weight(1f)
                            )
                            GlassSecondaryButton(
                                text = "Foreclose",
                                onClick = { showForecloseConfirm = true },
                                isDark = isDark,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Balance Over Time + Principal vs Interest Charts
            if (summary.schedule.isNotEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Balance Over Time", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(12.dp))
                            val points = summary.schedule.map { it.closingBalancePaise }
                            val maxP = loan.principalPaise.toFloat().coerceAtLeast(1f)
                            val lineColor = colors.accentGoldText
                            val fillColor = colors.accentGoldText.copy(alpha = 0.16f)
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                            ) {
                                val path = Path()
                                val areaPath = Path()
                                val count = points.size
                                points.forEachIndexed { idx, bal ->
                                    val x = if (count <= 1) size.width else (idx.toFloat() / (count - 1)) * size.width
                                    val y = size.height - ((bal.toFloat() / maxP).coerceIn(0f, 1f) * (size.height - 12f)) - 6f
                                    if (idx == 0) {
                                        path.moveTo(0f, 6f)
                                        areaPath.moveTo(0f, size.height)
                                        areaPath.lineTo(0f, 6f)
                                    }
                                    path.lineTo(x, y)
                                    areaPath.lineTo(x, y)
                                }
                                areaPath.lineTo(size.width, size.height)
                                areaPath.close()
                                drawPath(areaPath, fillColor)
                                drawPath(path, lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text("Principal vs Total Interest", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(8.dp))
                            val totalPay = (loan.principalPaise + summary.totalInterestPayablePaise).toFloat().coerceAtLeast(1f)
                            val principalRatio = (loan.principalPaise.toFloat() / totalPay).coerceIn(0f, 1f)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(7.dp))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(principalRatio.coerceAtLeast(0.01f))
                                        .fillMaxHeight()
                                        .background(colors.income)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight((1f - principalRatio).coerceAtLeast(0.01f))
                                        .fillMaxHeight()
                                        .background(colors.expense)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "Principal: ${LoanCalculator.formatInrPaise(loan.principalPaise)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.income
                                )
                                Text(
                                    "Interest: ${LoanCalculator.formatInrPaise(summary.totalInterestPayablePaise)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.expense
                                )
                            }
                        }
                    }
                }
            }

            // Payment History
            if (item.payments.isNotEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Payment History (${item.payments.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Spacer(modifier = Modifier.height(8.dp))
                            item.payments.forEachIndexed { idx, p ->
                                if (idx > 0) {
                                    HorizontalDivider(color = if (isDark) Gold500.copy(alpha = 0.14f) else Taupe100, modifier = Modifier.padding(vertical = 6.dp))
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = p.kind + (p.partPaymentMode?.let {
                                                if (it == "reduce_emi") " · Reduce EMI" else " · Reduce Tenure"
                                            } ?: ""),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = LoanCalculator.formatDateDisplay(p.date),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.textSecondary
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = LoanCalculator.formatInrPaise(p.amountPaise),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.income
                                        )
                                        IconButton(
                                            onClick = { viewModel.deleteLoanPayment(p.id, loan.id) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(Icons.Default.Undo, contentDescription = "Undo payment", tint = colors.textSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Amortization Schedule Table
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Amortization Schedule (${summary.schedule.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary
                    )
                    if (summary.schedule.size > 12) {
                        TextButton(
                            onClick = { showAllSchedule = !showAllSchedule },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = if (showAllSchedule) "Show less" else "Show all ${summary.schedule.size}",
                                color = colors.accentGoldText,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            val visibleSchedule = if (showAllSchedule || summary.schedule.size <= 12) {
                summary.schedule
            } else {
                val nextIdx = summary.schedule.indexOfFirst { it.isNextDue }.coerceAtLeast(0)
                val start = (nextIdx - 2).coerceAtLeast(0)
                summary.schedule.subList(start, (start + 12).coerceAtMost(summary.schedule.size))
            }

            items(visibleSchedule, key = { it.installmentNumber }) { row ->
                val highlightBg = when {
                    row.isNextDue -> if (isDark) Gold500.copy(alpha = 0.14f) else Gold300.copy(alpha = 0.25f)
                    row.isPaid -> if (isDark) IncomeDark.copy(alpha = 0.08f) else IncomeLight.copy(alpha = 0.06f)
                    else -> if (isDark) Plum900.copy(alpha = 0.4f) else Cream50.copy(alpha = 0.8f)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(highlightBg, RoundedCornerShape(12.dp))
                        .border(
                            width = if (row.isNextDue) 1.dp else 0.5.dp,
                            color = if (row.isNextDue) colors.accentGoldText else (if (isDark) Gold500.copy(alpha = 0.12f) else Taupe100),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1.2f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (row.isPaid) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Paid", tint = colors.income, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Text(
                                text = "#${row.installmentNumber} · ${LoanCalculator.formatDateDisplay(row.dueDate)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (row.isNextDue) FontWeight.Bold else FontWeight.Medium,
                                color = colors.textPrimary
                            )
                        }
                        Text(
                            text = "P: ${LoanCalculator.formatInrPaise(row.principalPaise)} · I: ${LoanCalculator.formatInrPaise(row.interestPaise)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = LoanCalculator.formatInrPaise(row.emiPaise),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (row.isNextDue) colors.accentGoldText else colors.textPrimary
                        )
                        Text(
                            text = "Bal: ${LoanCalculator.formatInrPaise(row.closingBalancePaise)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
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
                viewModel.saveLoan(updated, context.applicationContext)
                showEditSheet = false
            }
        )
    }

    if (showPartPaymentSheet) {
        PartPaymentSheet(
            item = item,
            isDark = isDark,
            onDismiss = { showPartPaymentSheet = false },
            onSubmit = { amountPaise, date, mode ->
                viewModel.addPartPayment(loan, amountPaise, date, mode)
                showPartPaymentSheet = false
            }
        )
    }

    if (showForecloseConfirm) {
        AlertDialog(
            onDismissRequest = { showForecloseConfirm = false },
            containerColor = if (isDark) Plum900 else Cream50,
            title = { Text("Foreclose ${loan.name}?", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This records a foreclosure payment of ${LoanCalculator.formatInrPaise(summary.outstandingPaise)} as an expense and marks this loan Closed.",
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.forecloseLoan(loan, summary.outstandingPaise)
                        showForecloseConfirm = false
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Foreclose Loan", color = colors.accentGoldText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showForecloseConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel", color = colors.textSecondary)
                }
            }
        )
    }

    if (showDeleteConfirm) {
        GlassDeleteConfirmDialog(
            title = "Delete Loan?",
            message = "This removes \"${loan.name}\" and its payment links. Linked transactions in your ledger stay intact.",
            onConfirm = {
                showDeleteConfirm = false
                viewModel.deleteLoan(loan.id)
                onBack()
            },
            onDismiss = { showDeleteConfirm = false },
            isDark = isDark
        )
    }
}

@Composable
private fun DetailMetricRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    bold: Boolean
) {
    val colors = MaterialTheme.spendwiseColors
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
            color = valueColor
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PartPaymentSheet(
    item: LoanItemUi,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Long, String, PartPaymentMode) -> Unit
) {
    val colors = MaterialTheme.spendwiseColors
    var amountText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf(LocalDate.now().toString()) }
    var mode by remember { mutableStateOf(PartPaymentMode.REDUCE_TENURE) }
    var error by remember { mutableStateOf<String?>(null) }

    val amountPaise = LoanCalculator.rupeesToPaise(amountText.toDoubleOrNull() ?: 0.0)
    val preview = remember(amountPaise, dateText, mode, item) {
        if (amountPaise > 0L) {
            LoanCalculator.previewPartPayment(
                loan = item.calcInput,
                existingPayments = item.payments.map {
                    com.spendwise.app.loans.LoanCalcPayment(
                        it.id, it.date, it.amountPaise, it.kind, it.partPaymentMode, it.linkedTransactionId
                    )
                },
                partPaymentAmountPaise = amountPaise,
                partPaymentDate = dateText,
                mode = mode
            )
        } else {
            null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = if (isDark) Plum900 else Cream50,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Add Part-Payment", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = colors.textPrimary)

            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("Part-payment Amount (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = dateText,
                onValueChange = { dateText = it },
                label = { Text("Payment Date (YYYY-MM-DD)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = mode == PartPaymentMode.REDUCE_TENURE,
                    onClick = { mode = PartPaymentMode.REDUCE_TENURE },
                    label = { Text("Reduce Tenure") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
                FilterChip(
                    selected = mode == PartPaymentMode.REDUCE_EMI,
                    onClick = { mode = PartPaymentMode.REDUCE_EMI },
                    label = { Text("Reduce EMI") },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }

            if (preview != null) {
                GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark, isElevated = true) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Interest Saved: ${LoanCalculator.formatInrPaise(preview.interestSavedPaise)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.income
                        )
                        Text(
                            text = if (mode == PartPaymentMode.REDUCE_TENURE) {
                                "Months saved: ${preview.monthsSaved} · New loan-free: ${preview.newLoanFreeDate?.let { LoanCalculator.formatDateDisplay(it) } ?: "-"}"
                            } else {
                                "New EMI: ${LoanCalculator.formatInrPaise(preview.newEmiPaise)}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            if (error != null) {
                Text(error!!, style = MaterialTheme.typography.bodySmall, color = colors.expense)
            }

            GlassGradientButton(
                text = "Record Part-Payment",
                isDark = isDark,
                onClick = {
                    val amt = amountText.toDoubleOrNull()
                    val validDate = runCatching { LocalDate.parse(dateText) }.isSuccess
                    error = when {
                        amt == null || amt <= 0.0 -> "Enter an amount greater than 0"
                        !validDate -> "Date must be YYYY-MM-DD"
                        else -> null
                    }
                    if (error == null) {
                        onSubmit(LoanCalculator.rupeesToPaise(amt!!), dateText, mode)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
