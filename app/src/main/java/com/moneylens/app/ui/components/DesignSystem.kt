package com.moneylens.app.ui.components

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.em
import com.moneylens.app.ui.theme.Palette
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.moneylens.app.ui.theme.LocalCompact
import com.moneylens.app.ui.theme.LocalFin
import com.moneylens.app.ui.theme.MLIcons
import com.moneylens.app.ui.theme.NumberStyle
import com.moneylens.app.ui.theme.Radius
import com.moneylens.core.Categories
import com.moneylens.core.Period
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// ===================================================================== motion

/** True when the user switched animations off in Android settings: motion is then skipped. */
@Composable
fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember { runCatching { Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
}

/** Press feedback: a gentle scale-down plus a light haptic tick. */
fun Modifier.pressable(enabled: Boolean = true, haptic: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "press")
    val h = LocalHapticFeedback.current
    this.scale(scale).clickable(source, indication = androidx.compose.material3.ripple(), enabled = enabled, role = role) {
        if (haptic) h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
}

/** Fades and lifts content in once, the first time it appears. */
@Composable
fun Reveal(delayMs: Int = 0, content: @Composable () -> Unit) {
    val reduced = reducedMotion()
    val a = remember { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(Unit) { if (!reduced) { kotlinx.coroutines.delay(delayMs.toLong()); a.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) } }
    Box(Modifier.graphicsLayerAlpha(a.value)) { content() }
}

private fun Modifier.graphicsLayerAlpha(v: Float) = this.graphicsLayer { alpha = v; translationY = (1f - v) * 24f }

// ===================================================================== surfaces

/** The basic MoneyLens card: soft surface, hairline border, generous radius. */
@Composable
fun MLCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    brush: Brush? = null,
    borderColor: Color? = null,
    shape: androidx.compose.ui.graphics.Shape = Radius.lg,
    contentPadding: PaddingValues = PaddingValues(if (LocalCompact.current) 14.dp else 18.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val fin = LocalFin.current
    var m = modifier.clip(shape)
    m = if (brush != null) m.background(brush) else m.background(fin.card)
    m = m.border(BorderStroke(1.dp, borderColor ?: fin.stroke.copy(alpha = if (fin.dark) 0.9f else 1f)), shape)
    if (onClick != null) m = m.pressable(onClick = onClick)
    Column(m.padding(contentPadding), content = content)
}

/** Circular tinted tile holding an icon (metric icons, avatars). */
@Composable
fun IconTile(icon: ImageVector, tint: Color, modifier: Modifier = Modifier, size: Dp = 40.dp, iconSize: Dp = 20.dp, shape: androidx.compose.ui.graphics.Shape = CircleShape) {
    Box(modifier.size(size).clip(shape).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Round icon button used in top bars, with an optional status dot. */
@Composable
fun CircleIconButton(icon: ImageVector, description: String, modifier: Modifier = Modifier, dot: Color? = null, size: Dp = 44.dp, onClick: () -> Unit) {
    val fin = LocalFin.current
    Box(modifier.size(size).clip(CircleShape).background(fin.card).border(1.dp, fin.stroke, CircleShape)
        .pressable(onClick = onClick).semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Icon(icon, null, modifier = Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurface)
        if (dot != null) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(8.dp).clip(CircleShape).background(dot))
    }
}

/** Section header: bold title with an optional "See all ›" action. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            Row(Modifier.clip(Radius.chip).clickable(onClick = onAction).padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(action, style = MaterialTheme.typography.labelLarge, color = LocalFin.current.brand)
                Icon(MLIcons.chevronRight, null, tint = LocalFin.current.brand, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Screen title block used at the top of each tab. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = LocalFin.current.muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
    }
}

// ===================================================================== chips, selectors

/** Pill-shaped selectable chip with an animated fill. */
@Composable
fun MLChip(text: String, selected: Boolean, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val fin = LocalFin.current
    val bg by animateColorAsState(if (selected) fin.brand.copy(alpha = 0.18f) else fin.card, tween(220), label = "chipbg")
    val border by animateColorAsState(if (selected) fin.brand.copy(alpha = 0.7f) else fin.stroke, tween(220), label = "chipborder")
    val fg = if (selected) fin.brand else MaterialTheme.colorScheme.onSurface
    Row(modifier.heightIn(min = 38.dp).clip(Radius.chip).background(bg).border(1.dp, border, Radius.chip)
        .pressable(role = Role.Tab, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

/** Segmented control with a sliding highlight. */
@Composable
fun SegmentedControl(options: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val fin = LocalFin.current
    Box(modifier.fillMaxWidth().height(44.dp).clip(Radius.chip).background(fin.card).border(1.dp, fin.stroke, Radius.chip).padding(4.dp)) {
        val pos by animateFloatAsState(selected.toFloat(), spring(stiffness = Spring.StiffnessMediumLow), label = "seg")
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width / options.size
            drawRoundRect(fin.brand.copy(alpha = 0.2f), Offset(w * pos, 0f), Size(w, size.height), CornerRadius(size.height / 2))
        }
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, o ->
                Box(Modifier.weight(1f).fillMaxSize().clip(Radius.chip).clickable(role = Role.Tab) { onSelect(i) }, contentAlignment = Alignment.Center) {
                    Text(o, style = MaterialTheme.typography.labelLarge, color = if (i == selected) fin.brand else fin.muted, maxLines = 1)
                }
            }
        }
    }
}

private val periodGroups = listOf(
    "Days" to listOf(Period.TODAY, Period.YESTERDAY, Period.THIS_WEEK, Period.LAST_WEEK),
    "Months" to listOf(Period.THIS_MONTH, Period.LAST_MONTH, Period.LAST_3_MONTHS, Period.LAST_6_MONTHS),
    "Years" to listOf(Period.FINANCIAL_YEAR, Period.PREVIOUS_FINANCIAL_YEAR, Period.CALENDAR_YEAR, Period.LIFETIME),
)

/** "📅 This month ⌄" pill that opens a period sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodPill(selected: Period, modifier: Modifier = Modifier, onSelect: (Period) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val fin = LocalFin.current
    Row(modifier.heightIn(min = 44.dp).clip(Radius.chip).background(fin.card).border(1.dp, fin.stroke, Radius.chip)
        .pressable { open = true }.padding(horizontal = 14.dp, vertical = 8.dp).semantics { contentDescription = "Period: ${selected.label}. Change" },
        verticalAlignment = Alignment.CenterVertically) {
        Icon(MLIcons.calendarMonth, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(8.dp))
        Text(selected.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Icon(MLIcons.expandMore, null, modifier = Modifier.size(18.dp), tint = fin.muted)
    }
    if (open) {
        val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp).navigationBarsPadding()) {
                Text("Choose a period", style = MaterialTheme.typography.titleLarge)
                periodGroups.forEach { (g, ps) ->
                    Text(g.uppercase(), style = MaterialTheme.typography.labelSmall, color = fin.muted, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
                    FlowChips {
                        ps.forEach { p -> MLChip(p.label, p == selected) { onSelect(p); open = false } }
                    }
                }
            }
        }
    }
}

/** Simple wrapping row for chips. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FlowChips(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

// ===================================================================== inputs

/** Rounded search / prompt field. */
@Composable
fun MLSearchField(
    value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    leading: ImageVector = MLIcons.search, accent: Boolean = false, onSubmit: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val fin = LocalFin.current
    val border = if (accent) Brush.horizontalGradient(listOf(fin.brand, fin.lavender)) else SolidColor(fin.stroke)
    Row(modifier.fillMaxWidth().heightIn(min = 54.dp).clip(Radius.chip).background(fin.card).border(if (accent) 1.5.dp else 1.dp, border, Radius.chip)
        .padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(leading, null, tint = if (accent) fin.brand else fin.muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = fin.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value, onValueChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(fin.brand),
                keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Send else ImeAction.Search),
                keyboardActions = KeyboardActions(onSend = { onSubmit?.invoke() }, onSearch = { onSubmit?.invoke() }),
            )
        }
        if (trailing != null) trailing() else if (value.isNotEmpty()) {
            Box(Modifier.size(40.dp).clip(CircleShape).clickable { onValueChange("") }.semantics { contentDescription = "Clear" }, contentAlignment = Alignment.Center) {
                Icon(MLIcons.close, null, tint = fin.muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Primary call-to-action button: mint gradient, full width by default. */
@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier.fillMaxWidth(), enabled: Boolean = true, icon: ImageVector? = null, onClick: () -> Unit) {
    val fin = LocalFin.current
    val brush = if (enabled) Brush.horizontalGradient(listOf(fin.brand, fin.brandDeep)) else SolidColor(fin.cardHigh)
    Row(modifier.heightIn(min = 54.dp).clip(Radius.chip).background(brush).pressable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        val fg = if (enabled) (if (fin.dark) Color(0xFF00281E) else Color.White) else fin.muted
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.titleMedium, color = fg)
    }
}

/** Secondary button: outlined pill. */
@Composable
fun SecondaryButton(text: String, modifier: Modifier = Modifier.fillMaxWidth(), icon: ImageVector? = null, onClick: () -> Unit) {
    val fin = LocalFin.current
    Row(modifier.heightIn(min = 50.dp).clip(Radius.chip).border(1.dp, fin.stroke, Radius.chip).background(fin.card).pressable(onClick = onClick).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        if (icon != null) { Icon(icon, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

// ===================================================================== finance components

/** Icon + label + value used inside hero and summary cards. */
@Composable
fun MetricCell(icon: ImageVector, tint: Color, label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = Color.Unspecified, showIcon: Boolean = true) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (showIcon) { IconTile(icon, tint, size = 38.dp, iconSize = 19.dp); Spacer(Modifier.width(10.dp)) }
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = LocalFin.current.muted, maxLines = 1)
            Text(value, style = MaterialTheme.typography.titleMedium.merge(NumberStyle), maxLines = 1, color = valueColor)
        }
    }
}

/** Square-ish quick action tile. */
@Composable
fun QuickAction(icon: ImageVector, label: String, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fin = LocalFin.current
    Column(modifier.clip(Radius.md).background(fin.card).border(1.dp, fin.stroke, Radius.md).pressable(onClick = onClick)
        .padding(vertical = 14.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2, minLines = 2)
    }
}

/** Amber review banner: something needs the user's decision. */
@Composable
fun AttentionBanner(title: String, subtitle: String, modifier: Modifier = Modifier, icon: ImageVector = MLIcons.warning, tint: Color = LocalFin.current.warning, onClick: () -> Unit) {
    val fin = LocalFin.current
    Row(modifier.fillMaxWidth().clip(Radius.md)
        .background(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.16f), fin.card)))
        .border(1.dp, tint.copy(alpha = 0.55f), Radius.md).pressable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, tint, size = 44.dp, iconSize = 22.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = fin.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(32.dp).clip(CircleShape).background(fin.cardHigh), contentAlignment = Alignment.Center) {
            Icon(MLIcons.chevronRight, null, modifier = Modifier.size(20.dp))
        }
    }
}

