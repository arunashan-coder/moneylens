package com.moneylens.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.moneylens.app.ui.ImportViewModel
import com.moneylens.app.ui.SettingsViewModel
import com.moneylens.app.ui.components.AppCard
import com.moneylens.app.ui.components.SectionTitle
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.core.Categories
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// ============================================================ Settings
@Composable
fun SettingsScreen(back: () -> Unit, open: (String) -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val rules by vm.rules.collectAsStateWithLifecycle()
    val overrides by vm.overrides.collectAsStateWithLifecycle()
    val fin = LocalFin.current
    var owners by remember(s.ownerNames) { mutableStateOf(s.ownerNames.joinToString(", ")) }
    var family by remember(s.familyNames) { mutableStateOf(s.familyNames.joinToString(", ")) }
    var confirmDelete by remember { mutableStateOf(false) }
    val stamp = LocalDate.now().format(DateTimeFormatter.ISO_DATE)
    val auth = com.moneylens.app.security.LocalAuth.current
    val exporting by vm.exporting.collectAsStateWithLifecycle()
    var exportDialog by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<SettingsViewModel.ExportFormat, com.moneylens.app.data.FinanceRepository.ExportOptions>?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val p = pending
        if (uri != null && p != null) vm.export(uri, p.first, p.second)
        pending = null
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        BackTitle("Settings", back)
        msg?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 6.dp)) }

        SectionTitle("People")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your name as banks write it. Money sent to these names is treated as a transfer between your own accounts.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
                OutlinedTextField(owners, { owners = it }, label = { Text("Your name(s), comma separated") }, modifier = Modifier.fillMaxWidth())
                Text("Family members. Payments to them are shown as household transfers, separate from your own spending.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
                OutlinedTextField(family, { family = it }, label = { Text("Family names, comma separated") }, modifier = Modifier.fillMaxWidth())
                ToggleRow("Count family transfers as household spending", s.countFamilyAsExpense) { vm.familyAsExpense(it) }
                Button(onClick = { vm.owners(owners); vm.family(family) }) { Text("Save names") }
                Text("Names apply to new transactions. To re-label older ones, open them and change the nature.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
            }
        }

        SectionTitle("Security and privacy")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                OutlinedButton(onClick = { open("security") }, modifier = Modifier.fillMaxWidth()) { Text("Security Centre, lock settings and encrypted backup") }
                // Turning a protection OFF needs fresh authentication; turning it ON never does.
                ToggleRow("Block screenshots and screen recording", s.screenshotProtection) { v ->
                    if (v) vm.secure(true) else auth.require("Turn off screenshot protection") { vm.secure(false) }
                }
                ToggleRow("Privacy mode (hide amounts in the app)", s.privacyMode) { v ->
                    if (v) vm.privacy(true) else auth.require("Show amounts") { vm.privacy(false) }
                }
                ToggleRow("Notify me of new transactions", s.notifyNewTransactions) { vm.notify(it) }
                ToggleRow("Keep a redacted copy of financial SMS text", s.keepSmsText) { v ->
                    if (v) vm.keepText(true) else auth.require("Erase stored SMS text") { vm.keepText(false) }
                }
                Text("Turning that off also erases stored SMS text. OTPs and personal messages are never stored either way.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
                Text("This build has no internet permission: it cannot send your data anywhere. See the Security Centre for what has been verified on this phone.",
                    style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(top = 8.dp))
            }
        }

        SectionTitle("Learned merchants and rules")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                if (overrides.isEmpty() && rules.isEmpty()) Text("None yet. When you change a category and choose \"remember\", it appears here.", color = fin.muted)
                overrides.forEach { o ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${o.displayName ?: o.merchantKey} → ${Categories.name(o.categoryId)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { vm.deleteOverride(o.merchantKey) }) { Text("Forget") }
                    }
                }
                rules.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rule: ${r.name} → ${Categories.name(r.categoryId)}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { vm.deleteRule(r.id) }) { Text("Delete") }
                    }
                }
            }
        }

        SectionTitle("Your data")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("For a safe copy of everything, use an encrypted backup (Security Centre). Exports below are readable files for analysis.",
                    style = MaterialTheme.typography.bodySmall, color = fin.muted)
                OutlinedButton(onClick = { exportDialog = true }, enabled = exporting == null, modifier = Modifier.fillMaxWidth()) {
                    Text(exporting ?: "Export for analysis (unencrypted)…")
                }
                OutlinedButton(onClick = { open("import") }) { Text("Import SMS history") }
                OutlinedButton(onClick = { open("diagnostics") }) { Text("Sync health") }
                OutlinedButton(onClick = { open("review") }) { Text("Review centre") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.loadDemo() }) { Text("Add demo data") }
                    OutlinedButton(onClick = { vm.removeDemo() }) { Text("Remove demo data") }
                }
                TextButton(onClick = { confirmDelete = true }) { Text("Delete all MoneyLens data", color = fin.expense) }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Delete everything?") },
        text = { Text("All transactions, accounts, rules and settings stored by MoneyLens on this phone will be erased. Your SMS inbox is not touched. This cannot be undone.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; auth.require("Delete all MoneyLens data") { vm.deleteAll() } }) { Text("Delete", color = fin.expense) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    if (exportDialog) ExportDialog(onDismiss = { exportDialog = false }) { format, opts ->
        exportDialog = false
        auth.require("Export unencrypted data") {
            pending = format to opts
            exportLauncher.launch("MoneyLens-$stamp.${format.ext}")
        }
    }
}

