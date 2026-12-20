package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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

    val themeMode: Flow<ThemeMode> = context.ledgerPrefsDataStore.data.map { prefs ->
        ThemeMode.fromKey(prefs[themeModeKey])
    }

    val defaultPaymentMethod: Flow<String> = context.ledgerPrefsDataStore.data.map { prefs ->
        prefs[defaultPaymentMethodKey] ?: "UPI"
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
}
