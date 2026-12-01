package com.spendwise.app.ui.loans

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.spendwise.app.loans.LoanCalcInput
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.loans.PartPaymentMode
import com.spendwise.app.ui.components.glass.GlassCard
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.components.glass.GlassIconButton
import com.spendwise.app.ui.theme.*
import java.time.LocalDate
import java.util.Locale

@Composable
fun EmiCalculatorScreen(
    viewModel: LoansViewModel,
    onBack: () -> Unit,
    onLoanSaved: () -> Unit
) {
    val colors = MaterialTheme.spendwiseColors
    val isDark = colors.isDark
    val context = LocalContext.current

    var principalRupees by remember { mutableStateOf(10_00_000f) } // ₹10L
    var ratePercent by remember { mutableStateOf(9.0f) }
    var tenureMonths by remember { mutableStateOf(120f) }
    var whatIfPrepayRupees by remember { mutableStateOf(1_00_000f) }
    var whatIfMode by remember { mutableStateOf(PartPaymentMode.REDUCE_TENURE) }
    var showWhatIf by remember { mutableStateOf(false) }
    var showSaveAsLoanSheet by remember { mutableStateOf(false) }

    val pPaise = LoanCalculator.rupeesToPaise(principalRupees.toDouble())
    val rBps = (ratePercent * 100f).toInt()
    val tMonths = tenureMonths.toInt().coerceIn(1, 600)

    val calcInput = remember(pPaise, rBps, tMonths) {
        LoanCalcInput(
            id = "calc",
            name = "Calculated Loan",
            lender = "",
            principalPaise = pPaise,
            interestRateBps = rBps,
            tenureMonths = tMonths,
            startDate = LocalDate.now().toString(),
            emiDueDay = LocalDate.now().dayOfMonth.coerceIn(1, 28)
        )
    }

    val summary = remember(calcInput) {
        LoanCalculator.calculateSummary(calcInput)
    }

    val whatIfPreview = remember(calcInput, whatIfPrepayRupees, whatIfMode, showWhatIf) {
        val prepayPaise = LoanCalculator.rupeesToPaise(whatIfPrepayRupees.toDouble())
        if (showWhatIf && prepayPaise > 0L) {
            LoanCalculator.previewPartPayment(
                loan = calcInput,
                existingPayments = emptyList(),
                partPaymentAmountPaise = prepayPaise,
                partPaymentDate = LocalDate.now().toString(),
                mode = whatIfMode
            )
        } else {
            null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.pageBackgroundBrush)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(onClick = onBack, size = 48.dp, isDark = isDark) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text("EMI Calculator", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                    Text("Estimate EMIs without saving", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
            }

            // Result Hero Card
            GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark, isHeroCard = true, isElevated = true) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text("MONTHLY EMI", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = colors.textSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = LoanCalculator.formatInrPaise(summary.calculatedEmiPaise),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = colors.accentGoldText
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    val total = (pPaise + summary.totalInterestPayablePaise).toFloat().coerceAtLeast(1f)
                    val pRatio = (pPaise.toFloat() / total).coerceIn(0.01f, 0.99f)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                    ) {
                        val iRatio = (1f - pRatio).coerceAtLeast(0.01f)
                        Box(modifier = Modifier.weight(pRatio).fillMaxHeight().background(colors.income))
                        Box(modifier = Modifier.weight(iRatio).fillMaxHeight().background(colors.expense))
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Principal", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            Text(LoanCalculator.formatInrPaise(pPaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.income)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Total Interest", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            Text(LoanCalculator.formatInrPaise(summary.totalInterestPayablePaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.expense)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Total Payable", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            Text(LoanCalculator.formatInrPaise(summary.totalPayablePaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                        }
                    }
                }
            }

            // Sliders Card
            GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Loan Amount", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        Text(LoanCalculator.formatInrPaise(pPaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.accentGoldText)
                    }
                    Slider(
                        value = principalRupees,
                        onValueChange = { principalRupees = (Math.round(it / 25_000f) * 25_000f).coerceIn(25_000f, 1_00_00_000f) },
                        valueRange = 25_000f..1_00_00_000f
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Interest Rate (% p.a.)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        Text("${String.format(Locale.US, "%.2f", ratePercent)}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.accentGoldText)
                    }
                    Slider(
                        value = ratePercent,
                        onValueChange = { ratePercent = (Math.round(it * 4f) / 4f).coerceIn(0f, 30f) },
                        valueRange = 0f..30f
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tenure", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                        Text("$tMonths months (${String.format(Locale.US, "%.1f", tMonths / 12.0)} yrs)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.accentGoldText)
                    }
                    Slider(
                        value = tenureMonths,
                        onValueChange = { tenureMonths = Math.round(it).toFloat().coerceIn(3f, 360f) },
                        valueRange = 3f..360f
                    )
                }
            }

            // What-If Part-Payment Card
            GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("What-if Part-Payment", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                            Text("See how lump-sum prepayment saves interest", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                        }
                        Switch(checked = showWhatIf, onCheckedChange = { showWhatIf = it })
                    }

                    if (showWhatIf) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Prepayment Amount", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                            Text(LoanCalculator.formatInrPaise(LoanCalculator.rupeesToPaise(whatIfPrepayRupees.toDouble())), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = colors.accentGoldText)
                        }
                        Slider(
                            value = whatIfPrepayRupees,
                            onValueChange = { whatIfPrepayRupees = (Math.round(it / 10_000f) * 10_000f).coerceIn(10_000f, (principalRupees * 0.9f).coerceAtLeast(10_000f)) },
                            valueRange = 10_000f..(principalRupees * 0.9f).coerceAtLeast(20_000f)
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = whatIfMode == PartPaymentMode.REDUCE_TENURE,
                                onClick = { whatIfMode = PartPaymentMode.REDUCE_TENURE },
                                label = { Text("Reduce Tenure") },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                            FilterChip(
                                selected = whatIfMode == PartPaymentMode.REDUCE_EMI,
                                onClick = { whatIfMode = PartPaymentMode.REDUCE_EMI },
                                label = { Text("Reduce EMI") },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }

                        if (whatIfPreview != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.income.copy(alpha = 0.14f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Interest saved: ${LoanCalculator.formatInrPaise(whatIfPreview.interestSavedPaise)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.income
                                    )
                                    Text(
                                        text = if (whatIfMode == PartPaymentMode.REDUCE_TENURE) {
                                            "Tenure reduced by ${whatIfPreview.monthsSaved} months (${whatIfPreview.newTotalMonths}m left)"
                                        } else {
                                            "New monthly EMI: ${LoanCalculator.formatInrPaise(whatIfPreview.newEmiPaise)}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            GlassGradientButton(
                text = "Save as loan",
                isDark = isDark,
                onClick = { showSaveAsLoanSheet = true },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showSaveAsLoanSheet) {
        AddEditLoanSheet(
            prefillPrincipalRupees = principalRupees.toLong().toString(),
            prefillRatePercent = String.format(Locale.US, "%.2f", ratePercent),
            prefillTenureMonths = tMonths.toString(),
            onDismiss = { showSaveAsLoanSheet = false },
            onSave = { saved ->
                viewModel.saveLoan(saved, context.applicationContext)
                showSaveAsLoanSheet = false
                onLoanSaved()
            }
        )
    }
}
