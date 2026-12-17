package com.moneylens.app.ui.screens

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.moneylens.app.data.BackupManager
import com.moneylens.app.data.FinanceRepository
import com.moneylens.app.data.Settings
import com.moneylens.app.di.AppGraph
import com.moneylens.app.security.LocalAuth
import com.moneylens.app.security.PinCreateDialog
import com.moneylens.app.security.SecurityInspector
import com.moneylens.app.security.lockTimeoutLabel
import com.moneylens.app.ui.components.AppCard
import com.moneylens.app.ui.components.SectionTitle
import com.moneylens.app.ui.components.fmtDayYear
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.core.security.BackupCrypto
import com.moneylens.core.security.LockPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class SecurityViewModel @Inject constructor(val repo: FinanceRepository, @ApplicationContext private val ctx: Context) : ViewModel() {
    private val graph = AppGraph.get(ctx)
    val settings = repo.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())
    val report = MutableStateFlow<List<SecurityInspector.Item>>(emptyList())
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val preview = MutableStateFlow<BackupManager.Preview?>(null)
    private var parsed: BackupManager.Parsed? = null
    private var pendingPass: CharArray? = null

    fun inspect() = viewModelScope.launch {
        withContext(Dispatchers.IO) { refreshSafety() }
        val s = graph.prefs.snapshot()
        report.value = withContext(Dispatchers.IO) { SecurityInspector.inspect(ctx, graph.db, s) }
    }

    fun holdPassphrase(p: CharArray) { pendingPass?.fill('\u0000'); pendingPass = p }
    fun clearPassphrase() { pendingPass?.fill('\u0000'); pendingPass = null; parsed = null; preview.value = null }

    /** Writes the encrypted backup, then proves it can be decrypted before calling it done. */
    fun writeBackup(uri: Uri) = viewModelScope.launch {
        val pass = pendingPass ?: return@launch
        busy.value = "Encrypting backup…"
        message.value = try {
            withContext(Dispatchers.IO) {
                val bytes = graph.backup.create(pass.copyOf())
                ctx.contentResolver.openOutputStream(uri, "w")?.use { it.write(bytes) } ?: error("Could not open the file")
                busy.value = "Verifying backup…"
                val back = readLimited(uri)
                val p = graph.backup.open(back, pass.copyOf())
                graph.prefs.setLastBackup(System.currentTimeMillis())
                "Encrypted backup saved and verified: ${p.preview.transactions} transactions, ${p.preview.accounts} accounts. Keep the passphrase safe: without it the backup cannot be opened by anyone, including you."
            }
        } catch (e: Exception) {
            "Backup failed. Nothing was changed. (${e.javaClass.simpleName})"
        } finally {
            busy.value = null
            clearPassphrase()
            inspect()
        }
    }

    /** Reads a chosen file, refusing anything larger than a backup can be. */
    private fun readLimited(uri: Uri): ByteArray = ctx.contentResolver.openInputStream(uri)?.use { inp ->
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024); var total = 0L
        while (true) {
            val n = inp.read(buf); if (n < 0) break
            total += n
            if (total > BackupCrypto.MAX_FILE_BYTES) throw BackupCrypto.TooLarge("This file is larger than any RupeeThread backup should be.")
            out.write(buf, 0, n)
        }
        out.toByteArray()
    } ?: error("Could not open the file")

    val safetyCopyCount = MutableStateFlow(0)
    val lastSafetyCopyAt = MutableStateFlow<Long?>(null)
    private fun refreshSafety() { val c = graph.backup.safetyCopies(); safetyCopyCount.value = c.size; lastSafetyCopyAt.value = c.firstOrNull()?.lastModified() }

    /** Copies the newest automatic safety copy to a file the user chooses. */
    fun exportSafetyCopy(uri: Uri) = viewModelScope.launch {
        message.value = try {
            withContext(Dispatchers.IO) {
                val f = graph.backup.safetyCopies().firstOrNull() ?: error("none")
                ctx.contentResolver.openOutputStream(uri, "w")?.use { it.write(f.readBytes()) } ?: error("Could not open the file")
            }
            "Safety copy saved. Open it with \"Restore from a backup\" and the passphrase of the backup you restored at the time."
        } catch (e: Exception) { "Could not save the safety copy (${e.javaClass.simpleName})." }
    }

    /** Decrypts and fully parses a backup for preview or verification. Never touches the database. */
    fun openBackup(uri: Uri, verifyOnly: Boolean) = viewModelScope.launch {
        val pass = pendingPass ?: return@launch
        busy.value = "Decrypting backup…"
        try {
            val p = withContext(Dispatchers.IO) {
                val bytes = readLimited(uri)
                graph.backup.open(bytes, pass.copyOf())
            }
            if (verifyOnly) {
                graph.prefs.setLastVerified(System.currentTimeMillis())
                message.value = "Backup verified: authentic and complete. ${p.preview.transactions} transactions, made ${p.preview.createdAt.take(10)}."
                clearPassphrase()
            } else {
                parsed = p
                preview.value = p.preview
            }
        } catch (e: BackupCrypto.BadPassphraseOrTampered) {
            message.value = e.message; clearPassphrase()
        } catch (e: BackupCrypto.NotABackup) {
            message.value = e.message; clearPassphrase()
        } catch (e: BackupCrypto.UnsupportedVersion) {
            message.value = e.message; clearPassphrase()
        } catch (e: BackupCrypto.TooLarge) {
            message.value = e.message; clearPassphrase()
        } catch (e: Exception) {
            message.value = "Could not read this backup (${e.javaClass.simpleName})."; clearPassphrase()
        } finally {
            busy.value = null
            inspect()
        }
    }

    fun restore() = viewModelScope.launch {
        val p = parsed ?: return@launch
        busy.value = "Restoring…"
        message.value = try {
            val n = withContext(Dispatchers.IO) { graph.backup.restore(p, pendingPass?.copyOf()) }
            "Restored $n transactions. Your previous data was replaced in one step. A safety copy of it was kept on this phone (encrypted with the same passphrase)."
        } catch (e: Exception) {
            "Restore failed and was rolled back: your previous data is unchanged. (${e.javaClass.simpleName})"
        } finally {
            busy.value = null
            clearPassphrase()
            refreshSafety()
            inspect()
        }
    }

    fun setTimeout(ms: Long) = viewModelScope.launch { graph.prefs.setLockTimeout(ms); inspect() }
    fun notificationAmounts(v: Boolean) = viewModelScope.launch { graph.prefs.setNotificationAmounts(v); inspect() }
    fun widgetAmounts(v: Boolean) = viewModelScope.launch { graph.prefs.setWidgetAmounts(v); com.moneylens.app.widget.SummaryWidgetUpdater.request(ctx); inspect() }
    fun removePin() = viewModelScope.launch { graph.prefs.clearPin(); inspect() }

    override fun onCleared() { clearPassphrase() }
}

