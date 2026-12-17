package com.moneylens.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moneylens.app.ui.Answer
import com.moneylens.app.ui.AssistantViewModel
import com.moneylens.app.ui.Routes
import com.moneylens.app.ui.components.AnimatedBar
import com.moneylens.app.ui.components.BrandLockup
import com.moneylens.app.ui.components.CategoryAvatar
import com.moneylens.app.ui.components.CircleIconButton
import com.moneylens.app.ui.components.Donut
import com.moneylens.app.ui.components.IconTile
import com.moneylens.app.ui.components.MLCard
import com.moneylens.app.ui.components.MLSearchField
import com.moneylens.app.ui.components.SectionHeader
import com.moneylens.app.ui.components.Slice
import com.moneylens.app.ui.components.TxnRow
import com.moneylens.app.ui.components.categoryColor
import com.moneylens.app.ui.components.highlighted
import com.moneylens.app.ui.components.money
import com.moneylens.app.ui.components.pressable
import com.moneylens.app.ui.components.shimmer
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.MLIcons
import com.moneylens.app.ui.theme.NumberStyle
import com.moneylens.app.ui.theme.Radius
import com.moneylens.app.ui.theme.Space
import com.moneylens.core.Categories

private data class Suggestion(val text: String, val icon: ImageVector, val tint: @Composable () -> Color)

private val suggestions = listOf(
    Suggestion("How much did I spend on fuel in the last six months?", MLIcons.localGasStation) { LocalFin.current.debt },
    Suggestion("Compare November and December expenses", MLIcons.calendarMonth) { LocalFin.current.lavender },
    Suggestion("Which merchants received the most money this year?", MLIcons.queryStats) { LocalFin.current.brand },
    Suggestion("How much did I invest this financial year?", MLIcons.savings) { LocalFin.current.investment },
)
private val moreQuestions = listOf(
    "Show all transactions above ₹25,000",
    "How much did I transfer to my family this year?",
    "List all payments made to LIC",
    "Show all weekend restaurant expenditure",
)

