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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneylens.app.ui.HomeViewModel
import com.moneylens.app.ui.Routes
import com.moneylens.app.ui.components.AppCard
import com.moneylens.app.ui.components.Donut
import com.moneylens.app.ui.components.PeriodChips
import com.moneylens.app.ui.components.ProgressBar
import com.moneylens.app.ui.components.SectionTitle
import com.moneylens.app.ui.components.Slice
import com.moneylens.app.ui.components.StatTile
import com.moneylens.app.ui.components.TxnRow
import com.moneylens.app.ui.components.ago
import com.moneylens.app.ui.components.money
import com.moneylens.app.ui.components.palette
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.NumberStyle

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(open: (String) -> Unit, vm: HomeViewModel = hiltViewModel()) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var refreshing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(refreshing) {
        if (refreshing) { kotlinx.coroutines.delay(1500); refreshing = false }
    }
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            com.moneylens.app.ingest.Sync.reconcileNow(ctx)
            com.moneylens.app.data.DataEvents.bump()
        },
    ) { HomeContent(open, vm) }
}

@Composable
private fun HomeContent(open: (String) -> Unit, vm: HomeViewModel) {
    val st by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val fin = LocalFin.current
    val s = st.summary
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(16.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("MoneyLens", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(period.label, style = MaterialTheme.typography.headlineMedium)
                }
                IconButton(onClick = { open("security") }) { Icon(Icons.Default.Lock, "Security Centre") }
                IconButton(onClick = { open("datahealth") }) { Icon(Icons.Default.CheckCircle, "Data health") }
                IconButton(onClick = { open("diagnostics") }) { Icon(Icons.Default.Refresh, "Sync health") }
                IconButton(onClick = { open("settings") }) { Icon(Icons.Default.Settings, "Settings") }
            }
            PeriodChips(period, { vm.period.value = it })
        }
        item {
            // Hero: genuine spending, net of refunds. Transfers, card bills, EMIs and investments are shown separately.
            AppCard(Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { open(Routes.txns(period = period.name)) }) {
                Column(Modifier.padding(20.dp)) {
                    Text("Actual spending", style = MaterialTheme.typography.labelLarge, color = fin.muted)
                    Text(money(s?.netExpenseMinor ?: 0), style = MaterialTheme.typography.displaySmall.merge(NumberStyle))
                    val prev = st.previous?.netExpenseMinor
                    if (prev != null && s != null && prev > 0) {
                        val pct = ((s.netExpenseMinor - prev) * 100 / prev).toInt()
                        Text("${if (pct >= 0) "▲" else "▼"} ${kotlin.math.abs(pct)}% vs ${st.previousLabel.lowercase()}",
                            color = if (pct > 0) fin.expense else fin.income, style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column { Text("Income", color = fin.muted, style = MaterialTheme.typography.labelMedium); Text(money(s?.incomeMinor ?: 0), color = fin.income, style = MaterialTheme.typography.titleMedium.merge(NumberStyle)) }
                        Column { Text("Net cash flow", color = fin.muted, style = MaterialTheme.typography.labelMedium); Text(money(s?.netExternalCashFlowMinor ?: 0), style = MaterialTheme.typography.titleMedium.merge(NumberStyle)) }
                        s?.savingsRatePercent?.let { r -> Column { Text("Savings rate", color = fin.muted, style = MaterialTheme.typography.labelMedium); Text("$r%", style = MaterialTheme.typography.titleMedium) } }
                    }
                }
            }
        }
        if (st.reviewCount > 0 || st.foreignCount > 0) item {
            AppCard(Modifier.fillMaxWidth().padding(top = 12.dp), onClick = { open("review") }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, null, tint = fin.warning)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${st.reviewCount} item${if (st.reviewCount == 1) "" else "s"} to review", style = MaterialTheme.typography.titleMedium)
                        val parts = buildList {
                            if (st.duplicateCount > 0) add("${st.duplicateCount} possible duplicate${if (st.duplicateCount == 1) "" else "s"} (${money(st.duplicateAmount)}, still counted until you decide)")
                            if (st.uncategorisedCount > 0) add("${st.uncategorisedCount} need a category")
                            if (st.foreignCount > 0) add("${st.foreignCount} foreign-currency item(s) not in rupee totals")
                        }
                        Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    }
                }
            }
        }
        val lastBackup = st.settings.lastBackupAt
        if (st.recent.isNotEmpty() && (lastBackup == null || System.currentTimeMillis() - lastBackup > 30L * 86_400_000)) item {
            AppCard(Modifier.fillMaxWidth().padding(top = 12.dp), onClick = { open("security") }) {
                Column(Modifier.padding(16.dp)) {
                    Text(if (lastBackup == null) "No encrypted backup yet" else "Backup is over 30 days old", style = MaterialTheme.typography.titleMedium)
                    Text("If this phone is lost or reset, your MoneyLens history cannot be recovered without one. Tap to create it.",
                        style = MaterialTheme.typography.bodySmall, color = fin.muted)
                }
            }
        }
        item {
            SectionTitle("Where the money went")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Investments", s?.investmentsMinor, fin.investment, Modifier.weight(1f)) { open(Routes.txns(cat = "investments", period = period.name)) }
                StatTile("Loans & EMIs", s?.debtServicingMinor, fin.debt, Modifier.weight(1f)) { open(Routes.txns(cat = "commitments", period = period.name)) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Insurance", s?.insuranceMinor, fin.expense, Modifier.weight(1f)) { open(Routes.txns(cat = "commitments.insurance", period = period.name)) }
                StatTile("To people / family", s?.peopleTransfersMinor, fin.transfer, Modifier.weight(1f), sub = "Not counted as spending") { open(Routes.txns(cat = "transfers.people", period = period.name)) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Own-account transfers", s?.internalTransfersMinor, fin.transfer, Modifier.weight(1f), sub = "Money moved, not spent") { open(Routes.txns(cat = "transfers.own", period = period.name)) }
                StatTile("Card bills paid", s?.cardSettlementsMinor, fin.transfer, Modifier.weight(1f), sub = "Purchases already counted") { open(Routes.txns(cat = "transfers.card_settlement", period = period.name)) }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Cash withdrawn", s?.cashWithdrawalsMinor, fin.transfer, Modifier.weight(1f)) { open(Routes.txns(cat = "transfers.cash", period = period.name)) }
                StatTile("Refunds", s?.refundsMinor, fin.income, Modifier.weight(1f)) { open(Routes.txns(period = period.name)) }
            }
        }
        if (st.categories.isNotEmpty()) item {
            SectionTitle("Spending by category")
            AppCard(Modifier.fillMaxWidth()) {
                val top = st.categories.take(7)
                val rest = st.categories.drop(7).sumOf { it.second }
                val slices = top.mapIndexed { i, (id, v) -> Slice(id, vm.repo.categoryName(id, st.custom), v, palette[i % palette.size]) } +
                    (if (rest > 0) listOf(Slice("", "Other", rest, fin.muted)) else emptyList())
                val total = st.categories.sumOf { it.second }.coerceAtLeast(1L)
                Column(Modifier.padding(16.dp)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Donut(slices, Modifier.size(180.dp)) { sl -> if (sl.key.isNotEmpty()) open(Routes.txns(cat = sl.key, period = period.name)) }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Spending", style = MaterialTheme.typography.labelMedium, color = fin.muted)
                            Text(money(total), style = MaterialTheme.typography.titleMedium.merge(NumberStyle))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    slices.forEach { sl ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = sl.key.isNotEmpty()) { open(Routes.txns(cat = sl.key, period = period.name)) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(sl.color))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(sl.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                ProgressBar(sl.value.toFloat() / total, sl.color, Modifier.padding(top = 4.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(money(sl.value), style = MaterialTheme.typography.bodyMedium.merge(NumberStyle))
                        }
                    }
                }
            }
        }
        if (st.unusual.isNotEmpty()) item {
            SectionTitle("Worth a look")
            AppCard(Modifier.fillMaxWidth()) {
                Column {
                    Text("Larger than your usual for these categories. Not necessarily a problem.", style = MaterialTheme.typography.bodySmall,
                        color = fin.muted, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
                    st.unusual.forEach { t -> TxnRow(t, vm.repo.categoryName(t.categoryId, st.custom)) { open(Routes.detail(t.id)) } }
                }
            }
        }
        item {
            SectionTitle("Recent", action = "All", onAction = { open(Routes.txns(period = period.name)) })
        }
        if (st.recent.isEmpty()) item {
            AppCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("No transactions in this period yet.", style = MaterialTheme.typography.bodyLarge)
                    Text("Check Sync health if you expected bank alerts here, or import past messages.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
                    Row { androidx.compose.material3.TextButton(onClick = { open("diagnostics") }) { Text("Sync health") }; androidx.compose.material3.TextButton(onClick = { open("import") }) { Text("Import history") } }
                }
            }
        }
        items(st.recent, key = { it.id }) { t -> TxnRow(t, vm.repo.categoryName(t.categoryId, st.custom)) { open(Routes.detail(t.id)) } }
        item {
            Spacer(Modifier.height(12.dp))
            Text("Last SMS detected ${ago(st.settings.lastSmsDetectedAt)} · inbox checked ${ago(st.settings.lastReconcileAt)}",
                style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.clickable { open("diagnostics") })
        }
    }
}
