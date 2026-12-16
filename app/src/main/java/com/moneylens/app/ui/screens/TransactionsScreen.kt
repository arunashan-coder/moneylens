package com.moneylens.app.ui.screens

import androidx.compose.foundation.horizontalScroll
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

@Composable
fun TransactionsScreen(open: (String) -> Unit, twoPane: Boolean, vm: TransactionsViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val period by vm.period.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val cat by vm.category.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableStateOf<Long?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val fin = LocalFin.current

    val list: @Composable (Modifier) -> Unit = { mod ->
        Box(mod) {
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp).padding(top = 12.dp)) {
                        Text("Transactions", style = MaterialTheme.typography.headlineMedium)
                        OutlinedTextField(
                            value = query, onValueChange = { vm.query.value = it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Default.Close, "Clear") } },
                            placeholder = { Text("Merchant, amount, ref, or a question") },
                        )
                        if (st.interpretation.isNotEmpty()) Text("Understood as: " + st.interpretation.joinToString("; "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
                        PeriodChips(period, { vm.period.value = it })
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TxnFilter.values().forEach { f -> FilterChip(selected = f == filter, onClick = { vm.filter.value = f }, label = { Text(f.label) }) }
                        }
                        val c = cat
                        if (c != null) {
                            FilterChip(selected = true, onClick = { vm.category.value = null }, label = { Text("Category: ${vm.repo.categoryName(c, st.custom)}  ✕") })
                        }
                        Text("${st.items.size} transactions · net ${money(st.totalMinor)} out", style = MaterialTheme.typography.bodySmall,
                            color = fin.muted, modifier = Modifier.padding(vertical = 6.dp))
                    }
                }
                var lastDay = ""
                st.items.forEach { t ->
                    val day = fmtDayYear(t.txnTime)
                    if (day != lastDay) {
                        lastDay = day
                        item(key = "d_$day") { Text(day, style = MaterialTheme.typography.labelMedium, color = fin.muted, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 2.dp)) }
                    }
                    item(key = t.id) {
                        TxnRow(t, vm.repo.categoryName(t.categoryId, st.custom)) { if (twoPane) { selected = t.id } else { open(Routes.detail(t.id)) } }
                    }
                }
                if (!st.loading && st.items.isEmpty()) item {
                    Text("Nothing matches. Try a longer period or clear filters.", color = fin.muted, modifier = Modifier.padding(16.dp))
                }
                item { Spacer(Modifier.height(80.dp)) }
            }
            FloatingActionButton(onClick = { adding = true }, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
                Icon(Icons.Default.Add, "Add manually")
            }
        }
    }

    Box(Modifier.statusBarsPadding()) {
        if (twoPane) {
            Row(Modifier.fillMaxSize()) {
                list(Modifier.weight(0.45f).fillMaxHeight())
                VerticalDivider()
                Box(Modifier.weight(0.55f).fillMaxHeight()) {
                    val id = selected
                    if (id == null) Text("Select a transaction", color = fin.muted, modifier = Modifier.align(Alignment.Center))
                    else DetailScreen(back = { selected = null }, open = open, paneId = id)
                }
            }
        } else list(Modifier.fillMaxSize())
    }
    if (adding) ManualEntryDialog(onDismiss = { adding = false })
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
