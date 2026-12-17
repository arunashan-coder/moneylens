package com.moneylens.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.width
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

        SectionTitle("Appearance")
        com.moneylens.app.ui.components.MLCard {
            Text("Theme", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            com.moneylens.app.ui.components.SegmentedControl(listOf("Dark", "Light", "Match phone"),
                when (s.themeMode) { "LIGHT" -> 1; "SYSTEM" -> 2; else -> 0 }) { i -> vm.themeMode(listOf("DARK", "LIGHT", "SYSTEM")[i]) }
            Spacer(Modifier.height(16.dp))
            Text("Density", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            com.moneylens.app.ui.components.SegmentedControl(listOf("Comfortable", "Compact"), if (s.compactDensity) 1 else 0) { i -> vm.compactDensity(i == 1) }
            Spacer(Modifier.height(16.dp))
            Text("Open the app on", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            com.moneylens.app.ui.components.FlowChips {
                listOf("home" to "Home", "transactions" to "Transactions", "accounts" to "Accounts", "insights" to "Insights", "assistant" to "Ask").forEach { (r, l) ->
                    com.moneylens.app.ui.components.MLChip(l, s.landingTab == r) { vm.landingTab(r) }
                }
            }
            Text("Takes effect the next time RupeeThread opens.", style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(top = 8.dp))
            TextButton(onClick = { vm.replayTour() }) { Text("Show the quick tour again") }
        }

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
                OutlinedButton(onClick = { open("statement") }) { Text("Check against a bank statement") }
                OutlinedButton(onClick = { open("diagnostics") }) { Text("Sync health") }
                OutlinedButton(onClick = { open("review") }) { Text("Connect the Threads (review)") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.loadDemo() }) { Text("Add demo data") }
                    OutlinedButton(onClick = { vm.removeDemo() }) { Text("Remove demo data") }
                }
                TextButton(onClick = { confirmDelete = true }) { Text("Delete all RupeeThread data", color = fin.expense) }
            }
        }
        Spacer(Modifier.height(40.dp))
    }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false },
        title = { Text("Delete everything?") },
        text = { Text("All transactions, accounts, rules and settings stored by RupeeThread on this phone will be erased. Your SMS inbox is not touched. This cannot be undone.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; auth.require("Delete all RupeeThread data") { vm.deleteAll() } }) { Text("Delete", color = fin.expense) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    if (exportDialog) ExportDialog(onDismiss = { exportDialog = false }) { format, opts ->
        exportDialog = false
        auth.require("Export unencrypted data") {
            pending = format to opts
            exportLauncher.launch("RupeeThread-$stamp.${format.ext}")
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
                    Text("I understand this file is NOT encrypted. Once saved outside RupeeThread, it is not protected by the app lock.", style = MaterialTheme.typography.bodySmall)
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
        Text("How far back should RupeeThread read your bank messages?", style = MaterialTheme.typography.bodyLarge)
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
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { step = 7 }
    LaunchedEffect(step) { smsGranted = hasSms(ctx) }
    fun appInfo() = ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))

    val total = 11
    Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(fin.canvasTop, MaterialTheme.colorScheme.background), endY = 1200f))
        .statusBarsPadding().navigationBarsPadding()) {
        // progress
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { k ->
                val c by androidx.compose.animation.animateColorAsState(if (k <= step) fin.brand else fin.stroke, label = "dot")
                Box(Modifier.weight(1f).height(4.dp).clip(com.moneylens.app.ui.theme.Radius.chip).background(c))
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        androidx.compose.animation.AnimatedContent(step, transitionSpec = {
            (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(280)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(280)) { it / 8 }) togetherWith
                androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(180))
        }, label = "onboarding") { st ->
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (st) {
            0 -> {
                Spacer(Modifier.height(24.dp))
                val still = com.moneylens.app.ui.components.reducedMotion()
                val draw = remember { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
                LaunchedEffect(Unit) { draw.animateTo(1f, androidx.compose.animation.core.tween(700)) }
                com.moneylens.app.ui.components.BrandMark(Modifier.size(88.dp), progress = draw.value)
                com.moneylens.app.ui.components.Wordmark(style = MaterialTheme.typography.displaySmall)
                OnbTitle("Every rupee has a story.", "Every payment, every salary credit and every investment is part of your financial life. RupeeThread brings the pieces together.")
                com.moneylens.app.ui.components.PrimaryButton("Get started") { step = 1 }
                TextButton(onClick = { step = 5 }) { Text("Skip the story") }
            }
            1 -> {
                OnbTitle("Let your transactions tell the story", "Automatically organise financial transactions from your bank alerts. Less manual entry. More financial clarity.")
                ValueCard(com.moneylens.app.ui.theme.MLIcons.bolt, fin.brand, "Automatic", "Bank, card and payment-app alerts become transactions as they arrive.")
                ValueCard(com.moneylens.app.ui.theme.MLIcons.autoAwesome, fin.lavender, "Explained", "Each transaction shows why it was classified the way it was. You can correct it once and RupeeThread remembers.")
                com.moneylens.app.ui.components.PrimaryButton("Continue") { step = 2 }
                TextButton(onClick = { step = 5 }) { Text("Skip the story") }
            }
            2 -> {
                OnbTitle("Not all money moved is money spent", "RupeeThread separates actual spending from transfers between your own accounts, investments, credit card bill payments and loan EMIs, so the same money isn't counted twice.")
                com.moneylens.app.ui.components.FlowChips {
                    listOf("Spending" to fin.expense, "Own-account transfer" to fin.transfer, "Investment" to fin.investment, "Card bill payment" to fin.info, "Loan EMI" to fin.debt, "Income" to fin.income)
                        .forEach { (t, c) -> com.moneylens.app.ui.components.StatusPill(t, c) }
                }
                Text("Some items still need your judgement. Those are flagged for review, never guessed silently.", style = MaterialTheme.typography.bodyMedium, color = fin.muted)
                com.moneylens.app.ui.components.PrimaryButton("Continue") { step = 3 }
                TextButton(onClick = { step = 5 }) { Text("Skip the story") }
            }
            3 -> {
                OnbTitle("Your finances stay yours", "In this offline edition your financial records are processed and stored privately on this device. No advertising. No unnecessary access.")
                ValueCard(com.moneylens.app.ui.theme.MLIcons.wifi, fin.brand, "No internet access", "This edition has no internet permission at all, so it cannot send your data anywhere.")
                ValueCard(com.moneylens.app.ui.theme.MLIcons.lock, fin.lavender, "Encrypted and locked", "Records are kept in an encrypted database behind an app lock.")
                ValueCard(com.moneylens.app.ui.theme.MLIcons.shield, fin.income, "Only money alerts", "OTPs and personal messages are skipped and never stored.")
                ValueCard(com.moneylens.app.ui.theme.MLIcons.visibilityOff, fin.warning, "No ads, no tracking", "No loan offers, no analytics, no cloud account.")
                com.moneylens.app.ui.components.PrimaryButton("Continue") { step = 4 }
            }
            4 -> {
                OnbTitle("Begin your story", "Three short steps, and you can change any of them later.")
                CheckLine("Allow RupeeThread to read bank alerts (explained on the next screen)", false)
                CheckLine("Choose how far back to read your history", false)
                CheckLine("Protect the app with fingerprint, face or a PIN", false)
                Text("Then your first insights appear on Home.", style = MaterialTheme.typography.bodyMedium, color = fin.muted)
                com.moneylens.app.ui.components.PrimaryButton("Begin") { step = 5 }
            }
            5 -> {
                OnbTitle("How RupeeThread uses your SMS", null)
                com.moneylens.app.ui.components.MLCard { Text(SMS_DISCLOSURE, style = MaterialTheme.typography.bodyMedium) }
                var showPolicy by remember { mutableStateOf(false) }
                TextButton(onClick = { showPolicy = true }) { Text("Read the privacy policy") }
                if (showPolicy) AlertDialog(onDismissRequest = { showPolicy = false }, title = { Text("Privacy policy") },
                    text = { Text(PRIVACY_POLICY_SUMMARY, Modifier.verticalScroll(rememberScrollState())) },
                    confirmButton = { TextButton(onClick = { showPolicy = false }) { Text("Close") } })
                if (smsGranted) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(com.moneylens.app.ui.theme.MLIcons.checkCircle, null, tint = fin.income); Spacer(Modifier.width(8.dp))
                        Text("SMS access granted.", color = fin.income, style = MaterialTheme.typography.titleSmall)
                    }
                    com.moneylens.app.ui.components.PrimaryButton("Continue") { step = 6 }
                } else {
                    com.moneylens.app.ui.components.PrimaryButton("Agree and allow SMS access") { smsLauncher.launch(arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)) }
                    if (askedOnce) {
                        com.moneylens.app.ui.components.MLCard {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Greyed out or blocked?", style = MaterialTheme.typography.titleMedium)
                                Text("Android 15 restricts SMS access for apps installed outside the Play Store until you allow it once:")
                                Text("1. Tap \"Open App info\" below.\n2. Tap the ⋮ menu at the top right.\n3. Choose \"Allow restricted settings\" and confirm with your fingerprint or PIN.\n4. Go to Permissions → SMS → Allow.\n5. Come back here.")
                                OutlinedButton(onClick = { appInfo() }) { Text("Open App info") }
                                TextButton(onClick = { smsGranted = hasSms(ctx) }) { Text("I've done it, check again") }
                            }
                        }
                    }
                    TextButton(onClick = { step = 6 }) { Text("Don't allow (manual entry only)") }
                }
            }
            6 -> {
                OnbTitle("Stay in the loop", "Optional: a short note when a transaction is recorded, so you know capture is working. Amounts stay hidden unless you choose to show them.")
                com.moneylens.app.ui.components.PrimaryButton("Allow notifications", icon = com.moneylens.app.ui.theme.MLIcons.notifications) {
                    if (Build.VERSION.SDK_INT >= 33) { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) } else { step = 7 }
                }
                TextButton(onClick = { step = 7 }) { Text("Skip") }
            }
            7 -> {
                OnbTitle("Who is who", "So money moved between your own accounts isn't counted as spending, tell RupeeThread your name as it appears in bank messages. Optional.")
                OutlinedTextField(name, { name = it }, label = { Text("Your name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(family, { family = it }, label = { Text("Family members (comma separated)") }, modifier = Modifier.fillMaxWidth())
                com.moneylens.app.ui.components.PrimaryButton("Continue") {
                    if (name.isNotBlank()) settingsVm.owners(name)
                    if (family.isNotBlank()) settingsVm.family(family)
                    step = if (smsGranted) 8 else 9
                }
            }
            8 -> {
                OnbTitle("Read your past messages", "Choose how far back to look. It runs on the phone and you can keep using the app.")
                ImportPanel(vm, onFinished = { step = 9 })
                TextButton(onClick = { step = 9 }) { Text("Skip for now") }
            }
            9 -> {
                OnbTitle("Keep it running on Vivo", "Vivo's battery manager can stop apps in the background, a common reason transactions are missed.")
                com.moneylens.app.ui.components.MLCard {
                    Text("1. App info → Battery → choose \"Unrestricted\" (or allow background activity).\n2. If you see \"Auto-start\", turn it on for RupeeThread.\n3. In Recents, lock the RupeeThread card so clean-up doesn't close it.",
                        style = MaterialTheme.typography.bodyMedium)
                }
                Text("If something is still missed, RupeeThread re-reads the inbox whenever you open it and every couple of hours, so it catches up.", color = fin.muted, style = MaterialTheme.typography.bodySmall)
                com.moneylens.app.ui.components.SecondaryButton("Open App info") { appInfo() }
                com.moneylens.app.ui.components.PrimaryButton("Continue") { step = 10 }
            }
            else -> {
                Spacer(Modifier.height(16.dp))
                com.moneylens.app.ui.components.IconTile(com.moneylens.app.ui.theme.MLIcons.checkCircle, fin.income, size = 72.dp, iconSize = 40.dp)
                OnbTitle("You're all set", "Next, protect RupeeThread with your fingerprint, face or a PIN.")
                CheckLine("Bank SMS access", smsGranted)
                CheckLine("Your names added", name.isNotBlank())
                CheckLine("App lock (next step)", false)
                CheckLine("First encrypted backup (from the Security Centre)", false)
                com.moneylens.app.ui.components.PrimaryButton("Set up app lock") { onDone() }
            }
        }
        }
        }
        Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OnbTitle(title: String, body: String?) {
    Text(title, style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 12.dp))
    if (body != null) Text(body, style = MaterialTheme.typography.bodyLarge, color = LocalFin.current.muted)
}

