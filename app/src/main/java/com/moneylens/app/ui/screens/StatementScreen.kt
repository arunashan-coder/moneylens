package com.moneylens.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneylens.app.ui.StatementViewModel
import com.moneylens.app.ui.components.FlowChips
import com.moneylens.app.ui.components.MLCard
import com.moneylens.app.ui.components.MLChip
import com.moneylens.app.ui.components.PrimaryButton
import com.moneylens.app.ui.components.SecondaryButton
import com.moneylens.app.ui.components.SectionTitle
import com.moneylens.app.ui.components.StatusPill
import com.moneylens.app.ui.components.money
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.NumberStyle
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val dayFmt = DateTimeFormatter.ofPattern("d MMM yyyy")

/** Bank / card statement reconciliation. The file is read on the phone and never sent anywhere. */
@Composable
fun StatementScreen(back: () -> Unit, vm: StatementViewModel = hiltViewModel()) {
    val fin = LocalFin.current
    val state by vm.state.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val imports by vm.imports.collectAsStateWithLifecycle()
    var accountId by remember { mutableStateOf<Long?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.load(uri, accountId) }
    val mimes = arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream")

    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackTitle("Check against a statement", back)
        Text("Compare a bank or card statement with what RupeeThread recorded from SMS. Matching transactions are marked as statement-verified, and you choose which missing ones to add. The file is read on this phone only and is not stored or sent anywhere.",
            style = MaterialTheme.typography.bodySmall, color = fin.muted)

        SectionTitle("1. Which account is this statement for?")
        FlowChips {
            MLChip("Not sure / all accounts", accountId == null) { accountId = null; vm.changeAccount(null) }
            accounts.forEach { a -> MLChip("${a.displayName ?: a.institution} ••${a.mask}", accountId == a.id) { accountId = a.id; vm.changeAccount(a.id) } }
        }

        SectionTitle("2. Choose the statement file")
        Text("CSV or Excel (.xlsx), downloaded from your bank's net banking. PDF and old .xls files aren't supported yet.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
        SecondaryButton("Choose file") { pick.launch(mimes) }

        when (val s = state) {
            StatementViewModel.UiState.Idle -> Unit
            StatementViewModel.UiState.Reading -> Text("Reading the statement…", color = fin.muted)
            is StatementViewModel.UiState.Failed -> MLCard { Text("Couldn't use this file", style = MaterialTheme.typography.titleMedium); Text(s.message, style = MaterialTheme.typography.bodySmall) }
            is StatementViewModel.UiState.Ready -> Preview(s, vm)
            is StatementViewModel.UiState.Undone -> MLCard {
                Text("Statement undone", style = MaterialTheme.typography.titleMedium)
                Text("${s.report.unverified} verification marks removed, ${s.report.removed} added records removed." +
                    (if (s.report.keptEdited > 0) " ${s.report.keptEdited} added records kept because you edited them." else "") +
                    (if (s.report.keptOtherEvidence > 0) " ${s.report.keptOtherEvidence} kept because another statement also confirms them." else "") +
                    " Records from SMS and your manual entries are never removed.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { vm.reset() }) { Text("Done") }
            }
            is StatementViewModel.UiState.Applied -> MLCard {
                Text("Statement applied", style = MaterialTheme.typography.titleMedium)
                Text("${s.verified} transactions marked statement-verified, ${s.added} added for review.", style = MaterialTheme.typography.bodySmall)
                Row { TextButton(onClick = { vm.undo(s.importId) }) { Text("Undo") }; TextButton(onClick = { vm.reset() }) { Text("Done") } }
            }
        }

        if (imports.isNotEmpty()) {
            SectionTitle("Previous statements")
            imports.forEach { i ->
                MLCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(i.label, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${LocalDate.ofEpochDay(i.fromDay).format(dayFmt)} – ${LocalDate.ofEpochDay(i.toDay).format(dayFmt)} · ${i.matched} verified · ${i.added} added",
                                style = MaterialTheme.typography.bodySmall, color = fin.muted)
                        }
                        if (i.undoneAt != null) StatusPill("Undone", fin.muted) else TextButton(onClick = { vm.undo(i.id) }) { Text("Undo") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Preview(s: StatementViewModel.UiState.Ready, vm: StatementViewModel) {
    val fin = LocalFin.current
    val p = s.preview; val r = p.result
    var includeUncertain by remember(p) { mutableStateOf(false) }
    var add by remember(p) { mutableStateOf(r.missingFromSms.map { it.index }.toSet()) }
    var showAll by remember(p) { mutableStateOf(false) }

    MLCard(Modifier.fillMaxWidth()) {
        Text("3. Check the result", style = MaterialTheme.typography.titleMedium)
        Text("${p.parsed.lines.size} rows · ${p.parsed.from?.format(dayFmt)} – ${p.parsed.to?.format(dayFmt)}", style = MaterialTheme.typography.bodySmall, color = fin.muted)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.weight(1f)) { Text("Money out", style = MaterialTheme.typography.labelMedium, color = fin.muted); Text(money(p.parsed.debitsMinor), style = MaterialTheme.typography.titleMedium.merge(NumberStyle)) }
            Column(Modifier.weight(1f)) { Text("Money in", style = MaterialTheme.typography.labelMedium, color = fin.muted); Text(money(p.parsed.creditsMinor), style = MaterialTheme.typography.titleMedium.merge(NumberStyle)) }
        }
        val c = p.completeness
        val verdictColor = when (c.verdict) {
            com.moneylens.core.statement.StatementCompleteness.Verdict.VERIFIED_COMPLETE -> fin.income
            com.moneylens.core.statement.StatementCompleteness.Verdict.INCONSISTENT -> fin.warning
            else -> fin.muted
        }
        StatusPill(when (c.verdict) {
            com.moneylens.core.statement.StatementCompleteness.Verdict.VERIFIED_COMPLETE -> "Complete: checked against the statement's own figures"
            com.moneylens.core.statement.StatementCompleteness.Verdict.CONSISTENT_UNVERIFIED -> "Consistent, completeness not verified"
            com.moneylens.core.statement.StatementCompleteness.Verdict.INCONSISTENT -> "Doesn't add up"
            com.moneylens.core.statement.StatementCompleteness.Verdict.NO_BALANCE -> "No running balance"
        }, verdictColor, Modifier.padding(top = 8.dp))
        Text(c.message, style = MaterialTheme.typography.bodySmall, color = if (c.verdict == com.moneylens.core.statement.StatementCompleteness.Verdict.INCONSISTENT) fin.warning else fin.muted, modifier = Modifier.padding(top = 6.dp))
        var showChecks by remember(p) { mutableStateOf(false) }
        TextButton(onClick = { showChecks = !showChecks }) { Text(if (showChecks) "Hide checks" else "Show each check") }
        if (showChecks) c.checks.forEach { ck ->
            Text("${when (ck.status) { com.moneylens.core.statement.StatementCompleteness.Status.PASS -> "✓"; com.moneylens.core.statement.StatementCompleteness.Status.FAIL -> "✗"; else -> "–" }} ${ck.name}: ${ck.detail}",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
        }
        if (p.otherSheets.isNotEmpty()) Text("Read the sheet \"${p.sheet}\". Other sheets (${p.otherSheets.joinToString()}) had no transactions and were skipped.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
        if (p.parsed.skipped.isNotEmpty()) Text("${p.parsed.skipped.size} row${if (p.parsed.skipped.size == 1) "" else "s"} skipped (headers, totals or rows without an amount).", style = MaterialTheme.typography.bodySmall, color = fin.muted)
        if (p.repeatedRows > 0) Text("${p.repeatedRows} row${if (p.repeatedRows == 1) " appears" else "s appear"} twice in the file. Both copies are kept, as they may be genuine repeat payments.", style = MaterialTheme.typography.bodySmall, color = fin.warning)
    }

    MLCard(Modifier.fillMaxWidth()) {
        Text("Matched to SMS: ${r.matched.size} of ${p.parsed.lines.size} (${r.coveragePercent}%)", style = MaterialTheme.typography.titleMedium)
        Text("${r.confident.size} confirmed (same account, amount, direction and date or reference, with no other close candidate). ${r.uncertain.size} suggested: these are never verified unless you tick the box below.",
            style = MaterialTheme.typography.bodySmall, color = fin.muted)
        if (r.uncertain.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(includeUncertain, { includeUncertain = it })
                Text("I've checked them: also mark the ${r.uncertain.count { it.txn.currency == "INR" }} suggested rupee matches as verified", style = MaterialTheme.typography.bodySmall)
            }
            r.uncertain.take(if (showAll) 200 else 5).forEach { m ->
                Text("${m.line.date.format(dayFmt)} · ${money(m.line.amountMinor)} · ${m.line.description.take(40)}  ↔  ${m.txn.name.take(30)} (${m.confidence}%: ${m.reasons.joinToString()})",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }

    MLCard(Modifier.fillMaxWidth()) {
        Text("In the statement but no SMS: ${r.missingFromSms.size}", style = MaterialTheme.typography.titleMedium)
        Text("Ticked rows are added and flagged for review. Credits are not counted as income unless the narration says salary, interest or dividend, since they may be transfers from your own accounts.",
            style = MaterialTheme.typography.bodySmall, color = fin.muted)
        r.missingFromSms.take(if (showAll) 500 else 8).forEach { l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(l.index in add, { on -> add = if (on) add + l.index else add - l.index })
                Column(Modifier.weight(1f)) {
                    Text(l.description, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(l.date.format(dayFmt), style = MaterialTheme.typography.labelSmall, color = fin.muted)
                }
                Text((if (l.debit) "−" else "+") + money(l.amountMinor), style = MaterialTheme.typography.bodySmall.merge(NumberStyle),
                    color = if (l.debit) MaterialTheme.colorScheme.onSurface else fin.income)
            }
        }
        if (r.missingFromSms.isNotEmpty()) Row {
            TextButton(onClick = { add = r.missingFromSms.map { it.index }.toSet() }) { Text("Tick all") }
            TextButton(onClick = { add = emptySet() }) { Text("Untick all") }
        }
    }

    if (r.notInStatement.isNotEmpty()) MLCard(Modifier.fillMaxWidth()) {
        Text("Recorded from SMS, not in this statement: ${r.notInStatement.size}", style = MaterialTheme.typography.titleMedium)
        Text("These may belong to another account, be a duplicate alert, or fall just outside the statement dates. Nothing is changed; check them in Transactions if needed.",
            style = MaterialTheme.typography.bodySmall, color = fin.muted)
        r.notInStatement.take(if (showAll) 500 else 5).forEach { t ->
            Text("${t.date.format(dayFmt)} · ${if (t.debit) "−" else "+"}${money(t.amountMinor)} · ${t.name.take(40)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 2.dp))
        }
    }
    if (!showAll && (r.uncertain.size > 5 || r.missingFromSms.size > 8 || r.notInStatement.size > 5)) TextButton(onClick = { showAll = true }) { Text("Show every row") }

    p.alreadyImported?.let { prev ->
        MLCard(Modifier.fillMaxWidth()) {
            Text("This file is already applied", style = MaterialTheme.typography.titleMedium, color = fin.warning)
            Text("It was applied on ${java.time.Instant.ofEpochMilli(prev.importedAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(dayFmt)}. Applying it again would change nothing, so it's blocked. Undo the earlier import first if you want to re-apply it.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    if (p.overlapping.isNotEmpty()) Text("This statement overlaps ${p.overlapping.size} earlier statement(s) for this account. Rows already recorded match the existing records, so nothing is counted twice.",
        style = MaterialTheme.typography.bodySmall, color = fin.muted)
    if (p.accountId == null) Text("Choose the account this statement belongs to (step 1) to verify or add transactions. With \"Not sure\", matches are shown only as suggestions, because the same amount can appear in several accounts.",
        style = MaterialTheme.typography.bodySmall, color = fin.warning)
    val verifyN = r.confident.size + if (includeUncertain) r.uncertain.count { it.txn.currency == "INR" } else 0
    PrimaryButton("Verify $verifyN and add ${add.size}", enabled = p.canApply) { vm.apply(includeUncertain, add) }
    Text("You can undo this later from Previous statements.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
}
