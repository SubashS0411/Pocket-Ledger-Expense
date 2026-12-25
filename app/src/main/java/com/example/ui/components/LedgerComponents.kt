package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.seed.DefaultCategories
import com.example.domain.BudgetStatus
import com.example.domain.DateTimeUtils
import com.example.domain.MoneyUtils
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.theme.MoneyRowStyle
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Refined elevated card with ultra-subtle border in light mode and crisp hairline in dark mode.
 */
@Composable
fun LedgerCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color? = null,
    content: @Composable () -> Unit
) {
    val isDark = LocalLedgerColors.current.isDark
    val effectiveBorder = borderColor ?: MaterialTheme.colorScheme.outline
    val shadowMod = if (!isDark && containerColor == MaterialTheme.colorScheme.surface) {
        Modifier.shadow(
            elevation = 6.dp,
            shape = RoundedCornerShape(20.dp),
            ambientColor = Color(0x10192923),
            spotColor = Color(0x0E192923)
        )
    } else {
        Modifier
    }
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Card(
        modifier = modifier
            .then(shadowMod)
            .clip(RoundedCornerShape(20.dp))
            .then(clickMod),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, effectiveBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        content()
    }
}

/**
 * Circular tinted category badge matching the clean modern aesthetic of the reference screens.
 */
@Composable
fun CategoryIconBadge(
    mainCategoryId: String,
    iconKey: String?,
    modifier: Modifier = Modifier,
    sizeDp: Int = 42,
    filled: Boolean = false
) {
    val (fg, bg) = LocalLedgerColors.current.categoryTint(mainCategoryId)
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(if (filled) fg else bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = CategoryIcons.resolve(iconKey),
            contentDescription = null,
            tint = if (filled) Color.White else fg,
            modifier = Modifier.size((sizeDp * 0.48f).dp)
        )
    }
}

/**
 * Sleek segmented pill control for Theme mode and Chart view toggles.
 */