// ============================================================ Ask (on-device query engine)
@Composable
fun AssistantScreen(open: (String) -> Unit, vm: AssistantViewModel = hiltViewModel()) {
    val answers by vm.answers.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    val fin = LocalFin.current
    val list = rememberLazyListState()
    LaunchedEffect(answers.size) { if (answers.isNotEmpty()) list.animateScrollToItem(4) }
    fun ask(q: String) { if (q.isNotBlank() && !busy) { vm.ask(q.trim()); text = "" } }

    LazyColumn(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(fin.canvasTop, MaterialTheme.colorScheme.background), endY = 900f)).statusBarsPadding(),
        state = list, contentPadding = PaddingValues(horizontal = Space.screen, vertical = 8.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BrandLockup(Modifier.weight(1f), tagline = null)
                CircleIconButton(MLIcons.settings, "Settings") { open("settings") }
            }
        }
        item { AskHero() }
        item {
            MLSearchField(
                value = text, onValueChange = { text = it }, placeholder = "Ask a question about your money…",
                leading = MLIcons.autoAwesome, accent = true, onSubmit = { ask(text) },
                modifier = Modifier.padding(top = 18.dp),
                trailing = {
                    val enabled = text.isNotBlank() && !busy
                    Box(Modifier.size(44.dp).clip(CircleShape)
                        .background(if (enabled) Brush.linearGradient(listOf(fin.brand, fin.brandDeep)) else Brush.linearGradient(listOf(fin.cardHigh, fin.cardHigh)))
                        .pressable(enabled = enabled) { ask(text) }.semantics { contentDescription = "Ask" },
                        contentAlignment = Alignment.Center) {
                        Icon(MLIcons.arrowUpward, null, tint = if (enabled) Color(0xFF00281E) else fin.muted, modifier = Modifier.size(22.dp))
                    }
                },
            )
        }
        item {
            SectionHeader("Try asking")
            BoxWithConstraints {
                val cols = when { maxWidth > 600.dp -> 4; maxWidth < 380.dp -> 1; else -> 2 }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    suggestions.chunked(cols).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { sgg -> SuggestionCard(sgg, Modifier.weight(1f)) { ask(sgg.text) } }
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                moreQuestions.forEach { q ->
                    Text(q, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                        modifier = Modifier.clip(Radius.chip).background(fin.card).border(1.dp, fin.stroke, Radius.chip).pressable { ask(q) }.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
        }
        if (answers.isNotEmpty() || busy) item {
            SectionHeader("Answers")
            if (busy) MLCard { Box(Modifier.fillMaxWidth().height(18.dp).clip(Radius.sm).shimmer()); Spacer(Modifier.height(10.dp)); Box(Modifier.fillMaxWidth(0.7f).height(14.dp).clip(Radius.sm).shimmer()) }
        }
        items(answers, key = { System.identityHashCode(it) }) { a ->
            com.moneylens.app.ui.components.Reveal { AnswerCard(a, open, vm, Modifier.padding(bottom = 12.dp)) }
        }
        if (answers.size > 1) item {
            SectionHeader("Recent questions")
            MLCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                answers.drop(1).take(6).forEachIndexed { i, a ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = fin.stroke)
                    Row(Modifier.fillMaxWidth().pressable { ask(a.question) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(MLIcons.history, fin.muted, size = 34.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(a.question, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            Text("Answers are calculated on this phone from your recorded transactions. Nothing is sent anywhere.",
                style = MaterialTheme.typography.bodySmall, color = fin.muted, modifier = Modifier.padding(vertical = 18.dp))
        }
    }
}

@Composable
private fun AskHero() {
    val fin = LocalFin.current
    Row(Modifier.fillMaxWidth().padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("ASK RUPEETHREAD", style = MaterialTheme.typography.labelSmall, color = fin.brand)
            Spacer(Modifier.height(6.dp))
            Text("Your money has answers.", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(8.dp))
            Text("Ask questions about your spending, income, transfers and financial habits. Answers are calculated privately from your own financial records.",
                style = MaterialTheme.typography.bodyMedium, color = fin.muted)
            Spacer(Modifier.height(4.dp))
            Text("It understands set kinds of question (amounts, periods, merchants, categories); it is not a general-purpose AI.",
                style = MaterialTheme.typography.bodySmall, color = fin.muted)
        }
        Spacer(Modifier.width(8.dp))
        val orb = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 400) 84.dp else 112.dp
        Box(Modifier.size(orb).clip(androidx.compose.foundation.shape.CircleShape).background(fin.brand.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
            com.moneylens.app.ui.components.BrandMark(Modifier.size(orb * 0.55f))
        }
    }
}

/** Abstract illustration: a glass sphere with rising bars and a spark (drawn, no image assets). */
@Composable
private fun InsightOrb(modifier: Modifier) {
    val fin = LocalFin.current
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(Brush.radialGradient(listOf(fin.brand.copy(alpha = 0.35f), Color.Transparent), c, r * 1.2f), r * 1.2f, c)
        drawCircle(Brush.radialGradient(listOf(Color(0xFF1E5B66), Color(0xFF122338)), Offset(c.x - r * 0.3f, c.y - r * 0.35f), r * 1.4f), r * 0.82f, c)
        drawCircle(fin.brand.copy(alpha = 0.55f), r * 0.82f, c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
        val bw = r * 0.17f
        listOf(0.28f, 0.46f, 0.7f).forEachIndexed { i, h ->
            val x = c.x - r * 0.42f + i * (bw + r * 0.12f)
            val hh = r * h
            drawRoundRect(Brush.verticalGradient(listOf(fin.brand, fin.brandDeep), startY = c.y + r * 0.42f - hh, endY = c.y + r * 0.42f), Offset(x, c.y + r * 0.42f - hh), Size(bw, hh), CornerRadius(bw / 2f))
        }
        val sx = c.x + r * 0.62f; val sy = c.y - r * 0.72f; val sr = r * 0.22f; val k = sr * 0.18f
        val p = Path().apply { moveTo(sx, sy - sr); quadraticTo(sx + k, sy - k, sx + sr, sy); quadraticTo(sx + k, sy + k, sx, sy + sr); quadraticTo(sx - k, sy + k, sx - sr, sy); quadraticTo(sx - k, sy - k, sx, sy - sr); close() }
        drawPath(p, Color.White)
    }
}

@Composable
private fun SuggestionCard(s: Suggestion, modifier: Modifier, onClick: () -> Unit) {
    val fin = LocalFin.current
    Row(modifier.heightIn(min = 76.dp).clip(Radius.md).background(fin.card).border(1.dp, fin.stroke, Radius.md).pressable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconTile(s.icon, s.tint(), size = 38.dp, iconSize = 20.dp)
        Spacer(Modifier.width(10.dp))
        Text(s.text, style = MaterialTheme.typography.labelLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AnswerCard(a: Answer, open: (String) -> Unit, vm: AssistantViewModel, modifier: Modifier) {
    val fin = LocalFin.current
    var showAll by remember { mutableStateOf(false) }
    MLCard(modifier.fillMaxWidth(), brush = Brush.linearGradient(listOf(fin.lavender.copy(alpha = 0.10f), fin.card, fin.card)),
        borderColor = fin.lavender.copy(alpha = 0.35f), contentPadding = PaddingValues(0.dp)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(MLIcons.autoAwesome, null, tint = fin.lavender, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Text(a.question, style = MaterialTheme.typography.titleMedium)
        }
        HorizontalDivider(color = fin.stroke)
        Column(Modifier.padding(16.dp)) {
            val total = a.totalMinor
            if (total != null) Text(money(kotlin.math.abs(total)), style = MaterialTheme.typography.displaySmall.merge(NumberStyle), color = fin.brand)
            val bd = a.breakdown
            val sum = bd.sumOf { it.second }.coerceAtLeast(1L)
            if (bd.size >= 2) {
                val (topId, topV) = bd.first()
                Text(highlighted("You spent the most on ", vm.repo.categoryName(topId, emptyList()), " (${money(topV)}), ${topV * 100 / sum}% of ${money(sum)}.", fin.brand),
                    style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
                Spacer(Modifier.height(12.dp))
                BoxWithConstraints {
                    val side = maxWidth > 420.dp
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            bd.take(4).forEach { (id, v) ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clip(Radius.sm).clickable { open(Routes.txns(cat = id, period = "LIFETIME")) }) {
                                    CategoryAvatar(id, size = 34.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row {
                                            Text(vm.repo.categoryName(id, emptyList()), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(money(v), style = MaterialTheme.typography.labelLarge.merge(NumberStyle))
                                            Text("  ${v * 100 / sum}%", style = MaterialTheme.typography.labelMedium.merge(NumberStyle), color = fin.muted)
                                        }
                                        AnimatedBar(v.toFloat() / sum, categoryColor(id), Modifier.padding(top = 5.dp), height = 6.dp)
                                    }
                                }
                            }
                        }
                        if (side) {
                            Spacer(Modifier.width(16.dp))
                            Box(contentAlignment = Alignment.Center) {
                                Donut(bd.take(6).map { (id, v) -> Slice(id, id, v, categoryColor(id)) }, Modifier.size(140.dp)) { }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Total", style = MaterialTheme.typography.labelSmall, color = fin.muted)
                                    Text(money(sum).substringBefore('.'), style = MaterialTheme.typography.labelLarge.merge(NumberStyle))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            Text(a.text, style = MaterialTheme.typography.bodyMedium, color = if (total != null) fin.muted else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 6.dp))
            if (a.interpretation.isNotEmpty()) {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
                    Icon(MLIcons.lightbulb, null, tint = fin.warning, modifier = Modifier.size(16.dp).padding(top = 1.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("How I read it: " + a.interpretation.joinToString("; "), style = MaterialTheme.typography.bodySmall, color = fin.muted)
                }
            }
        }
        if (a.evidence.isNotEmpty()) {
            HorizontalDivider(color = fin.stroke)
            Text("Supporting transactions" + if (a.matchCount > a.evidence.size) " (latest ${a.evidence.size} of ${a.matchCount})" else " (${a.evidence.size})",
                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp))
            val shown = if (showAll) a.evidence.take(20) else a.evidence.take(4)
            shown.forEach { t -> TxnRow(t, Categories.name(t.categoryId)) { open(Routes.detail(t.id)) } }
            if (a.evidence.size > 4) {
                Text(if (showAll) "Show fewer" else "Show more", style = MaterialTheme.typography.labelLarge, color = fin.brand,
                    modifier = Modifier.padding(16.dp).clip(Radius.chip).clickable { showAll = !showAll }.padding(4.dp))
            } else Spacer(Modifier.height(8.dp))
        }
    }
}
