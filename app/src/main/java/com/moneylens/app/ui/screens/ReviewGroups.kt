package com.moneylens.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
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
import com.moneylens.app.ui.ReviewViewModel
import com.moneylens.app.ui.components.AnimatedBar
import com.moneylens.app.ui.components.CategoryAvatar
import com.moneylens.app.ui.components.CategoryPicker
import com.moneylens.app.ui.components.EmptyState
import com.moneylens.app.ui.components.FlowChips
import com.moneylens.app.ui.components.MLCard
import com.moneylens.app.ui.components.PrimaryButton
import com.moneylens.app.ui.components.SecondaryButton
import com.moneylens.app.ui.components.StatusPill
import com.moneylens.app.ui.components.money
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.MLIcons
import com.moneylens.app.ui.theme.NumberStyle
import com.moneylens.core.BulkReview
import com.moneylens.core.Categories
import com.moneylens.core.EventType

/** Grouped review: one decision per merchant / payee instead of one per transaction. */
fun LazyListScope.groupedReview(
    groups: List<BulkReview.Group>,
    vm: ReviewViewModel,
    goToTab: (Int) -> Unit,
) {
    val decidable = groups.filter { it.kind == BulkReview.Kind.CATEGORY || it.kind == BulkReview.Kind.TYPE }
    val dupN = groups.count { it.kind == BulkReview.Kind.DUPLICATE }
    val trN = groups.count { it.kind == BulkReview.Kind.TRANSFER }
    val heldN = groups.filter { it.kind == BulkReview.Kind.HELD }.sumOf { it.count }
    item {
        val items = decidable.sumOf { it.count }
        val (top, total) = BulkReview.coverage(decidable, 10)
        MLCard {
            Text("$items item${if (items == 1) "" else "s"} → ${decidable.size} decision${if (decidable.size == 1) "" else "s"}", style = MaterialTheme.typography.titleLarge)
            Text(if (total > 0) "The 10 largest groups below settle $top of $total items. Your totals stay usable meanwhile: unresolved items are counted, with their best-guess category."
                else "Nothing needs a category or type decision.", style = MaterialTheme.typography.bodySmall, color = LocalFin.current.muted)
        }
    }
    if (dupN + trN + heldN > 0) item {
        MLCard {
            Text("Decided one by one", style = MaterialTheme.typography.titleMedium)
            Text("Possible duplicates and transfers are never resolved in bulk: each needs its own check.", style = MaterialTheme.typography.bodySmall, color = LocalFin.current.muted)
            FlowChips {
                if (dupN > 0) com.moneylens.app.ui.components.MLChip("$dupN possible duplicate${if (dupN == 1) "" else "s"}", false) { goToTab(1) }
                if (trN > 0) com.moneylens.app.ui.components.MLChip("$trN possible transfer${if (trN == 1) "" else "s"}", false) { goToTab(2) }
                if (heldN > 0) com.moneylens.app.ui.components.MLChip("$heldN held alert${if (heldN == 1) "" else "s"}", false) { goToTab(3) }
            }
        }
    }
    if (decidable.isEmpty()) item { EmptyState("All clear", "No category or type decisions are waiting.", icon = MLIcons.checkCircle) }
    items(decidable, key = { it.key }) { g -> GroupCard(g, vm) }
}

@Composable
private fun GroupCard(g: BulkReview.Group, vm: ReviewViewModel) {
    val fin = LocalFin.current
    var picking by remember { mutableStateOf(false) }
    var remember by remember { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(false) }
    val s = g.suggestion
    MLCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CategoryAvatar(s?.categoryId ?: g.items.first().categoryId, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${g.count} transaction${if (g.count == 1) "" else "s"} · ${money(g.impactMinor)}", style = MaterialTheme.typography.bodySmall.merge(NumberStyle), color = fin.muted)
            }
            StatusPill(g.kind.label, if (g.kind == BulkReview.Kind.TYPE) fin.lavender else fin.warning)
        }
        Spacer(Modifier.height(12.dp))
        if (s != null) {
            val target = s.categoryId?.let { Categories.name(it) } ?: s.eventType?.label ?: ""
            Text("Suggested: $target", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                AnimatedBar(s.confidence / 100f, if (s.confidence >= 80) fin.income else if (s.confidence >= 60) fin.warning else fin.muted, Modifier.weight(1f), height = 6.dp)
                Text("  ${s.confidence}% sure", style = MaterialTheme.typography.labelMedium, color = fin.muted)
            }
            s.reasons.forEach { Text("Why: $it", style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(top = 4.dp)) }
        } else {
            Text("No confident suggestion. Choose a category once and it applies to all ${g.count}.", style = MaterialTheme.typography.bodySmall, color = fin.muted)
        }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(remember, { remember = it })
            Text("Also apply to future alerts from ${if (g.count > 1) "these merchants" else "this merchant"}", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(6.dp))
        if (g.kind == BulkReview.Kind.TYPE) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton("Business: spending", Modifier.weight(1f)) { vm.applyGroup(g, null, EventType.EXPENSE, remember) }
                SecondaryButton("A person", Modifier.weight(1f)) { vm.applyGroup(g, null, EventType.PEOPLE_TRANSFER, remember) }
            }
        } else {
            if (s?.categoryId != null) PrimaryButton("Apply to ${g.count}", icon = MLIcons.checkCircle) { vm.applyGroup(g, s.categoryId, s.eventType, remember) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                SecondaryButton("Choose category", Modifier.weight(1f)) { picking = true }
                if (g.items.all { it.categoryId != Categories.UNCATEGORISED }) SecondaryButton("Current is right", Modifier.weight(1f)) { vm.confirmGroup(g) }
            }
        }
        TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide transactions" else "Show the ${g.count} transaction${if (g.count == 1) "" else "s"}") }
        if (expanded) g.items.take(30).forEach { i ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(i.displayName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(money(i.amountMinor), style = MaterialTheme.typography.bodySmall.merge(NumberStyle))
            }
        }
    }
    if (picking) CategoryPicker(Categories.all, onDismiss = { picking = false }, onPick = { cat ->
        picking = false
        vm.applyGroup(g, cat, null, remember)
    })
}

/** Bottom bar after a bulk action, with Undo. */
@Composable
fun UndoBar(text: String, onUndo: () -> Unit, onClose: () -> Unit) {
    val fin = LocalFin.current
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        MLCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(MLIcons.checkCircle, null, tint = fin.income, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onUndo) { Text("Undo") }
                TextButton(onClick = onClose) { Text("OK") }
            }
        }
    }
}
