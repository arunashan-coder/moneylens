package com.moneylens.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneylens.app.data.ReviewReason
import com.moneylens.app.data.displayName
import com.moneylens.app.data.event
import com.moneylens.app.ui.DetailViewModel
import com.moneylens.app.ui.Routes
import com.moneylens.app.ui.components.AppCard
import com.moneylens.app.ui.components.CategoryPicker
import com.moneylens.app.ui.components.KeyValue
import com.moneylens.app.ui.components.Pill
import com.moneylens.app.ui.components.SectionTitle
import com.moneylens.app.ui.components.eventColor
import com.moneylens.app.ui.components.fmtDateTime
import com.moneylens.app.ui.components.fmtDayYear
import com.moneylens.app.ui.components.money
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.NumberStyle
import com.moneylens.core.EventType

private val contexts = listOf("Personal", "Household", "Professional", "Business", "Investment", "Charity", "Travel", "Reimbursable")

@Composable
fun DetailScreen(back: () -> Unit, open: (String) -> Unit, paneId: Long? = null) {
    val vm: DetailViewModel = if (paneId != null) hiltViewModel(key = "pane") else hiltViewModel()
    if (paneId != null) LaunchedEffect(paneId) { vm.select(paneId) }
    val st by vm.state.collectAsStateWithLifecycle()
    val fin = LocalFin.current
    val t = st.txn
    var picking by rememberSaveable { mutableStateOf(false) }
    var pendingCategory by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingType by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var editingNotes by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var showSms by remember { mutableStateOf(false) } // not saveable: re-hidden after recreation
    val auth = com.moneylens.app.security.LocalAuth.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, "Back") }
            Text("Transaction", style = MaterialTheme.typography.titleLarge)
        }
        if (t == null) { Text("Loading…", color = fin.muted); return@Column }
        val ev = t.event()

        Spacer(Modifier.height(8.dp))
        Text(t.displayName(), style = MaterialTheme.typography.titleLarge)
        Text((if (t.direction == "DEBIT") "−" else "+") + money(t.amountMinor, t.currency),
            style = MaterialTheme.typography.displaySmall.merge(NumberStyle), color = if (t.direction == "DEBIT") MaterialTheme.colorScheme.onSurface else fin.income)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pill(ev.label, eventColor(ev))
            Pill(vm.repo.categoryName(t.categoryId, st.custom), fin.muted)
            if (t.isDemo) Pill("DEMO DATA", fin.warning)
            if (t.currency != "INR") Pill("${t.currency}: not in rupee totals", fin.warning)
            t.context?.let { Pill(it, fin.transfer) }
        }

        // ---- Review / reconciliation banners
        if (t.isLinkedDuplicate) {
            AppCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text("Merged: not counted in totals", style = MaterialTheme.typography.titleMedium)
                    Text("This record is kept for audit. Restore it if it was a separate transaction.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    st.linked?.let { l -> TextButton(onClick = { open(Routes.detail(l.id)) }) { Text("Linked: ${l.displayName()} · ${fmtDayYear(l.txnTime)}") } }
                    OutlinedButton(onClick = { vm.unmerge() }) { Text("Restore as separate") }
                }
            }
        } else if (t.reviewReason != null) {
            AppCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Text(ReviewReason.label(t.reviewReason), style = MaterialTheme.typography.titleMedium, color = fin.warning)
                    val l = st.linked
                    when (t.reviewReason) {
                        ReviewReason.PROBABLE_DUPLICATE -> {
                            Text("Compare with: ${l?.displayName() ?: "#" + t.linkedId} · ${l?.let { money(it.amountMinor) } ?: ""} · ${l?.let { fmtDateTime(it.txnTime) } ?: ""}",
                                style = MaterialTheme.typography.bodyMedium)
                            Text("Same amount does not always mean duplicate. Check the references and descriptions below.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                Button(onClick = { vm.duplicate(true) }) { Text("Same payment") }
                                OutlinedButton(onClick = { vm.duplicate(false) }) { Text("Two payments") }
                            }
                        }
                        ReviewReason.TRANSFER_SUGGESTED -> {
                            Text("Matches ${l?.displayName() ?: "another transaction"} in another of your accounts.", style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                Button(onClick = { vm.transfer(true) }) { Text("Yes, own transfer") }
                                OutlinedButton(onClick = { vm.transfer(false) }) { Text("No") }
                            }
                        }
                        ReviewReason.SUSPECTED_SPAM, ReviewReason.UNTRUSTED_SENDER -> {
                            Text("This alert is not counted in your totals because it could not be verified as coming from your bank.",
                                style = MaterialTheme.typography.bodySmall, color = fin.muted)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                Button(onClick = { confirmDelete = true }) { Text("Delete: it's fake") }
                                OutlinedButton(onClick = { vm.reviewed() }) { Text("It's real, count it") }
                            }
                        }
                        else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            Button(onClick = { vm.reviewed() }) { Text("Looks right") }
                            OutlinedButton(onClick = { picking = true }) { Text("Change category") }
                        }
                    }
                }
            }
        }

        // ---- Actions
        SectionTitle("Classification")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                KeyValue("Category", vm.repo.categoryName(t.categoryId, st.custom))
                KeyValue("Nature", ev.label)
                KeyValue("Confidence", "${t.confidence}%")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { picking = true }) { Text("Category") }
                    OutlinedButton(onClick = { pickingType = true }) { Text("Nature") }
                    OutlinedButton(onClick = { renaming = true }) { Text("Rename") }
                    if (ev != EventType.INTERNAL_TRANSFER) OutlinedButton(onClick = { vm.markTransfer() }) { Text("Own transfer") }
                    OutlinedButton(onClick = { vm.exclude(!t.excluded) }) { Text(if (t.excluded) "Include in reports" else "Exclude from reports") }
                    OutlinedButton(onClick = { confirmDelete = true }) { Text("Delete", color = fin.expense) }
                }
                Text("Context", style = MaterialTheme.typography.labelMedium, color = fin.muted, modifier = Modifier.padding(top = 10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    contexts.forEach { c -> FilterChip(t.context == c, { vm.context(if (t.context == c) null else c) }, { Text(c) }) }
                }
            }
        }

        SectionTitle("Details")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                KeyValue("Date", fmtDateTime(t.txnTime))
                KeyValue("Account", listOfNotNull(t.institution, t.accountMask?.let { "XX$it" }, t.accountType.lowercase().replace('_', ' ')).joinToString(" · "))
                KeyValue("Method", t.method)
                t.reference?.let { KeyValue("Reference", it) }
                t.upiId?.let { KeyValue("UPI ID", it) }
                t.merchantRaw?.let { KeyValue("As written in SMS", it) }
                t.balanceMinor?.let { KeyValue("Balance reported", money(it) + " (as stated in the alert)") }
                KeyValue("Status", t.status.lowercase())
                KeyValue("Source", t.source.lowercase() + (t.senderId?.let { " · $it" } ?: ""))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Notes", color = fin.muted, modifier = Modifier.weight(0.4f))
                    TextButton(onClick = { editingNotes = true }, modifier = Modifier.weight(0.6f)) { Text(t.notes ?: "Add note / tags") }
                }
                if (t.tags.isNotBlank()) KeyValue("Tags", t.tags)
            }
        }

        SectionTitle("Why it was classified this way")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                t.explanation.lines().filter { it.isNotBlank() }.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
        }

        if (st.sources.isNotEmpty()) {
            SectionTitle("Source messages (${st.sources.size})")
            st.sources.forEach { s ->
                AppCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("${s.sender ?: "?"} · ${fmtDateTime(s.receivedAt)} · ${s.status.lowercase()}", style = MaterialTheme.typography.labelSmall, color = fin.muted)
                        if (showSms) Text(s.body ?: "(Text not kept: your data-retention setting)", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                        else TextButton(onClick = { auth.require("Show bank message") { showSms = true } }) { Text("Show message text") }
                        s.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = fin.muted) }
                    }
                }
            }
        }

        if (st.audit.isNotEmpty()) {
            SectionTitle("History")
            st.audit.forEach { a -> Text("${fmtDateTime(a.at)} · ${a.detail}", style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(vertical = 3.dp)) }
        }
        Spacer(Modifier.height(40.dp))
    }

    val t2 = st.txn
    if (confirmDelete && t2 != null) {
        AlertDialog(onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this transaction?") },
            text = { Text("${t2.displayName()} · ${money(t2.amountMinor, t2.currency)}\n\nIt will be removed from all totals and will not come back on the next inbox scan. The deletion is recorded in the history log.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; auth.require("Delete transaction") { vm.delete { back() } } }) { Text("Delete", color = fin.expense) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    }
    if (picking && t2 != null) {
        CategoryPicker(vm.repo.categories(st.custom), onDismiss = { picking = false },
            onPick = { picking = false; pendingCategory = it },
            onCreate = { parent, name -> vm.newCategory(parent, name) { id -> pendingCategory = id } })
    }
    val pc = pendingCategory
    if (pc != null && t2 != null) {
        ScopeDialog(
            title = "Apply \"${vm.repo.categoryName(pc, st.custom)}\"",
            merchant = t2.displayName(), others = st.sameMerchantCount,
            onDismiss = { pendingCategory = null },
            onApply = { past, future, rule ->
                vm.recategorise(pc, null, past, future)
                if (rule) t2.merchantRaw?.let { vm.rule(it, pc, null) }
                pendingCategory = null
            },
        )
    }
    if (pickingType && t2 != null) {
        AlertDialog(onDismissRequest = { pickingType = false }, confirmButton = { TextButton(onClick = { pickingType = false }) { Text("Close") } },
            title = { Text("What is this transaction?") },
            text = {
                Column {
                    EventType.values().forEach { e ->
                        TextButton(onClick = { vm.recategorise(null, e, false, false); pickingType = false }) { Text(e.label) }
                    }
                }
            })
    }
    if (renaming && t2 != null) {
        var name by remember { mutableStateOf(t2.displayName()) }
        var all by remember { mutableStateOf(true) }
        AlertDialog(onDismissRequest = { renaming = false },
            title = { Text("Rename merchant") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(all, { all = it }); Text("Use for all transactions from this merchant") }
                }
            },
            confirmButton = { TextButton(onClick = { vm.rename(name.trim(), all); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } })
    }
    if (editingNotes && t2 != null) {
        var notes by remember { mutableStateOf(t2.notes ?: "") }
        var tags by remember { mutableStateOf(t2.tags) }
        AlertDialog(onDismissRequest = { editingNotes = false },
            title = { Text("Notes and tags") },
            text = {
                Column {
                    OutlinedTextField(notes, { notes = it }, label = { Text("Notes") })
                    OutlinedTextField(tags, { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = { vm.notes(notes); vm.tags(tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(",")); editingNotes = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editingNotes = false }) { Text("Cancel") } })
    }
}

@Composable
private fun ScopeDialog(title: String, merchant: String, others: Int, onDismiss: () -> Unit, onApply: (past: Boolean, future: Boolean, rule: Boolean) -> Unit) {
    var past by remember { mutableStateOf(others > 0) }
    var future by remember { mutableStateOf(true) }
    var rule by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            Column {
                Text("This transaction will change. Also:", style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(past, { past = it }, enabled = others > 0); Text("Past transactions from $merchant ($others found; ones you edited by hand are left alone)") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(future, { future = it }); Text("Remember for future transactions from $merchant") }
                Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(rule, { rule = it }); Text("Also create a rule: merchant text contains this name") }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(past, future, rule) }) { Text("Apply") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