/** Small rounded status pill (e.g. "Expense", "Review"). */
@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.clip(Radius.chip).background(color.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** Icon representing a spending category, tinted by its group. */
fun categoryIcon(id: String?): ImageVector {
    val c = id ?: Categories.UNCATEGORISED
    return when (c) {
        "household.groceries" -> MLIcons.shoppingCart
        "household.electricity" -> MLIcons.bolt
        "household.gas" -> MLIcons.propane
        "household.water" -> MLIcons.waterDrop
        "household.internet" -> MLIcons.wifi
        "household.mobile" -> MLIcons.smartphone
        "household.maintenance", "household.repairs" -> MLIcons.build
        "household.domestic_help" -> MLIcons.cleaningServices
        "household.furniture" -> MLIcons.chair
        "household.rent" -> MLIcons.home
        "transport.fuel" -> MLIcons.localGasStation
        "transport.servicing", "transport.spares" -> MLIcons.carRepair
        "transport.tyres" -> MLIcons.tireRepair
        "transport.parking" -> MLIcons.localParking
        "transport.tolls", "transport.fastag" -> MLIcons.toll
        "transport.taxi" -> MLIcons.localTaxi
        "transport.public" -> MLIcons.directionsBus
        "food.restaurants" -> MLIcons.restaurant
        "food.cafes" -> MLIcons.localCafe
        "food.delivery" -> MLIcons.deliveryDining
        "food.movies" -> MLIcons.movie
        "food.events" -> MLIcons.confirmationNumber
        "food.streaming" -> MLIcons.liveTv
        "food.books" -> MLIcons.menuBook
        "food.music" -> MLIcons.musicNote
        "food.recreation" -> MLIcons.sportsEsports
        "family.school_fees", "family.college_fees", "family.tuition", "family.edu_subscriptions" -> MLIcons.school
        "family.gifts" -> MLIcons.redeem
        "family.allowance", "family.support" -> MLIcons.familyRestroom
        "commitments.card_repayment" -> MLIcons.creditScore
        "commitments.insurance", "transport.insurance" -> MLIcons.healthAndSafety
        "commitments.taxes" -> MLIcons.receipt
        "commitments.bank_charges" -> MLIcons.accountBalance
        "income.salary" -> MLIcons.work
        "income.rent" -> MLIcons.apartment
        "income.interest", "income.dividend" -> MLIcons.percent
        "income.refund" -> MLIcons.undo
        "income.cashback" -> MLIcons.redeem
        "income.from_people", "transfers.people" -> MLIcons.group
        "transfers.own" -> MLIcons.syncAlt
        "transfers.cash" -> MLIcons.localAtm
        "transfers.card_settlement" -> MLIcons.creditCard
        "other.healthcare" -> MLIcons.medicalServices
        "other.travel" -> MLIcons.flight
        "other.shopping" -> MLIcons.shoppingBag
        "other.clothing" -> MLIcons.checkroom
        "other.professional", "other.business" -> MLIcons.businessCenter
        "other.charity" -> MLIcons.volunteerActivism
        "other.digital" -> MLIcons.cloud
        "other.tech_subs" -> MLIcons.devices
        "other.personal_care" -> MLIcons.spa
        else -> when (Categories.parentOf(c)) {
            "household" -> MLIcons.home
            "transport" -> MLIcons.directionsCar
            "food" -> MLIcons.restaurant
            "family" -> MLIcons.familyRestroom
            "commitments" -> MLIcons.accountBalance
            "investments" -> MLIcons.trendingUp
            "income" -> MLIcons.payments
            "transfers" -> MLIcons.swapHoriz
            else -> MLIcons.category
        }
    }
}

/** Colour for a category, from its group (consistent across charts, avatars and bars). */
@Composable
fun categoryColor(id: String?): Color {
    val f = LocalFin.current
    return when (Categories.parentOf(id ?: Categories.UNCATEGORISED)) {
        "household" -> Color(0xFF6FD3F7)
        "transport" -> Color(0xFFFFB86B)
        "food" -> Color(0xFFFF8FB1)
        "family" -> Color(0xFFF7D774)
        "commitments" -> f.debt
        "investments" -> f.investment
        "income" -> f.income
        "transfers" -> f.transfer
        else -> if (id == Categories.UNCATEGORISED || id == null) f.muted else Color(0xFF9BE07A)
    }
}

@Composable
fun CategoryAvatar(categoryId: String?, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    IconTile(categoryIcon(categoryId), categoryColor(categoryId), modifier, size = size, iconSize = size * 0.48f)
}

// ===================================================================== states

/** Friendly empty state with an abstract lens motif. */
@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, icon: ImageVector = MLIcons.queryStats, action: String? = null, onAction: (() -> Unit)? = null) {
    val fin = LocalFin.current
    Column(modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(112.dp)) {
                drawCircle(Brush.radialGradient(listOf(fin.brand.copy(alpha = 0.22f), Color.Transparent)), radius = size.minDimension / 2)
                drawCircle(fin.brand.copy(alpha = 0.35f), radius = size.minDimension * 0.32f, style = Stroke(3.dp.toPx()))
            }
            Icon(icon, null, tint = fin.brand, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = fin.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp).widthIn(max = 420.dp))
        if (action != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            SecondaryButton(action, Modifier, onClick = onAction)
        }
    }
}

