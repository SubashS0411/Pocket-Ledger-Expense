package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.BudgetEntity
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.data.repository.RestoreMode
import com.example.data.repository.RestorePreview
import com.example.domain.DateTimeUtils
import com.example.domain.MoneyUtils
import com.example.domain.YearMonthKey
import com.example.ui.components.CategoryIcons
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManageBudgetsDialog(
    budgets: List<BudgetEntity>,
    categories: List<CategoryEntity>,
    initialMonth: YearMonthKey,
    onSaveBudget: (Int, Int, String?, Long, (Result<BudgetEntity>) -> Unit, (String, Boolean) -> Unit) -> Unit,
    onDeleteBudget: (String, (String, Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val mainCategories = remember(categories) {
        categories.filter { it.categoryType == CategoryType.MAIN && !it.isArchived }
    }
    val monthBudgets = remember(budgets, initialMonth) {
        budgets.filter { it.year == initialMonth.year && it.month == initialMonth.month }
            .sortedBy { if (it.categoryId == null) 0 else 1 }
    }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) } // null = overall monthly budget
    var amountInput by remember(initialMonth) {
        mutableStateOf(
            monthBudgets.firstOrNull { it.categoryId == null }
                ?.let { MoneyUtils.paiseToPlainInput(it.budgetAmountPaise) }
                .orEmpty()
        )
    }
    var errorText by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val categoriesById = remember(categories) { categories.associateBy { it.id } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Budgets · ${initialMonth.shortLabel()}") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Set an overall monthly budget or individual category limits. Remaining is calculated as Budget Limit − Actual Spending.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedCategoryId == null,
                        onClick = {
                            selectedCategoryId = null
                            val existing = monthBudgets.firstOrNull { it.categoryId == null }
                            amountInput = existing?.let { MoneyUtils.paiseToPlainInput(it.budgetAmountPaise) }.orEmpty()
                            errorText = null
                        },
                        label = { Text("Overall") }
                    )
                    mainCategories.forEach { cat ->
                        FilterChip(
                            selected = selectedCategoryId == cat.id,
                            onClick = {
                                selectedCategoryId = cat.id
                                val existing = monthBudgets.firstOrNull { it.categoryId == cat.id }
                                amountInput = existing?.let { MoneyUtils.paiseToPlainInput(it.budgetAmountPaise) }.orEmpty()
                                errorText = null
                            },
                            label = { Text(cat.name) }
                        )
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it; errorText = null },
                    label = {
                        val targetLabel = selectedCategoryId?.let { categoriesById[it]?.name } ?: "Overall Monthly"
                        Text("$targetLabel Limit (₹)")
                    },
                    prefix = { Text("₹ ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = errorText != null,
                    supportingText = errorText?.let { { Text(it) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("budget_amount_input")
                )

                Button(
                    onClick = {
                        val paise = MoneyUtils.parseValidAmountInrToPaise(amountInput)
                        if (paise == null) {
                            errorText = "Enter a valid budget between ₹0.01 and ₹100,00,00,000"
                            return@Button
                        }
                        statusText = null
                        onSaveBudget(
                            initialMonth.year,
                            initialMonth.month,
                            selectedCategoryId,
                            paise,
                            { res ->
                                res.onSuccess {
                                    amountInput = ""
                                    errorText = null
                                }.onFailure {
                                    errorText = it.message
                                }
                            },
                            { msg, isErr ->
                                statusText = msg
                                statusIsError = isErr
                            }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_budget_button")
                ) {
                    Text("Save Budget Limit")
                }

                statusText?.let { msg ->
                    DialogStatusBanner(message = msg, isError = statusIsError)
                }

                if (monthBudgets.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Active Limits for ${initialMonth.shortLabel()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    monthBudgets.forEach { b ->
                        val label = b.categoryId?.let { categoriesById[it]?.name ?: "Category" } ?: "Overall Monthly Budget"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    MoneyUtils.formatInr(b.budgetAmountPaise),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = {
                                onDeleteBudget(b.id) { msg, isErr ->
                                    statusText = msg
                                    statusIsError = isErr
                                }
                            }) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_delete_budget),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun ManageCategoriesDialog(
    categories: List<CategoryEntity>,
    onAddCategory: (String, String, (Result<CategoryEntity>) -> Unit, (String, Boolean) -> Unit) -> Unit,
    onRenameCategory: (String, String, (Result<Unit>) -> Unit, (String, Boolean) -> Unit) -> Unit,
    onToggleArchive: (String, Boolean, (String, Boolean) -> Unit) -> Unit,
    onDeleteOrArchive: (String, (String, Boolean) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    val customCategories = remember(categories) {
        categories.filter { !it.isDefault }.sortedWith(compareBy<CategoryEntity> { it.isArchived }.thenBy { it.name })
    }
    var newName by remember { mutableStateOf("") }
    var selectedIcon by remember { mutableStateOf("category") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<CategoryEntity?>(null) }
    var editNameInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Categories") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Custom categories appear under \"Other\". Categories with existing expenses are archived instead of deleted to protect history.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = newName,
                    onValueChange = { if (it.length <= 80) { newName = it; errorText = null } },
                    label = { Text("New category name") },
                    placeholder = { Text("e.g., Hostel, Gym, Laundry") },
                    singleLine = true,
                    isError = errorText != null,
                    supportingText = errorText?.let { { Text(it) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_category_name_input")
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryIcons.customCategoryChoices.forEach { (key, label) ->
                        FilterChip(
                            selected = selectedIcon == key,
                            onClick = { selectedIcon = key },
                            label = { Text(label) },
                            leadingIcon = {
                                Icon(CategoryIcons.resolve(key), contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
                Button(
                    onClick = {
                        statusText = null
                        onAddCategory(
                            newName,
                            selectedIcon,
                            { res ->
                                res.onSuccess {
                                    newName = ""
                                    errorText = null
                                }.onFailure {
                                    errorText = it.message
                                }
                            },
                            { msg, isErr ->
                                statusText = msg
                                statusIsError = isErr
                            }
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_custom_category_button")
                ) {
                    Text("Add Category")
                }

                statusText?.let { msg ->
                    DialogStatusBanner(message = msg, isError = statusIsError)
                }

                HorizontalDivider()

                if (customCategories.isEmpty()) {
                    Text(
                        text = "No custom categories yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    customCategories.forEach { cat ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                CategoryIcons.resolve(cat.icon),
                                contentDescription = null,
                                tint = if (cat.isArchived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (cat.isArchived) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                )
                                if (cat.isArchived) {
                                    Text(
                                        text = "Archived",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            IconButton(onClick = {
                                editingCategory = cat
                                editNameInput = cat.name
                            }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Rename category", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = {
                                onToggleArchive(cat.id, !cat.isArchived) { msg, isErr ->
                                    statusText = msg
                                    statusIsError = isErr
                                }
                            }) {
                                Icon(
                                    if (cat.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                    contentDescription = stringResource(
                                        if (cat.isArchived) R.string.cd_unarchive_category else R.string.cd_archive_category
                                    ),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = {
                                onDeleteOrArchive(cat.id) { msg, isErr ->
                                    statusText = msg
                                    statusIsError = isErr
                                }
                            }) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete category",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )

    editingCategory?.let { cat ->
        AlertDialog(
            onDismissRequest = { editingCategory = null },
            title = { Text("Rename Category") },
            text = {
                OutlinedTextField(
                    value = editNameInput,
                    onValueChange = { if (it.length <= 80) editNameInput = it },
                    label = { Text("Category name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameCategory(
                        cat.id,
                        editNameInput,
                        { res ->
                            if (res.isSuccess) editingCategory = null
                        },
                        { msg, isErr ->
                            statusText = msg
                            statusIsError = isErr
                        }
                    )
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingCategory = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManageTemplatesDialog(
    templates: List<ExpenseTemplateEntity>,
    categories: List<CategoryEntity>,
    onSaveTemplate: (ExpenseTemplateEntity, (String, Boolean) -> Unit) -> Unit,
    onDeleteTemplate: (String, (String, Boolean) -> Unit) -> Unit,
    onRestoreStarterTemplates: (((String, Boolean) -> Unit) -> Unit) = {},
    onDismiss: () -> Unit
) {
    val mainCats = remember(categories) {
        categories.filter { it.categoryType == CategoryType.MAIN && !it.isArchived }
    }
    var editingTemplate by remember { mutableStateOf<ExpenseTemplateEntity?>(null) }
    var name by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("") }
    var catId by remember { mutableStateOf(DefaultCategories.FOOD) }
    var subCatId by remember { mutableStateOf<String?>(DefaultCategories.SNACKS) }
    var fromLoc by remember { mutableStateOf("") }
    var toLoc by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("UPI") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    val subCats = remember(categories, catId) {
        categories.filter { it.parentCategoryId == catId && !it.isArchived }
    }
    val paymentOptions = remember { listOf("UPI", "Cash", "Card") }

    fun resetForm() {
        editingTemplate = null
        name = ""
        amountInput = ""
        catId = DefaultCategories.FOOD
        subCatId = DefaultCategories.SNACKS
        fromLoc = ""
        toLoc = ""
        paymentMethod = "UPI"
        errorText = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("College Preset Templates") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tap any preset on Home to log instantly with Undo. Hold a chip to adjust its amount or note.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) { name = it; errorText = null } },
                    label = { Text(if (editingTemplate != null) "Edit preset name" else "Preset name") },
                    placeholder = { Text("e.g., Mess Meal") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("template_name_input")
                )
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { if (it.length <= 12) { amountInput = it; errorText = null } },
                    label = { Text("Default amount (₹)") },
                    prefix = { Text("₹ ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("template_amount_input")
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    mainCats.forEach { cat ->
                        FilterChip(
                            selected = catId == cat.id,
                            onClick = {
                                catId = cat.id
                                subCatId = categories.firstOrNull { it.parentCategoryId == cat.id && !it.isArchived }?.id
                            },
                            label = { Text(cat.name) }
                        )
                    }
                }
                if (subCats.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        subCats.forEach { sub ->
                            FilterChip(
                                selected = subCatId == sub.id,
                                onClick = { subCatId = sub.id },
                                label = { Text(sub.name) }
                            )
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    paymentOptions.forEach { method ->
                        FilterChip(
                            selected = paymentMethod.equals(method, ignoreCase = true),
                            onClick = { paymentMethod = method },
                            label = { Text(method) }
                        )
                    }
                }
                if (catId == DefaultCategories.TRANSPORT) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = fromLoc,
                            onValueChange = { if (it.length <= 120) fromLoc = it },
                            label = { Text("From") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = toLoc,
                            onValueChange = { if (it.length <= 120) toLoc = it },
                            label = { Text("To") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (editingTemplate != null) {
                        OutlinedButton(
                            onClick = { resetForm() },
                            modifier = Modifier.weight(0.45f)
                        ) {
                            Text("Cancel")
                        }
                    }
                    Button(
                        onClick = {
                            val trimmed = name.trim()
                            val paise = MoneyUtils.parseValidAmountInrToPaise(amountInput)
                            if (trimmed.isEmpty()) {
                                errorText = "Enter a preset name"
                                return@Button
                            }
                            if (paise == null) {
                                errorText = "Enter a valid default amount between ₹0.01 and ₹100,00,00,000"
                                return@Button
                            }
                            val now = System.currentTimeMillis()
                            val existing = editingTemplate
                            statusText = null
                            onSaveTemplate(
                                ExpenseTemplateEntity(
                                    id = existing?.id ?: UUID.randomUUID().toString(),
                                    templateName = trimmed,
                                    categoryId = catId,
                                    subcategoryId = subCatId,
                                    defaultAmountPaise = paise,
                                    paymentMethod = paymentMethod,
                                    startingLocation = if (catId == DefaultCategories.TRANSPORT) fromLoc.trim().takeIf { it.isNotEmpty() } else null,
                                    destination = if (catId == DefaultCategories.TRANSPORT) toLoc.trim().takeIf { it.isNotEmpty() } else null,
                                    createdAt = existing?.createdAt ?: now,
                                    updatedAt = now
                                )
                            ) { msg, isErr ->
                                statusText = msg
                                statusIsError = isErr
                                if (!isErr) {
                                    resetForm()
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(if (editingTemplate != null) 0.55f else 1f)
                            .testTag("template_save_btn")
                    ) {
                        Text(if (editingTemplate != null) "Update Preset" else "Save Preset")
                    }
                }

                OutlinedButton(
                    onClick = {
                        statusText = null
                        onRestoreStarterTemplates { msg, isErr ->
                            statusText = msg
                            statusIsError = isErr
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("restore_college_presets_btn")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = stringResource(R.string.cd_restore_college_presets),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Restore College Presets")
                }

                statusText?.let { msg ->
                    DialogStatusBanner(message = msg, isError = statusIsError)
                }

                if (templates.isNotEmpty()) {
                    HorizontalDivider()
                    templates.forEach { tpl ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tpl.templateName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                val route = if (!tpl.startingLocation.isNullOrBlank() && !tpl.destination.isNullOrBlank()) {
                                    " · ${tpl.startingLocation} → ${tpl.destination}"
                                } else ""
                                val pay = tpl.paymentMethod?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
                                Text(
                                    text = "${MoneyUtils.formatInr(tpl.defaultAmountPaise, includeDecimals = false)}$pay$route",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingTemplate = tpl
                                    name = tpl.templateName
                                    amountInput = MoneyUtils.paiseToPlainInput(tpl.defaultAmountPaise)
                                    catId = tpl.categoryId
                                    subCatId = tpl.subcategoryId
                                    paymentMethod = tpl.paymentMethod?.takeIf { it.isNotBlank() } ?: "UPI"
                                    fromLoc = tpl.startingLocation.orEmpty()
                                    toLoc = tpl.destination.orEmpty()
                                    errorText = null
                                },
                                modifier = Modifier.testTag("edit_template_${tpl.id}")
                            ) {
                                Icon(
                                    Icons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.cd_edit_template),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (editingTemplate?.id == tpl.id) resetForm()
                                    onDeleteTemplate(tpl.id) { msg, isErr ->
                                        statusText = msg
                                        statusIsError = isErr
                                    }
                                },
                                modifier = Modifier.testTag("delete_template_${tpl.id}")
                            ) {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.cd_delete_template),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
fun RestoreBackupDialog(
    preview: RestorePreview,
    onConfirmRestore: (RestoreMode) -> Unit,
    onDismiss: () -> Unit
) {
    var confirmReplaceStep by remember { mutableStateOf(false) }

    if (confirmReplaceStep) {
        AlertDialog(
            onDismissRequest = { confirmReplaceStep = false },
            icon = {
                Icon(
                    Icons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Replace all existing data?") },
            text = {
                Text(
                    "This will permanently erase all current local transactions, budgets, custom categories, and templates and replace them with the ${preview.totalExpenses} expenses from this backup."
                )
            },
            confirmButton = {
                Button(
                    onClick = { onConfirmRestore(RestoreMode.REPLACE) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Replace Everything")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReplaceStep = false }) { Text("Cancel") }
            }
        )
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Restore JSON Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val dateStr = if (preview.exportedAtEpochMillis > 0L) {
                        DateTimeUtils.formatDate(preview.exportedAtEpochMillis)
                    } else "Unknown date"
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Schema v${preview.schemaVersion} · $dateStr", style = MaterialTheme.typography.labelMedium)
                            Text("${preview.totalExpenses} expenses (${preview.duplicateExpenseCount} duplicate IDs found)", style = MaterialTheme.typography.bodySmall)
                            Text("${preview.totalCategories} categories · ${preview.totalBudgets} budgets · ${preview.totalTemplates} templates", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(
                        text = "Choose how to restore this backup:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { onConfirmRestore(RestoreMode.MERGE) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Merge (Skip Duplicates)")
                    }
                    OutlinedButton(
                        onClick = { confirmReplaceStep = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Replace All Data", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DialogStatusBanner(
    message: String,
    isError: Boolean
) {
    Surface(
        color = if (isError) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        shape = MaterialTheme.shapes.small,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("dialog_status_banner")
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onPrimaryContainer
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}
