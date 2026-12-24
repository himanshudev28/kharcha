package com.kharcha.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store: DataStore<Preferences> by preferencesDataStore("settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val onboarded: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val appLock: Boolean = false,
    val txnAlerts: Boolean = true,
    val budgetAlerts: Boolean = true,
    val lastSmsSync: Long = 0L,
)

class Prefs(private val context: Context) {
    private object K {
        val onboarded = booleanPreferencesKey("onboarded")
        val theme = stringPreferencesKey("theme")
        val appLock = booleanPreferencesKey("app_lock")
        val txnAlerts = booleanPreferencesKey("txn_alerts")
        val budgetAlerts = booleanPreferencesKey("budget_alerts")
        val lastSmsSync = longPreferencesKey("last_sms_sync")
        val parserVersion = androidx.datastore.preferences.core.intPreferencesKey("parser_version")
        val alerted = stringSetPreferencesKey("budget_alerted")
    }

    val settings: Flow<Settings> = context.store.data.map { p ->
        Settings(
            onboarded = p[K.onboarded] ?: false,
            theme = runCatching { ThemeMode.valueOf(p[K.theme] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
            appLock = p[K.appLock] ?: false,
            txnAlerts = p[K.txnAlerts] ?: true,
            budgetAlerts = p[K.budgetAlerts] ?: true,
            lastSmsSync = p[K.lastSmsSync] ?: 0L,
        )
    }

    suspend fun current(): Settings = settings.first()

    suspend fun setOnboarded(v: Boolean) = context.store.edit { it[K.onboarded] = v }
    suspend fun setTheme(v: ThemeMode) = context.store.edit { it[K.theme] = v.name }
    suspend fun setAppLock(v: Boolean) = context.store.edit { it[K.appLock] = v }
    suspend fun setTxnAlerts(v: Boolean) = context.store.edit { it[K.txnAlerts] = v }
    suspend fun setBudgetAlerts(v: Boolean) = context.store.edit { it[K.budgetAlerts] = v }
    suspend fun setLastSmsSync(v: Long) = context.store.edit { it[K.lastSmsSync] = v }
    suspend fun parserVersion(): Int = context.store.data.first()[K.parserVersion] ?: 1
    suspend fun setParserVersion(v: Int) = context.store.edit { it[K.parserVersion] = v }

    /** Returns true the first time a given budget alert id is seen (e.g. "2026-12:TOTAL:80"). */
    suspend fun markAlerted(id: String): Boolean {
        var fresh = false
        context.store.edit { p ->
            val set = p[K.alerted].orEmpty()
            if (id !in set) {
                fresh = true
                val month = id.substringBefore(':')
                p[K.alerted] = set.filter { it.startsWith(month) }.toSet() + id
            }
        }
        return fresh
    }

    suspend fun clearAll() = context.store.edit { p ->
        val onboarded = p[K.onboarded] ?: false
        p.clear()
        p[K.onboarded] = onboarded
    }
}
