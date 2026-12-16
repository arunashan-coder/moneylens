package com.moneylens.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneylens.app.data.AccountEntity
import com.moneylens.app.data.ReviewReason
import com.moneylens.app.data.displayName
import com.moneylens.app.ui.AccountsViewModel
import com.moneylens.app.ui.InsightsViewModel
import com.moneylens.app.ui.ReviewViewModel
import com.moneylens.app.ui.Routes
import com.moneylens.app.ui.components.AppCard
import com.moneylens.app.ui.components.CategoryPicker
import com.moneylens.app.ui.components.PairBars
import com.moneylens.app.ui.components.PeriodChips
import com.moneylens.app.ui.components.ProgressBar
import com.moneylens.app.ui.components.SectionTitle
import com.moneylens.app.ui.components.TxnRow
import com.moneylens.app.ui.components.fmtDateTime
import com.moneylens.app.ui.components.fmtDayYear
import com.moneylens.app.ui.components.money
import com.moneylens.app.ui.components.palette
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.NumberStyle
import com.moneylens.core.AccountType
import com.moneylens.core.Categories

@Composable
fun BackTitle(title: String, back: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        IconButton(onClick = back) { Icon(Icons.Default.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

// ============================================================ Review centre
@Composable
fun ReviewScreen(back: () -> Unit, open: (String) -> Unit, vm: ReviewViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    val unparsed by vm.unparsed.collectAsStateWithLifecycle()
    val custom by vm.custom.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var categorising by remember { mutableStateOf<Long?>(null) }
    var smsVisible by remember { mutableStateOf(false) }
    val auth = com.moneylens.app.security.LocalAuth.current
    val fin = LocalFin.current
    val dups = items.filter { it.txn.reviewReason == ReviewReason.PROBABLE_DUPLICATE }
    val transfers = items.filter { it.txn.reviewReason == ReviewReason.TRANSFER_SUGGESTED }
    val others = items.filter { it.txn.reviewReason !in setOf(ReviewReason.PROBABLE_DUPLICATE, ReviewReason.TRANSFER_SUGGESTED) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackTitle("Review centre", back)
        TabRow(selectedTabIndex = tab) {
            listOf("Duplicates (${dups.size})", "Transfers (${transfers.size})", "Confirm (${others.size})", "Not understood (${unparsed.size})")
                .forEachIndexed { i, s -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(s, maxLines = 2) }) }
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tab) {
                0 -> {
                    if (dups.isEmpty()) item { Text("No possible duplicates.", color = fin.muted) }
                    items(dups, key = { it.txn.id }) { r ->
                        AppCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text("${money(r.txn.amountMinor)} · same amount, close in time", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(6.dp))
                                CompareLine("A", r.partner?.displayName() ?: "#${r.txn.linkedId}", r.partner?.let { fmtDateTime(it.txnTime) } ?: "",
                                    r.partner?.reference, r.partner?.senderId) { r.partner?.let { open(Routes.detail(it.id)) } }
                                CompareLine("B", r.txn.displayName(), fmtDateTime(r.txn.txnTime), r.txn.reference, r.txn.senderId) { open(Routes.detail(r.txn.id)) }
                                Text(r.txn.explanation.lines().lastOrNull { it.startsWith("Reconciliation") }?.removePrefix("Reconciliation: ") ?: "",
                                    style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(top = 6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                    Button(onClick = { vm.duplicate(r.txn.id, true) }) { Text("Same payment") }
                                    OutlinedButton(onClick = { vm.duplicate(r.txn.id, false) }) { Text("Two payments") }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    if (transfers.isEmpty()) item { Text("No suggested transfers.", color = fin.muted) }
                    items(transfers, key = { it.txn.id }) { r ->
                        AppCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text("${money(r.txn.amountMinor)} between your accounts?", style = MaterialTheme.typography.titleMedium)
                                CompareLine("Out", r.partner?.let { "${it.institution ?: ""} XX${it.accountMask ?: "?"}" } ?: "?", r.partner?.let { fmtDateTime(it.txnTime) } ?: "", null, null) {}
                                CompareLine("In", "${r.txn.institution ?: ""} XX${r.txn.accountMask ?: "?"}", fmtDateTime(r.txn.txnTime), null, null) { open(Routes.detail(r.txn.id)) }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                    Button(onClick = { vm.transfer(r.txn.id, true) }) { Text("Yes, own transfer") }
                                    OutlinedButton(onClick = { vm.transfer(r.txn.id, false) }) { Text("No") }
                                }
                            }
                        }
                    }
                }
                2 -> {
                    if (others.isEmpty()) item { Text("Nothing to confirm.", color = fin.muted) }
                    items(others, key = { it.txn.id }) { r ->
                        AppCard(Modifier.fillMaxWidth()) {
                            Column {
                                TxnRow(r.txn, Categories.name(r.txn.categoryId)) { open(Routes.detail(r.txn.id)) }
                                Text(ReviewReason.label(r.txn.reviewReason) + ": " + (r.txn.explanation.lines().lastOrNull() ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(horizontal = 16.dp))
                                val held = r.txn.reviewReason in setOf(ReviewReason.SUSPECTED_SPAM, ReviewReason.UNTRUSTED_SENDER)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(12.dp)) {
                                    if (held) {
                                        Button(onClick = { auth.require("Delete transaction") { vm.delete(r.txn.id) } }) { Text("Delete: fake") }
                                        OutlinedButton(onClick = { vm.ok(r.txn.id) }) { Text("Real, count it") }
                                    } else {
                                        Button(onClick = { vm.ok(r.txn.id) }) { Text("Looks right") }
                                        OutlinedButton(onClick = { categorising = r.txn.id }) { Text("Set category") }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (!smsVisible) item { Button(onClick = { auth.require("Show bank messages") { smsVisible = true } }) { Text("Show message text") } }
                    item { Text("Messages that looked like transactions but could not be read. They are never counted. If one is a real transaction, add it manually and tell us the format (see Maintenance guide).",
                        style = MaterialTheme.typography.bodySmall, color = fin.muted) }
                    if (unparsed.isEmpty()) item { Text("None.", color = fin.muted) }
                    items(unparsed, key = { it.id }) { s ->
                        AppCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                Text("${s.sender ?: "?"} · ${fmtDateTime(s.receivedAt)}", style = MaterialTheme.typography.labelSmall, color = fin.muted)
                                if (smsVisible) Text(s.body ?: "(text not kept)", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                            }
                        }
                    }
                }
            }
        }
    }
    val cid = categorising
    if (cid != null) CategoryPicker(vm.repo.categories(custom), onDismiss = { categorising = null }, onPick = { vm.categorise(cid, it, true); categorising = null })
}

@Composable
private fun CompareLine(tag: String, name: String, time: String, ref: String?, sender: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp)) {
        Text(tag, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(36.dp))
        Column {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(time, ref?.let { "ref $it" }, sender).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = LocalFin.current.muted)
        }
    }
}

// ============================================================ Accounts
@Composable
fun AccountsScreen(open: (String) -> Unit, vm: AccountsViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<AccountEntity?>(null) }
    val fin = LocalFin.current
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Accounts", style = MaterialTheme.typography.headlineMedium)
            Text("Detected automatically from your bank alerts. Balances are as last reported in an SMS, not live bank balances.",
                style = MaterialTheme.typography.bodySmall, color = fin.muted)
        }
        if (rows.isEmpty()) item { Text("No accounts detected yet. They appear after the first bank alert is read.", color = fin.muted) }
        items(rows, key = { it.account.id }) { r ->
            val a = r.account
            AppCard(Modifier.fillMaxWidth(), onClick = { open(Routes.txns(account = a.id, period = "LIFETIME")) }) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.displayName ?: "${a.institution} XX${a.mask}", style = MaterialTheme.typography.titleMedium)
                            Text("${a.institution} · XX${a.mask} · ${typeLabel(a.type)}" + (if (a.isDemo) " · DEMO" else ""), style = MaterialTheme.typography.bodySmall, color = fin.muted)
                        }
                        TextButton(onClick = { editing = a }) { Text("Edit") }
                    }
                    val bal = a.lastBalanceMinor
                    if (bal != null && a.lastBalanceAt != null) {
                        Text("Last reported balance ${money(bal)}", style = MaterialTheme.typography.bodyLarge.merge(NumberStyle))
                        Text("as stated in an alert on ${fmtDayYear(a.lastBalanceAt)}; not verified against a statement", style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    }
                    a.availableCreditMinor?.let { Text("Available credit reported: ${money(it)}", style = MaterialTheme.typography.bodySmall) }
                    Spacer(Modifier.height(6.dp))
                    Text("This month: in ${money(r.inflow)} · out ${money(r.outflow)} · ${r.count} transactions", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    val e = editing
    if (e != null) {
        var name by remember(e.id) { mutableStateOf(e.displayName ?: "") }
        AlertDialog(onDismissRequest = { editing = null },
            title = { Text("${e.institution} XX${e.mask}") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, label = { Text("Friendly name, e.g. Salary account") }, singleLine = true)
                    Text("Account type", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 10.dp))
                    listOf(AccountType.SAVINGS_OR_CURRENT, AccountType.CREDIT_CARD, AccountType.DEBIT_CARD, AccountType.LOAN, AccountType.WALLET, AccountType.INVESTMENT).forEach { t ->
                        TextButton(onClick = { vm.setType(e, t.name); editing = null }) { Text((if (e.type == t.name) "● " else "○ ") + typeLabel(t.name)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.rename(e, name); editing = null }) { Text("Save name") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } })
    }
}

