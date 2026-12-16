package com.moneylens.app.data

import androidx.room.withTransaction
import com.moneylens.app.BuildConfig
import com.moneylens.core.security.BackupCrypto
import org.json.JSONArray
import org.json.JSONObject

/**
 * Portable encrypted backup (.mlbackup) and transactional restore.
 * The file is protected by a passphrase the user chooses (PBKDF2-HMAC-SHA256 + AES-256-GCM, see
 * [BackupCrypto]); it does not depend on this phone's hardware key, so it restores on a new phone.
 * Restore replaces everything inside ONE database transaction: if anything fails (bad file, crash,
 * power loss) the database is left exactly as it was before.
 */
class BackupManager(private val db: AppDatabase, private val prefs: Prefs) {

    companion object {
        const val DB_VERSION = 1
        const val PAYLOAD_FORMAT = "moneylens-backup"
    }

    data class Preview(
        val createdAt: String, val appVersion: String, val dbVersion: Int,
        val transactions: Int, val accounts: Int, val sources: Int, val smsTexts: Int,
        val rules: Int, val overrides: Int, val categories: Int, val auditEntries: Int,
        val firstDate: Long?, val lastDate: Long?,
    )

    class Parsed internal constructor(val preview: Preview, internal val root: JSONObject)

    // ------------------------------------------------------------------ create

    suspend fun create(passphrase: CharArray, iterations: Int = BackupCrypto.DEFAULT_ITERATIONS): ByteArray {
        val s = prefs.snapshot()
        val root = JSONObject()
        root.put("format", PAYLOAD_FORMAT)
        root.put("formatVersion", BackupCrypto.FORMAT_VERSION)
        root.put("dbVersion", DB_VERSION)
        root.put("createdAt", java.time.Instant.now().toString())
        root.put("appVersion", BuildConfig.VERSION_NAME)
        root.put("settings", JSONObject().apply {
            put("ownerNames", JSONArray(s.ownerNames)); put("familyNames", JSONArray(s.familyNames))
            put("countFamilyAsExpense", s.countFamilyAsExpense); put("keepSmsText", s.keepSmsText)
            put("notifyNewTransactions", s.notifyNewTransactions); put("privacyMode", s.privacyMode)
            put("screenshotProtection", s.screenshotProtection); put("lockTimeoutMs", s.lockTimeoutMs)
            put("notificationShowAmounts", s.notificationShowAmounts); put("widgetShowAmounts", s.widgetShowAmounts)
        })
        root.put("accounts", JSONArray().apply { db.accounts().all().forEach { put(Codec.account(it)) } })
        root.put("transactions", JSONArray().apply { db.transactions().all().forEach { put(Codec.txn(it)) } })
        root.put("sources", JSONArray().apply { db.sources().all().forEach { put(Codec.source(it)) } })
        root.put("overrides", JSONArray().apply { db.knowledge().overrides().forEach { put(Codec.override(it)) } })
        root.put("rules", JSONArray().apply { db.knowledge().rules().forEach { put(Codec.rule(it)) } })
        root.put("categories", JSONArray().apply { db.knowledge().categories().forEach { put(Codec.category(it)) } })
        root.put("audit", JSONArray().apply { db.logs().allAudit().forEach { put(Codec.audit(it)) } })
        // Only non-sensitive facts go in the readable header.
        val meta = JSONObject().put("app", "MoneyLens").put("formatVersion", BackupCrypto.FORMAT_VERSION).put("dbVersion", DB_VERSION)
            .put("createdAt", java.time.LocalDate.now().toString()).toString()
        return BackupCrypto.encrypt(root.toString().toByteArray(Charsets.UTF_8), passphrase, meta, iterations)
    }

    // ------------------------------------------------------------------ read / verify

