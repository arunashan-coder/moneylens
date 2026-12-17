package com.moneylens.core.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable encrypted backup container (.mlbackup). Independent of any phone's hardware key, so it
 * can be restored on a new device with the user's passphrase alone.
 *
 * Layout (big-endian):
 *   magic "MLBK" | u16 formatVersion | u16 kdfId (1 = PBKDF2-HMAC-SHA256) | u32 iterations
 *   | u8 saltLen | salt | u8 nonceLen | nonce | u32 metaLen | meta (UTF-8 JSON, not secret)
 *   | ciphertext (AES-256-GCM, 128-bit tag)
 * Everything before the ciphertext is bound as GCM additional authenticated data, so altering the
 * header, parameters or metadata is detected exactly like altering the encrypted body.
 */
object BackupCrypto {
    private val MAGIC = byteArrayOf('M'.code.toByte(), 'L'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    const val FORMAT_VERSION = 1
    private const val KDF_PBKDF2_SHA256 = 1
    /** OWASP's current guidance for PBKDF2-HMAC-SHA256 is 600,000 iterations. */
    const val DEFAULT_ITERATIONS = 600_000
    const val MIN_ITERATIONS = 100_000
    const val MIN_PASSPHRASE = 10
    /** Largest backup file accepted (encrypted size). */
    const val MAX_FILE_BYTES = 64L * 1024 * 1024
    /** Largest decompressed content accepted: stops "zip bomb" files from exhausting memory. */
    const val MAX_PLAIN_BYTES = 256L * 1024 * 1024

    class BadPassphraseOrTampered : Exception("The passphrase is wrong, or the backup file has been altered or damaged.")
    class NotABackup(msg: String) : Exception(msg)
    class UnsupportedVersion(v: Int) : Exception("This backup was made by a newer RupeeThread (format $v). Update the app first.")
    class TooLarge(msg: String) : Exception(msg)

    enum class Strength(val label: String) { WEAK("Weak"), FAIR("Fair"), STRONG("Strong") }

    /** Rough strength guide shown while typing. Length (and several words) matters more than symbols. */
    fun passphraseStrength(p: CharArray): Strength {
        if (passphraseProblem(p) != null) return Strength.WEAK
        var words = 0; var inWord = false
        for (ch in p) { if (ch.isWhitespace()) inWord = false else if (!inWord) { words++; inWord = true } }
        val classes = listOf(p.any { it.isLowerCase() }, p.any { it.isUpperCase() }, p.any { it.isDigit() }, p.any { !it.isLetterOrDigit() && !it.isWhitespace() }).count { it }
        val allDigits = p.all { it.isDigit() }
        return when {
            allDigits -> if (p.size >= 16) Strength.FAIR else Strength.WEAK
            p.size >= 20 && words >= 4 -> Strength.STRONG
            p.size >= 16 && classes >= 3 -> Strength.STRONG
            p.size >= 12 && classes >= 2 -> Strength.FAIR
            words >= 3 -> Strength.FAIR
            else -> Strength.WEAK
        }
    }

    data class Header(val formatVersion: Int, val iterations: Int, val meta: String)

    fun passphraseProblem(p: CharArray): String? = when {
        p.size < MIN_PASSPHRASE -> "Use at least $MIN_PASSPHRASE characters"
        p.toSet().size < 4 -> "Too repetitive; mix more characters"
        else -> null
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun encrypt(plain: ByteArray, passphrase: CharArray, meta: String, iterations: Int = DEFAULT_ITERATIONS, random: SecureRandom = SecureRandom()): ByteArray {
        require(iterations >= 1)
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val nonce = ByteArray(12).also { random.nextBytes(it) }      // fresh random nonce per backup; key is unique per salt too
        val header = ByteArrayOutputStream().also { bos ->
            DataOutputStream(bos).use { d ->
                d.write(MAGIC); d.writeShort(FORMAT_VERSION); d.writeShort(KDF_PBKDF2_SHA256); d.writeInt(iterations)
                d.writeByte(salt.size); d.write(salt); d.writeByte(nonce.size); d.write(nonce)
                val m = meta.toByteArray(Charsets.UTF_8); d.writeInt(m.size); d.write(m)
            }
        }.toByteArray()
        val key = deriveKey(passphrase, salt, iterations)
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            c.updateAAD(header)
            val compressed = ByteArrayOutputStream().also { b -> GZIPOutputStream(b).use { it.write(plain) } }.toByteArray()
            return header + c.doFinal(compressed)
        } finally {
            key.fill(0)
        }
    }

    /** Reads only the unencrypted header (format, cost, metadata) for a restore preview before decryption. */
    fun readHeader(file: ByteArray): Header {
        val p = parse(file)
        return Header(p.version, p.iterations, p.meta)
    }

    fun decrypt(file: ByteArray, passphrase: CharArray, maxPlainBytes: Long = MAX_PLAIN_BYTES): ByteArray {
        if (file.size > MAX_FILE_BYTES) throw TooLarge("This file is larger than any RupeeThread backup should be.")
        val p = parse(file)
        val key = deriveKey(passphrase, p.salt, p.iterations)
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, p.nonce))
            c.updateAAD(file, 0, p.headerLen)
            val compressed = try {
                c.doFinal(file, p.headerLen, file.size - p.headerLen)
            } catch (e: AEADBadTagException) {
                throw BadPassphraseOrTampered()
            }
            return gunzipLimited(compressed, maxPlainBytes)
        } finally {
            key.fill(0)
        }
    }

    /** Decompresses with a hard size limit; a damaged stream is reported as a damaged backup. */
    private fun gunzipLimited(data: ByteArray, max: Long): ByteArray {
        val out = ByteArrayOutputStream()
        try {
            GZIPInputStream(ByteArrayInputStream(data)).use { inp ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > max) throw TooLarge("The backup expands to more than ${max / (1024 * 1024)} MB, so it was not opened.")
                    out.write(buf, 0, n)
                }
            }
        } catch (e: java.util.zip.ZipException) {
            throw NotABackup("The backup content is damaged.")
        } catch (e: java.io.EOFException) {
            throw NotABackup("The backup content is incomplete.")
        }
        return out.toByteArray()
    }

    private class Parsed(val version: Int, val iterations: Int, val salt: ByteArray, val nonce: ByteArray, val meta: String, val headerLen: Int)

    private fun parse(file: ByteArray): Parsed {
        if (file.size < 4 + 2 + 2 + 4 + 1 + 1 + 4 + 16 || !file.copyOfRange(0, 4).contentEquals(MAGIC)) throw NotABackup("This is not a RupeeThread backup file.")
        try {
            val d = DataInputStream(ByteArrayInputStream(file))
            d.skipBytes(4)
            val version = d.readUnsignedShort()
            if (version > FORMAT_VERSION) throw UnsupportedVersion(version)
            val kdf = d.readUnsignedShort()
            if (kdf != KDF_PBKDF2_SHA256) throw NotABackup("Unknown key-derivation method.")
            val iterations = d.readInt()
            if (iterations < MIN_ITERATIONS || iterations > 50_000_000) throw NotABackup("Backup parameters are out of range (file may be altered).")
            val salt = ByteArray(d.readUnsignedByte()).also { d.readFully(it) }
            val nonce = ByteArray(d.readUnsignedByte()).also { d.readFully(it) }
            if (salt.size < 16 || nonce.size != 12) throw NotABackup("Backup parameters are invalid (file may be altered).")
            val metaLen = d.readInt()
            if (metaLen < 0 || metaLen > 64 * 1024) throw NotABackup("Backup header is invalid.")
            val meta = ByteArray(metaLen).also { d.readFully(it) }
            val headerLen = 4 + 2 + 2 + 4 + 1 + salt.size + 1 + nonce.size + 4 + metaLen
            return Parsed(version, iterations, salt, nonce, String(meta, Charsets.UTF_8), headerLen)
        } catch (e: java.io.EOFException) {
            throw NotABackup("The backup file is incomplete or damaged.")
        }
    }
}
