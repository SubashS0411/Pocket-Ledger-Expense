package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.seed.DefaultCategories
import com.example.domain.BudgetAlertLevel
import com.example.domain.BudgetAlertNotificationPayload
import com.example.domain.BudgetDashboardCalculator
import com.example.domain.BudgetDashboardSummary
import com.example.domain.EnrichedBudgetStatus
import com.example.domain.MoneyUtils
import com.example.domain.UnbudgetedCategorySpend
import com.example.domain.YearMonthKey
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.HeaderThemeToggleSwitch
import com.example.ui.components.LedgerCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import kotlin.math.roundToInt

private const val OVERALL_EDITOR_KEY = "__overall__"

@Composable
fun BudgetScreen(
    summary: BudgetDashboardSummary,
    categories: List<CategoryEntity>,
    notificationsEnabled: Boolean,
    hasNotificationPermission: Boolean,
    onSelectMonth: (YearMonthKey) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onSaveBudget: (
        year: Int,
        month: Int,
        categoryId: String?,
        amountPaise: Long,
        onStatus: (String, Boolean) -> Unit
    ) -> Unit,
    onDeleteBudget: (id: String, onStatus: (String, Boolean) -> Unit) -> Unit,
    onCopyPreviousMonth: (overwriteExisting: Boolean, onStatus: (String, Boolean) -> Unit) -> Unit,
    isDarkTheme: Boolean = false,
    onToggleTheme: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    var editingKey by remember(summary.selectedMonth) { mutableStateOf<String?>(null) }
    var editorInput by remember(summary.selectedMonth) { mutableStateOf("") }
    var editorError by remember(summary.selectedMonth) { mutableStateOf<String?>(null) }
    var isSavingInline by remember { mutableStateOf(false) }
    var showCopyDialog by remember { mutableStateOf(false) }
    var isCopying by remember { mutableStateOf(false) }
    var pendingDeleteBudgetId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteLabel by remember { mutableStateOf("") }

    val mainCategories = remember(categories) {
        BudgetDashboardCalculator.activeMainCategories(categories).sortedBy {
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

    val budgetedCategoryIds = remember(summary.categoryStatuses) {
        summary.categoryStatuses.mapNotNull { it.status.budget.categoryId }.toSet()
    }
    val unbudgetedCategoryIds = remember(summary.unbudgetedCategories) {
        summary.unbudgetedCategories.map { it.categoryId }.toSet()
    }
    val idleCategories = remember(mainCategories, budgetedCategoryIds, unbudgetedCategoryIds) {
        mainCategories.filter { it.id !in budgetedCategoryIds && it.id !in unbudgetedCategoryIds }
    }

    val hasAnyBudgetThisMonth = summary.overallStatus != null || summary.categoryStatuses.isNotEmpty()
    val prevMonthLabel = summary.selectedMonth.previousMonth().shortLabel()

    fun openInlineEditor(key: String, existingPaise: Long?) {
        editingKey = key
        editorInput = existingPaise?.let { MoneyUtils.paiseToPlainInput(it) }.orEmpty()
        editorError = null
    }

    fun closeInlineEditor() {
        editingKey = null
        editorInput = ""
        editorError = null
    }

    fun submitInlineBudget(categoryId: String?) {
        val paise = MoneyUtils.parseValidAmountInrToPaise(editorInput)
        if (paise == null) {
            editorError = "Enter a valid INR limit between ₹0.01 and ₹100,00,00,000."
            return
        }
        isSavingInline = true
        editorError = null
        onSaveBudget(summary.selectedMonth.year, summary.selectedMonth.month, categoryId, paise) { msg, isErr ->
            isSavingInline = false
            if (isErr && !msg.contains("saved", ignoreCase = true)) {
                editorError = msg
            } else {
                closeInlineEditor()
            }
        }
    }

    val alertStatusLabel = when {
        !notificationsEnabled -> "Muted"
        !hasNotificationPermission -> "Tap to Allow"
        else -> "Alerts On"
    }
    val alertStatusColor = when {
        !notificationsEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
        !hasNotificationPermission -> semantic.budgetWarning
        else -> semantic.success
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header + Month Switcher
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Budget",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "${summary.selectedMonth.displayLabel()} · INR limits",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HeaderThemeToggleSwitch(
                            isDark = isDarkTheme,
                            onToggle = onToggleTheme
                        )
                    }

                    // Month switcher neatly paired above action chips
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(
                                onClick = { onSelectMonth(summary.selectedMonth.previousMonth()) },
                                modifier = Modifier.testTag("budget_prev_month")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.cd_prev_month)
                                )
                            }
                            Text(
                                text = summary.selectedMonth.displayLabel(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = { onSelectMonth(summary.selectedMonth.nextMonth()) },
                                modifier = Modifier.testTag("budget_next_month")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.cd_next_month)
                                )
                            }
                        }
                    }

                    // Action Chips: Alerts status + Copy Last Month
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = {
                                if (!notificationsEnabled) {
                                    onToggleNotifications(true)
                                } else if (!hasNotificationPermission) {
                                    onToggleNotifications(true)
                                } else {
                                    onToggleNotifications(false)
                                }
                            },
                            shape = RoundedCornerShape(20.dp),
                            color = alertStatusColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, alertStatusColor.copy(alpha = 0.35f)),
                            modifier = Modifier.testTag("budget_alert_status_chip")
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (notificationsEnabled && hasNotificationPermission) {
                                        Icons.Outlined.NotificationsActive
                                    } else {
                                        Icons.Outlined.NotificationsOff
                                    },
                                    contentDescription = stringResource(R.string.cd_budget_alerts_toggle),
                                    tint = alertStatusColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = alertStatusLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = alertStatusColor
                                )
                            }
                        }

                        if (summary.previousMonthBudgetCount > 0) {
                            Surface(
                                onClick = {
                                    if (isCopying) return@Surface
                                    if (hasAnyBudgetThisMonth) {
                                        showCopyDialog = true
                                    } else {
                                        isCopying = true
                                        onCopyPreviousMonth(false) { _, _ -> isCopying = false }
                                    }
                                },
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                                modifier = Modifier.testTag("budget_copy_prev_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isCopying) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        text = "Copy $prevMonthLabel (${summary.previousMonthBudgetCount})",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // In-app Alert Banners (80% warning & 100% exceeded)
            if (summary.activeAlerts.isNotEmpty()) {
                items(summary.activeAlerts, key = { it.dedupKey }) { alert ->
                    BudgetAlertBanner(alert = alert)
                }
            }

            // Hero Overall Monthly Budget Card
            item {
                OverallBudgetHeroCard(
                    summary = summary,
                    isEditing = editingKey == OVERALL_EDITOR_KEY,
                    editorInput = editorInput,
                    editorError = editorError,
                    isSaving = isSavingInline,
                    onEditClick = {
                        if (editingKey == OVERALL_EDITOR_KEY) {
                            closeInlineEditor()
                        } else {
                            openInlineEditor(OVERALL_EDITOR_KEY, summary.overallStatus?.status?.budget?.budgetAmountPaise)
                        }
                    },
                    onInputChange = { next ->
                        if (next.length <= 12 && next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                            editorInput = next
                            editorError = null
                        }
                    },
                    onSave = { submitInlineBudget(null) },
                    onCancel = ::closeInlineEditor,
                    onRemove = summary.overallStatus?.let { overall ->
                        {
                            pendingDeleteBudgetId = overall.status.budget.id
                            pendingDeleteLabel = "Overall Monthly Budget"
                        }
                    }
                )
            }

            // Category Progress Bars
            if (summary.categoryStatuses.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Category Budgets",
                        trailing = {
                            Text(
                                text = "Total: ${MoneyUtils.formatInr(summary.totalCategoryBudgetedPaise, includeDecimals = false)}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    )
                }
                items(summary.categoryStatuses, key = { it.status.budget.id }) { enriched ->
                    val catId = enriched.status.budget.categoryId ?: DefaultCategories.OTHER
                    val editKey = "cat_$catId"
                    CategoryBudgetInlineCard(
                        enriched = enriched,
                        isEditing = editingKey == editKey,
                        editorInput = editorInput,
                        editorError = editorError,
                        isSaving = isSavingInline,
                        onEditClick = {
                            if (editingKey == editKey) {
                                closeInlineEditor()
                            } else {
                                openInlineEditor(editKey, enriched.status.budget.budgetAmountPaise)
                            }
                        },
                        onInputChange = { next ->
                            if (next.length <= 12 && next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                editorInput = next
                                editorError = null
                            }
                        },
                        onSave = { submitInlineBudget(catId) },
                        onCancel = ::closeInlineEditor,
                        onRemove = {
                            pendingDeleteBudgetId = enriched.status.budget.id
                            pendingDeleteLabel = enriched.status.categoryName
                        }
                    )
                }
            }

            // Unbudgeted Spend Card
            if (summary.unbudgetedCategories.isNotEmpty()) {
                item {
                    SectionHeader(title = "Unbudgeted Spend")
                }
                item {
                    UnbudgetedSpendCard(
                        items = summary.unbudgetedCategories,
                        editingKey = editingKey,
                        editorInput = editorInput,
                        editorError = editorError,
                        isSaving = isSavingInline,
                        onSetLimitClick = { cat ->
                            val key = "cat_${cat.categoryId}"
                            if (editingKey == key) closeInlineEditor() else openInlineEditor(key, null)
                        },
                        onInputChange = { next ->
                            if (next.length <= 12 && next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                editorInput = next
                                editorError = null
                            }
                        },
                        onSave = { catId -> submitInlineBudget(catId) },
                        onCancel = ::closeInlineEditor
                    )
                }
            }

            // Remaining Active Main Categories without spend or limit
            if (idleCategories.isNotEmpty()) {
                item {
                    SectionHeader(title = "Add Category Limits")
                }
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            idleCategories.forEachIndexed { idx, cat ->
                                val key = "cat_${cat.id}"
                                val isEditing = editingKey == key
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        CategoryIconBadge(
                                            mainCategoryId = cat.id,
                                            iconKey = cat.icon,
                                            sizeDp = 38
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = cat.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "No limit set for ${summary.selectedMonth.shortLabel()}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                if (isEditing) closeInlineEditor() else openInlineEditor(key, null)
                                            },
                                            modifier = Modifier.testTag("budget_set_limit_${cat.id}")
                                        ) {
                                            Text(if (isEditing) "Close" else "Set Limit")
                                        }
                                    }
                                    AnimatedVisibility(visible = isEditing) {
                                        InlineLimitEditorRow(
                                            value = editorInput,
                                            error = editorError,
                                            isSaving = isSavingInline,
                                            onValueChange = { next ->
                                                if (next.length <= 12 && next.matches(Regex("^\\d*\\.?\\d{0,2}$"))) {
                                                    editorInput = next
                                                    editorError = null
                                                }
                                            },
                                            onSave = { submitInlineBudget(cat.id) },
                                            onCancel = ::closeInlineEditor,
                                            onRemove = null,
                                            testTagPrefix = "budget_editor_${cat.id}"
                                        )
                                    }
                                }
                                if (idx < idleCategories.lastIndex) {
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

    if (showCopyDialog) {
        AlertDialog(
            onDismissRequest = { showCopyDialog = false },
            title = { Text("Copy $prevMonthLabel limits?") },
            text = {
                Text(
                    "${summary.selectedMonth.shortLabel()} already has limits configured. Choose whether to only fill missing categories or overwrite existing amounts."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showCopyDialog = false
                        isCopying = true
                        onCopyPreviousMonth(true) { _, _ -> isCopying = false }
                    },
                    modifier = Modifier.testTag("budget_copy_overwrite_button")
                ) {
                    Text("Overwrite All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showCopyDialog = false }) { Text("Cancel") }
                    TextButton(
                        onClick = {
                            showCopyDialog = false
                            isCopying = true
                            onCopyPreviousMonth(false) { _, _ -> isCopying = false }
                        },
                        modifier = Modifier.testTag("budget_copy_fill_missing_button")
                    ) {
                        Text("Fill Missing")
                    }
                }
            }
        )
    }

    pendingDeleteBudgetId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteBudgetId = null },
            title = { Text("Remove budget limit?") },
            text = {
                Text("Remove the ${summary.selectedMonth.shortLabel()} limit for $pendingDeleteLabel? Your recorded expenses will not be affected.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteBudgetId = null
                        onDeleteBudget(id) { _, _ -> }
                        closeInlineEditor()
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteBudgetId = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BudgetAlertBanner(alert: BudgetAlertNotificationPayload) {
    val semantic = LocalLedgerColors.current
    val accent = if (alert.level == BudgetAlertLevel.EXCEEDED_100) {
        semantic.budgetOver
    } else {
        semantic.budgetWarning
    }
    Surface(
        color = accent.copy(alpha = 0.12f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("budget_alert_banner_${alert.scopeKey}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = if (alert.level == BudgetAlertLevel.EXCEEDED_100) {
                    Icons.Outlined.WarningAmber
                } else {
                    Icons.Outlined.NotificationsActive
                },
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alert.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accent
                )
                Text(
                    text = alert.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "${alert.utilizationPercent.roundToInt()}%",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = accent
            )
        }
    }
}

@Composable
private fun OverallBudgetHeroCard(
    summary: BudgetDashboardSummary,
    isEditing: Boolean,
    editorInput: String,
    editorError: String?,
    isSaving: Boolean,
    onEditClick: () -> Unit,
    onInputChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRemove: (() -> Unit)?
) {
    val semantic = LocalLedgerColors.current
    val overall = summary.overallStatus
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val ringColor = overall?.let { semantic.budgetColor(it.status.utilizationPercent) }
        ?: MaterialTheme.colorScheme.primary
    val sweepFraction by animateFloatAsState(
        targetValue = ((overall?.status?.utilizationPercent ?: 0f) / 100f).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "budget_hero_ring"
    )

    LedgerCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("budget_overall_card")
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(96.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(90.dp)) {
                        val stroke = 10.dp.toPx()
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * sweepFraction,
                            useCenter = false,
                            style = Stroke(width = stroke, cap = StrokeCap.Round)
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (overall != null) {
                            Text(
                                text = "${overall.status.utilizationPercent.roundToInt()}%",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "USED",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.width(16.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "OVERALL MONTHLY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = onEditClick,
                            modifier = Modifier.testTag("budget_edit_overall_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Edit,
                                contentDescription = "Edit overall monthly budget",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = MoneyUtils.formatInr(summary.totalSpentPaise, includeDecimals = false),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("budget_overall_spent")
                    )
                    if (overall != null) {
                        val remaining = overall.status.remainingPaise
                        Text(
                            text = "of ${MoneyUtils.formatInr(overall.status.budget.budgetAmountPaise, includeDecimals = false)} limit",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (remaining >= 0L) {
                                "Budget Remaining: ${MoneyUtils.formatInr(remaining, includeDecimals = false)}"
                            } else {
                                "Over by ${MoneyUtils.formatInr(-remaining, includeDecimals = false)}"
                            },
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (remaining < 0L) semantic.budgetOver else semantic.success
                        )
                    } else {
                        Text(
                            text = "No overall limit set yet for ${summary.selectedMonth.shortLabel()}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = onEditClick,
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("budget_set_overall_cta")
                        ) {
                            Text("Set Overall Monthly Limit")
                        }
                    }
                }
            }

            if (overall != null && overall.isCurrentMonth) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Text(
                                text = "Safe Daily Spend",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (overall.safeDailyAllowancePaise > 0L) {
                                    "${MoneyUtils.formatInr(overall.safeDailyAllowancePaise, includeDecimals = false)}/day"
                                } else {
                                    "₹0/day"
                                },
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (overall.safeDailyAllowancePaise > 0L) semantic.success else semantic.budgetOver
                            )
                            Text(
                                text = "${overall.daysRemaining} day${if (overall.daysRemaining == 1) "" else "s"} left",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Surface(
                        color = if (overall.projectedOverspendPaise > 0L) {
                            semantic.budgetOver.copy(alpha = 0.1f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.TrendingUp,
                                    contentDescription = null,
                                    tint = if (overall.projectedOverspendPaise > 0L) semantic.budgetOver else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Projected Month-End",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = MoneyUtils.formatInr(overall.projectedEndOfMonthPaise, includeDecimals = false),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (overall.projectedOverspendPaise > 0L) semantic.budgetOver else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (overall.projectedOverspendPaise > 0L) {
                                    "Projected +${MoneyUtils.formatInr(overall.projectedOverspendPaise, includeDecimals = false)} over"
                                } else {
                                    "Pacing within limit"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (overall.projectedOverspendPaise > 0L) semantic.budgetOver else semantic.success
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = isEditing) {
                InlineLimitEditorRow(
                    value = editorInput,
                    error = editorError,
                    isSaving = isSaving,
                    onValueChange = onInputChange,
                    onSave = onSave,
                    onCancel = onCancel,
                    onRemove = onRemove,
                    testTagPrefix = "budget_editor_overall"
                )
            }
        }
    }
}

@Composable
private fun CategoryBudgetInlineCard(
    enriched: EnrichedBudgetStatus,
    isEditing: Boolean,
    editorInput: String,
    editorError: String?,
    isSaving: Boolean,
    onEditClick: () -> Unit,
    onInputChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRemove: () -> Unit
) {
    val semantic = LocalLedgerColors.current
    val status = enriched.status
    val catId = status.budget.categoryId ?: DefaultCategories.OTHER
    val progressColor = semantic.budgetColor(status.utilizationPercent)
    val animatedFraction by animateFloatAsState(
        targetValue = (status.utilizationPercent / 100f).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "cat_budget_bar_$catId"
    )
    val badgeLabel = when (enriched.alertLevel) {
        BudgetAlertLevel.EXCEEDED_100 -> "Exceeded"
        BudgetAlertLevel.WARNING_80 -> "Near Limit"
        BudgetAlertLevel.SAFE -> "On Track"
    }

    LedgerCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("budget_cat_card_$catId")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CategoryIconBadge(
                    mainCategoryId = catId,
                    iconKey = enriched.iconKey,
                    sizeDp = 40
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = status.categoryName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            color = progressColor.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = progressColor,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = if (status.remainingPaise >= 0L) {
                            "${MoneyUtils.formatInr(status.remainingPaise, includeDecimals = false)} remaining"
                        } else {
                            "${MoneyUtils.formatInr(-status.remainingPaise, includeDecimals = false)} over budget"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (status.remainingPaise < 0L) semantic.budgetOver else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = MoneyUtils.formatInr(status.spentPaise, includeDecimals = false),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "of ${MoneyUtils.formatInr(status.budget.budgetAmountPaise, includeDecimals = false)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.testTag("budget_edit_cat_$catId")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit ${status.categoryName} limit",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(progressColor)
                )
            }

            if (enriched.isCurrentMonth && enriched.projectedOverspendPaise > 0L) {
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.TrendingUp,
                        contentDescription = null,
                        tint = semantic.budgetOver,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "At current pace: ${MoneyUtils.formatInr(enriched.projectedEndOfMonthPaise, includeDecimals = false)} (+${MoneyUtils.formatInr(enriched.projectedOverspendPaise, includeDecimals = false)} over)",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.budgetOver
                    )
                }
            }

            AnimatedVisibility(visible = isEditing) {
                InlineLimitEditorRow(
                    value = editorInput,
                    error = editorError,
                    isSaving = isSaving,
                    onValueChange = onInputChange,
                    onSave = onSave,
                    onCancel = onCancel,
                    onRemove = onRemove,
                    testTagPrefix = "budget_editor_$catId"
                )
            }
        }
    }
}

@Composable
private fun UnbudgetedSpendCard(
    items: List<UnbudgetedCategorySpend>,
    editingKey: String?,
    editorInput: String,
    editorError: String?,
    isSaving: Boolean,
    onSetLimitClick: (UnbudgetedCategorySpend) -> Unit,
    onInputChange: (String) -> Unit,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    LedgerCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("budget_unbudgeted_card"),
        borderColor = LocalLedgerColors.current.budgetWarning.copy(alpha = 0.45f)
    ) {
        Column {
            items.forEachIndexed { idx, cat ->
                val isEditing = editingKey == "cat_${cat.categoryId}"
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryIconBadge(
                            mainCategoryId = cat.categoryId,
                            iconKey = cat.icon,
                            sizeDp = 38
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = cat.categoryName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${MoneyUtils.formatInr(cat.spentPaise, includeDecimals = false)} spent · ${cat.transactionCount} txn${if (cat.transactionCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = { onSetLimitClick(cat) },
                            modifier = Modifier.testTag("budget_unbudgeted_set_${cat.categoryId}")
                        ) {
                            Text(if (isEditing) "Close" else "Set Limit")
                        }
                    }
                    AnimatedVisibility(visible = isEditing) {
                        InlineLimitEditorRow(
                            value = editorInput,
                            error = editorError,
                            isSaving = isSaving,
                            onValueChange = onInputChange,
                            onSave = { onSave(cat.categoryId) },
                            onCancel = onCancel,
                            onRemove = null,
                            testTagPrefix = "budget_unbudgeted_editor_${cat.categoryId}"
                        )
                    }
                }
                if (idx < items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }
    }
}

@Composable
private fun InlineLimitEditorRow(
    value: String,
    error: String?,
    isSaving: Boolean,
    onValueChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onRemove: (() -> Unit)?,
    testTagPrefix: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text("Monthly limit (₹)") },
            prefix = {
                Text(
                    "₹ ",
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Bold
                )
            },
            isError = error != null,
            supportingText = error?.let { msg -> { Text(msg) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${testTagPrefix}_input")
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    enabled = !isSaving,
                    modifier = Modifier.testTag("${testTagPrefix}_remove")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Remove budget limit",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = onCancel,
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("${testTagPrefix}_cancel")
            ) {
                Text("Cancel")
            }
            Button(
                onClick = onSave,
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("${testTagPrefix}_save")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text("Save")
            }
        }
    }
}