    /** Decrypts, authenticates and fully parses the backup without touching the database. */
    fun open(file: ByteArray, passphrase: CharArray): Parsed {
        val plain = BackupCrypto.decrypt(file, passphrase)
        val root = JSONObject(String(plain, Charsets.UTF_8))
        if (root.optString("format") != PAYLOAD_FORMAT) throw BackupCrypto.NotABackup("Not a MoneyLens backup.")
        val dbv = root.optInt("dbVersion", -1)
        if (dbv < 1 || dbv > DB_VERSION) throw BackupCrypto.UnsupportedVersion(dbv)
        // Parse every record now so a malformed backup fails here, before restore starts.
        val txns = arr(root, "transactions").map { Codec.txn(it) }
        arr(root, "accounts").forEach { Codec.account(it) }
        val sources = arr(root, "sources").map { Codec.source(it) }
        arr(root, "overrides").forEach { Codec.override(it) }
        arr(root, "rules").forEach { Codec.rule(it) }
        arr(root, "categories").forEach { Codec.category(it) }
        arr(root, "audit").forEach { Codec.audit(it) }
        val preview = Preview(
            createdAt = root.optString("createdAt"), appVersion = root.optString("appVersion"), dbVersion = dbv,
            transactions = txns.size, accounts = root.getJSONArray("accounts").length(), sources = sources.size,
            smsTexts = sources.count { it.body != null }, rules = root.getJSONArray("rules").length(),
            overrides = root.getJSONArray("overrides").length(), categories = root.getJSONArray("categories").length(),
            auditEntries = root.getJSONArray("audit").length(),
            firstDate = txns.minOfOrNull { it.txnTime }, lastDate = txns.maxOfOrNull { it.txnTime },
        )
        return Parsed(preview, root)
    }

    private fun arr(root: JSONObject, key: String): List<JSONObject> {
        val a = root.getJSONArray(key)
        return (0 until a.length()).map { a.getJSONObject(it) }
    }

    // ------------------------------------------------------------------ restore

    /** Replaces all MoneyLens data with the backup's, atomically. Returns the number of transactions restored. */
    suspend fun restore(parsed: Parsed): Int {
        val r = parsed.root
        val accounts = arr(r, "accounts").map { Codec.account(it) }
        val txns = arr(r, "transactions").map { Codec.txn(it) }
        val sources = arr(r, "sources").map { Codec.source(it) }
        val overrides = arr(r, "overrides").map { Codec.override(it) }
        val rules = arr(r, "rules").map { Codec.rule(it) }
        val cats = arr(r, "categories").map { Codec.category(it) }
        val audit = arr(r, "audit").map { Codec.audit(it) }
        db.withTransaction {
            db.transactions().deleteAll(); db.sources().deleteAll(); db.accounts().deleteAll()
            db.knowledge().deleteAllOverrides(); db.knowledge().deleteAllRules(); db.knowledge().deleteAllCategories()
            db.logs().deleteAllAudit()
            db.accounts().insertAll(accounts)
            db.transactions().insertAll(txns)
            db.sources().insertAll(sources)
            db.knowledge().insertOverrides(overrides)
            db.knowledge().insertRules(rules)
            db.knowledge().insertCategories(cats)
            db.logs().insertAudit(audit + AuditEntity(transactionId = null, action = "RESTORED",
                detail = "Restored ${txns.size} transactions from a backup made ${r.optString("createdAt")}", at = System.currentTimeMillis()))
        }
        val st = r.optJSONObject("settings")
        if (st != null) {
            fun list(k: String) = st.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            prefs.setOwnerNames(list("ownerNames")); prefs.setFamilyNames(list("familyNames"))
            prefs.setCountFamilyAsExpense(st.optBoolean("countFamilyAsExpense", false))
            prefs.setKeepSmsText(st.optBoolean("keepSmsText", true))
            prefs.setNotify(st.optBoolean("notifyNewTransactions", true))
            prefs.setPrivacyMode(st.optBoolean("privacyMode", false))
            prefs.setScreenshotProtection(st.optBoolean("screenshotProtection", true))
            prefs.setLockTimeout(st.optLong("lockTimeoutMs", 60_000L))
            prefs.setNotificationAmounts(st.optBoolean("notificationShowAmounts", false))
            prefs.setWidgetAmounts(st.optBoolean("widgetShowAmounts", false))
        }
        prefs.setOnboardingDone(true)
        DataEvents.bump()
        return txns.size
    }
}