/** Plaintext export: explicit choices, minimal by default, explicit acknowledgement. */
@Composable
private fun ExportDialog(onDismiss: () -> Unit, onExport: (SettingsViewModel.ExportFormat, com.moneylens.app.data.FinanceRepository.ExportOptions) -> Unit) {
    var format by remember { mutableStateOf(SettingsViewModel.ExportFormat.EXCEL) }
    var period by remember { mutableStateOf(com.moneylens.core.Period.LIFETIME) }
    var sms by remember { mutableStateOf(false) }
    var ids by remember { mutableStateOf(false) }
    var inbox by remember { mutableStateOf(false) }
    var ack by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Export for analysis") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Format", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsViewModel.ExportFormat.values().forEach { f -> FilterChip(format == f, { format = f }, { Text(f.label) }) }
                }
                Text("Period", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(com.moneylens.core.Period.LIFETIME, com.moneylens.core.Period.FINANCIAL_YEAR, com.moneylens.core.Period.LAST_6_MONTHS)
                        .forEach { p -> FilterChip(period == p, { period = p }, { Text(if (p == com.moneylens.core.Period.LIFETIME) "All" else p.label) }) }
                }
                ToggleRow("Include bank SMS text", sms) { sms = it; if (!it) inbox = false }
                ToggleRow("Include references, UPI IDs and account digits", ids) { ids = it }
                if (format == SettingsViewModel.ExportFormat.EXCEL && sms) ToggleRow("Add inbox audit sheet (every bank/business SMS on the phone; personal messages never included, OTPs hidden)", inbox) { inbox = it }
                Text("Text that could act as a spreadsheet formula is neutralised.", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(ack, { ack = it })
                    Text("I understand this file is NOT encrypted. Once saved outside MoneyLens, it is not protected by the app lock.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = ack, onClick = {
                onExport(format, com.moneylens.app.data.FinanceRepository.ExportOptions(
                    range = if (period == com.moneylens.core.Period.LIFETIME) null else period.range(),
                    includeSmsText = sms, includeIdentifiers = ids, includeInboxAudit = inbox && sms))
            }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}

// ============================================================ Historical import
private val importChoices = listOf("30 days" to 30L, "90 days" to 90L, "6 months" to 182L, "1 year" to 365L, "2 years" to 730L, "Everything" to -1L)

