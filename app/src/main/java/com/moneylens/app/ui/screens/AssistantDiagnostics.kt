package com.moneylens.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneylens.app.ui.AssistantViewModel
import com.moneylens.app.ui.DiagnosticsViewModel
import com.moneylens.app.ui.Routes
import com.moneylens.app.ui.components.AppCard
import com.moneylens.app.ui.components.SectionTitle
import com.moneylens.app.ui.components.TxnRow
import com.moneylens.app.ui.components.ago
import com.moneylens.app.ui.components.fmtDateTime
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.core.Categories

private val examples = listOf(
    "How much did I spend on fuel in the last six months?",
    "Show all transactions above ₹25,000",
    "How much did I transfer to my family this year?",
    "List all payments made to LIC",
    "Compare November and December expenses",
    "Which merchants received the most money this year?",
    "How much did I invest this financial year?",
    "Show all weekend restaurant expenditure",
)

// ============================================================ Ask (on-device query engine)
@Composable
fun AssistantScreen(open: (String) -> Unit, vm: AssistantViewModel = hiltViewModel()) {
    val answers by vm.answers.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    val fin = LocalFin.current
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Text("Ask about your money", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 12.dp))
        Text("Runs entirely on this phone. Your question is turned into a precise query and every total is calculated from your recorded transactions. Nothing is sent anywhere.",
            style = MaterialTheme.typography.bodySmall, color = fin.muted)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            OutlinedTextField(text, { text = it }, Modifier.weight(1f), placeholder = { Text("e.g. petrol in the last 6 months") }, singleLine = true)
            IconButton(onClick = { vm.ask(text); text = "" }, enabled = text.isNotBlank() && !busy) { Icon(Icons.Default.Send, "Ask") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
        LazyColumn(contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (answers.isEmpty()) {
                item { Text("Try one of these:", style = MaterialTheme.typography.labelLarge) }
                items(examples) { ex -> AssistChip(onClick = { vm.ask(ex) }, label = { Text(ex) }) }
            }
            answers.forEach { a ->
                item {
                    AppCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(a.question, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(6.dp))
                            Text(a.text, style = MaterialTheme.typography.bodyLarge)
                            Text("How I read it: " + a.interpretation.joinToString("; "), style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(top = 6.dp))
                            if (a.evidence.isNotEmpty()) Text("Supporting transactions (${a.evidence.size} shown):", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                        }
                        Column { a.evidence.take(12).forEach { t -> TxnRow(t, Categories.name(t.categoryId)) { open(Routes.detail(t.id)) } } }
                    }
                }
            }
        }
    }
}