/** Shimmering placeholder block for loading states. */
fun Modifier.shimmer(): Modifier = composed {
    val fin = LocalFin.current
    val t = rememberInfiniteTransition(label = "shimmer")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart), label = "shimmerx")
    drawBehind {
        val w = size.width
        drawRect(Brush.linearGradient(listOf(fin.cardHigh, fin.stroke, fin.cardHigh), start = Offset(w * x - w, 0f), end = Offset(w * x, size.height)))
    }
}

@Composable
fun SkeletonRows(count: Int = 6, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().semantics { contentDescription = "Loading" }) {
        repeat(count) {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).shimmer())
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth(0.6f).height(14.dp).clip(Radius.sm).shimmer())
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.fillMaxWidth(0.35f).height(10.dp).clip(Radius.sm).shimmer())
                }
                Box(Modifier.width(64.dp).height(14.dp).clip(Radius.sm).shimmer())
            }
        }
    }
}

// ===================================================================== charts

/** Semicircular gauge for the health score. */
@Composable
fun HealthGauge(score: Int?, modifier: Modifier = Modifier) {
    val fin = LocalFin.current
    val reduced = reducedMotion()
    val target = (score ?: 0) / 100f
    val p = remember { Animatable(if (reduced) target else 0f) }
    LaunchedEffect(target) { if (reduced) p.snapTo(target) else p.animateTo(target, tween(1100, easing = FastOutSlowInEasing)) }
    val track = fin.cardHigh
    Canvas(modifier) {
        val stroke = size.width * 0.085f
        val d = size.width - stroke
        val tl = Offset(stroke / 2, stroke / 2)
        drawArc(track, 150f, 240f, false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
        if (score != null) {
            val sweep = 240f * p.value
            drawArc(Brush.sweepGradient(listOf(fin.brandDeep, fin.brand, fin.income, fin.brandDeep)), 150f, sweep, false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
            val ang = Math.toRadians((150f + sweep).toDouble())
            val c = Offset(size.width / 2, size.width / 2)
            val r = d / 2
            val knob = Offset(c.x + (r * cos(ang)).toFloat(), c.y + (r * sin(ang)).toFloat())
            drawCircle(fin.glow, stroke * 1.1f, knob)
            drawCircle(Color.White, stroke * 0.42f, knob)
        }
    }
}

/** Tiny ascending bars used as decoration in the hero card. */
fun DrawScope.miniBars(color: Color, heights: List<Float>, origin: Offset, barW: Float, gap: Float) {
    heights.forEachIndexed { i, h ->
        val x = origin.x + i * (barW + gap)
        drawRoundRect(color, Offset(x, origin.y - h), Size(barW, h), CornerRadius(barW / 2))
    }
}

/** Soft wave highlight drawn across the top of the hero card. */
fun DrawScope.heroWave(color: Color) {
    val p = Path().apply {
        moveTo(size.width * 0.45f, 0f)
        cubicTo(size.width * 0.62f, size.height * 0.42f, size.width * 0.78f, size.height * 0.05f, size.width, size.height * 0.28f)
        lineTo(size.width, 0f); close()
    }
    drawPath(p, Brush.verticalGradient(listOf(color, Color.Transparent), startY = 0f, endY = size.height * 0.45f))
}

/** Thin horizontal bar with animated fill. */
@Composable
fun AnimatedBar(fraction: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val reduced = reducedMotion()
    val a = remember { Animatable(if (reduced) fraction else 0f) }
    LaunchedEffect(fraction) { if (reduced) a.snapTo(fraction) else a.animateTo(fraction.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing)) }
    val track = LocalFin.current.cardHigh
    Box(modifier.fillMaxWidth().height(height).clip(Radius.chip).background(track)) {
        Box(Modifier.fillMaxWidth(a.value.coerceIn(0f, 1f)).height(height).clip(Radius.chip).background(color))
    }
}

/** Rich text with a highlighted value, e.g. "You spent the most on **Fuel**". */
@Composable
fun highlighted(prefix: String, value: String, suffix: String, color: Color) = buildAnnotatedString {
    append(prefix)
    withStyle(SpanStyle(color = color, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { append(value) }
    append(suffix)
}

// ===================================================================== brand

/**
 * The RupeeThread mark (founder-supplied logo): two threads start at separate transaction points, cross once and
 * meet at a shared node. Geometry is the supplied 120-unit SVG, unchanged (stroke 8, round caps); brand/generate_brand.py
 * produces every other asset from the same numbers. [progress] 0→1 grows both threads from their starting points
 * until they meet; the shared node appears last. [tile] draws the supplied rounded tile behind it.
 */
@Composable
fun BrandMark(modifier: Modifier = Modifier, progress: Float = 1f, mono: Color? = null, tile: Boolean = false) {
    val fin = LocalFin.current
    val dark = fin.dark || tile
    val g0 = mono ?: if (dark) Color(0xFF7FFFE2) else Color(0xFF0D9488)
    val g1 = mono ?: if (dark) Color(0xFF0D9488) else Color(0xFF0A6B62)
    val node = mono ?: if (dark) Color(0xFF5CF3CC) else Color(0xFF0D9488)
    Canvas(modifier) {
        val s = min(size.width, size.height) / 120f
        val dx = (size.width - 120f * s) / 2f; val dy = (size.height - 120f * s) / 2f
        fun o(x: Float, y: Float) = Offset(dx + x * s, dy + y * s)
        if (tile) {
            drawRoundRect(Color(0xFF122B38), o(4f, 4f), Size(112f * s, 112f * s), CornerRadius(30f * s, 30f * s))
            drawRoundRect(Color(0xFF26515B), o(4f, 4f), Size(112f * s, 112f * s), CornerRadius(30f * s, 30f * s), style = Stroke(1f * s))
        }
        val brush = Brush.linearGradient(listOf(g0, g1), start = o(22f, 15f), end = o(95f, 102f))
        val stroke = Stroke(8f * s, cap = StrokeCap.Round)
        val threads = listOf(
            Path().apply { moveTo(o(27f, 83f).x, o(27f, 83f).y); cubicTo(o(18f, 33f).x, o(18f, 33f).y, o(98f, 42f).x, o(98f, 42f).y, o(88f, 21f).x, o(88f, 21f).y) },
            Path().apply { moveTo(o(29f, 97f).x, o(29f, 97f).y); cubicTo(o(97f, 90f).x, o(97f, 90f).y, o(25f, 21f).x, o(25f, 21f).y, o(88f, 21f).x, o(88f, 21f).y) },
        )
        val startP = (progress / 0.15f).coerceIn(0f, 1f)          // the two starting points appear
        val drawP = ((progress - 0.1f) / 0.75f).coerceIn(0f, 1f)  // threads grow towards each other
        val joinP = ((progress - 0.85f) / 0.15f).coerceIn(0f, 1f) // the shared node completes the mark
        if (startP > 0f) { drawCircle(node, 5f * s * startP, o(27f, 83f)); drawCircle(node, 5f * s * startP, o(29f, 97f)) }
        threads.forEach { full ->
            if (drawP >= 1f) drawPath(full, brush, style = stroke)
            else if (drawP > 0f) {
                val pm = androidx.compose.ui.graphics.PathMeasure().apply { setPath(full, false) }
                val part = Path(); pm.getSegment(0f, pm.length * drawP, part, true)
                drawPath(part, brush, style = stroke)
            }
        }
        if (startP >= 1f) { drawCircle(node, 5f * s, o(27f, 83f)); drawCircle(node, 5f * s, o(29f, 97f)) }
        if (joinP > 0f) drawCircle(node, 6f * s * joinP, o(88f, 21f))
    }
}

/** The wordmark: "Rupee" in the primary text colour, "Thread" in the signature mint (deep green on light backgrounds). */
@Composable
fun Wordmark(modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineSmall, maxLines: Int = Int.MAX_VALUE) {
    val fin = LocalFin.current
    Text(buildAnnotatedString {
        withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) {
            append("Rupe")
            // Brand kerning: close the e–T pair slightly so the two colours read as one word.
            withStyle(SpanStyle(letterSpacing = (-0.045).em)) { append("e") }
        }
        withStyle(SpanStyle(color = fin.brand)) { append("Thread") }
    }, modifier.semantics { contentDescription = "RupeeThread" }, style = style.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold, letterSpacing = (-0.02).em),
        maxLines = maxLines, softWrap = maxLines != 1)
}

/** Brand lock-up used in the top bar: mark + wordmark + tagline. */
@Composable
fun BrandLockup(modifier: Modifier = Modifier, tagline: String? = BrandCopy.TAGLINE) {
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        BrandMark(Modifier.size(36.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Wordmark(style = MaterialTheme.typography.titleLarge, maxLines = 1)
            if (tagline != null) Text(tagline, style = MaterialTheme.typography.bodySmall, color = LocalFin.current.muted, maxLines = 1)
        }
    }
}

/** User-facing brand copy in one place. Internal identifiers (package, database, keys) intentionally keep legacy names. */
object BrandCopy {
    const val NAME = "RupeeThread"
    const val TAGLINE = "Every rupee has a story."
    const val SECONDARY = "Your money. Your story. Your control."
    const val DESCRIPTOR = "Your Personal Financial Intelligence App"
}

/** Visibility wrapper with a fade, for banners that come and go. */
@Composable
fun FadeVisible(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(tween(250)), exit = fadeOut(tween(200))) { content() }
}

/** Box with a soft brand glow behind content (hero/illustration backdrops). */
@Composable
fun GlowBox(modifier: Modifier = Modifier, color: Color = LocalFin.current.glow, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.drawBehind {
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center = Offset(size.width * 0.8f, size.height * 0.2f), radius = size.maxDimension * 0.7f))
    }, content = content)
}