@Composable
fun ImportPanel(vm: ImportViewModel, onFinished: (() -> Unit)? = null) {
    val work by vm.work.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var choice by rememberSaveable { mutableStateOf(2) }
    val info = work.firstOrNull()
    val fin = LocalFin.current
    val running = info?.state == WorkInfo.State.RUNNING || info?.state == WorkInfo.State.ENQUEUED
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("How far back should MoneyLens read your bank messages?", style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            importChoices.take(3).forEachIndexed { i, (label, _) -> FilterChip(choice == i, { choice = i }, { Text(label) }, enabled = !running) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            importChoices.drop(3).forEachIndexed { j, (label, _) -> val i = j + 3; FilterChip(choice == i, { choice = i }, { Text(label) }, enabled = !running) }
        }
        if (running) {
            val done = info?.progress?.getInt("done", 0) ?: 0
            val total = info?.progress?.getInt("total", 0) ?: 0
            val created = info?.progress?.getInt("created", 0) ?: 0
            LinearProgressIndicator(progress = { if (total > 0) done.toFloat() / total else 0f }, modifier = Modifier.fillMaxWidth())
            Text("Read $done of $total messages · $created transactions found", style = MaterialTheme.typography.bodySmall)
            Text("You can leave this screen; the import continues and resumes if interrupted.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
            OutlinedButton(onClick = { vm.cancel() }) { Text("Cancel import") }
        } else {
            Button(onClick = {
                val days = importChoices[choice].second
                val since = if (days < 0) 0L else System.currentTimeMillis() - days * 86_400_000L
                vm.start(since)
            }, modifier = Modifier.fillMaxWidth()) { Text("Start import") }
        }
        if (info?.state == WorkInfo.State.SUCCEEDED) {
            Text("Import complete.", color = fin.income, style = MaterialTheme.typography.titleMedium)
            settings.lastImportSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (onFinished != null) Button(onClick = onFinished) { Text("Continue") }
        } else if (info?.state == WorkInfo.State.CANCELLED) {
            Text("Import cancelled. Start again any time; already-read messages are skipped.", color = fin.warning, style = MaterialTheme.typography.bodySmall)
        }
        Text("Only bank-style alerts are kept. OTPs and personal messages are skipped and never stored. Messages already imported are recognised and not counted twice.",
            style = MaterialTheme.typography.bodySmall, color = fin.muted)
    }
}

@Composable
fun ImportScreen(back: () -> Unit, vm: ImportViewModel = hiltViewModel()) {
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        BackTitle("Import SMS history", back)
        ImportPanel(vm)
    }
}