@Composable
private fun ValueCard(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: androidx.compose.ui.graphics.Color, title: String, body: String) {
    com.moneylens.app.ui.components.MLCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.moneylens.app.ui.components.IconTile(icon, tint, size = 44.dp, iconSize = 22.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = LocalFin.current.muted)
            }
        }
    }
}

@Composable
private fun CheckLine(text: String, done: Boolean) {
    val fin = LocalFin.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (done) fin.income.copy(alpha = 0.2f) else fin.cardHigh), contentAlignment = Alignment.Center) {
            if (done) Icon(com.moneylens.app.ui.theme.MLIcons.checkCircle, null, tint = fin.income, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = if (done) MaterialTheme.colorScheme.onSurface else fin.muted)
    }
}

private fun hasSms(ctx: android.content.Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECEIVE_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED


/** Prominent in-app disclosure shown before the SMS permission request (Google Play User Data policy). */
const val SMS_DISCLOSURE =
    "RupeeThread reads the SMS messages on this phone to find transaction alerts from banks, cards, UPI apps, lenders and investment services.\n\n" +
    "• It reads your existing messages once to build your history, and new messages as they arrive, including when the app is closed.\n" +
    "• From each alert it keeps the amount, date, the last digits of the account or card, the merchant or payee and the reference. The alert text itself is kept only if \"Keep SMS text\" is on (you can switch it off and erase stored text at any time).\n" +
    "• OTPs, personal messages, promotions and other non-financial messages are checked on the phone and discarded. They are never stored.\n" +
    "• Nothing is sent off your phone or shared with anyone. RupeeThread has no internet permission, no ads and no analytics.\n\n" +
    "Tap \"Agree and allow\" to continue to Android's permission prompt, or \"Don't allow\" to use RupeeThread with manual entries only."

const val PRIVACY_POLICY_SUMMARY =
    "RupeeThread processes financial SMS alerts entirely on your phone to show your spending, income, transfers, investments and loan payments.\n\n" +
    "Data used: SMS messages (read on the phone; only financial alerts are kept, as transactions), and details you add yourself.\n\n" +
    "Storage: an encrypted database on this phone. Android cloud backup is disabled; encrypted backups are created only when you ask, protected by your passphrase, and saved where you choose.\n\n" +
    "Sharing: none. This edition has no internet access and contains no advertising, analytics or crash-reporting software. Nothing is sold or transferred.\n\n" +
    "Your control: you can delete any transaction, erase stored SMS text, export your data, or delete everything in Settings. Uninstalling removes all data from the phone.\n\n" +
    "Security: app lock (fingerprint, face, screen lock or app PIN), screenshot protection, encrypted storage.\n\n" +
    "The full policy is published with the app listing. Contact: the developer address shown on the store listing."
