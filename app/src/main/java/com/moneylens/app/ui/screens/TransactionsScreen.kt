package com.moneylens.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.remember
import com.moneylens.app.ui.components.CircleIconButton
import com.moneylens.app.ui.components.EmptyState
import com.moneylens.app.ui.components.FlowChips
import com.moneylens.app.ui.components.MLChip
import com.moneylens.app.ui.components.MLSearchField
import com.moneylens.app.ui.components.PeriodPill
import com.moneylens.app.ui.components.PrimaryButton
import com.moneylens.app.ui.components.ScreenHeader
import com.moneylens.app.ui.components.SkeletonRows
import com.moneylens.app.ui.theme.MLIcons
import com.moneylens.app.ui.theme.NumberStyle
import com.moneylens.app.ui.theme.Space
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneylens.app.ui.ImportViewModel
import com.moneylens.app.ui.Routes
import com.moneylens.app.ui.TransactionsViewModel
import com.moneylens.app.ui.TxnFilter
import com.moneylens.app.ui.components.CategoryPicker
import com.moneylens.app.ui.components.PeriodChips
import com.moneylens.app.ui.components.TxnRow
import com.moneylens.app.ui.components.fmtDayYear
import com.moneylens.app.ui.components.money
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.core.Categories
import com.moneylens.core.Direction
import com.moneylens.core.Money