@Composable
fun <T> SegmentedPillControl(
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "seg"
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(14.dp)
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { opt ->
                val isSelected = opt == selected
                Surface(
                    onClick = { onSelect(opt) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("${tagPrefix}_${labelOf(opt).lowercase()}"),
                    shape = RoundedCornerShape(11.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shadowElevation = if (isSelected && !LocalLedgerColors.current.isDark) 2.dp else 0.dp
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = labelOf(opt),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ExpenseListItem(
    expense: ExpenseEntity,
    categoriesById: Map<String, CategoryEntity>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDate: Boolean = false
) {
    val mainCat = categoriesById[expense.categoryId]
    val subCat = expense.subcategoryId?.let { categoriesById[it] }
    val title = subCat?.name ?: expense.subcategoryNameSnapshot ?: mainCat?.name ?: expense.categoryNameSnapshot ?: "Expense"
    val tz = TimeZone.getTimeZone(expense.timeZoneId.ifBlank { DateTimeUtils.currentTimeZoneId() })
    val timeText = if (showDate) {
        "${DateTimeUtils.formatShortDate(expense.spentAtEpochMillis, tz)} · ${DateTimeUtils.formatTime(expense.spentAtEpochMillis, tz)}"
    } else {
        DateTimeUtils.formatTime(expense.spentAtEpochMillis, tz)
    }

    val subtitleParts = buildList {
        add(timeText)
        if (expense.categoryId == DefaultCategories.TRANSPORT) {
            val from = expense.startingLocation?.takeIf { it.isNotBlank() }
            val to = expense.destination?.takeIf { it.isNotBlank() }
            if (from != null && to != null) {
                add("$from → $to")
            } else if (from != null) {
                add("From $from")
            } else if (to != null) {
                add("To $to")
            }
        } else if (!expense.description.isNullOrBlank()) {
            add(expense.description)
        }
        if (!expense.paymentMethod.isNullOrBlank()) {
            add(expense.paymentMethod)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .testTag("expense_row_${expense.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryIconBadge(
            mainCategoryId = expense.categoryId,
            iconKey = subCat?.icon ?: mainCat?.icon,
            sizeDp = 42
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (subCat?.isArchived == true || mainCat?.isArchived == true) {
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "Archived",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitleParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (expense.categoryId == DefaultCategories.TRANSPORT && !expense.description.isNullOrBlank()) {
                Text(
                    text = expense.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = "-${MoneyUtils.formatInr(expense.amountPaise)}",
                style = MoneyRowStyle,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = mainCat?.name ?: expense.categoryNameSnapshot ?: "Expense",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Circular Budget Ring Gauge card inspired by the Budgets reference screenshot.
 * Explicitly displays Budget Remaining = Budget Limit − Actual Spending.
 */
@Composable
fun BudgetRingGaugeCard(
    status: BudgetStatus,
    subtitleLabel: String = "MONTHLY BUDGET",
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    val ringColor = semantic.budgetColor(status.utilizationPercent)
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val sweepFraction by animateFloatAsState(
        targetValue = (status.utilizationPercent / 100f).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "ring_sweep"
    )
    val pctDisplay = status.utilizationPercent.roundToInt()

    LedgerCard(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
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
                    Text(
                        text = "$pctDisplay%",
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
                }
            }

            Spacer(Modifier.width(18.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = subtitleLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = MoneyUtils.formatInr(status.spentPaise, includeDecimals = false),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "of ${MoneyUtils.formatInr(status.budget.budgetAmountPaise, includeDecimals = false)} limit",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (status.remainingPaise >= 0L) {
                        "Budget Remaining: ${MoneyUtils.formatInr(status.remainingPaise, includeDecimals = false)}"
                    } else {
                        "Over by ${MoneyUtils.formatInr(-status.remainingPaise, includeDecimals = false)}"
                    },
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (status.remainingPaise < 0L) semantic.budgetOver else semantic.success
                )
            }
        }
    }
}

/**
 * Refined category budget progress row with circular icon badge and gentle warning callouts.
 */
@Composable
fun BudgetProgressCard(
    status: BudgetStatus,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val semantic = LocalLedgerColors.current
    val progressColor = semantic.budgetColor(status.utilizationPercent)
    val animatedFraction by animateFloatAsState(
        targetValue = (status.utilizationPercent / 100f).coerceIn(0f, 1f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "budget_progress"
    )

    LedgerCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CategoryIconBadge(
                    mainCategoryId = status.budget.categoryId ?: DefaultCategories.OTHER,
                    iconKey = when (status.budget.categoryId) {
                        DefaultCategories.TRANSPORT -> "bus"
                        DefaultCategories.FOOD -> "food"
                        DefaultCategories.EDUCATION -> "school"
                        DefaultCategories.PERSONAL -> "bag"
                        else -> "wallet"
                    },
                    sizeDp = 40
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = status.categoryName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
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
            }
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction)
                        .height(7.dp)
                        .clip(CircleShape)
                        .background(progressColor)
                )
            }
            if (status.utilizationPercent >= 80f) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = progressColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (status.utilizationPercent >= 100f) "Budget limit exceeded" else "Getting close to limit",
                        style = MaterialTheme.typography.labelSmall,
                        color = progressColor
                    )
                }
            }
        }
    }
}

@Composable
fun EmptyLedgerState(
    icon: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * Compact, accessible pill toggle switch for flipping between Light and Dark mode
 * from the app header — ideal for late-night hostel budgeting.
 */
@Composable
fun HeaderThemeToggleSwitch(
    isDark: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "header_theme_toggle"
) {
    val contentDesc = stringResource(
        if (isDark) R.string.cd_switch_to_light_mode else R.string.cd_switch_to_dark_mode
    )
    val trackColor by animateColorAsState(
        targetValue = if (isDark) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        label = "theme_toggle_track"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isDark) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline,
        label = "theme_toggle_border"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDark) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
        label = "theme_toggle_thumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (isDark) 24.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "theme_toggle_offset"
    )
    val semantic = LocalLedgerColors.current

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .semantics { contentDescription = contentDesc }
            .clip(CircleShape)
            .toggleable(
                value = isDark,
                role = Role.Switch,
                onValueChange = onToggle
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(56.dp)
                .height(32.dp)
                .clip(CircleShape)
                .background(trackColor)
                .border(1.dp, borderColor, CircleShape)
                .padding(4.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            // Subtle opposite-mode glyph inside track for clear visual affordance
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.LightMode,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.55f else 0f),
                    modifier = Modifier.size(14.dp)
                )
                Icon(
                    imageVector = Icons.Outlined.DarkMode,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0f else 0.5f),
                    modifier = Modifier.size(14.dp)
                )
            }
            // Sliding circular thumb with active Sun/Moon icon
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .shadow(
                        elevation = if (isDark) 0.dp else 2.dp,
                        shape = CircleShape
                    )
                    .clip(CircleShape)
                    .background(thumbColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isDark) Icons.Outlined.DarkMode else Icons.Outlined.LightMode,
                    contentDescription = null,
                    tint = if (isDark) MaterialTheme.colorScheme.onPrimary else semantic.budgetWarning,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}
