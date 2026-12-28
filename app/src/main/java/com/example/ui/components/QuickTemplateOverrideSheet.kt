package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.domain.MoneyUtils
import com.example.ui.theme.JetBrainsMonoFontFamily

private val QUICK_PAYMENT_METHODS = listOf("UPI", "Cash", "Card")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickTemplateOverrideSheet(
    template: ExpenseTemplateEntity,
    categoriesById: Map<String, CategoryEntity>,
    defaultPaymentMethod: String,
    isSaving: Boolean,
    onLogOnce: (amountPaise: Long, paymentMethod: String, note: String?) -> Unit,
    onUpdateDefault: (updatedTemplate: ExpenseTemplateEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val initialAmountText = remember(template.id, template.defaultAmountPaise) {
        MoneyUtils.paiseToPlainInput(template.defaultAmountPaise)
    }
    var amountInput by remember(template.id) { mutableStateOf(initialAmountText) }
    var paymentMethod by remember(template.id) {
        mutableStateOf(
            template.paymentMethod?.takeIf { it.isNotBlank() }
                ?: defaultPaymentMethod.ifBlank { "UPI" }
        )
    }
    var noteInput by remember(template.id) { mutableStateOf("") }
    var errorText by remember(template.id) { mutableStateOf<String?>(null) }

    val mainCat = categoriesById[template.categoryId]
    val subCat = template.subcategoryId?.let { categoriesById[it] }
    val categoryLabel = listOfNotNull(mainCat?.name, subCat?.name).joinToString(" · ").ifBlank { "Expense" }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                CategoryIconBadge(
                    mainCategoryId = template.categoryId,
                    iconKey = subCat?.icon ?: mainCat?.icon,
                    sizeDp = 44
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = template.templateName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$categoryLabel · Default ${MoneyUtils.formatInr(template.defaultAmountPaise, includeDecimals = false)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = amountInput,
                onValueChange = {
                    if (it.length <= 12) {
                        amountInput = it
                        errorText = null
                    }
                },
                label = { Text("Amount (₹)") },
                prefix = {
                    Text(
                        "₹ ",
                        style = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily)
                    )
                },
                textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                isError = errorText != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_override_amount_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Payment Method",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    QUICK_PAYMENT_METHODS.forEach { method ->
                        FilterChip(
                            selected = paymentMethod.equals(method, ignoreCase = true),
                            onClick = { paymentMethod = method },
                            label = { Text(method) },
                            leadingIcon = if (paymentMethod.equals(method, ignoreCase = true)) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            modifier = Modifier.testTag("quick_override_payment_${method.lowercase()}")
                        )
                    }
                }
            }

            OutlinedTextField(
                value = noteInput,
                onValueChange = { noteInput = it },
                label = { Text("Note (optional)") },
                placeholder = { Text(template.templateName) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_override_note_input")
            )

            errorText?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("quick_override_error")
                )
            }

            Spacer(Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val paise = MoneyUtils.parseValidAmountInrToPaise(amountInput)
                        if (paise == null) {
                            errorText = "Enter a valid amount between ₹0.01 and ₹100,00,00,000."
                            return@OutlinedButton
                        }
                        onUpdateDefault(
                            template.copy(
                                defaultAmountPaise = paise,
                                paymentMethod = paymentMethod,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("quick_override_save_default_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BookmarkAdded,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Save Default", maxLines = 1)
                }

                Button(
                    onClick = {
                        val paise = MoneyUtils.parseValidAmountInrToPaise(amountInput)
                        if (paise == null) {
                            errorText = "Enter a valid amount between ₹0.01 and ₹100,00,00,000."
                            return@Button
                        }
                        onLogOnce(paise, paymentMethod, noteInput.trim().takeIf { it.isNotEmpty() })
                    },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("quick_override_log_btn")
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Log Expense", maxLines = 1)
                    }
                }
            }
        }
    }
}
