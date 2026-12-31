package com.moneylens.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneylens.app.data.DataEvents
import com.moneylens.app.ingest.Sync
import com.moneylens.app.ui.HomeState
import com.moneylens.app.ui.HomeViewModel
import com.moneylens.app.ui.Routes
import com.moneylens.app.ui.components.AttentionBanner
import com.moneylens.app.ui.components.BrandLockup
import com.moneylens.app.ui.components.CircleIconButton
import com.moneylens.app.ui.components.Donut
import com.moneylens.app.ui.components.EmptyState
import com.moneylens.app.ui.components.HealthGauge
import com.moneylens.app.ui.components.MLCard
import com.moneylens.app.ui.components.MetricCell
import com.moneylens.app.ui.components.PeriodPill
import com.moneylens.app.ui.components.QuickAction
import com.moneylens.app.ui.components.Reveal
import com.moneylens.app.ui.components.SectionHeader
import com.moneylens.app.ui.components.SkeletonRows
import com.moneylens.app.ui.components.Slice
import com.moneylens.app.ui.components.StatTile
import com.moneylens.app.ui.components.TxnRow
import com.moneylens.app.ui.components.ago
import com.moneylens.app.ui.components.categoryColor
import com.moneylens.app.ui.components.PrimaryButton
import com.moneylens.app.ui.components.money
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.MLIcons
import com.moneylens.app.ui.theme.NumberStyle
import com.moneylens.app.ui.theme.Radius
import com.moneylens.app.ui.theme.Space
import com.moneylens.core.DateParsing
import java.time.LocalTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(open: (String) -> Unit, wide: Boolean = false, vm: HomeViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    LaunchedEffect(refreshing) { if (refreshing) { kotlinx.coroutines.delay(1200); refreshing = false } }
    var adding by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { refreshing = true; Sync.reconcileNow(ctx); DataEvents.bump() },
    ) { HomeContent(open, wide, vm, onAdd = { adding = true }) }
    if (adding) ManualEntryDialog(onDismiss = { adding = false })
}

private fun greeting(): String = when (LocalTime.now(DateParsing.IST).hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    else -> "Good evening"
}

private fun firstName(names: List<String>): String? = names.firstOrNull()?.trim()?.split(Regex("\\s+"))?.firstOrNull()
    ?.lowercase()?.replaceFirstChar { it.uppercase() }?.takeIf { it.length in 2..20 }