// ============================================================ Sync diagnostics / system health
@Composable
fun DiagnosticsScreen(back: () -> Unit, open: (String) -> Unit, vm: DiagnosticsViewModel = hiltViewModel()) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val counts by vm.counts.collectAsStateWithLifecycle()
    val log by vm.log.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val txnCount by vm.txnCount.collectAsStateWithLifecycle()
    val work by vm.reconcile.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val fin = LocalFin.current
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refresh() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    fun count(status: String) = counts.firstOrNull { it.status == status }?.n ?: 0
    val running = work.any { it.state == androidx.work.WorkInfo.State.RUNNING || it.state == androidx.work.WorkInfo.State.ENQUEUED }
    fun appInfo() = ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp)) {
        item {
            BackTitle("Sync health", back)
            Button(onClick = { vm.syncNow() }, enabled = !running, modifier = Modifier.fillMaxWidth()) { Text(if (running) "Checking inbox…" else "Sync now") }
            SectionTitle("Status")
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    StatusLine("Read SMS permission", health.readSms)
                    StatusLine("Receive SMS permission (real-time)", health.receiveSms)
                    StatusLine("Notifications", health.notifications)
                    StatusLine("Battery: unrestricted", health.batteryUnrestricted, warnOnly = true)
                    StatusLine("Background activity allowed", !health.backgroundRestricted)
                    Spacer(Modifier.height(8.dp))
                    Text("Last SMS detected: ${s.lastSmsDetectedAt?.let { fmtDateTime(it) + " (" + ago(it) + ")" } ?: "none yet"}")
                    Text("Last inbox reconciliation: ${s.lastReconcileAt?.let { fmtDateTime(it) + " (" + ago(it) + ")" } ?: "never"}")
                    Text("Transactions stored: $txnCount")
                    Text("Messages recorded as transactions: ${count("PARSED")} · linked to existing: ${count("LINKED")}")
                    Text("Exact duplicates suppressed: ${count("DUPLICATE")} · could not interpret: ${count("UNPARSED")}")
                    Text("Non-transaction messages skipped (text not stored): ${count("IGNORED")} · info-only: ${count("INFO")}")
                    s.lastError?.let { Text("Last problem: $it", color = fin.expense, modifier = Modifier.padding(top = 6.dp)) }
                }
            }
            SectionTitle("Fix problems")
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!health.readSms || !health.receiveSms) {
                        Text("SMS access is off. On Android 15, for apps installed outside the Play Store: open App info, tap the ⋮ menu (top right), choose \"Allow restricted settings\", confirm with your screen lock, then go to Permissions → SMS → Allow.",
                            style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = { appInfo() }) { Text("Open App info") }
                    }
                    if (!health.batteryUnrestricted || health.backgroundRestricted) {
                        Text("Vivo phones stop background apps aggressively. In App info → Battery (or Power usage), choose \"Unrestricted\" / allow background activity, and turn on Auto-start for MoneyLens if your phone shows that option. Then lock MoneyLens in Recents (pull its card down or tap the lock icon) so a clean-up sweep does not close it.",
                            style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = {
                            runCatching { ctx.startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                .onFailure { appInfo() }
                        }) { Text("Open battery settings") }
                    }
                    Text("When Android blocks real-time delivery, MoneyLens re-reads the inbox when you open it, after a restart and about every two hours, and adds alerts it finds. Alerts that were deleted from the inbox before a re-read, or that use a format MoneyLens cannot read (see Review centre, Not understood), can still be missed.",
                        style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    Text("If you \"Force stop\" the app, Android blocks all its background work until you open it again. This is an Android rule, not something MoneyLens can override.",
                        style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    OutlinedButton(onClick = { open("import") }) { Text("Import older messages") }
                    val rw by vm.recheckWork.collectAsStateWithLifecycle()
                    val rechecking = rw.any { it.state == androidx.work.WorkInfo.State.RUNNING || it.state == androidx.work.WorkInfo.State.ENQUEUED }
                    OutlinedButton(onClick = { vm.recheck() }, enabled = !rechecking) {
                        Text(if (rechecking) "Re-checking…" else "Re-check all transactions with latest rules")
                    }
                    s.lastRecheckSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = fin.muted) }
                }
            }
            SectionTitle("Recent sync activity")
        }
        if (log.isEmpty()) item { Text("No sync activity yet.", color = fin.muted) }
        items(log, key = { it.id }) { l ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text("${fmtDateTime(l.at)} · ${l.kind.lowercase()}", style = MaterialTheme.typography.labelMedium)
                Text("scanned ${l.scanned}, new ${l.created}, linked ${l.linked}, duplicates ${l.duplicates}, skipped ${l.ignored}, not understood ${l.failed}",
                    style = MaterialTheme.typography.bodySmall, color = fin.muted)
                l.message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, ok: Boolean, warnOnly: Boolean = false) {
    val fin = LocalFin.current
    val color: Color = if (ok) fin.income else if (warnOnly) fin.warning else fin.expense
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(if (ok) "●" else "○", color = color)
        Text("  $label", Modifier.weight(1f))
        Text(if (ok) "OK" else if (warnOnly) "Recommended" else "Action needed", color = color, style = MaterialTheme.typography.labelMedium)
    }
}
