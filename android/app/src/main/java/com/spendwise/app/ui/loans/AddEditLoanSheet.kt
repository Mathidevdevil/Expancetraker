package com.spendwise.app.ui.loans

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.spendwise.app.data.model.LoanEntity
import com.spendwise.app.loans.LoanCalcInput
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.loans.LoanReminderWorker
import com.spendwise.app.loans.RateChange
import com.spendwise.app.ui.components.glass.GlassCard
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.theme.*
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

val LOAN_TYPES = listOf("Home", "Car", "Personal", "Education", "Credit card EMI", "Gold", "Other")
val LOAN_PAYMENT_METHODS = listOf("Bank Transfer", "UPI", "Debit Card", "Credit Card", "Cash")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditLoanSheet(
    initialLoan: LoanEntity? = null,
    prefillPrincipalRupees: String? = null,
    prefillRatePercent: String? = null,
    prefillTenureMonths: String? = null,
    isFirstReminderCandidate: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (LoanEntity) -> Unit
) {
    val colors = MaterialTheme.spendwiseColors
    val isDark = colors.isDark
    val context = LocalContext.current

    var name by remember { mutableStateOf(initialLoan?.name ?: "") }
    var lender by remember { mutableStateOf(initialLoan?.lender ?: "") }
    var type by remember { mutableStateOf(initialLoan?.type ?: "Home") }
    var principalText by remember {
        mutableStateOf(
            initialLoan?.let { LoanCalculator.paiseToRupees(it.principalPaise).toLong().toString() }
                ?: prefillPrincipalRupees
                ?: ""
        )
    }
    var rateText by remember {
        mutableStateOf(
            initialLoan?.let { String.format(Locale.US, "%.2f", it.interestRateBps / 100.0).trimEnd('0').trimEnd('.') }
                ?: prefillRatePercent
                ?: "9"
        )
    }
    var tenureText by remember {
        mutableStateOf(
            initialLoan?.tenureMonths?.toString()
                ?: prefillTenureMonths
                ?: "60"
        )
    }
    var startDate by remember { mutableStateOf(initialLoan?.startDate ?: LocalDate.now().toString()) }
    var dueDayText by remember { mutableStateOf((initialLoan?.emiDueDay ?: LocalDate.now().dayOfMonth.coerceIn(1, 28)).toString()) }
    var isCustomEmi by remember { mutableStateOf(initialLoan?.isCustomEmi ?: false) }
    var customEmiText by remember {
        mutableStateOf(
            initialLoan?.takeIf { it.isCustomEmi && it.emiAmountPaise > 0L }
                ?.let { LoanCalculator.paiseToRupees(it.emiAmountPaise).toLong().toString() }
                ?: ""
        )
    }
    var paymentMethod by remember { mutableStateOf(initialLoan?.paymentMethod ?: "Bank Transfer") }
    var status by remember { mutableStateOf(initialLoan?.status ?: "Active") }
    var notes by remember { mutableStateOf(initialLoan?.notes ?: "") }
    var reminderEnabled by remember { mutableStateOf(initialLoan?.reminderEnabled ?: false) }
    var autoMarkPaid by remember { mutableStateOf(initialLoan?.autoMarkPaid ?: false) }
    var rateChanges by remember {
        mutableStateOf(LoansViewModel.decodeRateChanges(initialLoan?.rateChangesJson))
    }
    var newRateChangeDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var newRateChangePct by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        reminderEnabled = granted || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
    }

    val principalRupees = principalText.toDoubleOrNull() ?: 0.0
    val ratePct = rateText.toDoubleOrNull() ?: 0.0
    val tenureMonths = tenureText.toIntOrNull() ?: 0
    val dueDay = dueDayText.toIntOrNull() ?: 5
    val customEmiRupees = customEmiText.toDoubleOrNull() ?: 0.0

    val previewSummary = remember(
        principalRupees,
        ratePct,
        tenureMonths,
        startDate,
        dueDay,
        isCustomEmi,
        customEmiRupees,
        status,
        rateChanges
    ) {
        val pPaise = LoanCalculator.rupeesToPaise(principalRupees)
        val rBps = Math.round(ratePct * 100.0).toInt().coerceIn(0, 6000)
        if (pPaise > 0L && tenureMonths in 1..600) {
            LoanCalculator.calculateSummary(
                LoanCalcInput(
                    id = initialLoan?.id ?: "preview",
                    name = name.ifBlank { "Loan" },
                    lender = lender,
                    type = type,
                    principalPaise = pPaise,
                    interestRateBps = rBps,
                    tenureMonths = tenureMonths,
                    startDate = startDate,
                    emiAmountPaise = if (isCustomEmi) LoanCalculator.rupeesToPaise(customEmiRupees) else 0L,
                    isCustomEmi = isCustomEmi,
                    emiDueDay = dueDay.coerceIn(1, 31),
                    status = status,
                    rateChanges = rateChanges
                )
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initialLoan == null) "Add Loan" else "Edit Loan",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textSecondary)
                }
            }

            // Live Calculation Card
            if (previewSummary != null) {
                GlassCard(modifier = Modifier.fillMaxWidth(), isDark = isDark, isElevated = true) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Monthly EMI", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            Text(
                                text = LoanCalculator.formatInrPaise(previewSummary.effectiveEmiPaise),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.accentGoldText
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Total Interest", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            Text(
                                text = LoanCalculator.formatInrPaise(previewSummary.totalInterestPayablePaise),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Total Payable", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                            Text(
                                text = LoanCalculator.formatInrPaise(previewSummary.totalPayablePaise),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Loan Name (e.g. Home loan)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = lender,
                onValueChange = { lender = it },
                label = { Text("Lender (e.g. HDFC Bank)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Loan Type", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LOAN_TYPES.forEach { t ->
                    FilterChip(
                        selected = type == t,
                        onClick = { type = t },
                        label = { Text(t) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = principalText,
                    onValueChange = { principalText = it },
                    label = { Text("Principal (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedTextField(
                    value = rateText,
                    onValueChange = { rateText = it },
                    label = { Text("Rate (% p.a.)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = tenureText,
                    onValueChange = { tenureText = it },
                    label = { Text("Tenure (months)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = dueDayText,
                    onValueChange = { dueDayText = it },
                    label = { Text("EMI Due Day (1-31)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = startDate,
                onValueChange = { startDate = it },
                label = { Text("Start Date (YYYY-MM-DD)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Use custom bank EMI", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Text("Override formula if bank rounds differently", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                Switch(
                    checked = isCustomEmi,
                    onCheckedChange = { isCustomEmi = it }
                )
            }

            if (isCustomEmi) {
                OutlinedTextField(
                    value = customEmiText,
                    onValueChange = { customEmiText = it },
                    label = { Text("Custom EMI Amount (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text("Payment Method", style = MaterialTheme.typography.labelMedium, color = colors.textSecondary)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LOAN_PAYMENT_METHODS.forEach { method ->
                    FilterChip(
                        selected = paymentMethod == method,
                        onClick = { paymentMethod = method },
                        label = { Text(method) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Status:", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
                listOf("Active", "Closed").forEach { s ->
                    FilterChip(
                        selected = status == s,
                        onClick = { status = s },
                        label = { Text(s) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }

            // Floating Rate Changes Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = if (isDark) Plum800.copy(alpha = 0.4f) else Cream200.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    .border(
                        1.dp,
                        if (isDark) Gold500.copy(alpha = 0.25f) else Taupe300.copy(alpha = 0.5f),
                        RoundedCornerShape(14.dp)
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Floating Rate Changes (Optional)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = colors.textPrimary)
                rateChanges.forEachIndexed { idx, rc ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${LoanCalculator.formatDateDisplay(rc.effectiveDate)} → ${String.format(Locale.US, "%.2f", rc.rateBps / 100.0)}%",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textPrimary
                        )
                        IconButton(
                            onClick = { rateChanges = rateChanges.filterIndexed { i, _ -> i != idx } },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove rate change", tint = colors.expense)
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = newRateChangeDate,
                        onValueChange = { newRateChangeDate = it },
                        label = { Text("Date") },
                        singleLine = true,
                        modifier = Modifier.weight(1.2f)
                    )
                    OutlinedTextField(
                        value = newRateChangePct,
                        onValueChange = { newRateChangePct = it },
                        label = { Text("New %") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(0.8f)
                    )
                    IconButton(
                        onClick = {
                            val pct = newRateChangePct.toDoubleOrNull()
                            if (pct != null && pct in 0.0..60.0 && runCatching { LocalDate.parse(newRateChangeDate) }.isSuccess) {
                                rateChanges = (rateChanges + RateChange(newRateChangeDate, Math.round(pct * 100.0).toInt())).sortedBy { it.effectiveDate }
                                newRateChangePct = ""
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add rate change", tint = colors.accentGoldText)
                    }
                }
            }

            // Reminders & Auto-Mark
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("EMI Reminder (9:00 AM)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Text("Notify 3 days before & on due date", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                Switch(
                    checked = reminderEnabled,
                    onCheckedChange = { wantEnable ->
                        if (wantEnable && !LoanReminderWorker.hasNotificationPermission(context)) {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                reminderEnabled = true
                            }
                        } else {
                            reminderEnabled = wantEnable
                        }
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-mark this loan's EMI paid", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Text("Records expense automatically on due date", style = MaterialTheme.typography.bodySmall, color = colors.textSecondary)
                }
                Switch(
                    checked = autoMarkPaid,
                    onCheckedChange = { autoMarkPaid = it }
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (Optional)") },
                modifier = Modifier.fillMaxWidth()
            )

            if (errorText != null) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.expense
                )
            }

            GlassGradientButton(
                text = if (initialLoan == null) "Save Loan" else "Update Loan",
                isDark = isDark,
                onClick = {
                    val cleanName = name.trim()
                    val cleanLender = lender.trim()
                    val pVal = principalText.toDoubleOrNull()
                    val rVal = rateText.toDoubleOrNull()
                    val tVal = tenureText.toIntOrNull()
                    val dVal = dueDayText.toIntOrNull()
                    val cVal = if (isCustomEmi) customEmiText.toDoubleOrNull() else 0.0

                    val validDate = runCatching { LocalDate.parse(startDate) }.isSuccess
                    errorText = when {
                        cleanName.isEmpty() -> "Enter a loan name"
                        cleanLender.isEmpty() -> "Enter a lender name"
                        pVal == null || pVal <= 0.0 -> "Principal must be greater than 0"
                        rVal == null || rVal < 0.0 || rVal > 60.0 -> "Interest rate must be between 0% and 60%"
                        tVal == null || tVal !in 1..600 -> "Tenure must be between 1 and 600 months"
                        dVal == null || dVal !in 1..31 -> "EMI due day must be between 1 and 31"
                        !validDate -> "Start date must be YYYY-MM-DD"
                        isCustomEmi && (cVal == null || cVal <= 0.0) -> "Enter a valid custom EMI amount"
                        else -> null
                    }

                    if (errorText == null) {
                        val pPaise = LoanCalculator.rupeesToPaise(pVal!!)
                        val rBps = Math.round(rVal!! * 100.0).toInt()
                        val customPaise = if (isCustomEmi && cVal != null) LoanCalculator.rupeesToPaise(cVal) else 0L
                        val entity = (initialLoan ?: LoanEntity(
                            id = UUID.randomUUID().toString(),
                            userId = "",
                            name = cleanName,
                            lender = cleanLender,
                            type = type,
                            principalPaise = pPaise,
                            interestRateBps = rBps,
                            tenureMonths = tVal!!,
                            startDate = startDate,
                            emiAmountPaise = customPaise,
                            emiDueDay = dVal!!
                        )).copy(
                            name = cleanName,
                            lender = cleanLender,
                            type = type,
                            principalPaise = pPaise,
                            interestRateBps = rBps,
                            tenureMonths = tVal!!,
                            startDate = startDate,
                            emiAmountPaise = customPaise,
                            isCustomEmi = isCustomEmi,
                            emiDueDay = dVal!!,
                            paymentMethod = paymentMethod,
                            status = status,
                            notes = notes.trim().ifBlank { null },
                            autoMarkPaid = autoMarkPaid,
                            reminderEnabled = reminderEnabled,
                            rateChangesJson = LoansViewModel.encodeRateChanges(rateChanges)
                        )
                        onSave(entity)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
