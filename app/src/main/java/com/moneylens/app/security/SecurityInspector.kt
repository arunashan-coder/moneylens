package com.moneylens.app.security

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.biometric.BiometricManager
import com.moneylens.app.BuildConfig
import com.moneylens.app.data.AppDatabase
import com.moneylens.app.data.DatabaseKey
import com.moneylens.app.data.Settings
import java.io.File
import java.security.MessageDigest

/**
 * Evidence-based security status. Each item says how it was established:
 *  VERIFIED   measured on this phone just now
 *  CONFIGURED a setting is on, but there is nothing on the device to measure
 *  WARNING    weaker than recommended, or a risk indicator was found
 *  FAILED     a protection is missing or a check contradicted expectations
 *  INFO       neutral fact
 */
object SecurityInspector {
    enum class Level { VERIFIED, CONFIGURED, WARNING, FAILED, INFO }
    data class Item(val title: String, val level: Level, val detail: String)

    /** SHA-256 of the MoneyLens release signing certificate (CN=MoneyLens, O=Private, C=IN). */
    const val EXPECTED_RELEASE_CERT_SHA256 = "ff33b436b58ffc2cbe4b1938233878d5de1332b8f9ec4ee74bab7fbb7620cd2c"

    fun inspect(context: Context, db: AppDatabase, s: Settings): List<Item> {
        val out = ArrayList<Item>()
        val bm = BiometricManager.from(context)
        val strong = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        val km = context.getSystemService(KeyguardManager::class.java)
        val deviceSecure = km?.isDeviceSecure == true

        // ---- Authentication
        val lastAuth = AppLock.lastAuthAt
        out += if (!s.securitySetupDone) Item("App lock", Level.FAILED, "Security setup has not been completed.")
        else if (lastAuth != null) Item("App lock", Level.VERIFIED,
            "On. Unlocked this session ${(SystemClock.elapsedRealtime() - lastAuth) / 1000}s ago using ${methodName(AppLock.lastMethod)}. Fails closed on any error or cancel.")
        else Item("App lock", Level.CONFIGURED, "On. Not yet unlocked in this session.")
        out += Item("Fingerprint / face (strong)", if (strong == BiometricManager.BIOMETRIC_SUCCESS) Level.VERIFIED else Level.INFO, when (strong) {
            BiometricManager.BIOMETRIC_SUCCESS -> "Available and enrolled (Class 3 / strong)."
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> "Hardware present but nothing enrolled."
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> "No strong biometric hardware reported."
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Biometric hardware currently unavailable."
            else -> "Not usable right now (status $strong)."
        })
        out += Item("Phone screen lock", if (deviceSecure) Level.VERIFIED else Level.WARNING,
            if (deviceSecure) "A PIN, pattern or password is set on the phone." else "No screen lock on the phone. Set one: it also protects Android's key storage.")
        out += Item("App PIN", if (s.pinConfigured) Level.CONFIGURED else Level.INFO,
            if (s.pinConfigured) "Set. Verifier bound to a Keystore key (${PinVault.keyLevel()}); 5 tries, then escalating waits." else "Not set.")
        out += Item("Auto-lock", Level.CONFIGURED, "${lockTimeoutLabel(s.lockTimeoutMs)} after leaving the app; immediately when the screen turns off; always on a new process.")

        // ---- Encryption at rest
        val dbFile = context.getDatabasePath(AppDatabase.NAME)
        val header = runCatching { dbFile.inputStream().use { i -> ByteArray(16).also { i.read(it) } } }.getOrNull()
        val plainSqlite = header != null && String(header, Charsets.US_ASCII).startsWith("SQLite format 3")
        val cipherVersion = runCatching {
            db.openHelper.readableDatabase.query("PRAGMA cipher_version").use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        out += when {
            header == null -> Item("Database encryption", Level.WARNING, "Database file not created yet.")
            plainSqlite -> Item("Database encryption", Level.FAILED, "The database file is plain, unencrypted SQLite.")
            cipherVersion.isNullOrBlank() -> Item("Database encryption", Level.WARNING, "File header is not plain SQLite, but SQLCipher did not report a version.")
            else -> Item("Database encryption", Level.VERIFIED, "File header is not readable SQLite and SQLCipher $cipherVersion is active (AES-256).")
        }
        val keyLevel = Keys.securityLevel(DatabaseKey.KEY_ALIAS)
        out += Item("Database key protection", if (Keys.isHardwareBacked(DatabaseKey.KEY_ALIAS)) Level.VERIFIED else Level.WARNING,
            "Random 256-bit key, wrapped with AES-GCM by an Android Keystore key. Key storage reported by Android: $keyLevel.")
        val strongBox = Build.VERSION.SDK_INT >= 28 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        out += Item("StrongBox security chip", Level.INFO, if (strongBox) "Present on this phone. Used for keys created after this update where supported." else "Not reported by this phone.")
        val ai = context.applicationInfo
        out += Item("Android cloud / device-transfer backup", if (ai.flags and ApplicationInfo.FLAG_ALLOW_BACKUP == 0) Level.VERIFIED else Level.FAILED,
            if (ai.flags and ApplicationInfo.FLAG_ALLOW_BACKUP == 0) "Disabled: data never leaves the phone through Android backup." else "Android backup is allowed.")

        // ---- Leakage
        out += Item("Screenshot / screen-recording block", if (s.screenshotProtection) Level.CONFIGURED else Level.WARNING,
            if (s.screenshotProtection) "On (also hides the Recents thumbnail). Always on while locked." else "Off while unlocked. Always on while locked.")
        out += Item("Notification privacy", if (s.notificationShowAmounts) Level.WARNING else Level.CONFIGURED,
            if (s.notificationShowAmounts) "Notifications show amounts and merchants (lock screen shows a generic line)." else "Generic text only: \"New transaction recorded\".")
        out += Item("Widget privacy", if (s.widgetShowAmounts && !s.privacyMode) Level.WARNING else Level.CONFIGURED,
            if (s.widgetShowAmounts && !s.privacyMode) "The home-screen widget shows amounts to anyone holding the phone." else "Amounts hidden on the home-screen widget.")
        val perms = runCatching { context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions?.toList() }.getOrNull().orEmpty()
        out += if ("android.permission.INTERNET" in perms) Item("Network access", Level.FAILED, "This build requests INTERNET permission.")
        else Item("Network access", Level.VERIFIED, "No INTERNET permission in the installed app: it cannot send data anywhere.")

        // ---- Backup
        val now = System.currentTimeMillis()
        val lb = s.lastBackupAt
        out += when {
            lb == null -> Item("Encrypted backup", Level.WARNING, "No backup yet. If this phone is lost or reset, data cannot be recovered.")
            now - lb > 30L * 86_400_000 -> Item("Encrypted backup", Level.WARNING, "Last backup ${(now - lb) / 86_400_000} days ago.")
            else -> Item("Encrypted backup", Level.VERIFIED, "Last backup ${(now - lb) / 86_400_000} days ago" +
                (s.lastBackupVerifiedAt?.let { ", verified by decrypting it" } ?: "") + ".")
        }

        // ---- Integrity (defence in depth, not a guarantee)
        val cert = signingCertSha256(context)
        out += when {
            cert == null -> Item("App signature", Level.WARNING, "Could not read the signing certificate.")
            cert.equals(EXPECTED_RELEASE_CERT_SHA256, true) -> Item("App signature", Level.VERIFIED, "Signed with your RupeeThread release key ($cert).")
            BuildConfig.DEBUG -> Item("App signature", Level.INFO, "Debug test build ($cert).")
            else -> Item("App signature", Level.FAILED, "Signed with an unexpected key ($cert). This copy may have been modified. Do not trust it with your data.")
        }
        val debuggable = ai.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        if (debuggable && !BuildConfig.DEBUG) out += Item("Debuggable", Level.FAILED, "Release build marked debuggable: possible tampering.")
        if (Debug.isDebuggerConnected()) out += Item("Debugger", Level.WARNING, "A debugger is attached to RupeeThread right now.")
        val rootSigns = rootIndicators()
        out += if (rootSigns.isEmpty()) Item("Device integrity", Level.INFO, "No common root indicators found (this cannot prove the phone is not rooted).")
        else Item("Device integrity", Level.WARNING, "Root indicators found: ${rootSigns.joinToString()}. Other apps with root access could read app data.")

        out += Item("Version", Level.INFO, "MoneyLens ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}); database schema ${
            runCatching { db.openHelper.readableDatabase.version }.getOrNull() ?: "?"}; parser ${com.moneylens.core.ParserRegistry.currentVersion}.")
        return out
    }

    private fun methodName(m: com.moneylens.core.security.LockPolicy.Method?) = when (m) {
        com.moneylens.core.security.LockPolicy.Method.STRONG_BIOMETRIC_OR_DEVICE_CREDENTIAL -> "fingerprint/face or screen lock"
        com.moneylens.core.security.LockPolicy.Method.DEVICE_CREDENTIAL -> "screen lock"
        com.moneylens.core.security.LockPolicy.Method.APP_PIN -> "app PIN"
        null -> "unknown"
    }

    fun signingCertSha256(context: Context): String? = runCatching {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
            if (info == null) null else if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        sigs?.firstOrNull()?.toByteArray()?.let { MessageDigest.getInstance("SHA-256").digest(it).joinToString("") { b -> "%02x".format(b) } }
    }.getOrNull()

    private fun rootIndicators(): List<String> {
        val out = ArrayList<String>()
        listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/app/Superuser.apk", "/data/adb/magisk", "/system/bin/magisk")
            .filter { runCatching { File(it).exists() }.getOrDefault(false) }.forEach { out += it.substringAfterLast('/') }
        if (Build.TAGS?.contains("test-keys") == true) out += "test-keys build"
        return out
    }
}
