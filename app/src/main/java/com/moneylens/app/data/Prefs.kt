package com.moneylens.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store: DataStore<Preferences> by preferencesDataStore(name = "moneylens_prefs")

/** Non-sensitive settings and sync bookkeeping. Financial data lives only in the encrypted database. */
data class Settings(
    val onboardingDone: Boolean = false,
    val ownerNames: List<String> = emptyList(),
    val familyNames: List<String> = emptyList(),
    val countFamilyAsExpense: Boolean = false,
    val keepSmsText: Boolean = true,
    val notifyNewTransactions: Boolean = true,
    val privacyMode: Boolean = false,
    val appLock: Boolean = false,
    val screenshotProtection: Boolean = true,
    val lastSmsDetectedAt: Long? = null,
    val lastReconcileAt: Long? = null,
    val reconcileWatermark: Long? = null,
    val importCheckpoint: Long? = null,
    val importStart: Long? = null,
    val lastImportSummary: String? = null,
    val lastError: String? = null,
    val recheckedVersion: Int = 0,
    val lastRecheckSummary: String? = null,
)

class Prefs(private val context: Context) {
    private object K {
        val onboarding = booleanPreferencesKey("onboarding_done")
        val owners = stringPreferencesKey("owner_names")
        val family = stringPreferencesKey("family_names")
        val familyExpense = booleanPreferencesKey("family_as_expense")
        val keepText = booleanPreferencesKey("keep_sms_text")
        val notify = booleanPreferencesKey("notify_new")
        val privacy = booleanPreferencesKey("privacy_mode")
        val lock = booleanPreferencesKey("app_lock")
        val secure = booleanPreferencesKey("screenshot_protection")
        val lastSms = longPreferencesKey("last_sms_detected")
        val lastRecon = longPreferencesKey("last_reconcile")
        val watermark = longPreferencesKey("reconcile_watermark")
        val checkpoint = longPreferencesKey("import_checkpoint")
        val importStart = longPreferencesKey("import_start")
        val importSummary = stringPreferencesKey("import_summary")
        val lastError = stringPreferencesKey("last_error")
        val rechecked = androidx.datastore.preferences.core.intPreferencesKey("rechecked_version")
        val recheckSummary = stringPreferencesKey("recheck_summary")
    }

    private fun split(s: String?) = s?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    val settings: Flow<Settings> = context.store.data.map { p ->
        Settings(
            onboardingDone = p[K.onboarding] ?: false,
            ownerNames = split(p[K.owners]),
            familyNames = split(p[K.family]),
            countFamilyAsExpense = p[K.familyExpense] ?: false,
            keepSmsText = p[K.keepText] ?: true,
            notifyNewTransactions = p[K.notify] ?: true,
            privacyMode = p[K.privacy] ?: false,
            appLock = p[K.lock] ?: false,
            screenshotProtection = p[K.secure] ?: true,
            lastSmsDetectedAt = p[K.lastSms],
            lastReconcileAt = p[K.lastRecon],
            reconcileWatermark = p[K.watermark],
            importCheckpoint = p[K.checkpoint],
            importStart = p[K.importStart],
            lastImportSummary = p[K.importSummary],
            lastError = p[K.lastError],
            recheckedVersion = p[K.rechecked] ?: 0,
            lastRecheckSummary = p[K.recheckSummary],
        )
    }

    suspend fun snapshot(): Settings = settings.first()

    suspend fun setOnboardingDone(v: Boolean) = context.store.edit { it[K.onboarding] = v }
    suspend fun setOwnerNames(v: List<String>) = context.store.edit { it[K.owners] = v.joinToString("\n") }
    suspend fun setFamilyNames(v: List<String>) = context.store.edit { it[K.family] = v.joinToString("\n") }
    suspend fun setCountFamilyAsExpense(v: Boolean) = context.store.edit { it[K.familyExpense] = v }
    suspend fun setKeepSmsText(v: Boolean) = context.store.edit { it[K.keepText] = v }
    suspend fun setNotify(v: Boolean) = context.store.edit { it[K.notify] = v }
    suspend fun setPrivacyMode(v: Boolean) = context.store.edit { it[K.privacy] = v }
    suspend fun setAppLock(v: Boolean) = context.store.edit { it[K.lock] = v }
    suspend fun setScreenshotProtection(v: Boolean) = context.store.edit { it[K.secure] = v }
    suspend fun setLastSmsDetected(v: Long) = context.store.edit { it[K.lastSms] = v }
    suspend fun setReconciled(at: Long, watermark: Long) = context.store.edit { it[K.lastRecon] = at; it[K.watermark] = watermark }
    suspend fun setImportCheckpoint(v: Long?) = context.store.edit { if (v == null) it.remove(K.checkpoint) else it[K.checkpoint] = v }
    suspend fun setImportStart(v: Long?) = context.store.edit { if (v == null) it.remove(K.importStart) else it[K.importStart] = v }
    suspend fun setImportSummary(v: String) = context.store.edit { it[K.importSummary] = v }
    suspend fun setLastError(v: String?) = context.store.edit { if (v == null) it.remove(K.lastError) else it[K.lastError] = v.take(300) }
    suspend fun setRechecked(version: Int, summary: String) = context.store.edit { it[K.rechecked] = version; it[K.recheckSummary] = summary }
    suspend fun clearAll() = context.store.edit { it.clear() }
}
