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
import kotlinx.coroutines.flow.first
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
    private val primaryLocalOwnerUidKey = stringPreferencesKey("primary_local_owner_uid")

    private fun firedKeysFor(userId: String?, isPrimaryOwner: Boolean) =
        if (userId.isNullOrBlank() || isPrimaryOwner) firedBudgetAlertKeysKey
        else stringSetPreferencesKey("fired_budget_alert_keys_$userId")

    private fun starterSeededKeyFor(userId: String?, isPrimaryOwner: Boolean) =
        if (userId.isNullOrBlank() || isPrimaryOwner) starterTemplatesSeededKey
        else booleanPreferencesKey("starter_templates_seeded_$userId")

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

    /**
     * Records the first signed-in UID as the owner of the legacy pocket_ledger.db so existing
     * installs keep all local data while additional accounts on the same device stay isolated.
     */
    suspend fun resolveIsPrimaryLocalOwner(uid: String): Boolean {
        var isPrimary = false
        context.ledgerPrefsDataStore.edit { prefs ->
            val existing = prefs[primaryLocalOwnerUidKey]
            if (existing.isNullOrBlank()) {
                prefs[primaryLocalOwnerUidKey] = uid
                isPrimary = true
            } else {
                isPrimary = existing == uid
            }
        }
        return isPrimary
    }

    suspend fun getFiredBudgetAlertKeys(userId: String? = null, isPrimaryOwner: Boolean = true): Set<String> {
        val key = firedKeysFor(userId, isPrimaryOwner)
        return context.ledgerPrefsDataStore.data.map { prefs -> prefs[key] ?: emptySet() }.first()
    }

    suspend fun getStarterTemplatesSeeded(userId: String? = null, isPrimaryOwner: Boolean = true): Boolean {
        val key = starterSeededKeyFor(userId, isPrimaryOwner)
        return context.ledgerPrefsDataStore.data.map { prefs -> prefs[key] ?: false }.first()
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

    suspend fun updateFiredBudgetAlertKeys(
        toAdd: Set<String>,
        toRemove: Set<String>,
        userId: String? = null,
        isPrimaryOwner: Boolean = true
    ) {
        if (toAdd.isEmpty() && toRemove.isEmpty()) return
        val key = firedKeysFor(userId, isPrimaryOwner)
        context.ledgerPrefsDataStore.edit { prefs ->
            val current = (prefs[key] ?: emptySet()).toMutableSet()
            current.removeAll(toRemove)
            current.addAll(toAdd)
            // Guard against unbounded growth across years by keeping latest 120 keys
            prefs[key] = if (current.size > 120) {
                current.sorted().takeLast(120).toSet()
            } else {
                current
            }
        }
    }

    suspend fun setStarterTemplatesSeeded(
        seeded: Boolean,
        userId: String? = null,
        isPrimaryOwner: Boolean = true
    ) {
        val key = starterSeededKeyFor(userId, isPrimaryOwner)
        context.ledgerPrefsDataStore.edit { prefs ->
            prefs[key] = seeded
        }
    }
}
