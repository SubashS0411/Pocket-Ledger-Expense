package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Notes
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.domain.DateTimeUtils
import com.example.domain.MoneyUtils
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.CategoryIcons
import com.example.ui.components.LedgerCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.viewmodel.CategorizeUiState
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID

private val PAYMENT_METHODS = listOf("UPI", "Cash", "Card", "Other")
private val JOURNEY_TYPES = listOf("Morning Bus", "Evening Bus", "Other Travel")
private val QUICK_AMOUNTS_RUPEES = listOf(10, 20, 30, 50, 100)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditExpenseScreen(
    categories: List<CategoryEntity>,
    templates: List<ExpenseTemplateEntity>,
    defaultPaymentMethod: String,
    existingExpense: ExpenseEntity? = null,
    initialTemplate: ExpenseTemplateEntity? = null,
    initialFoodSubcategoryId: String? = null,
    initialCategoryId: String? = null,
    initialSubcategoryId: String? = null,
    categorizeState: CategorizeUiState = CategorizeUiState.Idle,
    externalError: String? = null,
    isSaving: Boolean = false,
    onSmartCategorize: (String) -> Unit = {},
    onResetCategorize: () -> Unit = {},
    onSave: (ExpenseEntity, Boolean) -> Unit,
    onDelete: ((ExpenseEntity) -> Unit)? = null,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val categoriesById = remember(categories) { categories.associateBy { it.id } }
    val mainCategories = remember(categories, existingExpense) {
        categories.filter {
            it.categoryType == CategoryType.MAIN &&
                (!it.isArchived || it.id == existingExpense?.categoryId)
        }.sortedBy {
            when (it.id) {
                DefaultCategories.TRANSPORT -> 0
                DefaultCategories.FOOD -> 1
                DefaultCategories.EDUCATION -> 2
                DefaultCategories.PERSONAL -> 3
                DefaultCategories.OTHER -> 4
                else -> 5
            }
        }
    }

    val nowMillis = remember { System.currentTimeMillis() }

    var amountInput by remember(existingExpense, initialTemplate) {
        mutableStateOf(
            when {
                existingExpense != null -> MoneyUtils.paiseToPlainInput(existingExpense.amountPaise)
                initialTemplate != null -> MoneyUtils.paiseToPlainInput(initialTemplate.defaultAmountPaise)
                else -> ""
            }
        )
    }
    var selectedMainCategoryId by remember(existingExpense, initialTemplate, initialFoodSubcategoryId, initialCategoryId) {
        mutableStateOf(
            when {
                existingExpense != null -> existingExpense.categoryId
                initialTemplate != null -> initialTemplate.categoryId
                initialCategoryId != null -> initialCategoryId
                initialFoodSubcategoryId != null -> DefaultCategories.FOOD
                else -> DefaultCategories.FOOD
            }
        )
    }
    var selectedSubcategoryId by remember(existingExpense, initialTemplate, initialFoodSubcategoryId, initialSubcategoryId) {
        mutableStateOf(
            when {
                existingExpense != null -> existingExpense.subcategoryId
                initialTemplate != null -> initialTemplate.subcategoryId
                initialSubcategoryId != null -> initialSubcategoryId
                initialFoodSubcategoryId != null -> initialFoodSubcategoryId
                else -> DefaultCategories.BREAKFAST
            }
        )
    }
    var spentAtMillis by remember(existingExpense) {
        mutableStateOf(existingExpense?.spentAtEpochMillis ?: nowMillis)
    }
    val timeZoneId = remember(existingExpense) {
        existingExpense?.timeZoneId ?: DateTimeUtils.currentTimeZoneId()
    }
    val tz = remember(timeZoneId) { TimeZone.getTimeZone(timeZoneId) }

    var paymentMethod by remember(existingExpense, initialTemplate, defaultPaymentMethod) {
        mutableStateOf(
            existingExpense?.paymentMethod
                ?: initialTemplate?.paymentMethod
                ?: defaultPaymentMethod
        )
    }
    var description by remember(existingExpense) {
        mutableStateOf(existingExpense?.description.orEmpty())
    }
    var journeyType by remember(existingExpense, initialTemplate) {
        mutableStateOf(
            existingExpense?.journeyType
                ?: if (initialTemplate?.categoryId == DefaultCategories.TRANSPORT) {
                    categoriesById[initialTemplate.subcategoryId]?.name ?: "Morning Bus"
                } else {
                    "Morning Bus"
                }
        )
    }
    var startingLocation by remember(existingExpense, initialTemplate) {
        mutableStateOf(existingExpense?.startingLocation ?: initialTemplate?.startingLocation.orEmpty())
    }
    var destination by remember(existingExpense, initialTemplate) {
        mutableStateOf(existingExpense?.destination ?: initialTemplate?.destination.orEmpty())
    }
    var arrivalAtMillis by remember(existingExpense) {
        mutableStateOf(existingExpense?.arrivalAtEpochMillis)
    }

    var showDetailedFields by remember(existingExpense) {
        mutableStateOf(true)
    }
    var amountError by remember { mutableStateOf<String?>(null) }
    var dateError by remember { mutableStateOf<String?>(null) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showDepartureTimePicker by remember { mutableStateOf(false) }
    var showArrivalTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val subCategories = remember(categories, selectedMainCategoryId, existingExpense) {
        categories.filter {
            it.categoryType == CategoryType.SUBCATEGORY &&
                it.parentCategoryId == selectedMainCategoryId &&
                (!it.isArchived || it.id == existingExpense?.subcategoryId)
        }
    }

    val isTransport = selectedMainCategoryId == DefaultCategories.TRANSPORT
    val semantic = LocalLedgerColors.current

    fun addQuickRupees(rupees: Int) {
        val currentPaise = MoneyUtils.parseInrToPaise(amountInput) ?: 0L
        val nextPaise = currentPaise + (rupees * 100L)
        amountInput = MoneyUtils.paiseToPlainInput(nextPaise)
        amountError = null
    }

    fun applyTemplate(template: ExpenseTemplateEntity) {
        amountInput = MoneyUtils.paiseToPlainInput(template.defaultAmountPaise)
        selectedMainCategoryId = template.categoryId
        selectedSubcategoryId = template.subcategoryId
        if (!template.paymentMethod.isNullOrBlank()) paymentMethod = template.paymentMethod
        if (template.categoryId == DefaultCategories.TRANSPORT) {
            journeyType = categoriesById[template.subcategoryId]?.name ?: journeyType
            startingLocation = template.startingLocation.orEmpty()
            destination = template.destination.orEmpty()
        }
        amountError = null
    }

    fun validateAndSave() {
        val paise = MoneyUtils.parsePositiveInrToPaise(amountInput)
        if (paise == null) {
            amountError = "Enter a valid amount greater than ₹0"
            return
        }
        if (!DateTimeUtils.isValidTimestamp(spentAtMillis)) {
            dateError = "Please select a valid date and time"
            return
        }
        val validArrival = if (isTransport) arrivalAtMillis else null
        if (validArrival != null && validArrival < spentAtMillis) {
            dateError = "Arrival time cannot be before departure time"
            return
        }

        val now = System.currentTimeMillis()
        val entity = ExpenseEntity(
            id = existingExpense?.id ?: UUID.randomUUID().toString(),
            amountPaise = paise,
            categoryId = selectedMainCategoryId,
            subcategoryId = selectedSubcategoryId,
            spentAtEpochMillis = spentAtMillis,
            timeZoneId = timeZoneId,
            createdAtEpochMillis = existingExpense?.createdAtEpochMillis ?: now,
            updatedAtEpochMillis = now,
            paymentMethod = paymentMethod.takeIf { it.isNotBlank() },
            description = description.trim().takeIf { it.isNotEmpty() },
            journeyType = if (isTransport) journeyType.trim().takeIf { it.isNotEmpty() } else null,
            arrivalAtEpochMillis = validArrival,
            startingLocation = if (isTransport) startingLocation.trim().takeIf { it.isNotEmpty() } else null,
            destination = if (isTransport) destination.trim().takeIf { it.isNotEmpty() } else null,
            currencyCode = existingExpense?.currencyCode?.ifBlank { "INR" } ?: "INR",
            categoryNameSnapshot = categoriesById[selectedMainCategoryId]?.name ?: existingExpense?.categoryNameSnapshot,
            subcategoryNameSnapshot = selectedSubcategoryId?.let { categoriesById[it]?.name } ?: existingExpense?.subcategoryNameSnapshot,
            createdFromTemplate = existingExpense?.createdFromTemplate ?: (initialTemplate != null)
        )
        onSave(entity, existingExpense != null)
    }

    val softFieldColors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        errorIndicatorColor = MaterialTheme.colorScheme.error
    )

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("add_expense_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = if (existingExpense != null) "Edit Expense" else "Add Expense",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    if (existingExpense != null && onDelete != null) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.testTag("delete_expense_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete_expense),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Hero Centered Amount Display (inspired by Add Transaction reference!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "₹",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 34.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(6.dp))
                        BasicTextField(
                            value = amountInput,
                            onValueChange = { next ->
                                if (next.length <= 12) {
                                    amountInput = next
                                    amountError = null
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = TextStyle(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 44.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Start
                            ),
                            decorationBox = { innerTextField ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (amountInput.isEmpty()) {
                                        Text(
                                            text = "0.00",
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 44.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                            modifier = Modifier
                                .widthIn(min = 120.dp)
                                .testTag("expense_amount_input")
                        )
                    }
                    amountError?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QUICK_AMOUNTS_RUPEES.forEach { amt ->
                            Surface(
                                onClick = { addQuickRupees(amt) },
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                            ) {
                                Text(
                                    text = "+₹$amt",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = JetBrainsMonoFontFamily
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }

                // Quick Food One-Tap Pills
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "QUICK FOOD",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DefaultCategories.foodQuickSubcategoryIds.forEach { foodSubId ->
                            val sub = categoriesById[foodSubId]
                            if (sub != null && !sub.isArchived) {
                                val selected = selectedMainCategoryId == DefaultCategories.FOOD &&
                                    selectedSubcategoryId == sub.id
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedMainCategoryId = DefaultCategories.FOOD
                                        selectedSubcategoryId = sub.id
                                    },
                                    label = { Text(sub.name) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = CategoryIcons.resolve(sub.icon),
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    shape = RoundedCornerShape(20.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.testTag("quick_food_${sub.id}")
                                )
                            }
                        }
                    }
                }

                // Saved Templates (Prefill only)
                if (existingExpense == null && templates.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "TEMPLATES (PREFILL ONLY)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            templates.forEach { tpl ->
                                Surface(
                                    onClick = { applyTemplate(tpl) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    modifier = Modifier.testTag("form_template_${tpl.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = CategoryIcons.resolve(categoriesById[tpl.subcategoryId ?: tpl.categoryId]?.icon),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "${tpl.templateName} · ${MoneyUtils.formatInr(tpl.defaultAmountPaise, includeDecimals = false)}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Circular Category Icon Row (inspired directly by reference screenshot!)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "CATEGORY",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        mainCategories.forEach { cat ->
                            val selected = selectedMainCategoryId == cat.id
                            val (fg, _) = semantic.categoryTint(cat.id)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        selectedMainCategoryId = cat.id
                                        val firstSub = categories.firstOrNull {
                                            it.parentCategoryId == cat.id && !it.isArchived
                                        }
                                        selectedSubcategoryId = firstSub?.id
                                        if (cat.id == DefaultCategories.TRANSPORT && firstSub != null) {
                                            journeyType = firstSub.name
                                        }
                                    }
                                    .padding(vertical = 4.dp, horizontal = 2.dp)
                                    .testTag("main_cat_${cat.id}")
                            ) {
                                CategoryIconBadge(
                                    mainCategoryId = cat.id,
                                    iconKey = cat.icon,
                                    sizeDp = 56,
                                    filled = selected
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) fg else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (subCategories.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            subCategories.forEach { sub ->
                                val selected = selectedSubcategoryId == sub.id
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        selectedSubcategoryId = sub.id
                                        if (isTransport) journeyType = sub.name
                                    },
                                    label = { Text(sub.name) },
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.testTag("sub_cat_${sub.id}")
                                )
                            }
                        }
                    }
                }

                // Soft Pill Date & Time Pickers
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isTransport) "DEPARTURE DATE & TIME" else "DATE & TIME",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = { showDatePicker = true },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_date_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.CalendarToday,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = DateTimeUtils.formatDate(spentAtMillis, tz),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Surface(
                            onClick = { showDepartureTimePicker = true },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_time_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Outlined.AccessTime,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = DateTimeUtils.formatTime(spentAtMillis, tz),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    dateError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }

                // Conditional Transport / Bus Travel Details
                AnimatedVisibility(visible = isTransport) {
                    LedgerCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        borderColor = MaterialTheme.colorScheme.outline
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.DirectionsBus,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Bus & Travel Details",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                JOURNEY_TYPES.forEach { jt ->
                                    FilterChip(
                                        selected = journeyType == jt,
                                        onClick = { journeyType = jt },
                                        label = { Text(jt) },
                                        shape = RoundedCornerShape(20.dp)
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TextField(
                                    value = startingLocation,
                                    onValueChange = { startingLocation = it },
                                    label = { Text("From") },
                                    placeholder = { Text("Home") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = softFieldColors,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("transport_from_input")
                                )
                                TextField(
                                    value = destination,
                                    onValueChange = { destination = it },
                                    label = { Text("To") },
                                    placeholder = { Text("College") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = softFieldColors,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("transport_to_input")
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    onClick = { showArrivalTimePicker = true },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("pick_arrival_time_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = arrivalAtMillis?.let { "Arrival: ${DateTimeUtils.formatTime(it, tz)}" }
                                                ?: "Add arrival time (optional)",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                                if (arrivalAtMillis != null) {
                                    IconButton(onClick = { arrivalAtMillis = null; dateError = null }) {
                                        Icon(Icons.Outlined.Close, contentDescription = "Clear arrival time")
                                    }
                                }
                            }
                        }
                    }
                }

                // Payment Method & Notes (Soft Pill Style)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showDetailedFields = !showDetailedFields }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Outlined.Payments,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "PAYMENT & NOTES",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (showDetailedFields) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PAYMENT_METHODS.forEach { method ->
                            FilterChip(
                                selected = paymentMethod == method,
                                onClick = { paymentMethod = method },
                                label = { Text(method) },
                                shape = RoundedCornerShape(20.dp)
                            )
                        }
                    }
                    AnimatedVisibility(visible = showDetailedFields) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextField(
                                value = description,
                                onValueChange = { description = it },
                                placeholder = { Text("Note (e.g. lab manual xerox, evening tea)") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Notes, contentDescription = null, modifier = Modifier.size(18.dp))
                                },
                                maxLines = 3,
                                shape = RoundedCornerShape(16.dp),
                                colors = softFieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("expense_notes_input")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Type a note to auto-pick category & essentiality",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    onClick = { onSmartCategorize(description) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.testTag("smart_categorize_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        if (categorizeState is CategorizeUiState.Loading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Outlined.AutoAwesome,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                        Text(
                                            text = "Smart Sort",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }

                            when (categorizeState) {
                                CategorizeUiState.Idle, CategorizeUiState.Loading -> Unit
                                is CategorizeUiState.Error -> {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = categorizeState.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                is CategorizeUiState.Success -> {
                                    val suggestion = categorizeState.result
                                    val mainCat = categoriesById[suggestion.mainCategoryId]
                                    val subCat = suggestion.subCategoryId?.let { categoriesById[it] }
                                    val tagColor = if (suggestion.isEssential) semantic.success else semantic.budgetWarning

                                    Surface(
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("smart_categorize_suggestion")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = buildString {
                                                            append(mainCat?.name ?: suggestion.mainCategoryId)
                                                            if (subCat != null) {
                                                                append(" · ")
                                                                append(subCat.name)
                                                            }
                                                        },
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Surface(
                                                            color = tagColor.copy(alpha = 0.16f),
                                                            shape = RoundedCornerShape(6.dp)
                                                        ) {
                                                            Text(
                                                                text = if (suggestion.isEssential) "Essential" else "Discretionary",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                                color = tagColor,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                        Text(
                                                            text = "${suggestion.confidenceLabel} match",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                                TextButton(
                                                    onClick = {
                                                        selectedMainCategoryId = suggestion.mainCategoryId
                                                        val resolvedSubId = suggestion.subCategoryId
                                                            ?: categories.firstOrNull {
                                                                it.parentCategoryId == suggestion.mainCategoryId && !it.isArchived
                                                            }?.id
                                                        selectedSubcategoryId = resolvedSubId
                                                        if (suggestion.mainCategoryId == DefaultCategories.TRANSPORT) {
                                                            journeyType = categoriesById[resolvedSubId]?.name ?: journeyType
                                                        }
                                                        onResetCategorize()
                                                    },
                                                    modifier = Modifier.testTag("smart_categorize_apply_button")
                                                ) {
                                                    Text("Apply")
                                                }
                                            }
                                            if (suggestion.reason.isNotBlank()) {
                                                Text(
                                                    text = suggestion.reason,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                externalError?.let { msg ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_expense_error_banner")
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }

                // Primary Save Button
                Button(
                    onClick = { validateAndSave() },
                    enabled = !isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("save_expense_button"),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = when {
                            isSaving -> "Saving..."
                            existingExpense != null -> "Update Expense"
                            else -> "Save Expense"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }

                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = spentAtMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { pickedUtcMillis ->
                            val pickedCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = pickedUtcMillis
                            }
                            val currentCal = DateTimeUtils.toCalendar(spentAtMillis, tz)
                            val updatedCal = Calendar.getInstance(tz).apply {
                                clear()
                                set(Calendar.YEAR, pickedCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, pickedCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, pickedCal.get(Calendar.DAY_OF_MONTH))
                                set(Calendar.HOUR_OF_DAY, currentCal.get(Calendar.HOUR_OF_DAY))
                                set(Calendar.MINUTE, currentCal.get(Calendar.MINUTE))
                            }
                            spentAtMillis = updatedCal.timeInMillis
                            arrivalAtMillis?.let { arr ->
                                val arrCal = DateTimeUtils.toCalendar(arr, tz)
                                arrivalAtMillis = DateTimeUtils.combineDateAndTime(
                                    spentAtMillis,
                                    arrCal.get(Calendar.HOUR_OF_DAY),
                                    arrCal.get(Calendar.MINUTE),
                                    tz
                                )
                            }
                            dateError = null
                        }
                        showDatePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showDepartureTimePicker) {
        val currentCal = DateTimeUtils.toCalendar(spentAtMillis, tz)
        val timeState = rememberTimePickerState(
            initialHour = currentCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = currentCal.get(Calendar.MINUTE),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showDepartureTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    spentAtMillis = DateTimeUtils.combineDateAndTime(spentAtMillis, timeState.hour, timeState.minute, tz)
                    dateError = null
                    showDepartureTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDepartureTimePicker = false }) { Text("Cancel") }
            },
            title = { Text(if (isTransport) "Departure Time" else "Select Time") },
            text = { Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) { TimePicker(state = timeState) } }
        )
    }

    if (showArrivalTimePicker) {
        val baseCal = DateTimeUtils.toCalendar(arrivalAtMillis ?: spentAtMillis, tz)
        val timeState = rememberTimePickerState(
            initialHour = baseCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = baseCal.get(Calendar.MINUTE),
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showArrivalTimePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val candidate = DateTimeUtils.combineDateAndTime(spentAtMillis, timeState.hour, timeState.minute, tz)
                    if (candidate < spentAtMillis) {
                        dateError = "Arrival time cannot be before departure time"
                    } else {
                        arrivalAtMillis = candidate
                        dateError = null
                    }
                    showArrivalTimePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showArrivalTimePicker = false }) { Text("Cancel") }
            },
            title = { Text("Arrival Time") },
            text = { Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) { TimePicker(state = timeState) } }
        )
    }

    if (showDeleteConfirm && existingExpense != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete expense?") },
            text = {
                Text("Remove this ${MoneyUtils.formatInr(existingExpense.amountPaise)} entry from your ledger? You can undo right after deleting.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete(existingExpense)
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
