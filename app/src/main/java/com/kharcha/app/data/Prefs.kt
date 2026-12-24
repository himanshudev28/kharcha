package com.kharcha.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kharcha.app.update.UpdateInfo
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
    /** Opt-in: with this off the app only goes online when the user asks it to. */
    val autoUpdateCheck: Boolean = false,
    val lastUpdateCheck: Long = 0L,
    /** Latest known release newer than this install, cached so it shows without network. */
    val update: UpdateInfo? = null,
    val dismissedUpdate: Int = 0,
    val notifiedUpdate: Int = 0,
)

class Prefs(private val context: Context) {
    private object K {
        val onboarded = booleanPreferencesKey("onboarded")
        val theme = stringPreferencesKey("theme")
        val appLock = booleanPreferencesKey("app_lock")
        val txnAlerts = booleanPreferencesKey("txn_alerts")
        val budgetAlerts = booleanPreferencesKey("budget_alerts")
        val lastSmsSync = longPreferencesKey("last_sms_sync")
        val parserVersion = intPreferencesKey("parser_version")
        val alerted = stringSetPreferencesKey("budget_alerted")
        val autoUpdateCheck = booleanPreferencesKey("auto_update_check")
        val lastUpdateCheck = longPreferencesKey("last_update_check")
        val updateBuild = intPreferencesKey("update_build")
        val updateNotes = stringPreferencesKey("update_notes")
        val updateUrl = stringPreferencesKey("update_url")
        val updateSize = longPreferencesKey("update_size")
        val updateSha = stringPreferencesKey("update_sha256")
        val dismissedUpdate = intPreferencesKey("update_dismissed")
        val notifiedUpdate = intPreferencesKey("update_notified")
        val installSession = intPreferencesKey("update_session")
        val installConfirm = stringPreferencesKey("update_confirm")
    }

    val settings: Flow<Settings> = context.store.data.map { p ->
        Settings(
            onboarded = p[K.onboarded] ?: false,
            theme = runCatching { ThemeMode.valueOf(p[K.theme] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
            appLock = p[K.appLock] ?: false,
            txnAlerts = p[K.txnAlerts] ?: true,
            budgetAlerts = p[K.budgetAlerts] ?: true,
            lastSmsSync = p[K.lastSmsSync] ?: 0L,
            autoUpdateCheck = p[K.autoUpdateCheck] ?: false,
            lastUpdateCheck = p[K.lastUpdateCheck] ?: 0L,
            update = p[K.updateBuild]?.let { build ->
                p[K.updateSha]?.let { sha -> UpdateInfo(build, p[K.updateNotes].orEmpty(), p[K.updateUrl].orEmpty(), p[K.updateSize] ?: 0L, sha) }
            }?.takeIf { it.isNewer }, // stale once that version is installed
            dismissedUpdate = p[K.dismissedUpdate] ?: 0,
            notifiedUpdate = p[K.notifiedUpdate] ?: 0,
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

    suspend fun setAutoUpdateCheck(v: Boolean) = context.store.edit { it[K.autoUpdateCheck] = v }
    suspend fun setDismissedUpdate(build: Int) = context.store.edit { it[K.dismissedUpdate] = build }
    suspend fun setNotifiedUpdate(build: Int) = context.store.edit { it[K.notifiedUpdate] = build }

    /** Records a successful check; null means nothing newer is published. */
    suspend fun setLatestUpdate(info: UpdateInfo?) = context.store.edit { p ->
        p[K.lastUpdateCheck] = System.currentTimeMillis()
        if (info == null) {
            p.remove(K.updateBuild)
        } else {
            p[K.updateBuild] = info.build
            p[K.updateNotes] = info.notes
            p[K.updateUrl] = info.url
            p[K.updateSize] = info.size
            p[K.updateSha] = info.sha256
        }
    }

    /** The committed install session, if any, and Android's confirm prompt for it (as an intent URI). */
    suspend fun installSession(): Pair<Int, String?>? {
        val p = context.store.data.first()
        return p[K.installSession]?.let { it to p[K.installConfirm] }
    }

    suspend fun setInstallSession(id: Int?, confirm: String? = null) = context.store.edit { p ->
        if (id != null) p[K.installSession] = id else p.remove(K.installSession)
        if (confirm != null) p[K.installConfirm] = confirm else p.remove(K.installConfirm)
    }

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
        // The update choice isn't user data, and its background job stays scheduled.
        val autoUpdate = p[K.autoUpdateCheck] ?: false
        val session = p[K.installSession]
        val confirm = p[K.installConfirm]
        p.clear()
        session?.let { p[K.installSession] = it }
        confirm?.let { p[K.installConfirm] = it }
        p[K.autoUpdateCheck] = autoUpdate
        p[K.onboarded] = onboarded
    }
}
