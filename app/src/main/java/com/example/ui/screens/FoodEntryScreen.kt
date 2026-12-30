package com.example.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.domain.DateTimeUtils
import com.example.domain.MoneyUtils
import com.example.ui.components.CategoryIcons
import com.example.ui.components.LedgerCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID

private val QUICK_FOOD_AMOUNTS = listOf("20", "40", "60", "80", "120", "150")
private val FOOD_PAYMENT_METHODS = listOf("UPI", "Cash", "Card", "Other")

private data class MealOption(
    val id: String,
    val label: String,
    val iconKey: String,
    val hint: String
)

private val MEAL_OPTIONS = listOf(
    MealOption(DefaultCategories.BREAKFAST, "Breakfast", "breakfast", "Tiffin, tea, idli"),
    MealOption(DefaultCategories.LUNCH, "Lunch", "lunch", "Mess, thali, rice"),
    MealOption(DefaultCategories.SNACKS, "Snacks", "snacks", "Juice, samosa, coffee"),
    MealOption(DefaultCategories.DINNER, "Dinner", "dinner", "Chapati, hostel meal")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodEntryScreen(
    categories: List<CategoryEntity>,
    initialSubcategoryId: String? = null,
    externalError: String? = null,
    isSaving: Boolean = false,
    onClearError: () -> Unit = {},
    onSave: (expense: ExpenseEntity, saveAsTemplate: ExpenseTemplateEntity?) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onNavigateBack)
    val context = LocalContext.current
    val semantic = LocalLedgerColors.current
    val categoriesById = remember(categories) { categories.associateBy { it.id } }

    val defaultMeal = remember(initialSubcategoryId) {
        if (initialSubcategoryId in DefaultCategories.foodQuickSubcategoryIds) {
            initialSubcategoryId!!
        } else {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            when {
                hour < 11 -> DefaultCategories.BREAKFAST
                hour < 15 -> DefaultCategories.LUNCH
                hour < 19 -> DefaultCategories.SNACKS
                else -> DefaultCategories.DINNER
            }
        }
    }

    var selectedMealId by remember { mutableStateOf(defaultMeal) }
    var amountInput by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("UPI") }
    var notes by remember { mutableStateOf("") }
    var spentAtMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var saveAsTemplate by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val tz = TimeZone.getDefault()

    fun openDatePicker() {
        val cal = Calendar.getInstance().apply { timeInMillis = spentAtMillis }
        DatePickerDialog(
            context,
            { _, y, m, d ->
                spentAtMillis = Calendar.getInstance().apply {
                    timeInMillis = spentAtMillis
                    set(Calendar.YEAR, y)
                    set(Calendar.MONTH, m)
                    set(Calendar.DAY_OF_MONTH, d)
                }.timeInMillis
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    fun openTimePicker() {
        val cal = Calendar.getInstance().apply { timeInMillis = spentAtMillis }
        TimePickerDialog(
            context,
            { _, h, min ->
                spentAtMillis = Calendar.getInstance().apply {
                    timeInMillis = spentAtMillis
                    set(Calendar.HOUR_OF_DAY, h)
                    set(Calendar.MINUTE, min)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            },
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            false
        ).show()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Quick Food Entry", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("food_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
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
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 2x2 Meal Tiles
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Choose Meal", style = MaterialTheme.typography.titleSmall)
                            MEAL_OPTIONS.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    pair.forEach { meal ->
                                        val selected = selectedMealId == meal.id
                                        Surface(
                                            onClick = { selectedMealId = meal.id },
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(
                                                width = if (selected) 1.5.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("food_meal_${meal.id}")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(CircleShape)
                                                        .background(if (selected) MaterialTheme.colorScheme.primary else semantic.foodBg),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = CategoryIcons.resolve(meal.iconKey),
                                                        contentDescription = null,
                                                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else semantic.foodFg,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                                Spacer(Modifier.width(10.dp))
                                                Column {
                                                    Text(
                                                        meal.label,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        meal.hint,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Amount & Quick Rupees
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Meal Amount (₹)", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = amountInput,
                                onValueChange = { next ->
                                    if (next.length <= 12 && next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                        amountInput = next
                                        errorMessage = null
                                        onClearError()
                                    }
                                },
                                label = { Text("Enter amount") },
                                prefix = {
                                    Text(
                                        "₹ ",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("food_amount_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QUICK_FOOD_AMOUNTS.forEach { amt ->
                                    FilterChip(
                                        selected = amountInput == amt,
                                        onClick = {
                                            amountInput = amt
                                            errorMessage = null
                                            onClearError()
                                        },
                                        label = { Text("₹$amt", fontFamily = JetBrainsMonoFontFamily) },
                                        modifier = Modifier.testTag("food_amt_$amt")
                                    )
                                }
                            }
                        }
                    }
                }

                // Date, Time, Payment & Note
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("When & How", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    onClick = ::openDatePicker,
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("food_date_picker")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(DateTimeUtils.formatDate(spentAtMillis, tz), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                                Surface(
                                    onClick = ::openTimePicker,
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("food_time_picker")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(DateTimeUtils.formatTime(spentAtMillis, tz), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FOOD_PAYMENT_METHODS.forEach { method ->
                                    FilterChip(
                                        selected = paymentMethod == method,
                                        onClick = { paymentMethod = method },
                                        label = { Text(method) },
                                        modifier = Modifier.testTag("food_pay_${method.lowercase()}")
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Note (optional, e.g., Canteen masala dosa)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("food_notes_input")
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = saveAsTemplate,
                                    onCheckedChange = { saveAsTemplate = it },
                                    modifier = Modifier.testTag("food_save_template_checkbox")
                                )
                                Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save meal as quick template", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (saveAsTemplate) {
                                OutlinedTextField(
                                    value = templateName,
                                    onValueChange = { templateName = it },
                                    label = { Text("Template name (e.g., Mess Lunch)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                val shownError = externalError ?: errorMessage
                if (shownError != null) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("food_save_error_banner")
                        ) {
                            Text(
                                text = shownError,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }

                item {
                    Button(
                        enabled = !isSaving,
                        onClick = {
                            val paise = MoneyUtils.parseValidAmountInrToPaise(amountInput)
                            if (paise == null) {
                                errorMessage = "Enter a valid meal amount between ₹0.01 and ₹100,00,00,000."
                                return@Button
                            }
                            if (!DateTimeUtils.isValidTimestamp(spentAtMillis)) {
                                errorMessage = "Please select a valid meal date."
                                return@Button
                            }
                            val now = System.currentTimeMillis()
                            val mealName = MEAL_OPTIONS.firstOrNull { it.id == selectedMealId }?.label
                                ?: categoriesById[selectedMealId]?.name
                                ?: "Food"
                            val expense = ExpenseEntity(
                                id = UUID.randomUUID().toString(),
                                amountPaise = paise,
                                categoryId = DefaultCategories.FOOD,
                                subcategoryId = selectedMealId,
                                spentAtEpochMillis = spentAtMillis,
                                timeZoneId = DateTimeUtils.currentTimeZoneId(),
                                createdAtEpochMillis = now,
                                updatedAtEpochMillis = now,
                                paymentMethod = paymentMethod,
                                description = notes.trim().takeIf { it.isNotEmpty() },
                                currencyCode = "INR",
                                categoryNameSnapshot = categoriesById[DefaultCategories.FOOD]?.name ?: "Food",
                                subcategoryNameSnapshot = mealName,
                                createdFromTemplate = false
                            )
                            val tpl = if (saveAsTemplate) {
                                ExpenseTemplateEntity(
                                    id = UUID.randomUUID().toString(),
                                    templateName = templateName.trim().ifEmpty { mealName }.take(80),
                                    categoryId = DefaultCategories.FOOD,
                                    subcategoryId = selectedMealId,
                                    defaultAmountPaise = paise,
                                    paymentMethod = paymentMethod,
                                    createdAt = now,
                                    updatedAt = now
                                )
                            } else {
                                null
                            }
                            onSave(expense, tpl)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("food_save_button"),
                        shape = RoundedCornerShape(14.dp)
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
                            text = if (isSaving) "Saving..." else "Save Meal Expense",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }
    }
}
