package com.moneylens.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.ScrollableTabRow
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
        BackTitle("Connect the Threads", back)
        Text("Review and organise related transactions.", style = MaterialTheme.typography.bodyMedium, color = LocalFin.current.muted, modifier = Modifier.padding(start = 16.dp, bottom = 4.dp))
        val groups by vm.groups.collectAsStateWithLifecycle()
        val last by vm.lastBatch.collectAsStateWithLifecycle()
        val decisions = groups.count { it.kind == com.moneylens.core.BulkReview.Kind.CATEGORY || it.kind == com.moneylens.core.BulkReview.Kind.TYPE }
        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 12.dp) {
            listOf("Grouped ($decisions)", "Duplicates (${dups.size})", "Transfers (${transfers.size})", "One by one (${others.size})", "Not understood (${unparsed.size})")
                .forEachIndexed { i, s -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(s, maxLines = 1) }) }
        }
        androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (tab) {
                0 -> groupedReview(groups, vm) { tab = it }
                1 -> {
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
                2 -> {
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
                3 -> {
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
        val lb = last
        if (lb != null) androidx.compose.foundation.layout.Box(Modifier.align(Alignment.BottomCenter)) {
            UndoBar(lb.second, { vm.undo() }, { vm.lastBatch.value = null })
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
private fun typeGroup(type: String): String = when (type) {
    "SAVINGS_OR_CURRENT" -> "Bank accounts"
    "CREDIT_CARD", "DEBIT_CARD", "CARD_UNKNOWN" -> "Cards"
    "WALLET" -> "Wallets"
    "LOAN" -> "Loans"
    "INVESTMENT" -> "Investments"
    else -> "Other"
}

@Composable
fun AccountsScreen(open: (String) -> Unit, vm: AccountsViewModel = hiltViewModel()) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<AccountEntity?>(null) }
    val fin = LocalFin.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = if (maxWidth > 700.dp) 2 else 1
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                com.moneylens.app.ui.components.ScreenHeader("Accounts", "Found automatically from your bank alerts")
                Row(Modifier.padding(top = 10.dp).clip(com.moneylens.app.ui.theme.Radius.md).background(fin.info.copy(alpha = 0.10f)).padding(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(com.moneylens.app.ui.theme.MLIcons.info, null, tint = fin.info, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Balances are as last stated in an SMS, not live bank balances. They're shown with the date they were reported.",
                        style = MaterialTheme.typography.bodySmall, color = fin.muted)
                }
            }
            if (rows.isEmpty()) item {
                com.moneylens.app.ui.components.EmptyState("No accounts yet", "Accounts appear after the first bank, card or wallet alert is read.",
                    icon = com.moneylens.app.ui.theme.MLIcons.accountBalanceWallet, action = "Import history", onAction = { open("import") })
            }
            rows.groupBy { typeGroup(it.account.type) }.forEach { (group, rs) ->
                item(key = "g_$group") {
                    Text(group, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp))
                }
                rs.chunked(cols).forEach { chunk ->
                    item(key = "a_" + chunk.joinToString("_") { it.account.id.toString() }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            chunk.forEach { r -> AccountCard(r, Modifier.weight(1f), open) { editing = r.account } }
                            if (chunk.size < cols) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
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

@Composable
private fun AccountCard(r: com.moneylens.app.ui.AccountRow, modifier: Modifier, open: (String) -> Unit, onEdit: () -> Unit) {
    val fin = LocalFin.current
    val a = r.account
    val tint = when (a.type) { "CREDIT_CARD" -> fin.lavender; "LOAN" -> fin.debt; "WALLET" -> fin.warning; "INVESTMENT" -> fin.investment; else -> fin.brand }
    com.moneylens.app.ui.components.MLCard(modifier, onClick = { open(Routes.txns(account = a.id, period = "LIFETIME")) },
        brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(tint.copy(alpha = 0.10f), fin.card, fin.card))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(com.moneylens.app.ui.theme.Radius.sm).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Text(a.institution.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase(),
                    style = MaterialTheme.typography.titleMedium, color = tint)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.displayName ?: a.institution, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("•••• ${a.mask}", style = MaterialTheme.typography.bodySmall.merge(com.moneylens.app.ui.theme.NumberStyle), color = fin.muted)
                    com.moneylens.app.ui.components.StatusPill(typeLabel(a.type), tint)
                    if (a.isDemo) com.moneylens.app.ui.components.StatusPill("Demo", fin.warning)
                }
            }
            com.moneylens.app.ui.components.CircleIconButton(com.moneylens.app.ui.theme.MLIcons.tune, "Edit account", onClick = onEdit)
        }
        val bal = a.lastBalanceMinor
        Spacer(Modifier.height(14.dp))
        if (bal != null && a.lastBalanceAt != null) {
            Text("Last reported balance", style = MaterialTheme.typography.labelMedium, color = fin.muted)
            Text(money(bal), style = MaterialTheme.typography.headlineMedium.merge(com.moneylens.app.ui.theme.NumberStyle))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(com.moneylens.app.ui.theme.MLIcons.history, null, tint = fin.muted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text("Stated in an alert on ${fmtDayYear(a.lastBalanceAt)} · not verified against a statement", style = MaterialTheme.typography.bodySmall, color = fin.muted)
            }
        } else {
            Text("No balance reported in alerts yet", style = MaterialTheme.typography.bodyMedium, color = fin.muted)
        }
        a.availableCreditMinor?.let { Text("Available credit reported: ${money(it)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
        androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 12.dp), color = fin.stroke)
        Text("This month · ${r.count} transaction${if (r.count == 1) "" else "s"}", style = MaterialTheme.typography.labelMedium, color = fin.muted)
        Spacer(Modifier.height(8.dp))
        val max = maxOf(r.inflow, r.outflow).coerceAtLeast(1L)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("In", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(34.dp))
            com.moneylens.app.ui.components.AnimatedBar(r.inflow.toFloat() / max, fin.income, Modifier.weight(1f), height = 8.dp)
            Text(money(r.inflow), style = MaterialTheme.typography.labelLarge.merge(com.moneylens.app.ui.theme.NumberStyle), color = fin.income,
                modifier = Modifier.padding(start = 10.dp).width(110.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Out", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(34.dp))
            com.moneylens.app.ui.components.AnimatedBar(r.outflow.toFloat() / max, fin.expense, Modifier.weight(1f), height = 8.dp)
            Text(money(r.outflow), style = MaterialTheme.typography.labelLarge.merge(com.moneylens.app.ui.theme.NumberStyle),
                modifier = Modifier.padding(start = 10.dp).width(110.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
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
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(
        androidx.compose.ui.graphics.Brush.verticalGradient(listOf(fin.canvasTop, MaterialTheme.colorScheme.background), endY = 900f))) {
        val wide = maxWidth > 700.dp
        val header: @Composable () -> Unit = {
            com.moneylens.app.ui.components.ScreenHeader("Insights", "The chapters of your money story: where it went, what changed")
            com.moneylens.app.ui.components.PeriodPill(period, Modifier.padding(top = 10.dp)) { vm.period.value = it }
        }
        val compare: @Composable () -> Unit = { CompareCards(st) }
        val chart: @Composable () -> Unit = {
            com.moneylens.app.ui.components.SectionHeader("Income vs spending")
            com.moneylens.app.ui.components.MLCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${period.label} · ${st.trendCaption}", style = MaterialTheme.typography.labelMedium, color = fin.muted, modifier = Modifier.weight(1f))
                    Legend("Income", fin.income); Spacer(Modifier.width(12.dp)); Legend("Spending", fin.expense)
                }
                Spacer(Modifier.height(12.dp))
                if (st.months.isNotEmpty() && (st.monthIncome.any { it > 0 } || st.monthSpend.any { it > 0 }))
                    PairBars(st.months, st.monthIncome, st.monthSpend, fin.income, fin.expense, labelEvery = st.labelEvery)
                else com.moneylens.app.ui.components.EmptyState("No activity in this period", "Pick a longer period to see the trend.", icon = com.moneylens.app.ui.theme.MLIcons.insights)
            }
        }
        val changed: @Composable () -> Unit = {
            if (st.changes.isNotEmpty()) {
                com.moneylens.app.ui.components.SectionHeader("What changed")
                com.moneylens.app.ui.components.MLCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                    Text("Compared with ${st.previousLabel.lowercase()}", style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                    st.changes.forEach { (id, now, before) ->
                        val up = now > before
                        Row(Modifier.fillMaxWidth().clickable { open(Routes.txns(cat = id, period = period.name)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            com.moneylens.app.ui.components.CategoryAvatar(id, size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(vm.repo.categoryName(id, st.custom), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${money(before)} → ${money(now)}", style = MaterialTheme.typography.bodySmall.merge(NumberStyle), color = fin.muted)
                            }
                            Icon(if (up) com.moneylens.app.ui.theme.MLIcons.trendingUp else com.moneylens.app.ui.theme.MLIcons.trendingDown, null,
                                tint = if (up) fin.expense else fin.income, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text((if (up) "+" else "−") + money(kotlin.math.abs(now - before)), style = MaterialTheme.typography.labelLarge.merge(NumberStyle),
                                color = if (up) fin.expense else fin.income)
                        }
                    }
                }
            }
        }
        val groups: @Composable () -> Unit = {
            com.moneylens.app.ui.components.SectionHeader("By category group")
            com.moneylens.app.ui.components.MLCard {
                if (st.parents.isEmpty()) Text("No spending recorded in this period.", color = fin.muted, style = MaterialTheme.typography.bodyMedium)
                val total = st.parents.sumOf { it.second }.coerceAtLeast(1L)
                val maxParent = st.parents.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
                st.parents.forEach { (id, v) ->
                    Row(Modifier.fillMaxWidth().clip(com.moneylens.app.ui.theme.Radius.sm).clickable { open(Routes.txns(cat = id, period = period.name)) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        com.moneylens.app.ui.components.CategoryAvatar(id, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row {
                                Text(Categories.name(id), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(money(v), style = MaterialTheme.typography.labelLarge.merge(NumberStyle))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 5.dp)) {
                                com.moneylens.app.ui.components.AnimatedBar(v.toFloat() / maxParent, com.moneylens.app.ui.components.categoryColor(id), Modifier.weight(1f), height = 7.dp)
                                Text("  ${v * 100 / total}%", style = MaterialTheme.typography.labelMedium.merge(NumberStyle), color = fin.muted)
                            }
                        }
                    }
                }
            }
        }
        val categories: @Composable () -> Unit = {
            if (st.categories.isNotEmpty()) {
                com.moneylens.app.ui.components.SectionHeader("Largest categories")
                com.moneylens.app.ui.components.MLCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                    st.categories.take(10).forEach { (id, v) ->
                        Row(Modifier.fillMaxWidth().clickable { open(Routes.txns(cat = id, period = period.name)) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            com.moneylens.app.ui.components.CategoryAvatar(id, size = 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(vm.repo.categoryName(id, st.custom), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(money(v), style = MaterialTheme.typography.labelLarge.merge(NumberStyle))
                        }
                    }
                }
            }
        }
        val merchants: @Composable () -> Unit = {
            if (st.merchants.isNotEmpty()) {
                com.moneylens.app.ui.components.SectionHeader("Top merchants")
                com.moneylens.app.ui.components.MLCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                    val max = st.merchants.maxOf { it.second }.coerceAtLeast(1L)
                    st.merchants.forEachIndexed { i, (name, v, n) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(palette[i % palette.size].copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                                Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleSmall, color = palette[i % palette.size])
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row {
                                    Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    Text(money(v), style = MaterialTheme.typography.labelLarge.merge(NumberStyle))
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                    com.moneylens.app.ui.components.AnimatedBar(v.toFloat() / max, palette[i % palette.size], Modifier.weight(1f), height = 6.dp)
                                    Text("  $n txn${if (n == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = fin.muted)
                                }
                            }
                        }
                    }
                }
            }
        }
        val statement: @Composable () -> Unit = {
            val s = st.summary
            if (s != null) {
                com.moneylens.app.ui.components.SectionHeader("Cash flow statement")
                com.moneylens.app.ui.components.MLCard {
                    listOf(
                        "Total cash in (external)" to s.cashInflowMinor, "Total cash out (external)" to s.cashOutflowMinor,
                        "Income" to s.incomeMinor, "Actual spending (net of refunds)" to s.netExpenseMinor,
                        "Investments" to s.investmentsMinor, "Debt servicing" to s.debtServicingMinor, "Insurance" to s.insuranceMinor,
                        "Payments to people" to s.peopleTransfersMinor, "Money from people" to s.peopleReceiptsMinor,
                        "Own-account transfers" to s.internalTransfersMinor, "Card bills paid" to s.cardSettlementsMinor,
                        "Cash withdrawn" to s.cashWithdrawalsMinor,
                    ).forEach { (k, v) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) { Text(k, Modifier.weight(1f), color = fin.muted, style = MaterialTheme.typography.bodyMedium); Text(money(v), style = MaterialTheme.typography.bodyMedium.merge(NumberStyle)) }
                    }
                    androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 8.dp), color = fin.stroke)
                    Row(Modifier.fillMaxWidth()) {
                        Text("Net external cash flow", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Text(money(s.netExternalCashFlowMinor), style = MaterialTheme.typography.titleSmall.merge(NumberStyle),
                            color = if (s.netExternalCashFlowMinor >= 0) fin.income else fin.expense)
                    }
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1.15f).verticalScroll(rememberScrollState())) { header(); compare(); chart(); groups(); Spacer(Modifier.height(32.dp)) }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 60.dp)) { changed(); merchants(); categories(); statement(); Spacer(Modifier.height(32.dp)) }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                item { header() }
                item { compare() }
                item { chart() }
                item { changed() }
                item { groups() }
                item { merchants() }
                item { categories() }
                item { statement(); Spacer(Modifier.height(32.dp)) }
            }
        }
    }
}

@Composable
private fun CompareCards(st: com.moneylens.app.ui.InsightsState) {
    val fin = LocalFin.current
    val s = st.summary; val p = st.previous
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            Triple("Spending", s?.netExpenseMinor, p?.netExpenseMinor) to true,
            Triple("Income", s?.incomeMinor, p?.incomeMinor) to false,
        ).forEach { (t, lowerIsBetter) ->
            val (label, now, before) = t
            com.moneylens.app.ui.components.MLCard(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = fin.muted)
                Text(money(now ?: 0).substringBefore('.'), style = MaterialTheme.typography.titleLarge.merge(NumberStyle), maxLines = 1, softWrap = false)
                val ch = com.moneylens.core.FinancialHealth.changePercent(now ?: 0, before)
                if (ch != null) {
                    val good = if (lowerIsBetter) ch <= 0 else ch >= 0
                    Text((if (ch >= 0) "▲ " else "▼ ") + "${kotlin.math.abs(ch)}% vs before", style = MaterialTheme.typography.labelMedium, color = if (good) fin.income else fin.expense, maxLines = 1)
                } else Text("No earlier data", style = MaterialTheme.typography.labelMedium, color = fin.muted, maxLines = 1)
            }
        }
    }
    com.moneylens.app.ui.components.MLCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            com.moneylens.app.ui.components.IconTile(com.moneylens.app.ui.theme.MLIcons.savings, fin.brand, size = 38.dp, iconSize = 20.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Kept after spending, EMIs and payments to people", style = MaterialTheme.typography.labelMedium, color = fin.muted)
                Text(s?.savingsRatePercent?.let { "$it% of income" } ?: "No income recorded", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Legend(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color)); Spacer(Modifier.width(6.dp)); Text(label, style = MaterialTheme.typography.bodySmall)
    }
}
