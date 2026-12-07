package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.formatInr
import com.example.ui.theme.AmberCaution
import com.example.ui.theme.AmberCautionContainer
import com.example.ui.theme.AmberOnCautionContainer
import com.example.ui.theme.GrandTotalTextStyle

@Composable
fun GrandTotalAndBudgetCard(
    grandTotal: Double,
    itemCount: Int,
    unverifiedCount: Int,
    totalUnits: Int,
    budgetLimit: Double?,
    isOverBudget: Boolean,
    onCalculateTotalClick: () -> Unit,
    onSaveHistoryClick: () -> Unit,
    onExportPdfClick: () -> Unit,
    onBudgetSettingsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardBorderColor = if (isOverBudget) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
    }

    val totalTextColor = if (isOverBudget) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Red warning banner if total exceeds budget limit
        AnimatedVisibility(visible = isOverBudget && budgetLimit != null) {
            val excess = grandTotal - (budgetLimit ?: 0.0)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("budget_exceeded_banner"),
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = "Budget limit exceeded",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Shopping Limit Exceeded!",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Grand Total exceeds your ${formatInr(budgetLimit ?: 0.0)} limit by ${formatInr(excess)}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    TextButton(
                        onClick = onBudgetSettingsClick,
                        modifier = Modifier.testTag("adjust_budget_banner_button")
                    ) {
                        Text(
                            text = "Adjust",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Unverified items caution banner
        AnimatedVisibility(visible = unverifiedCount > 0) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("unverified_items_banner"),
                color = AmberCautionContainer,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AmberCaution.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = "Unverified items notice",
                        tint = AmberCaution,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "$unverifiedCount item(s) have unverified or missing MRP and are excluded from the Grand Total until you confirm or enter a price.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberOnCautionContainer
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (isOverBudget) {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.surface
                }
            ),
            border = BorderStroke(1.5.dp, cardBorderColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column {
                        Text(
                            text = "GRAND TOTAL (INR)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = formatInr(grandTotal),
                            style = GrandTotalTextStyle,
                            color = totalTextColor,
                            modifier = Modifier.testTag("grand_total_amount")
                        )
                        Text(
                            text = "$itemCount products • $totalUnits total units",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    FilledTonalButton(
                        onClick = onBudgetSettingsClick,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("budget_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountBalanceWallet,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (budgetLimit != null) "Limit ${formatInr(budgetLimit)}" else "Set Budget",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                if (budgetLimit != null && budgetLimit > 0.0 && !isOverBudget) {
                    val remaining = (budgetLimit - grandTotal).coerceAtLeast(0.0)
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "Within budget • ${formatInr(remaining)} remaining of ${formatInr(budgetLimit)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onCalculateTotalClick,
                        enabled = itemCount > 0,
                        modifier = Modifier
                            .weight(1.25f)
                            .testTag("calculate_total_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isOverBudget) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Calculate,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Calculate Total")
                    }

                    OutlinedButton(
                        onClick = onSaveHistoryClick,
                        enabled = itemCount > 0,
                        modifier = Modifier
                            .weight(0.95f)
                            .testTag("save_history_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }

                    OutlinedButton(
                        onClick = onExportPdfClick,
                        enabled = itemCount > 0,
                        modifier = Modifier
                            .weight(0.95f)
                            .testTag("export_pdf_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureAsPdf,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF")
                    }
                }
            }
        }
    }
}
