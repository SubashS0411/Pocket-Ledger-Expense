package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode(val storageKey: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(value: String?): ThemeMode =
            entries.firstOrNull { it.storageKey == value } ?: SYSTEM
    }
}

private val Context.ledgerPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pocket_ledger_preferences"
)

class PreferencesManager(private val context: Context) {
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val defaultPaymentMethodKey = stringPreferencesKey("default_payment_method")
    private val budgetNotificationsEnabledKey = booleanPreferencesKey("budget_notifications_enabled")
    private val firedBudgetAlertKeysKey = stringSetPreferencesKey("fired_budget_alert_keys")
    private val starterTemplatesSeededKey = booleanPreferencesKey("starter_templates_seeded")

    val themeMode: Flow<ThemeMode> = context.ledgerPrefsDataStore.data.map { prefs ->
        ThemeMode.fromKey(prefs[themeModeKey])
    }

    val defaultPaymentMethod: Flow<String> = context.ledgerPrefsDataStore.data.map { prefs ->
        prefs[defaultPaymentMethodKey] ?: "UPI"
    }

    val budgetNotificationsEnabled: Flow<Boolean> = context.ledgerPrefsDataStore.data.map { prefs ->
        prefs[budgetNotificationsEnabledKey] ?: true
    }

    val firedBudgetAlertKeys: Flow<Set<String>> = context.ledgerPrefsDataStore.data.map { prefs ->
        prefs[firedBudgetAlertKeysKey] ?: emptySet()
    }

    val starterTemplatesSeeded: Flow<Boolean> = context.ledgerPrefsDataStore.data.map { prefs ->
        prefs[starterTemplatesSeededKey] ?: false
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.ledgerPrefsDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.storageKey
        }
    }

    suspend fun setDefaultPaymentMethod(method: String) {
        context.ledgerPrefsDataStore.edit { prefs ->
            prefs[defaultPaymentMethodKey] = method
        }
    }

    suspend fun setBudgetNotificationsEnabled(enabled: Boolean) {
        context.ledgerPrefsDataStore.edit { prefs ->
            prefs[budgetNotificationsEnabledKey] = enabled
        }
    }

    suspend fun updateFiredBudgetAlertKeys(toAdd: Set<String>, toRemove: Set<String>) {
        if (toAdd.isEmpty() && toRemove.isEmpty()) return
        context.ledgerPrefsDataStore.edit { prefs ->
            val current = (prefs[firedBudgetAlertKeysKey] ?: emptySet()).toMutableSet()
            current.removeAll(toRemove)
            current.addAll(toAdd)
            // Guard against unbounded growth across years by keeping latest 120 keys
            prefs[firedBudgetAlertKeysKey] = if (current.size > 120) {
                current.sorted().takeLast(120).toSet()
            } else {
                current
            }
        }
    }

    suspend fun setStarterTemplatesSeeded(seeded: Boolean) {
        context.ledgerPrefsDataStore.edit { prefs ->
            prefs[starterTemplatesSeededKey] = seeded
        }
    }
}