// ============================================================ Onboarding
@Composable
fun OnboardingScreen(onDone: () -> Unit, vm: ImportViewModel = hiltViewModel(), settingsVm: SettingsViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    var step by rememberSaveable { mutableStateOf(0) }
    var smsGranted by remember { mutableStateOf(hasSms(ctx)) }
    var askedOnce by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var family by rememberSaveable { mutableStateOf("") }
    val fin = LocalFin.current
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        smsGranted = hasSms(ctx); askedOnce = true
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { step = 3 }
    LaunchedEffect(step) { smsGranted = hasSms(ctx) }
    fun appInfo() = ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("MoneyLens", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        when (step) {
            0 -> {
                Text("Your money, read from your bank alerts", style = MaterialTheme.typography.headlineMedium)
                Text("MoneyLens reads the transaction SMS your banks already send, and turns them into an accurate picture of spending, transfers, EMIs and investments.")
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("• Everything stays on this phone. The app has no internet permission.")
                        Text("• The database is encrypted.")
                        Text("• OTPs and personal messages are skipped and never stored.")
                        Text("• No ads, no loan offers, no tracking.")
                    }
                }
                Button(onClick = { step = 1 }, modifier = Modifier.fillMaxWidth()) { Text("Get started") }
            }
            1 -> {
                Text("How MoneyLens uses your SMS", style = MaterialTheme.typography.headlineMedium)
                AppCard(Modifier.fillMaxWidth()) {
                    Text(SMS_DISCLOSURE, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                }
                var showPolicy by remember { mutableStateOf(false) }
                TextButton(onClick = { showPolicy = true }) { Text("Read the privacy policy") }
                if (showPolicy) AlertDialog(onDismissRequest = { showPolicy = false }, title = { Text("Privacy policy") },
                    text = { Text(PRIVACY_POLICY_SUMMARY, Modifier.verticalScroll(rememberScrollState())) },
                    confirmButton = { TextButton(onClick = { showPolicy = false }) { Text("Close") } })
                if (smsGranted) {
                    Text("SMS access granted.", color = fin.income)
                    Button(onClick = { step = 2 }, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
                } else {
                    Button(onClick = { smsLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) }, modifier = Modifier.fillMaxWidth()) { Text("Agree and allow SMS access") }
                    if (askedOnce) {
                        AppCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Greyed out or blocked?", style = MaterialTheme.typography.titleMedium)
                                Text("Android 15 restricts SMS access for apps installed outside the Play Store until you allow it once:")
                                Text("1. Tap \"Open App info\" below.\n2. Tap the ⋮ menu at the top right.\n3. Choose \"Allow restricted settings\" and confirm with your fingerprint or PIN.\n4. Go to Permissions → SMS → Allow.\n5. Come back here.")
                                OutlinedButton(onClick = { appInfo() }) { Text("Open App info") }
                                TextButton(onClick = { smsGranted = hasSms(ctx) }) { Text("I've done it, check again") }
                            }
                        }
                    }
                    TextButton(onClick = { step = 2 }) { Text("Don't allow (manual entry only)") }
                }
            }
            2 -> {
                Text("Notifications (optional)", style = MaterialTheme.typography.headlineMedium)
                Text("A short note when a transaction is recorded, so you know capture is working. Amounts can be hidden in Settings.")
                Button(onClick = {
                    if (Build.VERSION.SDK_INT >= 33) { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) } else { step = 3 }
                }, modifier = Modifier.fillMaxWidth()) { Text("Allow notifications") }
                TextButton(onClick = { step = 3 }) { Text("Skip") }
            }
            3 -> {
                Text("Who is who", style = MaterialTheme.typography.headlineMedium)
                Text("So that money moved between your own accounts is not counted as spending, tell MoneyLens your name as it appears in bank messages. Optional.")
                OutlinedTextField(name, { name = it }, label = { Text("Your name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(family, { family = it }, label = { Text("Family members (comma separated)") }, modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    if (name.isNotBlank()) settingsVm.owners(name)
                    if (family.isNotBlank()) settingsVm.family(family)
                    step = if (smsGranted) 4 else 5
                }, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
            }
            4 -> {
                Text("Read past messages", style = MaterialTheme.typography.headlineMedium)
                ImportPanel(vm, onFinished = { step = 5 })
                TextButton(onClick = { step = 5 }) { Text("Skip for now") }
            }
            else -> {
                Text("Keep it running on Vivo", style = MaterialTheme.typography.headlineMedium)
                Text("Vivo's battery manager can stop apps in the background, which is a common reason apps miss transactions. For reliable real-time capture:")
                Text("1. App info → Battery → choose \"Unrestricted\" (or allow background activity).\n2. If you see \"Auto-start\", turn it on for MoneyLens.\n3. In Recents, lock the MoneyLens card so clean-up does not close it.")
                Text("If something is still missed, MoneyLens re-reads the inbox whenever you open it and every couple of hours, so it catches up.", color = fin.muted, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { appInfo() }) { Text("Open App info") }
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Finish") }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun hasSms(ctx: android.content.Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED


/** Prominent in-app disclosure shown before the SMS permission request (Google Play User Data policy). */
const val SMS_DISCLOSURE =
    "MoneyLens reads the SMS messages on this phone to find transaction alerts from banks, cards, UPI apps, lenders and investment services.\n\n" +
    "• It reads your existing messages once to build your history, and new messages as they arrive, including when the app is closed.\n" +
    "• From each alert it keeps the amount, date, the last digits of the account or card, the merchant or payee and the reference. The alert text itself is kept only if \"Keep SMS text\" is on (you can switch it off and erase stored text at any time).\n" +
    "• OTPs, personal messages, promotions and other non-financial messages are checked on the phone and discarded. They are never stored.\n" +
    "• Nothing is sent off your phone or shared with anyone. MoneyLens has no internet permission, no ads and no analytics.\n\n" +
    "Tap \"Agree and allow\" to continue to Android's permission prompt, or \"Don't allow\" to use MoneyLens with manual entries only."

const val PRIVACY_POLICY_SUMMARY =
    "MoneyLens processes financial SMS alerts entirely on your phone to show your spending, income, transfers, investments and loan payments.\n\n" +
    "Data used: SMS messages (read on the phone; only financial alerts are kept, as transactions), and details you add yourself.\n\n" +
    "Storage: an encrypted database on this phone. Android cloud backup is disabled; encrypted backups are created only when you ask, protected by your passphrase, and saved where you choose.\n\n" +
    "Sharing: none. This edition has no internet access and contains no advertising, analytics or crash-reporting software. Nothing is sold or transferred.\n\n" +
    "Your control: you can delete any transaction, erase stored SMS text, export your data, or delete everything in Settings. Uninstalling removes all data from the phone.\n\n" +
    "Security: app lock (fingerprint, face, screen lock or app PIN), screenshot protection, encrypted storage.\n\n" +
    "The full policy is published with the app listing. Contact: the developer address shown on the store listing."