/** Field-by-field JSON mapping (no reflection, so R8/obfuscation cannot break it). */
internal object Codec {
    private fun JSONObject.str(k: String): String? = if (isNull(k) || !has(k)) null else getString(k)
    private fun JSONObject.lng(k: String): Long? = if (isNull(k) || !has(k)) null else getLong(k)
    private fun JSONObject.nn(k: String, v: Any?): JSONObject = put(k, v ?: JSONObject.NULL)

    fun account(a: AccountEntity) = JSONObject().put("id", a.id).put("institution", a.institution).put("mask", a.mask).put("type", a.type)
        .nn("displayName", a.displayName).nn("lastBalanceMinor", a.lastBalanceMinor).nn("lastBalanceAt", a.lastBalanceAt)
        .nn("availableCreditMinor", a.availableCreditMinor).put("firstSeen", a.firstSeen).put("lastSeen", a.lastSeen)
        .put("userConfirmedType", a.userConfirmedType).put("isDemo", a.isDemo)

    fun account(o: JSONObject) = AccountEntity(o.getLong("id"), o.getString("institution"), o.getString("mask"), o.getString("type"),
        o.str("displayName"), o.lng("lastBalanceMinor"), o.lng("lastBalanceAt"), o.lng("availableCreditMinor"), o.getLong("firstSeen"),
        o.getLong("lastSeen"), o.optBoolean("userConfirmedType"), o.optBoolean("isDemo"))

    fun txn(t: TransactionEntity) = JSONObject().put("id", t.id).nn("accountId", t.accountId).nn("institution", t.institution)
        .nn("accountMask", t.accountMask).put("accountType", t.accountType).put("amountMinor", t.amountMinor).put("currency", t.currency)
        .put("direction", t.direction).put("method", t.method).put("eventType", t.eventType).put("categoryId", t.categoryId)
        .nn("merchantRaw", t.merchantRaw).nn("merchantKey", t.merchantKey).nn("merchantName", t.merchantName)
        .put("counterpartyType", t.counterpartyType).nn("upiId", t.upiId).nn("reference", t.reference).put("txnTime", t.txnTime)
        .put("receivedAt", t.receivedAt).nn("balanceMinor", t.balanceMinor).put("status", t.status).put("confidence", t.confidence)
        .put("explanation", t.explanation).nn("reviewReason", t.reviewReason).nn("linkedId", t.linkedId).nn("linkType", t.linkType)
        .put("isLinkedDuplicate", t.isLinkedDuplicate).put("excluded", t.excluded).nn("notes", t.notes).put("tags", t.tags)
        .nn("context", t.context).put("userEdited", t.userEdited).put("source", t.source).put("isDemo", t.isDemo)
        .nn("senderId", t.senderId).put("parserVersion", t.parserVersion).put("createdAt", t.createdAt).put("updatedAt", t.updatedAt)