@Composable
private fun HomeContent(open: (String) -> Unit, wide: Boolean, vm: HomeViewModel, onAdd: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    var explainHealth by remember { mutableStateOf(false) }

    val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 400 && !wide
    val top: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            BrandLockup(Modifier.weight(1f), tagline = null)
            val b = 48.dp
            CircleIconButton(MLIcons.search, "Search transactions", size = b) { open(Routes.txns(period = "LIFETIME")) }
            Spacer(Modifier.width(4.dp))
            CircleIconButton(MLIcons.shield, "Security Centre", dot = LocalFin.current.brand, size = b) { open("security") }
            Spacer(Modifier.width(4.dp))
            CircleIconButton(MLIcons.accountCircle, "Settings", size = b) { open("settings") }
        }
        val name = firstName(st.settings.ownerNames)
        val greet: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                Text(if (name != null) "${greeting()}, $name" else greeting(), style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (narrow) {
            greet(Modifier.padding(top = 16.dp))
            PeriodPill(period, Modifier.padding(top = 12.dp)) { vm.period.value = it }
        } else {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                greet(Modifier.weight(1f))
                PeriodPill(period) { vm.period.value = it }
            }
        }
    }
    val hero: @Composable () -> Unit = { Reveal { HeroCard(st, period.name, open, showIcons = !narrow) } }
    val actions: @Composable () -> Unit = {
        val fin = LocalFin.current
        Column(Modifier.fillMaxWidth().padding(top = Space.md), verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            PrimaryButton("Add expense", icon = MLIcons.addCircle, onClick = onAdd)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                QuickAction(MLIcons.download, "Import history", fin.muted, Modifier.weight(1f)) { open("import") }
                QuickAction(MLIcons.rule, "Review items", if (st.reviewCount > 0) fin.warning else fin.muted, Modifier.weight(1f)) { open("review") }
                QuickAction(MLIcons.cloudUpload, "Backup", fin.muted, Modifier.weight(1f)) { open("security") }
            }
        }
    }
    val banners: @Composable () -> Unit = {
        if (st.reviewCount > 0 || st.foreignCount > 0 || st.provisionalCount > 0) {
            val parts = buildList {
                if (st.provisionalCount > 0) add("${st.provisionalCount} likely duplicate${if (st.provisionalCount == 1) "" else "s"} (${money(st.provisionalAmount)}) left out of these totals until you confirm")
                if (st.duplicateCount > 0) add("${st.duplicateCount} possible duplicate${if (st.duplicateCount == 1) "" else "s"} (${money(st.duplicateAmount)}, counted until you decide)")
                if (st.uncategorisedCount > 0) add("${st.uncategorisedCount} need a category")
                if (st.foreignCount > 0) add("${st.foreignCount} foreign-currency item(s) not in rupee totals")
            }
            AttentionBanner("${st.reviewCount} item${if (st.reviewCount == 1) "" else "s"} to review", parts.joinToString(" · "),
                Modifier.padding(top = 16.dp)) { open("review") }
        }
        val lastBackup = st.settings.lastBackupAt
        if (st.recent.isNotEmpty() && (lastBackup == null || System.currentTimeMillis() - lastBackup > 30L * 86_400_000)) {
            AttentionBanner(if (lastBackup == null) "No encrypted backup yet" else "Backup is over 30 days old",
                "If this phone is lost or reset, your history can't be recovered without one.",
                Modifier.padding(top = 10.dp), icon = MLIcons.cloudUpload, tint = LocalFin.current.transfer) { open("security") }
        }
    }
    val bento: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            if (maxWidth >= 480.dp) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WhereMoneyWent(st, vm, period.name, open, Modifier.weight(1.45f).fillMaxHeight())
                    HealthCard(st, Modifier.weight(1f).fillMaxHeight()) { explainHealth = true }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WhereMoneyWent(st, vm, period.name, open, Modifier.fillMaxWidth())
                    HealthCard(st, Modifier.fillMaxWidth()) { explainHealth = true }
                }
            }
        }
    }
    val beyond: @Composable () -> Unit = { BeyondSpending(st, period.name, open) }
    val unusual: @Composable () -> Unit = {
        if (st.unusual.isNotEmpty()) {
            SectionHeader("Worth a look")
            MLCard(contentPadding = PaddingValues(vertical = 6.dp)) {
                Text("Larger than your usual for these categories. Not necessarily a problem.", style = MaterialTheme.typography.bodySmall,
                    color = LocalFin.current.muted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                st.unusual.forEach { t -> TxnRow(t, vm.repo.categoryName(t.categoryId, st.custom)) { open(Routes.detail(t.id)) } }
            }
        }
    }
    val recent: @Composable () -> Unit = {
        SectionHeader("Recent transactions", action = "See all", onAction = { open(Routes.txns(period = period.name)) })
        when {
            !st.loaded -> MLCard { SkeletonRows(4) }
            st.recent.isEmpty() -> MLCard {
                EmptyState("Nothing here yet", "No transactions in ${period.label.lowercase()}. New bank alerts appear automatically, or read your past messages now.",
                    icon = MLIcons.receiptLong, action = "Import history", onAction = { open("import") })
            }
            else -> MLCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                st.recent.take(6).forEachIndexed { i, t ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = LocalFin.current.stroke)
                    TxnRow(t, vm.repo.categoryName(t.categoryId, st.custom)) { open(Routes.detail(t.id)) }
                }
            }
        }
    }
    val footer: @Composable () -> Unit = {
        val fin = LocalFin.current
        Row(Modifier.fillMaxWidth().padding(top = 18.dp).clip(Radius.chip).clickable { open("diagnostics") }.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(fin.income))
            Spacer(Modifier.width(8.dp))
            Text("On-device · offline · last SMS ${ago(st.settings.lastSmsDetectedAt)} · inbox checked ${ago(st.settings.lastReconcileAt)}",
                style = MaterialTheme.typography.bodySmall, color = fin.muted, maxLines = 2)
        }
        Spacer(Modifier.height(24.dp))
    }

    val canvas = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    if (wide) {
        Row(canvas.statusBarsPadding().padding(horizontal = Space.xl), horizontalArrangement = Arrangement.spacedBy(Space.xl)) {
            Column(Modifier.weight(1.1f).verticalScroll(rememberScrollState())) { top(); Spacer(Modifier.height(16.dp)); hero(); actions(); banners(); beyond(); footer() }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 8.dp)) { recent(); bento(); unusual(); Spacer(Modifier.height(24.dp)) }
        }
    } else {
        LazyColumn(canvas.statusBarsPadding(), contentPadding = PaddingValues(horizontal = Space.screen)) {
            item { top() }
            item { Spacer(Modifier.height(16.dp)); hero() }
            item { actions() }
            item { banners() }
            item { recent() }
            item { bento() }
            item { unusual() }
            item { beyond() }
            item { footer() }
        }
    }
    if (explainHealth) HealthSheet(st) { explainHealth = false }
}

