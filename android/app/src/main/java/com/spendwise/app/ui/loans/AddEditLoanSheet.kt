package com.spendwise.app.ui.loans

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.spendwise.app.data.model.LoanEntity
import com.spendwise.app.loans.LoanCalculator
import com.spendwise.app.ui.components.glass.GlassGradientButton
import com.spendwise.app.ui.theme.spendwiseColors
import java.time.LocalDate
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditLoanSheet(
    initialLoan: LoanEntity? = null,
    onDismiss: () -> Unit,
    onSave: (LoanEntity) -> Unit
) {
    val colors = MaterialTheme.spendwiseColors
    val isDark = colors.isDark

    var name by remember { mutableStateOf(initialLoan?.name ?: "") }
    var lender by remember { mutableStateOf(initialLoan?.lender ?: "") }
    var amountText by remember {
        mutableStateOf(
            initialLoan?.let { LoanCalculator.paiseToRupees(it.principalPaise).toLong().toString() }
                ?: ""
        )
    }
    var status by remember { mutableStateOf(initialLoan?.status ?: "Active") }
    var notes by remember { mutableStateOf(initialLoan?.notes ?: "") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        contentColor = colors.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = colors.textSecondary)
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it; errorText = null },
                label = { Text("Loan Name (e.g. Home Loan, Car, Friend)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    val cleaned = it.replace(",", "").filter { ch -> ch.isDigit() || ch == '.' }
                    amountText = cleaned
                    errorText = null
                },
                label = { Text("Total Loan Amount (₹)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            OutlinedTextField(
                value = lender,
                onValueChange = { lender = it },
                label = { Text("Lender / Person (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            if (initialLoan != null) {
                Text(
                    text = "Status",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Active" to "Active", "Closed" to "Paid Off").forEach { (value, label) ->
                        FilterChip(
                            selected = status.equals(value, ignoreCase = true),
                            onClick = { status = value },
                            label = { Text(label) }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes (optional)") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            if (errorText != null) {
                Text(
                    text = errorText!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.expense
                )
            }

            GlassGradientButton(
                text = if (initialLoan == null) "Save Loan" else "Update Loan",
                onClick = {
                    val cleanName = name.trim()
                    val amtVal = amountText.trim().toDoubleOrNull() ?: 0.0
                    when {
                        cleanName.isEmpty() -> errorText = "Please enter a loan name."
                        amtVal <= 0.0 -> errorText = "Please enter a valid loan amount."
                        else -> {
                            val entity = LoanEntity(
                                id = initialLoan?.id ?: UUID.randomUUID().toString(),
                                userId = initialLoan?.userId ?: "",
                                name = cleanName,
                                lender = lender.trim(),
                                type = initialLoan?.type?.ifBlank { "Personal" } ?: "Personal",
                                principalPaise = LoanCalculator.rupeesToPaise(amtVal),
                                interestRateBps = 0,
                                tenureMonths = 12,
                                startDate = initialLoan?.startDate?.ifBlank { LocalDate.now().toString() }
                                    ?: LocalDate.now().toString(),
                                emiAmountPaise = 0L,
                                isCustomEmi = false,
                                emiDueDay = initialLoan?.emiDueDay ?: 1,
                                paymentMethod = initialLoan?.paymentMethod ?: "bank_transfer",
                                status = status,
                                reminderEnabled = false,
                                autoMarkPaid = false,
                                rateChangesJson = null,
                                notes = notes.trim().ifBlank { null },
                                createdAt = initialLoan?.createdAt ?: ""
                            )
                            onSave(entity)
                        }
                    }
                },
                isDark = isDark,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
