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
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.SwapHoriz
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
import androidx.compose.material3.Switch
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
import com.example.ui.components.LedgerCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID

private val QUICK_BUS_FARES_RUPEES = listOf("10", "15", "20", "25", "30", "40", "50")
private val BUS_PAYMENT_METHODS = listOf("Cash", "UPI", "Card", "Other")

private data class RoutePreset(
    val label: String,
    val from: String,
    val to: String,
    val suggestedSubcategoryId: String,
    val suggestedAmount: String? = null,
    val suggestedPaymentMethod: String? = null,
    val isTemplate: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusTravelScreen(
    categories: List<CategoryEntity>,
    templates: List<ExpenseTemplateEntity>,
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

    val defaultSub = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour < 14) DefaultCategories.MORNING_BUS else DefaultCategories.EVENING_BUS
    }

    val transportSubcategories = remember(categories) {
        categories.filter { it.parentCategoryId == DefaultCategories.TRANSPORT && !it.isArchived }
            .ifEmpty {
                listOf(
                    CategoryEntity(DefaultCategories.MORNING_BUS, "Morning Bus", "bus", "SUBCATEGORY", DefaultCategories.TRANSPORT, true, false),
                    CategoryEntity(DefaultCategories.EVENING_BUS, "Evening Bus", "bus", "SUBCATEGORY", DefaultCategories.TRANSPORT, true, false),
                    CategoryEntity(DefaultCategories.OTHER_TRAVEL, "Other Travel", "commute", "SUBCATEGORY", DefaultCategories.TRANSPORT, true, false)
                )
            }
    }

    val builtInPresets = remember {
        listOf(
            RoutePreset("Home → College", "Home", "College", DefaultCategories.MORNING_BUS),
            RoutePreset("College → Home", "College", "Home", DefaultCategories.EVENING_BUS)
        )
    }
    val templatePresets = remember(templates) {
        templates.filter { it.categoryId == DefaultCategories.TRANSPORT }.map { tpl ->
            RoutePreset(
                label = tpl.templateName,
                from = tpl.startingLocation.orEmpty(),
                to = tpl.destination.orEmpty(),
                suggestedSubcategoryId = tpl.subcategoryId ?: defaultSub,
                suggestedAmount = MoneyUtils.paiseToPlainInput(tpl.defaultAmountPaise),
                suggestedPaymentMethod = tpl.paymentMethod,
                isTemplate = true
            )
        }
    }

    var selectedSubcategoryId by remember { mutableStateOf(defaultSub) }
    var amountInput by remember { mutableStateOf("") }
    var startingLocation by remember { mutableStateOf("") }
    var destination by remember { mutableStateOf("") }
    var paymentMethod by remember { mutableStateOf("Cash") }
    var notes by remember { mutableStateOf("") }
    var departureMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var includeArrival by remember { mutableStateOf(false) }
    var arrivalMillis by remember { mutableLongStateOf(System.currentTimeMillis() + 30L * 60L * 1000L) }
    var createdFromTemplate by remember { mutableStateOf(false) }
    var saveAsTemplate by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val tz = TimeZone.getDefault()

    fun openDatePicker() {
        val cal = Calendar.getInstance().apply { timeInMillis = departureMillis }
        DatePickerDialog(
            context,
            { _, y, m, d ->
                val updated = Calendar.getInstance().apply {
                    timeInMillis = departureMillis
                    set(Calendar.YEAR, y)
                    set(Calendar.MONTH, m)
                    set(Calendar.DAY_OF_MONTH, d)
                }
                departureMillis = updated.timeInMillis
                if (includeArrival) {
                    val arrCal = Calendar.getInstance().apply { timeInMillis = arrivalMillis }
                    arrivalMillis = DateTimeUtils.combineDateAndTime(
                        departureMillis,
                        arrCal.get(Calendar.HOUR_OF_DAY),
                        arrCal.get(Calendar.MINUTE),
                        tz
                    )
                    if (arrivalMillis < departureMillis) {
                        arrivalMillis = departureMillis + 30L * 60L * 1000L
                    }
                }
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    fun openTimePicker(isArrival: Boolean) {
        val target = if (isArrival) arrivalMillis else departureMillis
        val cal = Calendar.getInstance().apply { timeInMillis = target }
        TimePickerDialog(
            context,
            { _, h, min ->
                val updated = Calendar.getInstance().apply {
                    timeInMillis = departureMillis
                    set(Calendar.HOUR_OF_DAY, h)
                    set(Calendar.MINUTE, min)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (isArrival) {
                    arrivalMillis = updated.timeInMillis
                } else {
                    departureMillis = updated.timeInMillis
                }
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
                title = { Text("Bus Travel", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("bus_back_button")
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
                // Travel Type Pills
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(semantic.transportBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Outlined.DirectionsBus,
                                        contentDescription = null,
                                        tint = semantic.transportFg,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    "Travel Type",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                transportSubcategories.forEach { sub ->
                                    FilterChip(
                                        selected = selectedSubcategoryId == sub.id,
                                        onClick = { selectedSubcategoryId = sub.id },
                                        label = { Text(sub.name) },
                                        modifier = Modifier.testTag("bus_type_${sub.id}")
                                    )
                                }
                            }
                        }
                    }
                }

                // Route Presets
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "Route Presets",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                (builtInPresets + templatePresets).forEachIndexed { idx, preset ->
                                    val isMatch = startingLocation == preset.from && destination == preset.to && preset.from.isNotEmpty()
                                    Surface(
                                        onClick = {
                                            startingLocation = preset.from
                                            destination = preset.to
                                            selectedSubcategoryId = preset.suggestedSubcategoryId
                                            if (preset.suggestedAmount != null) {
                                                amountInput = preset.suggestedAmount
                                            }
                                            if (!preset.suggestedPaymentMethod.isNullOrBlank()) {
                                                paymentMethod = preset.suggestedPaymentMethod
                                            }
                                            createdFromTemplate = preset.isTemplate
                                            errorMessage = null
                                            onClearError()
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isMatch) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            1.dp,
                                            if (isMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                        ),
                                        modifier = Modifier.testTag("bus_preset_$idx")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Outlined.DirectionsBus,
                                                contentDescription = null,
                                                tint = if (isMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                preset.label,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (isMatch) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Fare Input
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "Fare Amount (₹)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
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
                                label = { Text("Enter bus fare") },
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
                                    .testTag("bus_amount_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                QUICK_BUS_FARES_RUPEES.forEach { fare ->
                                    FilterChip(
                                        selected = amountInput == fare,
                                        onClick = {
                                            amountInput = fare
                                            errorMessage = null
                                            onClearError()
                                        },
                                        label = { Text("₹$fare", fontFamily = JetBrainsMonoFontFamily) },
                                        modifier = Modifier.testTag("bus_fare_$fare")
                                    )
                                }
                            }
                        }
                    }
                }

                // Route Locations + Swap
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Route Details (optional)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                IconButton(
                                    onClick = {
                                        val tmp = startingLocation
                                        startingLocation = destination
                                        destination = tmp
                                    },
                                    modifier = Modifier.testTag("bus_swap_route_button")
                                ) {
                                    Icon(
                                        Icons.Outlined.SwapHoriz,
                                        contentDescription = "Swap start and destination"
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = startingLocation,
                                onValueChange = { startingLocation = it },
                                label = { Text("Starting stop") },
                                leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bus_from_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = destination,
                                onValueChange = { destination = it },
                                label = { Text("Destination stop") },
                                leadingIcon = { Icon(Icons.Outlined.LocationOn, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bus_to_input")
                            )
                        }
                    }
                }

                // Departure & Optional Arrival
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Journey Timing",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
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
                                        .testTag("bus_date_picker")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(DateTimeUtils.formatDate(departureMillis, tz), style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                                Surface(
                                    onClick = { openTimePicker(isArrival = false) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("bus_departure_picker")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Dep ${DateTimeUtils.formatTime(departureMillis, tz)}", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Add arrival time", style = MaterialTheme.typography.bodyMedium)
                                Switch(
                                    checked = includeArrival,
                                    onCheckedChange = { checked ->
                                        includeArrival = checked
                                        if (checked && arrivalMillis < departureMillis) {
                                            arrivalMillis = departureMillis + 30L * 60L * 1000L
                                        }
                                    },
                                    modifier = Modifier.testTag("bus_arrival_toggle")
                                )
                            }
                            if (includeArrival) {
                                Surface(
                                    onClick = { openTimePicker(isArrival = true) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("bus_arrival_picker")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.AccessTime, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Arrival: ${DateTimeUtils.formatTime(arrivalMillis, tz)}", style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                // Payment & Notes
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Payment Method", style = MaterialTheme.typography.titleSmall)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BUS_PAYMENT_METHODS.forEach { method ->
                                    FilterChip(
                                        selected = paymentMethod == method,
                                        onClick = { paymentMethod = method },
                                        label = { Text(method) },
                                        modifier = Modifier.testTag("bus_pay_${method.lowercase()}")
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = notes,
                                onValueChange = { notes = it },
                                label = { Text("Notes (optional, e.g., Route 21A)") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("bus_notes_input")
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = saveAsTemplate,
                                    onCheckedChange = { saveAsTemplate = it },
                                    modifier = Modifier.testTag("bus_save_template_checkbox")
                                )
                                Icon(Icons.Outlined.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save route as reusable preset", style = MaterialTheme.typography.bodyMedium)
                            }
                            if (saveAsTemplate) {
                                OutlinedTextField(
                                    value = templateName,
                                    onValueChange = { templateName = it },
                                    label = { Text("Preset name (e.g., Bus 21A Morning)") },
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
                                .testTag("bus_save_error_banner")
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
                                errorMessage = "Enter a valid bus fare between ₹0.01 and ₹100,00,00,000."
                                return@Button
                            }
                            if (!DateTimeUtils.isValidTimestamp(departureMillis)) {
                                errorMessage = "Please select a valid journey date."
                                return@Button
                            }
                            if (includeArrival && arrivalMillis < departureMillis) {
                                errorMessage = "Arrival time cannot be before departure time."
                                return@Button
                            }
                            val now = System.currentTimeMillis()
                            val subName = categoriesById[selectedSubcategoryId]?.name ?: "Bus"
                            val expense = ExpenseEntity(
                                id = UUID.randomUUID().toString(),
                                amountPaise = paise,
                                categoryId = DefaultCategories.TRANSPORT,
                                subcategoryId = selectedSubcategoryId,
                                spentAtEpochMillis = departureMillis,
                                timeZoneId = DateTimeUtils.currentTimeZoneId(),
                                createdAtEpochMillis = now,
                                updatedAtEpochMillis = now,
                                paymentMethod = paymentMethod,
                                description = notes.trim().takeIf { it.isNotEmpty() },
                                journeyType = subName,
                                arrivalAtEpochMillis = if (includeArrival) arrivalMillis else null,
                                startingLocation = startingLocation.trim().takeIf { it.isNotEmpty() },
                                destination = destination.trim().takeIf { it.isNotEmpty() },
                                currencyCode = "INR",
                                categoryNameSnapshot = categoriesById[DefaultCategories.TRANSPORT]?.name ?: "Transport",
                                subcategoryNameSnapshot = subName,
                                createdFromTemplate = createdFromTemplate
                            )
                            val tpl = if (saveAsTemplate) {
                                val fallbackTitle = if (startingLocation.isNotBlank() && destination.isNotBlank()) {
                                    "${startingLocation.trim()} → ${destination.trim()}"
                                } else {
                                    "$subName Fare"
                                }
                                ExpenseTemplateEntity(
                                    id = UUID.randomUUID().toString(),
                                    templateName = templateName.trim().ifEmpty { fallbackTitle }.take(80),
                                    categoryId = DefaultCategories.TRANSPORT,
                                    subcategoryId = selectedSubcategoryId,
                                    defaultAmountPaise = paise,
                                    paymentMethod = paymentMethod,
                                    startingLocation = startingLocation.trim().takeIf { it.isNotEmpty() },
                                    destination = destination.trim().takeIf { it.isNotEmpty() },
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
                            .testTag("bus_save_button"),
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
                            text = if (isSaving) "Saving..." else "Save Bus Journey",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            }
        }
    }
}