@Composable
fun SecurityCentreScreen(back: () -> Unit, vm: SecurityViewModel = hiltViewModel()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val report by vm.report.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val preview by vm.preview.collectAsStateWithLifecycle()
    val auth = LocalAuth.current
    val fin = LocalFin.current
    var passDialog by remember { mutableStateOf<String?>(null) } // "create", "verify", "restore"
    var creatingPin by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.inspect() }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.writeBackup(uri) else vm.clearPassphrase()
    }
    val openForVerify = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.openBackup(uri, verifyOnly = true) else vm.clearPassphrase()
    }
    val safetyCount by vm.safetyCopyCount.collectAsStateWithLifecycle()
    val safetyAt by vm.lastSafetyCopyAt.collectAsStateWithLifecycle()
    val saveSafety = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportSafetyCopy(uri)
    }
    val openForRestore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.openBackup(uri, verifyOnly = false) else vm.clearPassphrase()
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        BackTitle("Security Centre", back)
        busy?.let { Text(it); LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp)) }
        msg?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 6.dp)) }

        SectionTitle("Status (checked on this phone)")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (report.isEmpty()) Text("Checking…", color = fin.muted)
                report.forEach { item ->
                    val (dot, color) = when (item.level) {
                        SecurityInspector.Level.VERIFIED -> "● Verified" to fin.income
                        SecurityInspector.Level.CONFIGURED -> "● Set" to fin.transfer
                        SecurityInspector.Level.WARNING -> "▲ Attention" to fin.warning
                        SecurityInspector.Level.FAILED -> "✕ Problem" to fin.expense
                        SecurityInspector.Level.INFO -> "○ Info" to fin.muted
                    }
                    Column {
                        Row { Text(item.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Text(dot, color = color, style = MaterialTheme.typography.labelMedium) }
                        Text(item.detail, style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    }
                }
                Text("\"Verified\" means measured on this phone just now. \"Set\" means a setting is on but there is nothing to measure.",
                    style = MaterialTheme.typography.bodySmall, color = fin.muted)
            }
        }

        SectionTitle("Encrypted backup")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("One file with everything: transactions, accounts, stored bank SMS (per your retention setting), rules, learned merchants, categories, history and settings. Protected by a passphrase you choose (AES-256-GCM, 600,000-round PBKDF2). Restores on any Android phone.",
                    style = MaterialTheme.typography.bodySmall)
                Text(s.lastBackupAt?.let { "Last backup: ${fmtDayYear(it)}" } ?: "No backup yet.", color = if (s.lastBackupAt == null) fin.warning else MaterialTheme.colorScheme.onSurface)
                Button(enabled = busy == null, onClick = { auth.require("Create encrypted backup") { passDialog = "create" } }, modifier = Modifier.fillMaxWidth()) { Text("Create encrypted backup") }
                OutlinedButton(enabled = busy == null, onClick = { passDialog = "verify" }, modifier = Modifier.fillMaxWidth()) { Text("Verify a backup file") }
                OutlinedButton(enabled = busy == null, onClick = { auth.require("Restore from backup") { passDialog = "restore" } }, modifier = Modifier.fillMaxWidth()) { Text("Restore from a backup…") }
                if (safetyCount > 0) {
                    Text("Safety copy: before each restore RupeeThread keeps an encrypted copy of the data it replaced (newest ${com.moneylens.app.data.BackupManager.SAFETY_KEEP} kept${safetyAt?.let { ", latest " + fmtDayYear(it) } ?: ""}).",
                        style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    TextButton(enabled = busy == null, onClick = { auth.require("Save safety copy") { saveSafety.launch("RupeeThread_SafetyCopy_${java.time.LocalDate.now()}.mlbackup") } }) { Text("Save latest safety copy…") }
                }
            }
        }

        SectionTitle("Lock")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lock after leaving the app", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LockPolicy.timeoutChoicesMs.forEach { t ->
                        FilterChip(s.lockTimeoutMs == t, { auth.require("Change auto-lock") { vm.setTimeout(t) } }, { Text(lockTimeoutLabel(t)) })
                    }
                }
                OutlinedButton(onClick = { auth.require(if (s.pinConfigured) "Change app PIN" else "Create app PIN") { creatingPin = true } }) {
                    Text(if (s.pinConfigured) "Change app PIN" else "Create app PIN")
                }
                if (s.pinConfigured) {
                    // Never allow removing the only way to unlock the app.
                    val canRemove = LockPolicy.canRemovePin(context.getSystemService(android.app.KeyguardManager::class.java)?.isDeviceSecure == true)
                    TextButton(enabled = canRemove, onClick = { auth.require("Remove app PIN") { vm.removePin() } }) { Text("Remove app PIN") }
                    if (!canRemove) Text("The app PIN is your only unlock method because this phone has no screen lock, so it can't be removed.", style = MaterialTheme.typography.bodySmall)
                }
                ToggleRow("Show amounts in notifications", s.notificationShowAmounts) { v ->
                    if (v) auth.require("Show amounts in notifications") { vm.notificationAmounts(true) } else vm.notificationAmounts(false)
                }
                ToggleRow("Show amounts on the home-screen widget", s.widgetShowAmounts) { v ->
                    if (v) auth.require("Show amounts on the widget") { vm.widgetAmounts(true) } else vm.widgetAmounts(false)
                }
            }
        }
        Spacer(Modifier.height(40.dp))
    }

    passDialog?.let { mode ->
        PassphraseDialog(confirm = mode == "create", title = when (mode) { "create" -> "Backup passphrase"; "verify" -> "Passphrase for this backup"; else -> "Passphrase for this backup" },
            onDismiss = { passDialog = null }) { pass ->
            passDialog = null
            vm.holdPassphrase(pass)
            when (mode) {
                "create" -> createDoc.launch("RupeeThread_Backup_${java.time.LocalDate.now()}.mlbackup")
                "verify" -> openForVerify.launch(arrayOf("*/*"))
                else -> openForRestore.launch(arrayOf("*/*"))
            }
        }
    }
    preview?.let { p ->
        AlertDialog(onDismissRequest = { vm.clearPassphrase() },
            title = { Text("Restore this backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Made ${p.createdAt.take(10)} by ${p.madeBy} ${p.appVersion}")
                    if (p.legacyMoneyLens) Text("This backup was made by MoneyLens, this app's earlier name. It is the same app and the same encryption: it restores normally, and you don't need to make new backups because of the rename.",
                        style = MaterialTheme.typography.bodySmall, color = LocalFin.current.muted)
                    Text("${p.transactions} transactions" + (if (p.firstDate != null && p.lastDate != null) " (${fmtDayYear(p.firstDate)} to ${fmtDayYear(p.lastDate)})" else ""))
                    Text("${p.accounts} accounts, ${p.sources} message records (${p.smsTexts} with text), ${p.rules} rules, ${p.overrides} learned merchants, ${p.categories} custom categories, ${p.auditEntries} history entries")
                    Spacer(Modifier.height(6.dp))
                    Text("This REPLACES all RupeeThread data on this phone. It happens in one step: if anything goes wrong, nothing changes. An encrypted safety copy of the current data is kept first, using the passphrase you just entered.",
                        color = fin.warning, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { TextButton(onClick = { auth.require("Replace data with backup") { vm.restore() } }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { vm.clearPassphrase() }) { Text("Cancel") } })
    }
    if (creatingPin) PinCreateDialog(AppGraph.get(context).prefs) { creatingPin = false; vm.inspect() }
}

@Composable
private fun PassphraseDialog(confirm: Boolean, title: String, onDismiss: () -> Unit, onOk: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (confirm) Text("At least 10 characters. A short sentence works well. If you forget it, the backup cannot be recovered by anyone.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(a, { a = it }, label = { Text("Passphrase") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (confirm) OutlinedTextField(b, { b = it }, label = { Text("Repeat passphrase") }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (confirm && a.isNotEmpty()) {
                    val st = BackupCrypto.passphraseStrength(a.toCharArray())
                    Text("Strength: ${st.label}" + if (st != BackupCrypto.Strength.STRONG) ". Longer is stronger: four or more unrelated words work well." else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (st == BackupCrypto.Strength.WEAK) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                err?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val problem = if (confirm) BackupCrypto.passphraseProblem(a.toCharArray()) else null
                when {
                    problem != null -> { err = problem }
                    confirm && a != b -> { err = "The passphrases do not match." }
                    a.isEmpty() -> { err = "Enter the passphrase." }
                    else -> { val chars = a.toCharArray(); a = ""; b = ""; onOk(chars) }
                }
            }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
