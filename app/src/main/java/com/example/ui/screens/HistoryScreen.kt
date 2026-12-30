package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.CategoryType
import com.example.data.local.entity.ExpenseEntity
import com.example.domain.DateTimeUtils
import com.example.domain.DayKey
import com.example.domain.LedgerAnalyticsCalculator
import com.example.domain.MoneyUtils
import com.example.domain.YearMonthKey
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.EmptyLedgerState
import com.example.ui.components.ExpenseListItem
import com.example.ui.components.HeaderThemeToggleSwitch
import com.example.ui.components.LedgerCard
import com.example.ui.components.StackedCategoryBarCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Calendar
import java.util.TimeZone

enum class HistorySortMode(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
    HIGHEST("Highest ₹"),
    LOWEST("Lowest ₹")
}

data class HistoryFilterRequest(
    val categoryId: String?,
    val month: YearMonthKey?,
    val token: Long
)

private const val PAGE_SIZE = 30

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    expenses: List<ExpenseEntity>,
    categories: List<CategoryEntity>,
    onEditExpense: (ExpenseEntity) -> Unit,
    onDeleteExpense: (ExpenseEntity) -> Unit,
    pendingFilterRequest: HistoryFilterRequest? = null,
    onFilterRequestConsumed: () -> Unit = {},
    isDarkTheme: Boolean = false,
    onToggleTheme: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val categoriesById = remember(categories) { categories.associateBy { it.id } }
    val mainCategories = remember(categories) {
        categories.filter { it.categoryType == CategoryType.MAIN }
    }
    val availableMonths = remember(expenses) {
        expenses
            .map { exp ->
                val tz = TimeZone.getTimeZone(exp.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
                DateTimeUtils.yearMonthOf(exp.spentAtEpochMillis, tz)
            }
            .distinct()
            .sortedWith(compareByDescending<YearMonthKey> { it.year }.thenByDescending { it.month })
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedSubcategoryId by remember { mutableStateOf<String?>(null) }
    var selectedMonth by remember { mutableStateOf<YearMonthKey?>(null) }
    var selectedDateKey by remember { mutableStateOf<DayKey?>(null) }
    var minAmountInput by remember { mutableStateOf("") }
    var maxAmountInput by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(HistorySortMode.NEWEST) }
    var visibleLimit by remember { mutableIntStateOf(PAGE_SIZE) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedDetailExpense by remember { mutableStateOf<ExpenseEntity?>(null) }
    var expensePendingDelete by remember { mutableStateOf<ExpenseEntity?>(null) }

    val availableSubcategories = remember(categories, selectedCategoryId) {
        val mainId = selectedCategoryId ?: return@remember emptyList()
        categories.filter {
            it.categoryType == CategoryType.SUBCATEGORY && it.parentCategoryId == mainId
        }
    }

    LaunchedEffect(pendingFilterRequest?.token) {
        val req = pendingFilterRequest ?: return@LaunchedEffect
        searchQuery = ""
        selectedCategoryId = req.categoryId
        selectedSubcategoryId = null
        selectedMonth = req.month
        selectedDateKey = null
        minAmountInput = ""
        maxAmountInput = ""
        visibleLimit = PAGE_SIZE
        onFilterRequestConsumed()
    }

    val nowMillis = remember { System.currentTimeMillis() }

    val minAmountPaise = remember(minAmountInput) {
        minAmountInput.takeIf { it.isNotBlank() }?.let { MoneyUtils.parseInrToPaise(it) }
    }
    val maxAmountPaise = remember(maxAmountInput) {
        maxAmountInput.takeIf { it.isNotBlank() }?.let { MoneyUtils.parseInrToPaise(it) }
    }

    val filteredExpenses = remember(
        expenses, searchQuery, selectedCategoryId, selectedSubcategoryId, selectedMonth,
        selectedDateKey, minAmountPaise, maxAmountPaise, sortMode, categoriesById
    ) {
        val q = searchQuery.trim().lowercase()
        val matched = expenses.filter { exp ->
            val tz = TimeZone.getTimeZone(exp.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
            if (selectedCategoryId != null && exp.categoryId != selectedCategoryId) return@filter false
            if (selectedSubcategoryId != null && exp.subcategoryId != selectedSubcategoryId) return@filter false
            if (selectedMonth != null && DateTimeUtils.yearMonthOf(exp.spentAtEpochMillis, tz) != selectedMonth) return@filter false
            if (selectedDateKey != null && DateTimeUtils.dayKeyOf(exp.spentAtEpochMillis, tz) != selectedDateKey) return@filter false
            if (minAmountPaise != null && exp.amountPaise < minAmountPaise) return@filter false
            if (maxAmountPaise != null && exp.amountPaise > maxAmountPaise) return@filter false
            if (q.isNotEmpty()) {
                val mainName = (categoriesById[exp.categoryId]?.name ?: exp.categoryNameSnapshot).orEmpty().lowercase()
                val subName = (exp.subcategoryId?.let { categoriesById[it]?.name } ?: exp.subcategoryNameSnapshot).orEmpty().lowercase()
                val desc = exp.description.orEmpty().lowercase()
                val from = exp.startingLocation.orEmpty().lowercase()
                val to = exp.destination.orEmpty().lowercase()
                val payment = exp.paymentMethod.orEmpty().lowercase()
                val amountStr = MoneyUtils.paiseToPlainInput(exp.amountPaise)
                val matches = q in mainName || q in subName || q in desc || q in from || q in to || q in payment || q in amountStr
                if (!matches) return@filter false
            }
            true
        }
        when (sortMode) {
            HistorySortMode.NEWEST -> matched.sortedByDescending { it.spentAtEpochMillis }
            HistorySortMode.OLDEST -> matched.sortedBy { it.spentAtEpochMillis }
            HistorySortMode.HIGHEST -> matched.sortedByDescending { it.amountPaise }
            HistorySortMode.LOWEST -> matched.sortedBy { it.amountPaise }
        }
    }

    val displayedExpenses = remember(filteredExpenses, visibleLimit) {
        filteredExpenses.take(visibleLimit)
    }

    val filteredCategoryTotals = remember(filteredExpenses, categoriesById) {
        LedgerAnalyticsCalculator.aggregateByMainCategory(filteredExpenses, categoriesById)
    }

    val dayTotalsByKey = remember(filteredExpenses) {
        filteredExpenses
            .groupBy { exp ->
                val tz = TimeZone.getTimeZone(exp.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
                DateTimeUtils.dayKeyOf(exp.spentAtEpochMillis, tz)
            }
            .mapValues { (_, items) -> items.sumOf { it.amountPaise } }
    }

    val groupedByDay = remember(displayedExpenses, sortMode) {
        val groups = displayedExpenses
            .groupBy { exp ->
                val tz = TimeZone.getTimeZone(exp.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
                DateTimeUtils.dayKeyOf(exp.spentAtEpochMillis, tz)
            }
            .entries
        when (sortMode) {
            HistorySortMode.OLDEST -> groups.sortedBy { it.key }
            else -> groups.sortedByDescending { it.key }
        }
    }

    val filteredTotalPaise = remember(filteredExpenses) { filteredExpenses.sumOf { it.amountPaise } }
    val hasActiveFilter = searchQuery.isNotBlank() || selectedCategoryId != null ||
        selectedSubcategoryId != null || selectedMonth != null || selectedDateKey != null ||
        minAmountPaise != null || maxAmountPaise != null || sortMode != HistorySortMode.NEWEST

    fun resetAllFilters() {
        searchQuery = ""
        selectedCategoryId = null
        selectedSubcategoryId = null
        selectedMonth = null
        selectedDateKey = null
        minAmountInput = ""
        maxAmountInput = ""
        sortMode = HistorySortMode.NEWEST
        visibleLimit = PAGE_SIZE
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "History",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (filteredExpenses.isNotEmpty()) {
                                val countLabel = if (filteredExpenses.size == 1) "1 transaction" else "${filteredExpenses.size} transactions"
                                Text(
                                    text = "$countLabel · Sorted by ${sortMode.label}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            HeaderThemeToggleSwitch(
                                isDark = isDarkTheme,
                                onToggle = onToggleTheme
                            )
                            Surface(
                                color = if (hasActiveFilter) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, if (hasActiveFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                            ) {
                                IconButton(
                                    onClick = { showFilterSheet = true },
                                    modifier = Modifier.testTag("history_open_filters")
                                ) {
                                    Icon(
                                        Icons.Outlined.Tune,
                                        contentDescription = "Filters and sorting",
                                        tint = if (hasActiveFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search food, bus, Xerox, route, notes...") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.cd_clear_search))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("history_search_input")
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = selectedDateKey != null,
                            onClick = {
                                if (selectedDateKey != null) selectedDateKey = null else showDatePicker = true
                            },
                            label = {
                                Text(
                                    selectedDateKey?.let {
                                        DateTimeUtils.formatShortDate(DateTimeUtils.startOfDayMillis(it))
                                    } ?: "Date"
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            modifier = Modifier.testTag("history_date_filter")
                        )

                        availableMonths.forEach { ym ->
                            FilterChip(
                                selected = selectedMonth == ym,
                                onClick = {
                                    selectedMonth = if (selectedMonth == ym) null else ym
                                    if (selectedMonth != null) selectedDateKey = null
                                },
                                label = { Text(ym.shortLabel()) }
                            )
                        }

                        mainCategories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategoryId == cat.id,
                                onClick = {
                                    selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id
                                    selectedSubcategoryId = null
                                },
                                label = { Text(cat.name) },
                                modifier = Modifier.testTag("history_cat_${cat.id}")
                            )
                        }

                        if (hasActiveFilter) {
                            TextButton(onClick = ::resetAllFilters) {
                                Icon(Icons.Outlined.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }
                    }

                    if (availableSubcategories.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            availableSubcategories.forEach { sub ->
                                FilterChip(
                                    selected = selectedSubcategoryId == sub.id,
                                    onClick = {
                                        selectedSubcategoryId = if (selectedSubcategoryId == sub.id) null else sub.id
                                    },
                                    label = { Text(sub.name) },
                                    modifier = Modifier.testTag("history_sub_${sub.id}")
                                )
                            }
                        }
                    }
                }
            }

            if (filteredExpenses.isNotEmpty()) {
                item {
                    StackedCategoryBarCard(
                        totalPaise = filteredTotalPaise,
                        categoryTotals = filteredCategoryTotals,
                        label = if (selectedMonth != null) "${selectedMonth!!.shortLabel()} Spend" else "Filtered Spend"
                    )
                }
            }

            if (displayedExpenses.isEmpty()) {
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyLedgerState(
                            icon = Icons.Outlined.SearchOff,
                            title = if (hasActiveFilter) "No matching expenses" else "No transactions yet",
                            description = if (hasActiveFilter) {
                                "Try clearing your search, amount bounds, or filter chips."
                            } else {
                                "Expenses you record will appear here grouped by day with daily totals."
                            }
                        )
                    }
                }
            } else if (sortMode == HistorySortMode.HIGHEST || sortMode == HistorySortMode.LOWEST) {
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            displayedExpenses.forEachIndexed { index, expense ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        ExpenseListItem(
                                            expense = expense,
                                            categoriesById = categoriesById,
                                            onClick = { selectedDetailExpense = expense },
                                            showDate = true
                                        )
                                    }
                                    IconButton(
                                        onClick = { expensePendingDelete = expense },
                                        modifier = Modifier.testTag("history_delete_${expense.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.cd_delete_expense),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (index < displayedExpenses.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                items(groupedByDay, key = { "${it.key.year}-${it.key.month}-${it.key.day}" }) { (dayKey, dayExpenses) ->
                    val dayTotal = dayTotalsByKey[dayKey] ?: dayExpenses.sumOf { it.amountPaise }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = DateTimeUtils.formatDayHeader(dayKey, nowMillis),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = MoneyUtils.formatInr(dayTotal),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }

                        LedgerCard(modifier = Modifier.fillMaxWidth()) {
                            Column {
                                dayExpenses.forEachIndexed { index, expense ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            ExpenseListItem(
                                                expense = expense,
                                                categoriesById = categoriesById,
                                                onClick = { selectedDetailExpense = expense }
                                            )
                                        }
                                        IconButton(
                                            onClick = { expensePendingDelete = expense },
                                            modifier = Modifier.testTag("history_delete_${expense.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = stringResource(R.string.cd_delete_expense),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    if (index < dayExpenses.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (filteredExpenses.size > displayedExpenses.size) {
                item {
                    OutlinedButton(
                        onClick = { visibleLimit += PAGE_SIZE },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("history_show_more"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        val remaining = filteredExpenses.size - displayedExpenses.size
                        Text("Show more ($remaining remaining)")
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Filters & Sorting", style = MaterialTheme.typography.titleLarge)

                Text("Sort Order", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HistorySortMode.entries.forEach { mode ->
                        FilterChip(
                            selected = sortMode == mode,
                            onClick = { sortMode = mode },
                            label = { Text(mode.label) },
                            modifier = Modifier.testTag("history_sort_${mode.name.lowercase()}")
                        )
                    }
                }

                Text("Amount Range (₹)", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = minAmountInput,
                        onValueChange = { if (it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) minAmountInput = it },
                        label = { Text("Min ₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("history_min_amount")
                    )
                    OutlinedTextField(
                        value = maxAmountInput,
                        onValueChange = { if (it.matches(Regex("^\\d*\\.?\\d{0,2}$"))) maxAmountInput = it },
                        label = { Text("Max ₹") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("history_max_amount")
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            resetAllFilters()
                            showFilterSheet = false
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Reset All")
                    }
                    Button(
                        onClick = { showFilterSheet = false },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Apply")
                    }
                }
            }
        }
    }

    selectedDetailExpense?.let { exp ->
        val mainCat = categoriesById[exp.categoryId]
        val subCat = exp.subcategoryId?.let { categoriesById[it] }
        val tz = TimeZone.getTimeZone(exp.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
        val title = subCat?.name ?: exp.subcategoryNameSnapshot ?: mainCat?.name ?: exp.categoryNameSnapshot ?: "Expense"

        ModalBottomSheet(onDismissRequest = { selectedDetailExpense = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryIconBadge(
                        mainCategoryId = exp.categoryId,
                        iconKey = subCat?.icon ?: mainCat?.icon,
                        sizeDp = 46
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            mainCat?.name ?: exp.categoryNameSnapshot ?: "Category",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        MoneyUtils.formatInr(exp.amountPaise),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                DetailRow("Date", DateTimeUtils.formatDate(exp.spentAtEpochMillis, tz))
                DetailRow("Time", DateTimeUtils.formatTime(exp.spentAtEpochMillis, tz))
                exp.paymentMethod?.let { DetailRow("Payment Method", it) }
                exp.journeyType?.let { DetailRow("Travel Type", it) }
                val fromLoc = exp.startingLocation?.trim().orEmpty()
                val toLoc = exp.destination?.trim().orEmpty()
                when {
                    fromLoc.isNotEmpty() && toLoc.isNotEmpty() -> DetailRow("Route", "$fromLoc → $toLoc")
                    fromLoc.isNotEmpty() -> DetailRow("Route", "From $fromLoc")
                    toLoc.isNotEmpty() -> DetailRow("Route", "To $toLoc")
                }
                exp.arrivalAtEpochMillis?.let {
                    DetailRow("Arrival Time", DateTimeUtils.formatTime(it, tz))
                }
                exp.description?.let { DetailRow("Notes", it) }
                if (exp.createdFromTemplate) {
                    DetailRow("Source", "Saved Template")
                }

                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            selectedDetailExpense = null
                            expensePendingDelete = exp
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = {
                            selectedDetailExpense = null
                            onEditExpense(exp)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { utcMillis ->
                        selectedDateKey = DateTimeUtils.fromDatePickerUtcMillisToDayKey(utcMillis)
                        selectedMonth = null
                    }
                    showDatePicker = false
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    expensePendingDelete?.let { exp ->
        AlertDialog(
            onDismissRequest = { expensePendingDelete = null },
            title = { Text("Delete expense?") },
            text = { Text("Delete this ${MoneyUtils.formatInr(exp.amountPaise)} record? You can undo right after.") },
            confirmButton = {
                TextButton(onClick = {
                    expensePendingDelete = null
                    onDeleteExpense(exp)
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { expensePendingDelete = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}
