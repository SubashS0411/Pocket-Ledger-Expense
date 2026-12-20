package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.components.EmptyLedgerState
import com.example.ui.components.ExpenseListItem
import com.example.ui.components.LedgerCard
import com.example.ui.components.StackedCategoryBarCard
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    expenses: List<ExpenseEntity>,
    categories: List<CategoryEntity>,
    onEditExpense: (ExpenseEntity) -> Unit,
    onDeleteExpense: (ExpenseEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val categoriesById = remember(categories) { categories.associateBy { it.id } }
    val mainCategories = remember(categories) {
        categories.filter { it.categoryType == CategoryType.MAIN }
    }
    val availableMonths = remember(expenses) {
        expenses
            .map { DateTimeUtils.yearMonthOf(it.spentAtEpochMillis) }
            .distinct()
            .sortedWith(compareByDescending<YearMonthKey> { it.year }.thenByDescending { it.month })
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedMonth by remember { mutableStateOf<YearMonthKey?>(null) }
    var selectedDateKey by remember { mutableStateOf<DayKey?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var expensePendingDelete by remember { mutableStateOf<ExpenseEntity?>(null) }

    val nowMillis = remember { System.currentTimeMillis() }

    val filteredExpenses = remember(expenses, searchQuery, selectedCategoryId, selectedMonth, selectedDateKey, categoriesById) {
        val q = searchQuery.trim().lowercase()
        expenses.filter { exp ->
            val tz = TimeZone.getTimeZone(exp.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
            if (selectedCategoryId != null && exp.categoryId != selectedCategoryId) return@filter false
            if (selectedMonth != null && DateTimeUtils.yearMonthOf(exp.spentAtEpochMillis, tz) != selectedMonth) return@filter false
            if (selectedDateKey != null && DateTimeUtils.dayKeyOf(exp.spentAtEpochMillis, tz) != selectedDateKey) return@filter false
            if (q.isNotEmpty()) {
                val mainName = categoriesById[exp.categoryId]?.name.orEmpty().lowercase()
                val subName = exp.subcategoryId?.let { categoriesById[it]?.name.orEmpty().lowercase() }.orEmpty()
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
    }

    val filteredCategoryTotals = remember(filteredExpenses, categoriesById) {
        LedgerAnalyticsCalculator.aggregateByMainCategory(filteredExpenses, categoriesById)
    }

    val groupedByDay = remember(filteredExpenses) {
        filteredExpenses
            .groupBy { exp ->
                val tz = TimeZone.getTimeZone(exp.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
                DateTimeUtils.dayKeyOf(exp.spentAtEpochMillis, tz)
            }
            .entries
            .sortedByDescending { it.key }
    }

    val filteredTotalPaise = remember(filteredExpenses) { filteredExpenses.sumOf { it.amountPaise } }
    val hasActiveFilter = searchQuery.isNotBlank() || selectedCategoryId != null || selectedMonth != null || selectedDateKey != null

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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "History",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (filteredExpenses.isNotEmpty()) {
                            val countLabel = if (filteredExpenses.size == 1) "1 txn" else "${filteredExpenses.size} txns"
                            Text(
                                text = countLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Soft pill-filled search bar (no harsh border)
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
                                },
                                label = { Text(cat.name) },
                                modifier = Modifier.testTag("history_cat_${cat.id}")
                            )
                        }

                        if (hasActiveFilter) {
                            TextButton(
                                onClick = {
                                    searchQuery = ""
                                    selectedCategoryId = null
                                    selectedMonth = null
                                    selectedDateKey = null
                                }
                            ) {
                                Icon(Icons.Outlined.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Reset")
                            }
                        }
                    }
                }
            }

            // Stacked Proportional Category Bar (inspired by Activity reference screenshot!)
            if (filteredExpenses.isNotEmpty()) {
                item {
                    StackedCategoryBarCard(
                        totalPaise = filteredTotalPaise,
                        categoryTotals = filteredCategoryTotals,
                        label = if (selectedMonth != null) "${selectedMonth!!.shortLabel()} Spend" else "Total Spend"
                    )
                }
            }

            if (groupedByDay.isEmpty()) {
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyLedgerState(
                            icon = Icons.Outlined.SearchOff,
                            title = if (hasActiveFilter) "No matching expenses" else "No transactions yet",
                            description = if (hasActiveFilter) {
                                "Try clearing your search or filter chips to see more entries."
                            } else {
                                "Expenses you record will appear here grouped by day with daily totals."
                            }
                        )
                    }
                }
            } else {
                items(groupedByDay, key = { "${it.key.year}-${it.key.month}-${it.key.day}" }) { (dayKey, dayExpenses) ->
                    val dayTotal = dayExpenses.sumOf { it.amountPaise }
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
                                                onClick = { onEditExpense(expense) }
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
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { utcMillis ->
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = utcMillis
                        }
                        selectedDateKey = DayKey(
                            year = utcCal.get(Calendar.YEAR),
                            month = utcCal.get(Calendar.MONTH) + 1,
                            day = utcCal.get(Calendar.DAY_OF_MONTH)
                        )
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
