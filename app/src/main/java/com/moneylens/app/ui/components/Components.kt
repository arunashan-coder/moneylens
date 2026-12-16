package com.moneylens.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moneylens.app.data.ReviewReason
import com.moneylens.app.data.TransactionEntity
import com.moneylens.app.data.displayName
import com.moneylens.app.data.event
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.LocalPrivacy
import com.moneylens.app.ui.theme.NumberStyle
import com.moneylens.core.Category
import com.moneylens.core.EventType
import com.moneylens.core.Money
import com.moneylens.core.Period
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.min

private val dayFmt = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val dayYearFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val dtFmt = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a", Locale.ENGLISH)
fun fmtDay(ms: Long): String = Instant.ofEpochMilli(ms).atZone(com.moneylens.core.DateParsing.IST).format(dayFmt)
fun fmtDayYear(ms: Long): String = Instant.ofEpochMilli(ms).atZone(com.moneylens.core.DateParsing.IST).format(dayYearFmt)
fun fmtDateTime(ms: Long): String = Instant.ofEpochMilli(ms).atZone(com.moneylens.core.DateParsing.IST).format(dtFmt)
fun ago(ms: Long?): String {
    if (ms == null) return "never"
    val d = (System.currentTimeMillis() - ms) / 1000
    return when {
        d < 60 -> "just now"
        d < 3600 -> "${d / 60} min ago"
        d < 86400 -> "${d / 3600} h ago"
        else -> "${d / 86400} days ago"
    }
}

@Composable
fun money(minor: Long, currency: String = "INR"): String =
    if (LocalPrivacy.current) "₹ ••••" else Money.format(minor, currency)

@Composable
fun eventColor(e: EventType): Color {
    val f = LocalFin.current
    return when (e) {
        EventType.INCOME, EventType.PEOPLE_RECEIPT, EventType.REFUND -> f.income
        EventType.EXPENSE, EventType.INSURANCE -> f.expense
        EventType.INVESTMENT -> f.investment
        EventType.DEBT_REPAYMENT, EventType.LOAN_DISBURSAL -> f.debt
        else -> f.transfer
    }
}

val palette = listOf(
    Color(0xFF2BC4A3), Color(0xFF8AB4F8), Color(0xFFF5B83D), Color(0xFFFF7A6B), Color(0xFFB18CFF),
    Color(0xFF3DD68C), Color(0xFFFF9EC7), Color(0xFF6FD3F7), Color(0xFFFFA26B), Color(0xFFA3B1C6),
)

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = LocalFin.current.muted, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun AppCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val colors = CardDefaults.cardColors(containerColor = LocalFin.current.card)
    if (onClick != null) Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors) { content() }
    else Card(modifier = modifier, shape = shape, colors = colors) { content() }
}

@Composable
fun StatTile(label: String, minor: Long?, color: Color, modifier: Modifier = Modifier, sub: String? = null, onClick: (() -> Unit)? = null) {
    AppCard(modifier, onClick) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelMedium, color = LocalFin.current.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(6.dp))
            Text(if (minor == null) "-" else money(minor), style = MaterialTheme.typography.titleLarge.merge(NumberStyle), maxLines = 1)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = LocalFin.current.muted, maxLines = 2)
        }
    }
}

@Composable
fun Pill(text: String, color: Color) {
    Surface(color = color.copy(alpha = 0.16f), shape = RoundedCornerShape(50)) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), maxLines = 1)
    }
}

@Composable
fun TxnRow(t: TransactionEntity, categoryName: String, onClick: () -> Unit) {
    val fin = LocalFin.current
    val ev = t.event()
    val sign = if (t.direction == "DEBIT") "−" else "+"
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(eventColor(ev).copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Text(t.displayName().take(1).uppercase(), color = eventColor(ev), fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(t.displayName(), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (t.isLinkedDuplicate || t.excluded) fin.muted else MaterialTheme.colorScheme.onSurface)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$categoryName · ${fmtDay(t.txnTime)}", style = MaterialTheme.typography.bodySmall, color = fin.muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (t.isDemo) Pill("DEMO", fin.warning)
                if (t.reviewReason != null && !t.isLinkedDuplicate) Pill(ReviewReason.label(t.reviewReason), fin.warning)
                if (t.isLinkedDuplicate) Pill("Merged", fin.muted)
                if (t.excluded) Pill("Excluded", fin.muted)
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(sign + money(t.amountMinor, t.currency), style = MaterialTheme.typography.titleMedium.merge(NumberStyle),
                color = if (t.direction == "DEBIT") MaterialTheme.colorScheme.onSurface else fin.income)
            Text(ev.label, style = MaterialTheme.typography.labelSmall, color = eventColor(ev), maxLines = 1)
        }
    }
}

@Composable
fun PeriodChips(selected: Period, onSelect: (Period) -> Unit, options: List<Period> = listOf(
    Period.THIS_MONTH, Period.LAST_MONTH, Period.THIS_WEEK, Period.TODAY, Period.LAST_3_MONTHS, Period.LAST_6_MONTHS,
    Period.FINANCIAL_YEAR, Period.PREVIOUS_FINANCIAL_YEAR, Period.CALENDAR_YEAR, Period.LIFETIME,
)) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { p ->
            FilterChip(selected = p == selected, onClick = { onSelect(p) }, label = { Text(p.label) })
        }
    }
}

