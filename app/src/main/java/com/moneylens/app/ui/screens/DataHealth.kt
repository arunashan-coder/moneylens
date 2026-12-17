package com.moneylens.app.ui.screens

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.moneylens.app.data.ReviewReason
import com.moneylens.app.data.event
import com.moneylens.app.di.AppGraph
import com.moneylens.app.ui.Routes
import com.moneylens.app.ui.components.AppCard
import com.moneylens.app.ui.components.SectionTitle
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.core.Categories
import com.moneylens.core.EventType
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class HealthRow(val label: String, val value: String, val note: String, val route: String?, val attention: Boolean)

@HiltViewModel
class DataHealthViewModel @Inject constructor(@ApplicationContext private val ctx: Context) : ViewModel() {
    val rows = MutableStateFlow<List<HealthRow>>(emptyList())

    fun load() = viewModelScope.launch {
        val db = AppGraph.get(ctx).db
        rows.value = withContext(Dispatchers.IO) {
            val txns = db.transactions().all().filter { !it.isLinkedDuplicate }
            val sources = db.sources().all()
            val audit = db.logs().allAudit()
            val accounts = db.accounts().all()
            val now = System.currentTimeMillis()
            val understood = sources.count { it.status in setOf("PARSED", "LINKED", "DUPLICATE", "INFO") }
            val unparsed = sources.count { it.status == "UNPARSED" }
            val financialSeen = understood + unparsed
            val confirmed = audit.filter { it.action == "REVIEWED" }.mapNotNull { it.transactionId }.toSet()
            val corrected = audit.filter { it.action in setOf("RECATEGORISED", "RENAMED", "MERGED", "UNMERGED", "TRANSFER_REJECTED", "DELETED") }.mapNotNull { it.transactionId }.toSet()
            val checked = confirmed + corrected
            val out = ArrayList<HealthRow>()
            out += HealthRow("Bank SMS understood",
                if (financialSeen == 0) "-" else "${understood * 100 / financialSeen}%",
                "$understood of $financialSeen financial-looking messages were read; $unparsed could not be. Measured.", "review", unparsed > 0)
            out += HealthRow("Classification accuracy (measured)",
                if (checked.isEmpty()) "Not measured yet" else "${(checked.size - corrected.size).coerceAtLeast(0) * 100 / checked.size}%",
                if (checked.isEmpty()) "Becomes measurable as you confirm or correct transactions." else
                    "Of ${checked.size} transactions you checked, ${corrected.size} needed a correction. This is real accuracy, unlike the confidence scores.", "review", false)
            out += HealthRow("Average confidence score (heuristic)",
                if (txns.isEmpty()) "-" else "${txns.sumOf { it.confidence } / txns.size}%", "The classifier's own estimate. Not a measured accuracy.", null, false)
            val unknownMerchants = txns.count { it.event() == EventType.EXPENSE && it.merchantName == null && it.merchantRaw == null }
            out += HealthRow("Expenses with no merchant", "$unknownMerchants", "The bank alert did not name a payee.", Routes.txns(cat = Categories.UNCATEGORISED, period = "LIFETIME"), unknownMerchants > 0)
            val uncategorised = txns.count { it.categoryId == Categories.UNCATEGORISED && !it.excluded }
            out += HealthRow("Uncategorised", "$uncategorised", "Spending with no category yet.", Routes.txns(cat = Categories.UNCATEGORISED, period = "LIFETIME"), uncategorised > 0)
            val everything = db.transactions().all().filter { !it.isDemo }
            val provisional = everything.filter { it.reviewReason == ReviewReason.PROBABLE_DUPLICATE && it.isLinkedDuplicate }
            out += HealthRow("Probable duplicates left out of totals", "${provisional.size} · ${com.moneylens.core.Money.format(provisional.sumOf { it.amountMinor })}",
                "How calculated: undecided alerts with strong evidence of being a second report of one payment (unchanged balance, or a payment-app report paired with one bank alert). " +
                    "They are excluded until you decide, so totals are lower by this amount than if they were counted. Reversible in Review.", "review", provisional.isNotEmpty())
            val weak = everything.filter { it.reviewReason == ReviewReason.PROBABLE_DUPLICATE && !it.isLinkedDuplicate }
            out += HealthRow("Possible duplicates still counted", "${weak.size} · ${com.moneylens.core.Money.format(weak.sumOf { it.amountMinor })}",
                "How calculated: undecided alerts with only weak evidence (same amount and time). Counted until you decide, because repeat payments are common.", "review", weak.isNotEmpty())
            val unresolved = everything.filter { it.reviewReason != null && !it.excluded }
            out += HealthRow("Money affected by open decisions", com.moneylens.core.Money.format(unresolved.sumOf { it.amountMinor }),
                "How calculated: sum of amounts of the ${unresolved.size} transactions still waiting for a review decision (any reason).", "review", unresolved.isNotEmpty())
            val transfers = txns.count { it.reviewReason == ReviewReason.TRANSFER_SUGGESTED }
            out += HealthRow("Unconfirmed own-account transfers", "$transfers", "Counted as transfers only after you confirm.", "review", transfers > 0)
            val held = txns.count { it.reviewReason == ReviewReason.SUSPECTED_SPAM || it.reviewReason == ReviewReason.UNTRUSTED_SENDER }
            out += HealthRow("Unverified alerts held back", "$held", "Not counted in totals until confirmed.", "review", held > 0)
            val stale = accounts.count { a -> a.lastBalanceAt == null || now - (a.lastBalanceAt ?: 0L) > 30L * 86_400_000 }
            out += HealthRow("Accounts with stale balance", "$stale of ${accounts.size}", "No balance reported in an SMS in the last 30 days.", "accounts", stale > 0)
            // ---- statement reconciliation
            val imports = db.statements().all().filter { it.undoneAt == null }
            val counted = txns.filter { !it.excluded && !it.isDemo }
            val sms = counted.count { it.source == "SMS" }
            val verified = counted.count { it.statementVerifiedAt != null }
            out += HealthRow("Transactions from SMS", "$sms", "How calculated: counted transactions whose source is a bank or payment SMS.", null, false)
            out += HealthRow("Statement-verified transactions", if (counted.isEmpty()) "-" else "$verified of ${counted.size} (${verified * 100 / counted.size}%)",
                "How calculated: counted transactions matched to a row in an applied bank or card statement (confirmed matches, or suggestions you ticked).", "statement", false)
            val unmatchedLines = imports.sumOf { (it.lines - it.matched - it.added).coerceAtLeast(0) }
            out += HealthRow("Statement rows left unmatched", "$unmatchedLines",
                "How calculated: rows in applied statements that matched no SMS record and that you chose not to add.", "statement", unmatchedLines > 0)
            val zone = java.time.ZoneId.systemDefault()
            val unmatchedSms = counted.count { t -> t.source == "SMS" && t.statementVerifiedAt == null && imports.any { i ->
                i.accountId == t.accountId && java.time.Instant.ofEpochMilli(t.txnTime).atZone(zone).toLocalDate().toEpochDay() in i.fromDay..i.toDay } }
            out += HealthRow("SMS records not on their statement", "$unmatchedSms",
                "How calculated: SMS transactions dated inside a period covered by an applied statement for the same account, but not matched to any of its rows. Often a duplicate alert or a different account.", Routes.txns(period = "LIFETIME"), unmatchedSms > 0)
            for (a in accounts.filter { !it.isDemo }) {
                val mine = imports.filter { it.accountId == a.id }
                val label = (a.displayName ?: a.institution) + " ••" + a.mask
                if (mine.isEmpty()) { out += HealthRow("Reconciled: $label", "Never", "No statement applied for this account.", "statement", false); continue }
                val days = mine.flatMap { (it.fromDay..it.toDay).toList() }.toSet()
                val last = mine.maxByOrNull { it.importedAt }!!
                val complete = mine.count { it.completeness == "VERIFIED_COMPLETE" }
                out += HealthRow("Reconciled: $label",
                    "Last ${java.time.Instant.ofEpochMilli(last.importedAt).atZone(zone).toLocalDate()} · ${days.size} days covered",
                    "How calculated: union of the date ranges of applied statements for this account, latest ending ${java.time.LocalDate.ofEpochDay(mine.maxOf { it.toDay })}. " +
                        "$complete of ${mine.size} statement(s) were verified complete against their own opening/closing figures; the rest are internally consistent at best.", "statement", false)
            }
            out += HealthRow("Statement history", "${imports.size} applied · ${db.statements().all().count { it.undoneAt != null }} undone", "Every import can be reviewed and undone.", "statement", false)
            val expenses = counted.filter { it.event() == EventType.EXPENSE && it.direction == "DEBIT" }
            val categorised = expenses.filter { it.categoryId != Categories.UNCATEGORISED }
            out += HealthRow("Category completeness", if (expenses.isEmpty()) "-" else "${categorised.size * 100 / expenses.size}% of items · ${if (expenses.sumOf { it.amountMinor } == 0L) 0 else categorised.sumOf { it.amountMinor } * 100 / expenses.sumOf { it.amountMinor }}% of money",
                "How calculated: counted spending transactions with a category other than Uncategorised, by count and by amount.", Routes.txns(cat = Categories.UNCATEGORISED, period = "LIFETIME"), categorised.size < expenses.size)
            val manual = txns.count { it.source == "MANUAL" }
            val edited = txns.count { it.userEdited && it.source != "MANUAL" }
            out += HealthRow("Manual vs automatic", "${txns.size - manual - edited} auto · $edited corrected · $manual manual", "How each transaction's details were established.", null, false)
            out
        }
    }
}

@Composable
fun DataHealthScreen(back: () -> Unit, open: (String) -> Unit, vm: DataHealthViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    val fin = LocalFin.current
    LaunchedEffect(Unit) { vm.load() }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
        BackTitle("Data health", back)
        Text("How complete and reliable your RupeeThread records are. Tap an item to resolve it.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
        SectionTitle("Quality")
        AppCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (rows.isEmpty()) Text("Calculating…", color = fin.muted)
                rows.forEach { r ->
                    Column(Modifier.fillMaxWidth().clickable(enabled = r.route != null) { r.route?.let(open) }) {
                        Row { Text(r.label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text(r.value, color = if (r.attention) fin.warning else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall) }
                        Text(r.note, style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    }
                }
            }
        }
    }
}
