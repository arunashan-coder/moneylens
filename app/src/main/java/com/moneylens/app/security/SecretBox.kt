package com.moneylens.app.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec

/**
 * Small helpers around Android Keystore. Keys created here never leave secure hardware where the
 * device has it; StrongBox is requested when the phone advertises it and we fall back to the
 * Trusted Execution Environment (or software) otherwise. What was actually obtained is reported by
 * [securityLevel] and shown in the Security Centre; nothing is assumed.
 */
object Keys {
    private const val PROVIDER = "AndroidKeyStore"
    fun store(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    @Volatile var appContext: Context? = null

    private fun strongBoxAvailable(): Boolean =
        Build.VERSION.SDK_INT >= 28 && appContext?.packageManager?.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE) == true

    /** Creates (or loads) a key, trying StrongBox first when available. */
    fun getOrCreate(alias: String, algorithm: String, builder: (KeyGenParameterSpec.Builder) -> KeyGenParameterSpec.Builder): SecretKey {
        (store().getKey(alias, null) as? SecretKey)?.let { return it }
        val purposes = if (algorithm == KeyProperties.KEY_ALGORITHM_HMAC_SHA256) KeyProperties.PURPOSE_SIGN
            else KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        fun gen(strongBox: Boolean): SecretKey {
            val b = builder(KeyGenParameterSpec.Builder(alias, purposes))
            if (strongBox && Build.VERSION.SDK_INT >= 28) b.setIsStrongBoxBacked(true)
            return KeyGenerator.getInstance(algorithm, PROVIDER).apply { init(b.build()) }.generateKey()
        }
        return if (strongBoxAvailable()) {
            try { gen(true) } catch (e: Exception) { gen(false) } // StrongBox refused this key type: use the TEE
        } else gen(false)
    }

    /** "StrongBox", "Trusted Execution Environment", "Software only" or "Unknown", from the key's own attestation-free KeyInfo. */
    fun securityLevel(alias: String): String {
        return try {
            val key = store().getKey(alias, null) as? SecretKey ?: return "Key not created yet"
            val info = SecretKeyFactory.getInstance(key.algorithm, PROVIDER).getKeySpec(key, KeyInfo::class.java) as KeyInfo
            if (Build.VERSION.SDK_INT >= 31) when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> "StrongBox (dedicated security chip)"
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT -> "Trusted Execution Environment (hardware-isolated)"
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> "Software only (no secure hardware reported)"
                else -> "Unknown"
            } else {
                @Suppress("DEPRECATION")
                if (info.isInsideSecureHardware) "Secure hardware (reported by Android)" else "Software only (no secure hardware reported)"
            }
        } catch (e: Exception) {
            "Could not be verified"
        }
    }

    fun isHardwareBacked(alias: String): Boolean = securityLevel(alias).let { it.startsWith("StrongBox") || it.startsWith("Trusted") || it.startsWith("Secure hardware") }
}

/** Encrypts small sensitive preference values (your name, family names) with a Keystore AES-GCM key. */
object SecretBox {
    private const val ALIAS = "moneylens_prefs_v1"
    private const val PREFIX = "enc1:"

    private fun key(): SecretKey = Keys.getOrCreate(ALIAS, KeyProperties.KEY_ALGORITHM_AES) {
        it.setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256)
    }

    fun isSealed(v: String) = v.startsWith(PREFIX)

    fun seal(plain: String): String = try {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())                     // Keystore generates a fresh random 96-bit IV
        PREFIX + Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    } catch (e: Exception) {
        plain // never lose the user's setting; Security Centre reports if the key is unusable
    }

    /** Opens a sealed value; values written by older versions (plaintext) are returned as-is. */
    fun openOrPlain(v: String?): String? {
        if (v == null || !isSealed(v)) return v
        return try {
            val raw = Base64.decode(v.removePrefix(PREFIX), Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw.copyOfRange(0, 12)))
            String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * App PIN. The stored verifier is HMAC-SHA256(Keystore key, PBKDF2(PIN, salt)). Because the HMAC
 * key cannot be exported from the phone, a copied settings file cannot be brute-forced offline;
 * on-device guessing is rate limited by [com.moneylens.core.security.LockPolicy.pinLockoutMs].
 */
object PinVault {
    private const val ALIAS = "moneylens_pin_hmac_v1"
    const val ITERATIONS = 120_000

    private fun hmacKey(): SecretKey = Keys.getOrCreate(ALIAS, KeyProperties.KEY_ALGORITHM_HMAC_SHA256) { it }

    fun derive(pin: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(pin, salt, iterations, 256)
        val stretched = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
        val mac = Mac.getInstance("HmacSHA256").apply { init(hmacKey()) }
        return mac.doFinal(stretched).also { stretched.fill(0) }
    }

    fun newRecord(pin: CharArray): Triple<String, String, Int> {
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val v = derive(pin, salt, ITERATIONS)
        return Triple(Base64.encodeToString(salt, Base64.NO_WRAP), Base64.encodeToString(v, Base64.NO_WRAP), ITERATIONS)
    }

    fun matches(pin: CharArray, saltB64: String, verifierB64: String, iterations: Int): Boolean {
        val expected = Base64.decode(verifierB64, Base64.NO_WRAP)
        val actual = derive(pin, Base64.decode(saltB64, Base64.NO_WRAP), iterations)
        return java.security.MessageDigest.isEqual(expected, actual) // constant-time comparison
    }

    fun keyLevel(): String = Keys.securityLevel(ALIAS)
}