data class Slice(val key: String, val label: String, val value: Long, val color: Color)

/** Donut chart; tapping a segment calls [onSlice] for drill-down. */
@Composable
fun Donut(slices: List<Slice>, modifier: Modifier = Modifier, onSlice: (Slice) -> Unit) {
    val total: Long = slices.sumOf { it.value }.coerceAtLeast(1L)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.pointerInput(slices) {
        detectTapGestures { p ->
            val c = Offset(size.width / 2f, size.height / 2f)
            var ang = Math.toDegrees(atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat() + 90f
            if (ang < 0) ang += 360f
            var acc = 0f
            for (s in slices) {
                val sweep = 360f * s.value / total
                if (ang >= acc && ang < acc + sweep) { onSlice(s); break }
                acc += sweep
            }
        }
    }) {
        val stroke = min(size.width, size.height) * 0.16f
        val d = min(size.width, size.height) - stroke
        val topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f)
        drawArc(track, 0f, 360f, false, topLeft, Size(d, d), style = Stroke(stroke))
        var start = -90f
        for (s in slices) {
            val sweep = 360f * s.value / total
            drawArc(s.color, start + 0.8f, (sweep - 1.6f).coerceAtLeast(0.5f), false, topLeft, Size(d, d), style = Stroke(stroke))
            start += sweep
        }
    }
}

/** Paired bars (e.g. income vs spending per month). */
@Composable
fun PairBars(labels: List<String>, a: List<Long>, b: List<Long>, colorA: Color, colorB: Color, modifier: Modifier = Modifier, labelEvery: Int = 1, onBar: (Int) -> Unit = {}) {
    val max: Long = (a + b).maxOrNull()?.coerceAtLeast(1L) ?: 1L
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(140.dp).pointerInput(labels) {
            detectTapGestures { p -> val i = (p.x / (size.width / labels.size.coerceAtLeast(1))).toInt(); if (i in labels.indices) onBar(i) }
        }) {
            val n = labels.size.coerceAtLeast(1)
            val slot = size.width / n
            val bw = slot * 0.28f
            val n0 = minOf(labels.size, a.size, b.size)
            for (i in 0 until n0) {
                val x = i * slot + slot * 0.18f
                val ha = size.height * a[i] / max
                val hb = size.height * b[i] / max
                drawRoundRect(colorA, Offset(x, size.height - ha), Size(bw, ha), androidx.compose.ui.geometry.CornerRadius(6f, 6f))
                drawRoundRect(colorB, Offset(x + bw + slot * 0.08f, size.height - hb), Size(bw, hb), androidx.compose.ui.geometry.CornerRadius(6f, 6f))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            // With many bars (hours, dates) only every n-th label is shown; it may extend into the next empty cells.
            labels.forEachIndexed { i, l ->
                Text(if (i % labelEvery.coerceAtLeast(1) == 0) l else "", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = LocalFin.current.muted, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Visible)
            }
        }
    }
}

@Composable
fun ProgressBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(6.dp).clip(RoundedCornerShape(3.dp)).background(color))
    }
}

/** Hierarchical category picker with "new category" support. */
@Composable
fun CategoryPicker(
    categories: List<Category>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
    onCreate: ((parentId: String, name: String) -> Unit)? = null,
) {
    var filter by remember { mutableStateOf("") }
    var creatingUnder by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = { Text(if (creatingUnder == null) "Choose category" else "New category") },
        text = {
            if (creatingUnder != null) {
                Column {
                    Text("Under: " + (categories.firstOrNull { it.id == creatingUnder }?.name ?: ""), style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(newName, { newName = it }, label = { Text("Name") }, singleLine = true)
                    Row {
                        TextButton(onClick = { creatingUnder = null }) { Text("Back") }
                        TextButton(enabled = newName.isNotBlank(), onClick = { onCreate?.invoke(creatingUnder!!, newName); onDismiss() }) { Text("Create") }
                    }
                }
            } else Column {
                OutlinedTextField(filter, { filter = it }, placeholder = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    val parents = categories.filter { it.parentId == null }
                    parents.forEach { p ->
                        val kids = categories.filter { it.parentId == p.id && (filter.isBlank() || it.name.contains(filter, true) || p.name.contains(filter, true)) }
                        if (kids.isEmpty()) return@forEach
                        item(key = "h_" + p.id) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(p.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f).padding(top = 12.dp, bottom = 4.dp))
                                if (onCreate != null) TextButton(onClick = { creatingUnder = p.id }) { Text("+ New") }
                            }
                        }
                        items(kids, key = { it.id }) { c ->
                            Text(c.name, Modifier.fillMaxWidth().clickable { onPick(c.id) }.padding(vertical = 10.dp, horizontal = 8.dp))
                        }
                    }
                }
            }
        },
    )
}

@Composable
fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun KeyValue(key: String, value: String, valueStyle: TextStyle = MaterialTheme.typography.bodyMedium) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(key, style = MaterialTheme.typography.bodyMedium, color = LocalFin.current.muted, modifier = Modifier.weight(0.4f))
        Text(value, style = valueStyle, modifier = Modifier.weight(0.6f))
    }
}