fun typeLabel(type: String): String = when (type) {
    "SAVINGS_OR_CURRENT" -> "Bank account"
    "CREDIT_CARD" -> "Credit card"
    "DEBIT_CARD" -> "Debit card"
    "CARD_UNKNOWN" -> "Card (type unconfirmed)"
    "LOAN" -> "Loan"
    "WALLET" -> "Wallet"
    "INVESTMENT" -> "Investment"
    "CASH" -> "Cash"
    else -> "Unknown"
}

// ============================================================ Insights
@Composable
fun InsightsScreen(open: (String) -> Unit, vm: InsightsViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val fin = LocalFin.current
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp)) {
        item {
            Text("Insights", style = MaterialTheme.typography.headlineMedium)
            PeriodChips(period, { vm.period.value = it })
            SectionTitle("Income vs spending · ${period.label} ${st.trendCaption}")
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    if (st.months.isNotEmpty()) PairBars(st.months, st.monthIncome, st.monthSpend, fin.income, fin.expense, labelEvery = st.labelEvery)
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Legend("Income", fin.income); Legend("Actual spending", fin.expense)
                    }
                }
            }
            SectionTitle("By category group")
        }
        val maxParent = st.parents.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
        items(st.parents, key = { "p_" + it.first }) { (id, v) ->
            Row(Modifier.fillMaxWidth().clickable { open(Routes.txns(cat = id, period = period.name)) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(Categories.name(id))
                    ProgressBar(v.toFloat() / maxParent, palette[(Categories.parents().indexOfFirst { it.id == id }).coerceAtLeast(0) % palette.size], Modifier.padding(top = 4.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text(money(v), style = MaterialTheme.typography.bodyMedium.merge(NumberStyle))
            }
        }
        item { SectionTitle("Categories") }
        items(st.categories, key = { "c_" + it.first }) { (id, v) ->
            Row(Modifier.fillMaxWidth().clickable { open(Routes.txns(cat = id, period = period.name)) }.padding(vertical = 8.dp)) {
                Text(vm.repo.categoryName(id, st.custom), Modifier.weight(1f))
                Text(money(v), style = MaterialTheme.typography.bodyMedium.merge(NumberStyle))
            }
        }
        item { SectionTitle("Top merchants") }
        items(st.merchants, key = { "m_" + it.first }) { (name, v, n) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Column(Modifier.weight(1f)) { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("$n transaction${if (n == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = fin.muted) }
                Text(money(v), style = MaterialTheme.typography.bodyMedium.merge(NumberStyle))
            }
        }
        item {
            val s = st.summary
            if (s != null) {
                SectionTitle("Cash flow statement · ${period.label}")
                AppCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        listOf(
                            "Total cash in (external)" to s.cashInflowMinor, "Total cash out (external)" to s.cashOutflowMinor,
                            "Income" to s.incomeMinor, "Actual spending (net of refunds)" to s.netExpenseMinor,
                            "Investments" to s.investmentsMinor, "Debt servicing" to s.debtServicingMinor, "Insurance" to s.insuranceMinor,
                            "Payments to people" to s.peopleTransfersMinor, "Money from people" to s.peopleReceiptsMinor,
                            "Own-account transfers" to s.internalTransfersMinor, "Card bills paid" to s.cardSettlementsMinor,
                            "Cash withdrawn" to s.cashWithdrawalsMinor, "Net external cash flow" to s.netExternalCashFlowMinor,
                        ).forEach { (k, v) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) { Text(k, Modifier.weight(1f), color = fin.muted); Text(money(v), style = NumberStyle) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

@Composable
private fun Legend(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(6.dp)); Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
