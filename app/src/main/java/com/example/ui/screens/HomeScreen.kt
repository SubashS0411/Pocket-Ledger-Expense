package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.ExpenseTemplateEntity
import com.example.data.local.seed.DefaultCategories
import com.example.domain.DashboardSummary
import com.example.domain.DateTimeUtils
import com.example.domain.MoneyUtils
import com.example.domain.YearMonthKey
import com.example.ui.components.BudgetRingGaugeCard
import com.example.ui.components.CategoryIconBadge
import com.example.ui.components.CategoryIcons
import com.example.ui.components.CompactMonthlyBreakdownCard
import com.example.ui.components.EmptyLedgerState
import com.example.ui.components.ExpenseListItem
import com.example.ui.components.GlassSurfaceCard
import com.example.ui.components.HeaderThemeToggleSwitch
import com.example.ui.components.LedgerCard
import com.example.ui.components.SectionHeader
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyDisplayStyle
import com.example.ui.theme.MoneyMediumStyle
import com.example.ui.viewmodel.CloudSyncState
import kotlin.math.abs

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    summary: DashboardSummary,
    expenses: List<ExpenseEntity>,
    categories: List<CategoryEntity>,
    templates: List<ExpenseTemplateEntity>,
    onAddExpense: () -> Unit,
    onAddBusExpense: () -> Unit,
    onAddFoodScreen: (String?) -> Unit,
    onAddXeroxExpense: () -> Unit,
    onUseTemplate: (ExpenseTemplateEntity) -> Unit,
    onLongPressTemplate: (ExpenseTemplateEntity) -> Unit = {},
    onManageTemplates: () -> Unit = {},
    activeLoggingTemplateId: String? = null,
    onEditExpense: (ExpenseEntity) -> Unit,
    onSeeAllHistory: () -> Unit,
    onOpenReports: () -> Unit = {},
    onViewCategoryInHistory: (categoryId: String, month: YearMonthKey) -> Unit = { _, _ -> },
    onOpenBudgetSettings: () -> Unit,
    onOpenAssistant: () -> Unit = {},
    syncState: CloudSyncState = CloudSyncState.Idle,
    budgetAlertCount: Int = 0,
    hasExceededBudget: Boolean = false,
    isDarkTheme: Boolean = false,
    onToggleTheme: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val categoriesById = remember(categories) { categories.associateBy { it.id } }
    val recentExpenses = remember(expenses) { expenses.take(6) }
    val todayLabel = remember { DateTimeUtils.formatDate(System.currentTimeMillis()) }
    val semantic = LocalLedgerColors.current
    val isDark = semantic.isDark
    val haptics = LocalHapticFeedback.current

    val heroBrush = if (isDark) {
        Brush.linearGradient(listOf(Color(0xFF0E3830), Color(0xFF146B5B)))
    } else {
        Brush.linearGradient(listOf(Color(0xFF0F5447), Color(0xFF16A085)))
    }

    val delta = summary.todayVsYesterdayDeltaPaise
    val deltaLabel = when {
        summary.yesterdayPaise == 0L && summary.todayPaise == 0L -> "No spend today or yesterday"
        delta > 0L -> "${MoneyUtils.formatInr(delta, includeDecimals = false)} more than yesterday"
        delta < 0L -> "${MoneyUtils.formatInr(abs(delta), includeDecimals = false)} less than yesterday"
        else -> "Same as yesterday"
    }
    val deltaIcon = when {
        delta > 0L -> Icons.AutoMirrored.Outlined.TrendingUp
        delta < 0L -> Icons.AutoMirrored.Outlined.TrendingDown
        else -> Icons.AutoMirrored.Outlined.TrendingFlat
    }
    val syncStatusLabel = when (syncState) {
        CloudSyncState.Idle -> "Local"
        CloudSyncState.Syncing -> "Syncing…"
        is CloudSyncState.Pending -> "Pending sync"
        is CloudSyncState.Synced -> "Synced"
        is CloudSyncState.Error -> "Sync issue"
    }
    val todayTxnLabel = when (summary.todayTransactionCount) {
        0 -> "0 txns"
        1 -> "1 txn"
        else -> "${summary.todayTransactionCount} txns"
    }

    val canopyBrush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0A332C).copy(alpha = 0.85f),
                Color(0xFF0A2420).copy(alpha = 0.35f),
                Color.Transparent
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF0F5447).copy(alpha = 0.16f),
                Color(0xFF16A085).copy(alpha = 0.06f),
                Color.Transparent
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        // Atmospheric forest teal canopy glow behind header & hero card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(canopyBrush)
        )
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header with brand badge, theme toggle, and glassy Assistant button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .shadow(
                                    elevation = if (isDark) 0.dp else 6.dp,
                                    shape = RoundedCornerShape(13.dp),
                                    ambientColor = Color(0x33146B5B),
                                    spotColor = Color(0x40146B5B)
                                )
                                .clip(RoundedCornerShape(13.dp))
                                .background(heroBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccountBalanceWallet,
                                contentDescription = null,
                                tint = Color(0xFFA7F3D0),
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pocket Ledger",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$todayLabel · ₹ INR · $syncStatusLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (syncState is CloudSyncState.Error) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("home_sync_status")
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
                            color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.72f else 0.92f),
                            shape = CircleShape,
                            shadowElevation = if (isDark) 0.dp else 3.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.75f))
                        ) {
                            IconButton(
                                onClick = onOpenAssistant,
                                modifier = Modifier.testTag("home_assistant_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = "Open Budget Assistant",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Glassmorphic Deep Forest Teal Hero Card + Canvas Glow Accents
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = if (isDark) 8.dp else 16.dp,
                            shape = RoundedCornerShape(26.dp),
                            ambientColor = Color(0x360B3B32),
                            spotColor = Color(0x440B3B32)
                        )
                        .clip(RoundedCornerShape(26.dp))
                        .background(heroBrush)
                ) {
                    // Ambient radial highlight orbs inside hero card
                    Canvas(modifier = Modifier.matchParentSize()) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFF4FD1B8).copy(alpha = 0.30f), Color.Transparent),
                                center = Offset(size.width * 0.88f, size.height * 0.14f),
                                radius = size.width * 0.56f
                            ),
                            radius = size.width * 0.56f,
                            center = Offset(size.width * 0.88f, size.height * 0.14f)
                        )
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color(0xFFE5B869).copy(alpha = 0.16f), Color.Transparent),
                                center = Offset(size.width * 0.10f, size.height * 0.90f),
                                radius = size.width * 0.44f
                            ),
                            radius = size.width * 0.44f,
                            center = Offset(size.width * 0.10f, size.height * 0.90f)
                        )
                    }

                    GlassSurfaceCard(
                        shape = RoundedCornerShape(26.dp),
                        topAlpha = 0.12f,
                        bottomAlpha = 0.03f,
                        borderAlpha = 0.28f,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(22.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "TODAY'S SPENDING · ${todayTxnLabel.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFFD5F5EC),
                                    modifier = Modifier.testTag("home_today_txn_count")
                                )
                                Surface(
                                    color = Color.White.copy(alpha = 0.16f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = deltaIcon,
                                            contentDescription = null,
                                            tint = Color(0xFFA7F3D0),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = deltaLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.testTag("home_yesterday_delta")
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = MoneyUtils.formatInr(summary.todayPaise),
                                style = MoneyDisplayStyle,
                                color = Color.White,
                                modifier = Modifier.testTag("home_today_total")
                            )
                            Spacer(Modifier.height(18.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GlassSurfaceCard(
                                    shape = RoundedCornerShape(16.dp),
                                    topAlpha = 0.18f,
                                    bottomAlpha = 0.09f,
                                    borderAlpha = 0.26f,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp)) {
                                        Text(
                                            text = "This Week",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFCDEEE5)
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = MoneyUtils.formatInr(summary.weekPaise),
                                            style = MoneyMediumStyle,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.testTag("home_week_total")
                                        )
                                    }
                                }
                                GlassSurfaceCard(
                                    shape = RoundedCornerShape(16.dp),
                                    topAlpha = 0.18f,
                                    bottomAlpha = 0.09f,
                                    borderAlpha = 0.26f,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp)) {
                                        Text(
                                            text = "This Month",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFFCDEEE5)
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = MoneyUtils.formatInr(summary.monthPaise),
                                            style = MoneyMediumStyle,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.testTag("home_month_total")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4 Quick Actions: Add Bus, Add Food, Add Xerox, Add Other
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Quick Actions")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickActionTile(
                            label = "Bus",
                            icon = Icons.Outlined.DirectionsBus,
                            fg = semantic.transportFg,
                            bg = semantic.transportBg,
                            onClick = onAddBusExpense,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_action_bus")
                        )
                        QuickActionTile(
                            label = "Food",
                            icon = Icons.Outlined.Restaurant,
                            fg = semantic.foodFg,
                            bg = semantic.foodBg,
                            onClick = { onAddFoodScreen(null) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_action_food")
                        )
                        QuickActionTile(
                            label = "Xerox",
                            icon = Icons.Outlined.Description,
                            fg = semantic.educationFg,
                            bg = semantic.educationBg,
                            onClick = onAddXeroxExpense,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_action_xerox")
                        )
                        QuickActionTile(
                            label = "Other",
                            icon = Icons.Outlined.Add,
                            fg = semantic.otherFg,
                            bg = semantic.otherBg,
                            onClick = onAddExpense,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("home_action_other")
                        )
                    }
                }
            }

            // Circular Budget Ring Gauge (explicitly framed as Budget Remaining)
            item {
                val overallStatus = summary.overallBudgetStatus
                if (overallStatus != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (budgetAlertCount > 0) {
                            val alertAccent = if (hasExceededBudget) semantic.budgetOver else semantic.budgetWarning
                            Surface(
                                onClick = onOpenBudgetSettings,
                                shape = RoundedCornerShape(14.dp),
                                color = alertAccent.copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, alertAccent.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("home_budget_alert_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (hasExceededBudget) {
                                            "$budgetAlertCount budget alert${if (budgetAlertCount == 1) "" else "s"} · Limit exceeded"
                                        } else {
                                            "$budgetAlertCount budget alert${if (budgetAlertCount == 1) "" else "s"} · Approaching 80%"
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = alertAccent
                                    )
                                    Text(
                                        text = "View",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = alertAccent
                                    )
                                }
                            }
                        }
                        BudgetRingGaugeCard(
                            status = overallStatus,
                            subtitleLabel = "${summary.currentMonth.shortLabel().uppercase()} BUDGET",
                            onClick = onOpenBudgetSettings,
                            modifier = Modifier.testTag("home_budget_card")
                        )
                    }
                } else {
                    LedgerCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_set_budget_card"),
                        onClick = onOpenBudgetSettings
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Set Monthly Budget",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Track Budget Remaining with the progress ring",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = onOpenBudgetSettings) {
                                Text("Set")
                            }
                        }
                    }
                }
            }

            // One-tap Meal Chips & Saved Templates
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DefaultCategories.foodQuickSubcategoryIds.forEach { foodSubId ->
                            val sub = categoriesById[foodSubId]
                            if (sub != null && !sub.isArchived) {
                                val (fg, bg) = semantic.categoryTint(DefaultCategories.FOOD)
                                Surface(
                                    onClick = { onAddFoodScreen(sub.id) },
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    shadowElevation = if (isDark) 0.dp else 1.dp,
                                    modifier = Modifier.testTag("home_quick_${sub.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(bg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = CategoryIcons.resolve(sub.icon),
                                                contentDescription = null,
                                                tint = fg,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = sub.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Quick Log Presets",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = "Tap to log · Hold to edit amount",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = onManageTemplates,
                            modifier = Modifier.testTag("home_manage_templates_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = stringResource(R.string.cd_manage_templates),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Manage")
                        }
                    }
                    if (templates.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            templates.forEach { tpl ->
                                val isLogging = activeLoggingTemplateId == tpl.id
                                val (catFg, catBg) = semantic.categoryTint(tpl.categoryId)
                                val borderColor = if (isLogging) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.7f else 0.5f)
                                }
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = if (isLogging) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    border = BorderStroke(1.dp, borderColor),
                                    shadowElevation = if (isDark) 0.dp else 1.dp,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .combinedClickable(
                                            enabled = !isLogging,
                                            onClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onUseTemplate(tpl)
                                            },
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onLongPressTemplate(tpl)
                                            }
                                        )
                                        .testTag("home_template_${tpl.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(catBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isLogging) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(14.dp),
                                                    strokeWidth = 2.dp,
                                                    color = catFg
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = if (tpl.categoryId == DefaultCategories.TRANSPORT) {
                                                        Icons.Outlined.DirectionsBus
                                                    } else {
                                                        CategoryIcons.resolve(
                                                            categoriesById[tpl.subcategoryId ?: tpl.categoryId]?.icon
                                                        )
                                                    },
                                                    contentDescription = null,
                                                    tint = catFg,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = tpl.templateName,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = MoneyUtils.formatInr(tpl.defaultAmountPaise, includeDecimals = false),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = JetBrainsMonoFontFamily,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Surface(
                            onClick = onManageTemplates,
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("home_empty_templates_cta")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Add or restore college presets for one-tap logging",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Compact Monthly Category Breakdown Card (Mini Donut + Budget-Marked Bars)
            if (summary.categoryBreakdownsMonth.isNotEmpty()) {
                item {
                    CompactMonthlyBreakdownCard(
                        breakdowns = summary.categoryBreakdownsMonth,
                        totalPaise = summary.monthPaise,
                        onOpenFullReport = onOpenReports,
                        onCategoryClick = { catId ->
                            onViewCategoryInHistory(catId, summary.currentMonth)
                        }
                    )
                }
            }

            // Recent Transactions
            item {
                SectionHeader(
                    title = "Recent Transactions",
                    trailing = {
                        if (expenses.isNotEmpty()) {
                            TextButton(
                                onClick = onSeeAllHistory,
                                modifier = Modifier.testTag("home_see_all_button")
                            ) {
                                Text("See all")
                            }
                        }
                    }
                )
            }

            item {
                if (recentExpenses.isEmpty()) {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        EmptyLedgerState(
                            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                            title = "No expenses yet",
                            description = "Use Bus, Food, Xerox, or Other above to record your first transaction.",
                            action = {
                                Button(
                                    onClick = onAddExpense,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("empty_add_expense_button")
                                ) {
                                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add First Expense")
                                }
                            }
                        )
                    }
                } else {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            recentExpenses.forEachIndexed { index, expense ->
                                ExpenseListItem(
                                    expense = expense,
                                    categoriesById = categoriesById,
                                    onClick = { onEditExpense(expense) },
                                    showDate = true
                                )
                                if (index < recentExpenses.lastIndex) {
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

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    fg: Color,
    bg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalLedgerColors.current.isDark
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.78f else 0.96f),
        shadowElevation = if (isDark) 0.dp else 4.dp,
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(
                    MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.95f else 0.85f),
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                )
            )
        ),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(bg, fg.copy(alpha = if (isDark) 0.24f else 0.16f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = fg,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