    fun txn(o: JSONObject) = TransactionEntity(
        id = o.getLong("id"), accountId = o.lng("accountId"), institution = o.str("institution"), accountMask = o.str("accountMask"),
        accountType = o.getString("accountType"), amountMinor = o.getLong("amountMinor"), currency = o.getString("currency"),
        direction = o.getString("direction").also { require(it == "DEBIT" || it == "CREDIT") { "bad direction" } },
        method = o.getString("method"), eventType = o.getString("eventType"), categoryId = o.getString("categoryId"),
        merchantRaw = o.str("merchantRaw"), merchantKey = o.str("merchantKey"), merchantName = o.str("merchantName"),
        counterpartyType = o.getString("counterpartyType"), upiId = o.str("upiId"), reference = o.str("reference"),
        txnTime = o.getLong("txnTime"), receivedAt = o.getLong("receivedAt"), balanceMinor = o.lng("balanceMinor"),
        status = o.getString("status"), confidence = o.getInt("confidence"), explanation = o.getString("explanation"),
        reviewReason = o.str("reviewReason"), linkedId = o.lng("linkedId"), linkType = o.str("linkType"),
        isLinkedDuplicate = o.getBoolean("isLinkedDuplicate"), excluded = o.getBoolean("excluded"), notes = o.str("notes"),
        tags = o.optString("tags", ""), context = o.str("context"), userEdited = o.getBoolean("userEdited"), source = o.getString("source"),
        isDemo = o.optBoolean("isDemo"), senderId = o.str("senderId"), parserVersion = o.optInt("parserVersion"),
        createdAt = o.getLong("createdAt"), updatedAt = o.getLong("updatedAt"),
    )

    fun source(m: SourceMessageEntity) = JSONObject().put("id", m.id).put("fingerprint", m.fingerprint).nn("contentHash", m.contentHash)
        .nn("sender", m.sender).put("receivedAt", m.receivedAt).put("kind", m.kind).nn("body", m.body).put("status", m.status)
        .put("parserVersion", m.parserVersion).nn("transactionId", m.transactionId).nn("note", m.note).put("origin", m.origin)
        .put("createdAt", m.createdAt)

    fun source(o: JSONObject) = SourceMessageEntity(o.getLong("id"), o.getString("fingerprint"), o.str("contentHash"), o.str("sender"),
        o.getLong("receivedAt"), o.getString("kind"), o.str("body"), o.getString("status"), o.optInt("parserVersion"), o.lng("transactionId"),
        o.str("note"), o.getString("origin"), o.getLong("createdAt"))

    fun override(v: MerchantOverrideEntity) = JSONObject().put("merchantKey", v.merchantKey).nn("displayName", v.displayName)
        .nn("categoryId", v.categoryId).nn("eventType", v.eventType).put("createdAt", v.createdAt)

    fun override(o: JSONObject) = MerchantOverrideEntity(o.getString("merchantKey"), o.str("displayName"), o.str("categoryId"), o.str("eventType"), o.getLong("createdAt"))

    fun rule(r: RuleEntity) = JSONObject().put("id", r.id).put("name", r.name).put("priority", r.priority).put("conditions", r.conditions)
        .nn("categoryId", r.categoryId).nn("eventType", r.eventType).nn("renameMerchant", r.renameMerchant).nn("context", r.context)
        .put("tags", r.tags).put("flagForReview", r.flagForReview).put("enabled", r.enabled).put("createdAt", r.createdAt)

    fun rule(o: JSONObject) = RuleEntity(o.getLong("id"), o.getString("name"), o.getInt("priority"), o.getString("conditions"), o.str("categoryId"),
        o.str("eventType"), o.str("renameMerchant"), o.str("context"), o.optString("tags", ""), o.getBoolean("flagForReview"), o.getBoolean("enabled"), o.getLong("createdAt"))

    fun category(c: CustomCategoryEntity) = JSONObject().put("id", c.id).put("name", c.name).put("parentId", c.parentId)
    fun category(o: JSONObject) = CustomCategoryEntity(o.getString("id"), o.getString("name"), o.getString("parentId"))

    fun audit(a: AuditEntity) = JSONObject().put("id", a.id).nn("transactionId", a.transactionId).put("action", a.action).put("detail", a.detail).put("at", a.at)
    fun audit(o: JSONObject) = AuditEntity(o.getLong("id"), o.lng("transactionId"), o.getString("action"), o.getString("detail"), o.getLong("at"))
}