private enum class TxnSort(val label: String) { NEWEST("Newest first"), OLDEST("Oldest first"), LARGEST("Largest first"), SMALLEST("Smallest first") }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(open: (String) -> Unit, twoPane: Boolean, vm: TransactionsViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val cat by vm.category.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(TxnSort.NEWEST) }
    val fin = LocalFin.current
    val items = remember(st.items, sort) {
        when (sort) {
            TxnSort.NEWEST -> st.items
            TxnSort.OLDEST -> st.items.sortedBy { it.txnTime }
            TxnSort.LARGEST -> st.items.sortedByDescending { it.amountMinor }
            TxnSort.SMALLEST -> st.items.sortedBy { it.amountMinor }
        }
    }
    val byDate = sort == TxnSort.NEWEST || sort == TxnSort.OLDEST

    val list: @Composable (Modifier) -> Unit = { mod ->
        Box(mod) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
                item {
                    Column(Modifier.padding(horizontal = Space.screen).padding(top = 8.dp)) {
                        ScreenHeader("Transactions", if (st.loading) "Loading…" else "${st.items.size} transactions · spending ${money(st.summary?.netExpenseMinor ?: 0)} · income ${money(st.summary?.incomeMinor ?: 0)}") {
                            CircleIconButton(MLIcons.tune, "Filters and sort", dot = if (filter != TxnFilter.ALL || sort != TxnSort.NEWEST) fin.brand else null) { sheet = true }
                        }
                        MLSearchField(query, { vm.query.value = it }, "Merchant, amount, reference or a question", Modifier.padding(top = 12.dp))
                        if (st.interpretation.isNotEmpty()) Text("Understood as: " + st.interpretation.joinToString("; "),
                            style = MaterialTheme.typography.bodySmall, color = fin.brand, modifier = Modifier.padding(top = 6.dp, start = 6.dp))
                        Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            PeriodPill(period) { vm.period.value = it }
                            TxnFilter.values().forEach { f -> MLChip(f.label, f == filter) { vm.filter.value = f } }
                        }
                        val c = cat
                        if (c != null) MLChip("Category: ${vm.repo.categoryName(c, st.custom)}", true, Modifier.padding(top = 8.dp), icon = MLIcons.close) { vm.category.value = null }
                    }
                }
                if (st.loading) item { Box(Modifier.padding(horizontal = Space.screen)) { SkeletonRows(8) } }
                else if (items.isEmpty()) item {
                    EmptyState("Nothing matches", "Try a longer period, another filter, or clear the search.", icon = MLIcons.search,
                        action = "Show everything", onAction = { vm.query.value = ""; vm.filter.value = TxnFilter.ALL; vm.category.value = null; vm.period.value = com.moneylens.core.Period.LIFETIME })
                }
                if (byDate) {
                    val groups = items.groupBy { fmtDayYear(it.txnTime) }
                    groups.forEach { (day, rows) ->
                        stickyHeader(key = "d_$day") {
                            val out = rows.filter { it.direction == "DEBIT" && !it.isLinkedDuplicate && !it.excluded }.sumOf { it.amountMinor }
                            val inn = rows.filter { it.direction == "CREDIT" && !it.isLinkedDuplicate && !it.excluded }.sumOf { it.amountMinor }
                            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
                                .padding(horizontal = Space.screen, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(day, style = MaterialTheme.typography.labelLarge, color = fin.muted, modifier = Modifier.weight(1f))
                                if (inn > 0) Text("+" + money(inn) + "  ", style = MaterialTheme.typography.labelMedium.merge(NumberStyle), color = fin.income)
                                if (out > 0) Text("−" + money(out), style = MaterialTheme.typography.labelMedium.merge(NumberStyle), color = fin.muted)
                            }
                        }
                        items(rows, key = { it.id }) { t ->
                            TxnRow(t, vm.repo.categoryName(t.categoryId, st.custom)) { if (twoPane) { selected = t.id } else { open(Routes.detail(t.id)) } }
                        }
                    }
                } else {
                    items(items, key = { it.id }) { t ->
                        TxnRow(t, vm.repo.categoryName(t.categoryId, st.custom)) { if (twoPane) { selected = t.id } else { open(Routes.detail(t.id)) } }
                    }
                }
            }
            ExtendedFloatingActionButton(
                onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp),
                containerColor = fin.brand, contentColor = androidx.compose.ui.graphics.Color(0xFF00281E),
                icon = { Icon(MLIcons.add, null) }, text = { Text("Add", style = MaterialTheme.typography.labelLarge) },
            )
        }
    }

    Box(Modifier.statusBarsPadding()) {
        if (twoPane) {
            Row(Modifier.fillMaxSize()) {
                list(Modifier.weight(0.46f).fillMaxHeight())
                VerticalDivider(color = fin.stroke)
                Box(Modifier.weight(0.54f).fillMaxHeight()) {
                    val id = selected
                    if (id == null) EmptyState("Pick a transaction", "Its details, category and source message appear here.", Modifier.align(Alignment.Center), icon = MLIcons.receiptLong)
                    else DetailScreen(back = { selected = null }, open = open, paneId = id)
                }
            }
        } else list(Modifier.fillMaxSize())
    }
    if (adding) ManualEntryDialog(onDismiss = { adding = false })
    if (sheet) ModalBottomSheet(onDismissRequest = { sheet = false }, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 28.dp).navigationBarsPadding()) {
            Text("Filters and sort", style = MaterialTheme.typography.titleLarge)
            Text("SHOW", style = MaterialTheme.typography.labelSmall, color = fin.muted, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            FlowChips { TxnFilter.values().forEach { f -> MLChip(f.label, f == filter) { vm.filter.value = f } } }
            Text("SORT", style = MaterialTheme.typography.labelSmall, color = fin.muted, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            FlowChips { TxnSort.values().forEach { o -> MLChip(o.label, o == sort) { sort = o } } }
            Text("PERIOD", style = MaterialTheme.typography.labelSmall, color = fin.muted, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
            FlowChips {
                listOf(com.moneylens.core.Period.THIS_MONTH, com.moneylens.core.Period.LAST_MONTH, com.moneylens.core.Period.LAST_3_MONTHS,
                    com.moneylens.core.Period.LAST_6_MONTHS, com.moneylens.core.Period.FINANCIAL_YEAR, com.moneylens.core.Period.LIFETIME)
                    .forEach { p -> MLChip(p.label, p == period) { vm.period.value = p } }
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Done") { sheet = false }
        }
    }
}

/** Manual entry for cash spends or anything SMS did not capture. */
@Composable
fun ManualEntryDialog(onDismiss: () -> Unit, vm: ImportViewModel = hiltViewModel()) {
    var amount by rememberSaveable { mutableStateOf("") }
    var merchant by rememberSaveable { mutableStateOf("") }
    var credit by rememberSaveable { mutableStateOf(false) }
    var cat by rememberSaveable { mutableStateOf(Categories.UNCATEGORISED) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val minor = Money.parseMinor(amount.replace("₹", "").trim())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount (₹)") }, singleLine = true, isError = amount.isNotEmpty() && minor == null)
                OutlinedTextField(merchant, { merchant = it }, label = { Text("Paid to / received from") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!credit, { credit = false }, { Text("Money out") })
                    FilterChip(credit, { credit = true }, { Text("Money in") })
                }
                TextButton(onClick = { picking = true }) { Text("Category: " + Categories.name(cat)) }
                Text("Date: today. You can change the category later.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = minor != null && minor > 0 && merchant.isNotBlank(), onClick = {
                vm.addManual(minor!!, if (credit) Direction.CREDIT else Direction.DEBIT, merchant.trim(), cat, System.currentTimeMillis())
                onDismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (picking) CategoryPicker(Categories.all, onDismiss = { picking = false }, onPick = { cat = it; picking = false })
}