@Composable
private fun HeroCard(st: HomeState, period: String, open: (String) -> Unit, showIcons: Boolean = true) {
    val fin = LocalFin.current
    val s = st.summary
    MLCard(
        onClick = { open(Routes.txns(period = period)) },
        brush = SolidColor(fin.cardHigh),
        borderColor = fin.stroke,
        shape = Radius.xl,
        contentPadding = PaddingValues(0.dp),
    ) {
        Column(Modifier.padding(Space.md)) {
            Text("Actual spending", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
            Text(if (st.loaded) money(s?.netExpenseMinor ?: 0) else "…", style = MaterialTheme.typography.displaySmall.merge(NumberStyle))
            val change = com.moneylens.core.FinancialHealth.changePercent(s?.netExpenseMinor ?: 0, st.previous?.netExpenseMinor)
            if (change != null) {
                val down = change <= 0
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    androidx.compose.material3.Icon(if (down) MLIcons.trendingDown else MLIcons.trendingUp, null,
                        tint = if (down) fin.income else fin.expense, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("${kotlin.math.abs(change)}%", style = MaterialTheme.typography.labelLarge, color = if (down) fin.income else fin.expense)
                    Text(" vs ${st.previousLabel.lowercase()}", style = MaterialTheme.typography.bodyMedium, color = fin.muted)
                }
            }
            Text("Net of refunds. Transfers, card bills, EMIs and investments are shown separately.",
                style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(top = 6.dp))
            HorizontalDivider(Modifier.padding(vertical = 16.dp), color = fin.stroke)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                // Stack the full values on a folded cover or at larger font scales.
                val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val income = money(s?.incomeMinor ?: 0)
                val flow = money(s?.netExternalCashFlowMinor ?: 0)
                val savings = s?.savingsRatePercent?.let { "$it%" } ?: "–"
                if (!st.loaded) {
                    SkeletonRows(2)
                } else if (maxWidth < (420 * scale).dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
                        listOf("Income" to income, "Net cash flow" to flow, "Savings rate" to savings).forEach { (label, value) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = fin.muted)
                                Text(value, Modifier.weight(1.3f), style = MaterialTheme.typography.titleMedium.merge(NumberStyle),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
                            }
                        }
                    }
                } else {
                    val icons = showIcons && maxWidth >= (560 * scale).dp
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                        MetricCell(MLIcons.accountBalanceWallet, fin.income, "Income", income, Modifier.weight(1f), showIcon = icons)
                        MetricCell(MLIcons.queryStats, fin.brand, "Net cash flow", flow, Modifier.weight(1f), showIcon = icons)
                        MetricCell(MLIcons.percent, fin.brand, "Savings rate", savings, Modifier.weight(0.8f), showIcon = icons)
                    }
                }
            }
        }
    }
}

@Composable
private fun WhereMoneyWent(st: HomeState, vm: HomeViewModel, period: String, open: (String) -> Unit, modifier: Modifier) {
    val fin = LocalFin.current
    MLCard(modifier, onClick = { open("insights") }) {
        Text("Where your money went", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))
        if (st.categories.isEmpty()) {
            Text("Categories appear once spending is recorded.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
            return@MLCard
        }
        val top = st.categories.take(5)
        val rest = st.categories.drop(5).sumOf { it.second }
        val total = st.categories.sumOf { it.second }.coerceAtLeast(1L)
        val slices = top.map { (id, v) -> Slice(id, vm.repo.categoryName(id, st.custom), v, categoryColorFor(id, top.indexOfFirst { it.first == id })) } +
            (if (rest > 0) listOf(Slice("", "Others", rest, fin.muted)) else emptyList())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(contentAlignment = Alignment.Center) {
                Donut(slices, Modifier.size(112.dp)) { sl -> if (sl.key.isNotEmpty()) open(Routes.txns(cat = sl.key, period = period)) }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Spending", style = MaterialTheme.typography.labelSmall, color = fin.muted)
                    Text(money(total).substringBefore('.'), style = MaterialTheme.typography.labelLarge.merge(NumberStyle), maxLines = 1)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                slices.forEach { sl ->
                    Row(Modifier.clickable(enabled = sl.key.isNotEmpty()) { open(Routes.txns(cat = sl.key, period = period)) }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(sl.color))
                        Spacer(Modifier.width(7.dp))
                        Text(sl.label, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("${(sl.value * 1000 / total) / 10.0}%", style = MaterialTheme.typography.labelMedium.merge(NumberStyle), color = fin.muted)
                    }
                }
            }
        }
    }
}

