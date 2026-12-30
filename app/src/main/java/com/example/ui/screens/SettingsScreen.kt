package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.preferences.ThemeMode
import com.example.domain.DateTimeUtils
import com.example.ui.components.HeaderThemeToggleSwitch
import com.example.ui.components.LedgerCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedPillControl
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalLedgerColors
import com.example.ui.viewmodel.CloudSyncState
import com.example.ui.viewmodel.StorageDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    themeMode: ThemeMode,
    defaultPaymentMethod: String = "UPI",
    expenseCount: Int,
    customCategoryCount: Int,
    budgetCount: Int,
    templateCount: Int,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectDefaultPaymentMethod: (String) -> Unit = {},
    onOpenBudgets: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenTemplates: () -> Unit,
    onGenerateCsv: suspend () -> String,
    onGenerateJsonBackup: suspend () -> String,
    onInspectJsonRestore: (String) -> Unit,
    onNotify: (String) -> Unit,
    userEmail: String? = null,
    databaseId: String = "",
    syncState: CloudSyncState = CloudSyncState.Idle,
    onSyncNow: () -> Unit = {},
    onSignOut: () -> Unit = {},
    budgetNotificationsEnabled: Boolean = true,
    hasNotificationPermission: Boolean = true,
    onToggleBudgetNotifications: (Boolean) -> Unit = {},
    storageDiagnostics: StorageDiagnostics = StorageDiagnostics(),
    onRefreshDiagnostics: () -> Unit = {},
    onRunStorageSelfTest: () -> Unit = {},
    isDarkTheme: Boolean = false,
    onToggleTheme: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val semantic = LocalLedgerColors.current
    val dateStamp = remember {
        DateTimeUtils.formatDateTimeIso(System.currentTimeMillis()).replace(" ", "_").replace(":", "")
    }

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val csv = onGenerateCsv()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(csv.toByteArray(Charsets.UTF_8))
                    }
                }
                onNotify("CSV exported successfully")
            } catch (e: Exception) {
                onNotify("CSV export failed: ${e.message}")
            }
        }
    }

    val jsonExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val json = onGenerateJsonBackup()
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    }
                }
                onNotify("JSON backup saved successfully")
            } catch (e: Exception) {
                onNotify("JSON backup failed: ${e.message}")
            }
        }
    }

    val jsonImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val raw = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        ?: throw IllegalStateException("Could not read selected file.")
                }
                onInspectJsonRestore(raw)
            } catch (e: Exception) {
                onNotify("Could not open backup: ${e.message}")
            }
        }
    }

    val recordLabel = if (expenseCount == 1) "1 record" else "$expenseCount records"
    val budgetLabel = if (budgetCount == 1) "1 limit configured" else "$budgetCount limits configured"
    val templateLabel = if (templateCount == 1) "1 one-tap preset" else "$templateCount one-tap presets"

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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    HeaderThemeToggleSwitch(
                        isDark = isDarkTheme,
                        onToggle = onToggleTheme
                    )
                }
            }

            // Account & Cloud Sync (Firestore)
            if (!userEmail.isNullOrBlank()) {
                item {
                    LedgerCard(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularSettingsIcon(
                                    icon = Icons.Outlined.AccountCircle,
                                    fg = MaterialTheme.colorScheme.primary,
                                    bg = MaterialTheme.colorScheme.primaryContainer
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = userEmail,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val statusText = when (syncState) {
                                        CloudSyncState.Idle -> "Connected to Cloud Firestore"
                                        CloudSyncState.Syncing -> "Syncing with Firestore..."
                                        is CloudSyncState.Pending -> "Pending offline: ${syncState.message}"
                                        is CloudSyncState.Synced -> syncState.message
                                        is CloudSyncState.Error -> "Sync issue: ${syncState.message}"
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = when (syncState) {
                                            is CloudSyncState.Error -> MaterialTheme.colorScheme.error
                                            is CloudSyncState.Pending -> semantic.budgetWarning
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                    Text(
                                        text = buildString {
                                            append("Local: $recordLabel · Room v${com.example.data.local.PocketLedgerDatabase.DATABASE_VERSION}")
                                            if (databaseId.isNotBlank()) {
                                                append(" · DB: $databaseId")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (syncState is CloudSyncState.Syncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    TextButton(
                                        onClick = onSyncNow,
                                        modifier = Modifier.testTag("settings_sync_now_button")
                                    ) {
                                        Icon(
                                            Icons.Outlined.CloudSync,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Sync")
                                    }
                                }
                            }
                            HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp), color = MaterialTheme.colorScheme.outline)
                            SettingsActionRow(
                                icon = Icons.AutoMirrored.Outlined.Logout,
                                iconFg = MaterialTheme.colorScheme.error,
                                iconBg = MaterialTheme.colorScheme.errorContainer,
                                title = "Sign Out",
                                subtitle = "Disconnect this Google account",
                                onClick = onSignOut,
                                testTag = "settings_sign_out_button"
                            )
                        }
                    }
                }
            }

            // Appearance with Segmented Pill Control
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularSettingsIcon(
                                icon = Icons.Outlined.Palette,
                                fg = MaterialTheme.colorScheme.primary,
                                bg = MaterialTheme.colorScheme.primaryContainer
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Appearance",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Choose system default, light, or dark theme",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        SegmentedPillControl(
                            options = ThemeMode.entries,
                            selected = themeMode,
                            labelOf = { it.label },
                            onSelect = onSelectThemeMode,
                            tagPrefix = "theme_mode"
                        )
                    }
                }
            }

            // Default Payment Method Preference
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularSettingsIcon(
                                icon = Icons.Outlined.Payments,
                                fg = semantic.transportFg,
                                bg = semantic.transportBg
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Default Payment Method",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Preselected when logging new expenses",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        val paymentMethods = remember { listOf("UPI", "Cash", "Card", "Other") }
                        SegmentedPillControl(
                            options = paymentMethods,
                            selected = if (defaultPaymentMethod in paymentMethods) defaultPaymentMethod else "UPI",
                            labelOf = { it },
                            onSelect = onSelectDefaultPaymentMethod,
                            tagPrefix = "default_payment"
                        )
                    }
                }
            }

            // Budget Alert Notifications Toggle
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularSettingsIcon(
                            icon = Icons.Outlined.NotificationsActive,
                            fg = if (budgetNotificationsEnabled && hasNotificationPermission) semantic.success else semantic.budgetWarning,
                            bg = (if (budgetNotificationsEnabled && hasNotificationPermission) semantic.success else semantic.budgetWarning).copy(alpha = 0.14f)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Budget Alert Notifications",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    !budgetNotificationsEnabled -> "Muted · in-app banners still appear on Budget tab"
                                    !hasNotificationPermission -> "Tap switch to grant Android notification permission"
                                    else -> "Notify at 80% warning and 100% exceeded INR limits"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = budgetNotificationsEnabled && hasNotificationPermission,
                            onCheckedChange = onToggleBudgetNotifications,
                            modifier = Modifier.testTag("settings_budget_alerts_switch")
                        )
                    }
                }
            }

            // Organize Ledger
            item { SectionHeader(title = "Organize") }
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        SettingsActionRow(
                            icon = Icons.Outlined.AccountBalanceWallet,
                            iconFg = semantic.educationFg,
                            iconBg = semantic.educationBg,
                            title = "Monthly Budgets",
                            subtitle = budgetLabel,
                            onClick = onOpenBudgets,
                            testTag = "settings_budgets_row"
                        )
                        HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp), color = MaterialTheme.colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Outlined.Category,
                            iconFg = semantic.personalFg,
                            iconBg = semantic.personalBg,
                            title = "Custom Categories",
                            subtitle = "$customCategoryCount custom under Other (safe archive)",
                            onClick = onOpenCategories,
                            testTag = "settings_categories_row"
                        )
                        HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp), color = MaterialTheme.colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Outlined.BookmarkBorder,
                            iconFg = semantic.foodFg,
                            iconBg = semantic.foodBg,
                            title = "Expense Templates",
                            subtitle = templateLabel,
                            onClick = onOpenTemplates,
                            testTag = "settings_templates_row"
                        )
                    }
                }
            }

            // Backup & Export (SAF)
            item { SectionHeader(title = "Backup & Export") }
            item {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        SettingsActionRow(
                            icon = Icons.Outlined.TableChart,
                            iconFg = semantic.transportFg,
                            iconBg = semantic.transportBg,
                            title = "Export Transactions (CSV)",
                            subtitle = "Save $recordLabel for Excel or Sheets",
                            trailingIcon = Icons.Outlined.Download,
                            onClick = { csvExportLauncher.launch("pocket_ledger_$dateStamp.csv") },
                            testTag = "settings_export_csv"
                        )
                        HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp), color = MaterialTheme.colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Outlined.Backup,
                            iconFg = semantic.educationFg,
                            iconBg = semantic.educationBg,
                            title = "Create Full Backup (JSON)",
                            subtitle = "Includes expenses, categories, budgets & templates",
                            trailingIcon = Icons.Outlined.Download,
                            onClick = { jsonExportLauncher.launch("pocket_ledger_backup_$dateStamp.json") },
                            testTag = "settings_export_json"
                        )
                        HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp), color = MaterialTheme.colorScheme.outline)
                        SettingsActionRow(
                            icon = Icons.Outlined.Restore,
                            iconFg = semantic.success,
                            iconBg = semantic.success.copy(alpha = 0.14f),
                            title = "Restore Backup (JSON)",
                            subtitle = "Validate, merge (skip duplicates), or replace",
                            onClick = { jsonImportLauncher.launch(arrayOf("application/json", "*/*")) },
                            testTag = "settings_restore_json"
                        )
                    }
                }
            }

            // Storage & Sync Diagnostics (live on-device Room + Firestore verification)
            item { SectionHeader(title = "Storage & Sync Diagnostics") }
            item {
                StorageDiagnosticsCard(
                    diagnostics = storageDiagnostics,
                    flowExpenseCount = expenseCount,
                    onRefresh = onRefreshDiagnostics,
                    onRunSelfTest = onRunStorageSelfTest
                )
            }

            // Explicit Android Auto Backup & Privacy Policy Card
            item {
                LedgerCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        CircularSettingsIcon(
                            icon = Icons.Outlined.Shield,
                            fg = MaterialTheme.colorScheme.primary,
                            bg = MaterialTheme.colorScheme.primaryContainer
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.auto_backup_policy_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.auto_backup_policy_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Pocket Ledger v${com.example.BuildConfig.VERSION_NAME} · Room v${com.example.data.local.PocketLedgerDatabase.DATABASE_VERSION} + Firestore cloud sync",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CircularSettingsIcon(
    icon: ImageVector,
    fg: Color,
    bg: Color
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    iconFg: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
    trailingIcon: ImageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularSettingsIcon(icon = icon, fg = iconFg, bg = iconBg)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun StorageDiagnosticsCard(
    diagnostics: StorageDiagnostics,
    flowExpenseCount: Int,
    onRefresh: () -> Unit,
    onRunSelfTest: () -> Unit
) {
    val semantic = LocalLedgerColors.current
    val direct = diagnostics.directDbCounts
    val countMismatch = direct.expenses != flowExpenseCount

    fun formatStamp(millis: Long?): String =
        millis?.let { " · ${DateTimeUtils.formatTime(it)}" }.orEmpty()

    LedgerCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("settings_diagnostics_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularSettingsIcon(
                    icon = Icons.Outlined.BugReport,
                    fg = MaterialTheme.colorScheme.primary,
                    bg = MaterialTheme.colorScheme.primaryContainer
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Room v${diagnostics.roomVersion} & Firestore Probe",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Verify local SQLite rows & live cloud write/read-back",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DiagnosticRow(
                        label = "Direct SQLite",
                        value = "${direct.expenses} exp · ${direct.budgets} bud · ${direct.templates} tpl · ${direct.categories} cat"
                    )
                    DiagnosticRow(
                        label = "UI StateFlow",
                        value = "$flowExpenseCount exp${if (countMismatch) " (mismatch!)" else " (in sync)"}",
                        valueColor = if (countMismatch) semantic.budgetOver else semantic.success
                    )
                    DiagnosticRow(
                        label = "Auth UID",
                        value = diagnostics.authUid?.take(14)?.let { "$it..." } ?: "Not signed in"
                    )
                    if (diagnostics.databaseId.isNotBlank()) {
                        DiagnosticRow(
                            label = "Firestore DB",
                            value = diagnostics.databaseId.take(22) + if (diagnostics.databaseId.length > 22) "..." else ""
                        )
                    }
                    DiagnosticRow(
                        label = "Last Local Write",
                        value = "${diagnostics.lastLocalWriteStatus}${formatStamp(diagnostics.lastLocalWriteAtMillis)}"
                    )
                    DiagnosticRow(
                        label = "Last Cloud Write",
                        value = "${diagnostics.lastCloudWriteStatus}${formatStamp(diagnostics.lastCloudWriteAtMillis)}",
                        valueColor = if (diagnostics.lastCloudWriteStatus.contains("failed", ignoreCase = true)) {
                            semantic.budgetOver
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
            }

            diagnostics.selfTestResult?.let { result ->
                val resultColor = if (diagnostics.selfTestIsError) semantic.budgetOver else semantic.success
                Surface(
                    color = resultColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diagnostics_selftest_result")
                ) {
                    Text(
                        text = result,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Medium
                        ),
                        color = resultColor,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !diagnostics.isRunningSelfTest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("diagnostics_refresh_button")
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Refresh")
                }
                Button(
                    onClick = onRunSelfTest,
                    enabled = !diagnostics.isRunningSelfTest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("diagnostics_selftest_button")
                ) {
                    if (diagnostics.isRunningSelfTest) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Testing...")
                    } else {
                        Text("Run Storage Self-Test")
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Medium
            ),
            color = valueColor
        )
    }
}
