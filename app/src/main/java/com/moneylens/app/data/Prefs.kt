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
    // ---- Security (v8)
    val securitySetupDone: Boolean = false,
    val lockTimeoutMs: Long = 60_000L,
    val pinConfigured: Boolean = false,
    val notificationShowAmounts: Boolean = false,
    val widgetShowAmounts: Boolean = false,
    val lastBackupAt: Long? = null,
    val lastBackupVerifiedAt: Long? = null,
    // ---- Appearance (v12)
    val themeMode: String = "DARK",
    val compactDensity: Boolean = false,
    val landingTab: String = "home",
    val tourDone: Boolean = false,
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
        val setupDone = booleanPreferencesKey("security_setup_done")
        val timeout = longPreferencesKey("lock_timeout_ms")
        val pinSalt = stringPreferencesKey("pin_salt")
        val pinVerifier = stringPreferencesKey("pin_verifier")
        val pinIter = androidx.datastore.preferences.core.intPreferencesKey("pin_iterations")
        val pinFailures = androidx.datastore.preferences.core.intPreferencesKey("pin_failures")
        val pinLockedUntil = longPreferencesKey("pin_locked_until") // v8-v10 wall-clock lockout; read only for migration
        val pinLockStart = longPreferencesKey("pin_lock_start_elapsed")
        val pinLockBoot = androidx.datastore.preferences.core.intPreferencesKey("pin_lock_boot")
        val pinLockDuration = longPreferencesKey("pin_lock_duration")
        val notifAmounts = booleanPreferencesKey("notification_amounts")
        val widgetAmounts = booleanPreferencesKey("widget_amounts")
        val themeMode = stringPreferencesKey("theme_mode")
        val compact = booleanPreferencesKey("compact_density")
        val landing = stringPreferencesKey("landing_tab")
        val tourDone = booleanPreferencesKey("tour_done")
        val lastBackup = longPreferencesKey("last_backup_at")
        val lastVerified = longPreferencesKey("last_backup_verified_at")
        val recheckSummary = stringPreferencesKey("recheck_summary")
    }

    private fun split(s: String?) = s?.split('\n')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    val settings: Flow<Settings> = context.store.data.map { p ->
        Settings(
            onboardingDone = p[K.onboarding] ?: false,
            ownerNames = split(com.moneylens.app.security.SecretBox.openOrPlain(p[K.owners])),
            familyNames = split(com.moneylens.app.security.SecretBox.openOrPlain(p[K.family])),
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
            securitySetupDone = p[K.setupDone] ?: false,
            lockTimeoutMs = p[K.timeout] ?: 60_000L,
            pinConfigured = p[K.pinVerifier] != null,
            notificationShowAmounts = p[K.notifAmounts] ?: false,
            widgetShowAmounts = p[K.widgetAmounts] ?: false,
            themeMode = p[K.themeMode] ?: "DARK",
            compactDensity = p[K.compact] ?: false,
            landingTab = p[K.landing] ?: "home",
            tourDone = p[K.tourDone] ?: false,
            lastBackupAt = p[K.lastBackup],
            lastBackupVerifiedAt = p[K.lastVerified],
        )
    }

    suspend fun snapshot(): Settings = settings.first()

    suspend fun setOnboardingDone(v: Boolean) = context.store.edit { it[K.onboarding] = v }
    suspend fun setOwnerNames(v: List<String>) = context.store.edit { it[K.owners] = com.moneylens.app.security.SecretBox.seal(v.joinToString("\n")) }
    suspend fun setFamilyNames(v: List<String>) = context.store.edit { it[K.family] = com.moneylens.app.security.SecretBox.seal(v.joinToString("\n")) }

    /** Re-saves names written by earlier versions in plaintext, now encrypted. */
    suspend fun migrateSensitive() = context.store.edit { p ->
        listOf(K.owners, K.family).forEach { k -> p[k]?.let { v -> if (!com.moneylens.app.security.SecretBox.isSealed(v)) p[k] = com.moneylens.app.security.SecretBox.seal(v) } }
    }

    suspend fun setSecuritySetupDone(v: Boolean) = context.store.edit { it[K.setupDone] = v }
    suspend fun setLockTimeout(ms: Long) = context.store.edit { it[K.timeout] = ms }
    suspend fun setNotificationAmounts(v: Boolean) = context.store.edit { it[K.notifAmounts] = v }
    suspend fun setWidgetAmounts(v: Boolean) = context.store.edit { it[K.widgetAmounts] = v }
    suspend fun setLastBackup(at: Long) = context.store.edit { it[K.lastBackup] = at; it[K.lastVerified] = at }
    suspend fun setLastVerified(at: Long) = context.store.edit { it[K.lastVerified] = at }

    /**
     * PIN lockout is measured on the monotonic clock (elapsedRealtime) plus the boot count, never the
     * wall clock, so changing the phone's date or time cannot shorten a lockout.
     */
    data class PinRecord(
        val salt: String?, val verifier: String?, val iterations: Int, val failures: Int,
        val legacyLockedUntil: Long, val lockStartElapsed: Long, val lockBoot: Int, val lockDurationMs: Long,
    )
    suspend fun pinRecord(): PinRecord = context.store.data.first().let { p ->
        PinRecord(p[K.pinSalt], p[K.pinVerifier], p[K.pinIter] ?: 0, p[K.pinFailures] ?: 0,
            p[K.pinLockedUntil] ?: 0L, p[K.pinLockStart] ?: 0L, p[K.pinLockBoot] ?: -1, p[K.pinLockDuration] ?: 0L)
    }
    suspend fun setPin(salt: String, verifier: String, iterations: Int) = context.store.edit {
        it[K.pinSalt] = salt; it[K.pinVerifier] = verifier; it[K.pinIter] = iterations; it[K.pinFailures] = 0; it.remove(K.pinLockedUntil)
        it.remove(K.pinLockStart); it.remove(K.pinLockBoot); it.remove(K.pinLockDuration)
    }
    suspend fun clearPin() = context.store.edit { it.remove(K.pinSalt); it.remove(K.pinVerifier); it.remove(K.pinIter); it.remove(K.pinFailures); it.remove(K.pinLockedUntil)
        it.remove(K.pinLockStart); it.remove(K.pinLockBoot); it.remove(K.pinLockDuration) }
    suspend fun setPinFailures(failures: Int, lockStartElapsed: Long, lockBoot: Int, lockDurationMs: Long) = context.store.edit {
        it[K.pinFailures] = failures; it.remove(K.pinLockedUntil)
        it[K.pinLockStart] = lockStartElapsed; it[K.pinLockBoot] = lockBoot; it[K.pinLockDuration] = lockDurationMs
    }
    suspend fun setCountFamilyAsExpense(v: Boolean) = context.store.edit { it[K.familyExpense] = v }
    suspend fun setKeepSmsText(v: Boolean) = context.store.edit { it[K.keepText] = v }
    suspend fun setNotify(v: Boolean) = context.store.edit { it[K.notify] = v }
    suspend fun setPrivacyMode(v: Boolean) = context.store.edit { it[K.privacy] = v }
    suspend fun setAppLock(v: Boolean) = context.store.edit { it[K.lock] = v }
    suspend fun setThemeMode(v: String) = context.store.edit { it[K.themeMode] = v }
    suspend fun setCompactDensity(v: Boolean) = context.store.edit { it[K.compact] = v }
    suspend fun setLandingTab(v: String) = context.store.edit { it[K.landing] = v }
    suspend fun setTourDone(v: Boolean) = context.store.edit { it[K.tourDone] = v }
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