/** Distinct colours for the top slices: category group colour, nudged so neighbours stay distinguishable. */
@Composable
private fun categoryColorFor(id: String, index: Int): androidx.compose.ui.graphics.Color {
    val base = categoryColor(id)
    val fallback = listOf(LocalFin.current.brand, LocalFin.current.transfer, LocalFin.current.warning, LocalFin.current.expense, LocalFin.current.lavender)
    return if (id == com.moneylens.core.Categories.UNCATEGORISED) LocalFin.current.muted else if (index in fallback.indices) fallback[index] else base
}

@Composable
private fun HealthCard(st: HomeState, modifier: Modifier, onClick: () -> Unit) {
    val fin = LocalFin.current
    val h = st.health
    MLCard(modifier, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Financial health", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            androidx.compose.material3.Icon(MLIcons.info, "How this is worked out", tint = fin.muted, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            HealthGauge(h?.score, Modifier.size(118.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 6.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(h?.score?.toString() ?: "–", style = MaterialTheme.typography.headlineLarge.merge(NumberStyle))
                    if (h?.score != null) Text("/100", style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(bottom = 5.dp))
                }
                val sc = h?.score
                Text(h?.label ?: "", style = MaterialTheme.typography.labelLarge, color = when {
                    sc == null -> fin.muted; sc >= 65 -> fin.income; sc >= 45 -> fin.warning; else -> fin.expense
                })
            }
        }
        Text(h?.headline ?: "", style = MaterialTheme.typography.bodySmall, color = fin.muted, maxLines = 3)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HealthSheet(st: HomeState, onDismiss: () -> Unit) {
    val fin = LocalFin.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 28.dp).navigationBarsPadding()) {
            Text("How your score is worked out", style = MaterialTheme.typography.titleLarge)
            Text("An indicative score for the selected period, built only from your recorded transactions. It is not a credit score or financial advice.",
                style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
            val h = st.health
            if (h == null || h.parts.isEmpty()) Text(h?.headline ?: "Not enough data yet.", style = MaterialTheme.typography.bodyMedium)
            h?.parts?.forEach { p ->
                Column(Modifier.padding(vertical = 8.dp)) {
                    Row {
                        Text(p.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text("${p.points} / ${p.max}", style = MaterialTheme.typography.labelLarge.merge(NumberStyle))
                    }
                    com.moneylens.app.ui.components.AnimatedBar(p.points.toFloat() / p.max, fin.brand, Modifier.padding(vertical = 6.dp), height = 6.dp)
                    Text(p.detail, style = MaterialTheme.typography.bodySmall, color = fin.muted)
                }
            }
        }
    }
}

@Composable
private fun BeyondSpending(st: HomeState, period: String, open: (String) -> Unit) {
    val fin = LocalFin.current
    val s = st.summary
    SectionHeader("Beyond spending")
    Text("Money that moved but isn't day-to-day spending.", style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(bottom = 10.dp))
    val tiles = listOf(
        Triple("Investments", s?.investmentsMinor, Triple(fin.investment, MLIcons.trendingUp, "investments")),
        Triple("Loans & EMIs", s?.debtServicingMinor, Triple(fin.debt, MLIcons.accountBalance, "commitments")),
        Triple("Insurance", s?.insuranceMinor, Triple(fin.expense, MLIcons.healthAndSafety, "commitments.insurance")),
        Triple("To people / family", s?.peopleTransfersMinor, Triple(fin.transfer, MLIcons.group, "transfers.people")),
        Triple("Own-account transfers", s?.internalTransfersMinor, Triple(fin.transfer, MLIcons.syncAlt, "transfers.own")),
        Triple("Card bills paid", s?.cardSettlementsMinor, Triple(fin.transfer, MLIcons.creditCard, "transfers.card_settlement")),
        Triple("Cash withdrawn", s?.cashWithdrawalsMinor, Triple(fin.transfer, MLIcons.localAtm, "transfers.cash")),
        Triple("Refunds", s?.refundsMinor, Triple(fin.income, MLIcons.undo, "")),
    )
    tiles.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (label, v, meta) ->
                val (color, icon, cat) = meta
                StatTile(label, v, color, Modifier.weight(1f), icon = icon) {
                    open(if (cat.isEmpty()) Routes.txns(period = period) else Routes.txns(cat = cat, period = period))
                }
            }
        }
    }
}
