package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.model.ShoppingItem
import com.example.model.formatInr
import com.example.ui.CalculationSummary
import com.example.ui.theme.GrandTotalTextStyle

@Composable
fun AddOrEditProductDialog(
    existingItem: ShoppingItem?,
    onDismiss: () -> Unit,
    onSave: (name: String, mrp: Double?, quantity: Int, confirmPrice: Boolean) -> Unit
) {
    val isEdit = existingItem != null
    var name by remember { mutableStateOf(existingItem?.name.orEmpty()) }
    var mrpText by remember {
        mutableStateOf(
            existingItem?.mrp?.let {
                if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
            }.orEmpty()
        )
    }
    var qtyText by remember { mutableStateOf((existingItem?.quantity ?: 1).toString()) }
    var confirmPrice by remember { mutableStateOf(true) }
    var validationError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isEdit) "Edit Product & Price" else "Add Product Manually",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product Name") },
                    placeholder = { Text("e.g., Amul Butter 100g") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_product_name_input")
                )

                OutlinedTextField(
                    value = mrpText,
                    onValueChange = { mrpText = it },
                    label = { Text("Printed MRP (₹)") },
                    placeholder = { Text("e.g., 58") },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_product_mrp_input")
                )

                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Quantity") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dialog_product_qty_input")
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = confirmPrice,
                        onCheckedChange = { confirmPrice = it },
                        modifier = Modifier.testTag("dialog_confirm_price_checkbox")
                    )
                    Text(
                        text = "Confirm price & include in Grand Total",
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    val parsedMrp = mrpText.trim().toDoubleOrNull()
                    val parsedQty = qtyText.trim().toIntOrNull() ?: 0

                    when {
                        cleanName.isEmpty() -> validationError = "Please enter a product name."
                        parsedMrp == null || parsedMrp <= 0.0 -> validationError = "Please enter a valid MRP greater than ₹0."
                        parsedQty <= 0 -> validationError = "Quantity must be at least 1."
                        else -> onSave(cleanName, parsedMrp, parsedQty, confirmPrice)
                    }
                },
                modifier = Modifier.testTag("dialog_save_product_button")
            ) {
                Text(if (isEdit) "Save Changes" else "Add Product")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun BudgetSettingsDialog(
    currentLimit: Double?,
    onDismiss: () -> Unit,
    onSaveLimit: (Double?) -> Unit
) {
    var limitInput by remember {
        mutableStateOf(
            currentLimit?.let {
                if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
            }.orEmpty()
        )
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Shopping Budget Limit", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Set a maximum shopping budget in Indian Rupees (₹). If your calculated Grand Total exceeds this limit, the total turns red and a warning banner appears.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = limitInput,
                    onValueChange = {
                        limitInput = it
                        errorMsg = null
                    },
                    label = { Text("Maximum Limit (₹)") },
                    placeholder = { Text("e.g., 500") },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("budget_limit_input")
                )

                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (currentLimit != null) {
                    OutlinedButton(
                        onClick = {
                            onSaveLimit(null)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("clear_budget_limit_button")
                    ) {
                        Text("Remove Budget Limit", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = limitInput.trim()
                    if (trimmed.isEmpty()) {
                        onSaveLimit(null)
                        onDismiss()
                    } else {
                        val parsed = trimmed.toDoubleOrNull()
                        if (parsed == null || parsed <= 0.0) {
                            errorMsg = "Enter a valid budget amount greater than ₹0."
                        } else {
                            onSaveLimit(parsed)
                            onDismiss()
                        }
                    }
                },
                modifier = Modifier.testTag("save_budget_limit_button")
            ) {
                Text("Save Limit")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun CalculatedSummaryDialog(
    summary: CalculationSummary,
    onDismiss: () -> Unit,
    onSaveHistory: () -> Unit,
    onExportPdf: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Calculated Bill Summary", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    color = if (summary.isOverBudget) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "CONFIRMED GRAND TOTAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (summary.isOverBudget) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            }
                        )
                        Text(
                            text = formatInr(summary.grandTotal),
                            style = GrandTotalTextStyle,
                            color = if (summary.isOverBudget) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    }
                }

                Text(
                    text = "• Verified products included: ${summary.verifiedCount}\n• Total units: ${summary.totalUnits}",
                    style = MaterialTheme.typography.bodyMedium
                )

                if (summary.unverifiedCount > 0) {
                    Text(
                        text = "Note: ${summary.unverifiedCount} item(s) without verified MRP were safely excluded from this total.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (summary.budgetLimit != null) {
                    val budgetText = if (summary.isOverBudget) {
                        "Warning: Exceeds your ${formatInr(summary.budgetLimit)} limit by ${formatInr(summary.grandTotal - summary.budgetLimit)}."
                    } else {
                        "Within your ${formatInr(summary.budgetLimit)} budget limit."
                    }
                    Text(
                        text = budgetText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (summary.isOverBudget) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveHistory()
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Text("Save to History")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        onExportPdf()
                        onDismiss()
                    }
                ) {
                    Text("Share PDF")
                }
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        }
    )
}

@Composable
fun FreeTierInfoDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("AI Security & Free-Tier Limits", style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Key-Free Secure Architecture",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "This app uses Firebase AI Logic with Firebase App Check instead of embedding API keys in Android source code. No paid subscription or cloud backend setup is required.",
                    style = MaterialTheme.typography.bodySmall
                )
                HorizontalDivider()
                Text(
                    text = "Free-Tier Usage Limits",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "• Gemini Vision (gemini-4-hydrogen with automatic gemini-3.5-flash-lite fallback) runs on the free tier and has per-minute & daily request quotas.\n" +
                        "• Capture 6–10 items together in one clear photo instead of separate photos per item to stay well within free daily limits.\n" +
                        "• If free-tier rate limits (HTTP 429) occur during peak times, wait ~30–60 seconds and tap Analyze Image again.",
                    style = MaterialTheme.typography.bodySmall
                )
                HorizontalDivider()
                Text(
                    text = "Local Storage & Privacy",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Past shopping calculations and budget limits are stored locally on your device using Room SQLite & SharedPreferences. Exported PDF receipts stay in local cache until you share them.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Got It")
            }
        }
    )
}
