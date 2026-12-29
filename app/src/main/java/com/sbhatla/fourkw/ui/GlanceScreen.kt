package com.sbhatla.fourkw.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.Glance
import com.sbhatla.fourkw.domain.GlanceCategory
import com.sbhatla.fourkw.domain.GlanceEmpty
import com.sbhatla.fourkw.domain.GlanceGroup
import com.sbhatla.fourkw.domain.GlanceInstance
import com.sbhatla.fourkw.domain.GlanceKey
import com.sbhatla.fourkw.domain.GlancePeriod
import com.sbhatla.fourkw.domain.GlanceScale
import com.sbhatla.fourkw.domain.GlanceShares
import com.sbhatla.fourkw.domain.GlanceView
import com.sbhatla.fourkw.domain.PerDay
import com.sbhatla.fourkw.util.Format
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val TimeColumn = 70.dp
private val PercentColumn = 38.dp
private val PerDayColumn = 64.dp
private val ChevronRoom = 36.dp
private val NameStart = 56.dp
private val RingSize = 168.dp
private val RingStroke = 26.dp
private const val RING_GAP_DEG = 1.6f

/**
 * The Glance tab: a period of waking time as a ring of category shares, and the list behind it,
 * down to every stretch. Session state (period, exclusions, open rows) lives in the view model.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlanceScreen(viewModel: MainViewModel, onOpenStretch: (GlanceInstance) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.glance.collectAsStateWithLifecycle()
    // While a new period loads, the last result stays on screen, dimmed, so nothing flashes empty.
    var lastView by remember { mutableStateOf<GlanceView?>(null) }
    LaunchedEffect(state.view) { state.view?.let { lastView = it } }
    val view = state.view ?: lastView
    val stale = state.view == null && view != null
    val staleShares = remember(view, state.exclusions) { if (state.shares == null) view?.let { Glance.shares(it, state.exclusions) } else null }
    val shares: GlanceShares? = state.shares ?: staleShares
    var showProgress by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading) {
        showProgress = false
        if (state.loading) {
            delay(300)
            showProgress = true
        }
    }
    var sheet by remember { mutableStateOf<GlanceScale?>(null) }
    // The category the ring links to: the last one opened that is still open.
    var focus by remember { mutableStateOf<GlanceKey.CategoryKey?>(null) }
    val linked = focus?.takeIf { key -> state.expanded.contains(key) }
    val listState = rememberLazyListState()

    Column(modifier.fillMaxSize()) {
        ScaleRow(state.period.scale, onSelect = { s -> if (s == GlanceScale.RANGE) sheet = s else viewModel.setGlanceScale(s) })
        PeriodRow(
            state = state,
            scrolled = listState.canScrollBackward,
            progress = showProgress,
            onShift = viewModel::shiftGlance,
            onPick = { sheet = state.period.scale },
        )
        if (view == null || shares == null) {
            Box(Modifier.fillMaxWidth().padding(Gutter)) { GlanceRing(null, null, null, onTap = {}) }
            return@Column
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().alpha(if (stale) 0.5f else 1f),
            userScrollEnabled = !stale,
        ) {
            item(key = "summary") {
                Summary(
                    view = view,
                    shares = shares,
                    state = state,
                    focus = linked,
                    onSwipe = { if (state.canGoBack && it < 0 || state.canGoForward && it > 0) viewModel.shiftGlance(it) },
                    onWedge = { key ->
                        if (key !in state.expanded) viewModel.toggleGlanceRow(key)
                        if (key is GlanceKey.CategoryKey) focus = key
                    },
                    onIncludeAll = viewModel::includeAllInGlance,
                )
            }
            item(key = "head") {
                ListHead(state, onMetric = viewModel::setGlanceMetric)
            }
            val emptyText = when (shares.empty) {
                GlanceEmpty.NOT_COLLECTED -> view.coverageStart?.let {
                    "Nothing was collected in this period. Tracking began on ${DateTimeFormatter.ofPattern("d MMM yyyy").format(it)}."
                } ?: "Nothing has been collected yet."
                GlanceEmpty.NOTHING_RECORDED -> "Nothing observed yet."
                else -> null
            }
            if (emptyText != null) {
                item(key = "empty") {
                    Text(emptyText, Modifier.padding(horizontal = Gutter, vertical = 20.dp), style = MaterialTheme.typography.bodyMedium, color = Ink.Text2)
                }
            }
            val perDay = state.shownMetric == GlanceMetric.PER_DAY
            val fullDays = view.stats.fullDays
            view.categories.forEachIndexed { index, c ->
                categoryItems(
                    c = c,
                    first = index == 0,
                    state = state,
                    shares = shares,
                    perDay = perDay,
                    fullDays = fullDays,
                    dates = LedgerDates.of(view.period),
                    onToggleInclude = { viewModel.toggleGlanceExcluded(c.key) },
                    onToggleOpen = {
                        if (c.key !in state.expanded) focus = c.key
                        viewModel.toggleGlanceRow(c.key)
                    },
                    viewModel = viewModel,
                    onOpenStretch = onOpenStretch,
                )
            }
            if (view.unknown.ms > 0) {
                unknownItems(view, state, shares, perDay, fullDays, LedgerDates.of(view.period), viewModel, onOpenStretch)
            }
            item(key = "end") { Spacer(Modifier.height(24.dp)) }
        }
    }

    sheet?.let { scale ->
        GlancePeriodSheet(
            scale = scale,
            state = state,
            viewModel = viewModel,
            onDismiss = { sheet = null },
        )
    }
}

// ---- top controls

@Composable
private fun ScaleRow(scale: GlanceScale, onSelect: (GlanceScale) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Gutter - 8.dp), verticalAlignment = Alignment.CenterVertically) {
        GlanceScale.entries.forEach { s ->
            BracketTab(s.name, selected = s == scale, enabled = true, onClick = { onSelect(s) })
        }
        Spacer(Modifier.weight(1f))
        Text("% of waking time", style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = Modifier.padding(end = 8.dp))
    }
}

/** A mono word that takes corner brackets when chosen, as on the Timeline's DAY/WEEK switch. */
@Composable
private fun BracketTab(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit, disabledNote: String? = null) {
    Box(
        Modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Tab, onClick = onClick)
            .semantics {
                stateDescription = when {
                    selected -> "Selected"
                    !enabled && disabledNote != null -> disabledNote
                    else -> "Not selected"
                }
            }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label.replace('_', ' '),
            Modifier.then(if (selected) Modifier.cornerBrackets(length = 5.dp, outsetX = 5.dp, outsetY = 4.dp) else Modifier),
            style = Mono.Small,
            color = when {
                selected -> Ink.Text
                enabled -> Ink.Text3
                else -> Ink.Outline
            },
        )
    }
}

@Composable
private fun PeriodRow(state: GlanceUiState, scrolled: Boolean, progress: Boolean, onShift: (Int) -> Unit, onPick: () -> Unit) {
    val (tag, label) = periodLabel(state.period, state.bounds.today)
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .drawBehind { if (scrolled) drawLine(Ink.Hairline, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1.dp.toPx()) },
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { onShift(-1) },
                enabled = state.canGoBack,
                colors = IconButtonDefaults.iconButtonColors(contentColor = Ink.Text, disabledContentColor = Ink.Outline),
            ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous ${state.period.scale.name.lowercase()}") }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClickLabel = "Choose the period", onClick = onPick)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (tag != null) {
                        Text(
                            tag,
                            Modifier.drawBehind {
                                drawRoundRect(Ink.Outline, style = Stroke(1.dp.toPx()), cornerRadius = CornerRadius(2.dp.toPx()))
                            }.padding(horizontal = 5.dp, vertical = 3.dp),
                            style = Mono.Small,
                            color = Ink.Text2,
                        )
                    }
                    Text(label, style = Mono.Label, color = Ink.Text, maxLines = 1)
                }
            }
            IconButton(
                onClick = { onShift(1) },
                enabled = state.canGoForward,
                colors = IconButtonDefaults.iconButtonColors(contentColor = Ink.Text, disabledContentColor = Ink.Outline),
            ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next ${state.period.scale.name.lowercase()}") }
        }
        if (progress) {
            LinearProgressIndicator(
                Modifier.fillMaxWidth().height(1.dp).align(Alignment.BottomCenter),
                color = Ink.Text,
                trackColor = Color.Transparent,
            )
        }
    }
}

private val dayLabel = DateTimeFormatter.ofPattern("EEE d MMM")
private val dayMonth = DateTimeFormatter.ofPattern("MMM d")
private val monthYear = DateTimeFormatter.ofPattern("MMMM yyyy")

/** The period row's tag (a code in a box, or none) and its label. */
internal fun periodLabel(period: GlancePeriod, today: LocalDate): Pair<String?, String> {
    fun span(): String {
        val s = period.start
        val e = period.end
        val end = if (s.year != e.year || s.month != e.month) dayMonth.format(e) else "${e.dayOfMonth}"
        return "${dayMonth.format(s)} – $end".uppercase(Locale.getDefault())
    }
    return when (period.scale) {
        GlanceScale.DAY -> {
            val tag = if (period.start == today) "TODAY" else "D${period.start.dayOfYear}"
            val year = if (period.start.year != today.year) " ${period.start.year}" else ""
            tag to (dayLabel.format(period.start) + year).uppercase(Locale.getDefault())
        }
        GlanceScale.WEEK -> weekCode(period.start) to span()
        GlanceScale.MONTH -> null to monthYear.format(period.start).uppercase(Locale.getDefault())
        GlanceScale.YEAR -> null to "${period.start.year}"
        GlanceScale.RANGE -> "${period.days} DAYS" to span()
    }
}

// ---- ring and stats

@Composable
private fun Summary(
    view: GlanceView,
    shares: GlanceShares,
    state: GlanceUiState,
    focus: GlanceKey.CategoryKey?,
    onSwipe: (Int) -> Unit,
    onWedge: (GlanceKey) -> Unit,
    onIncludeAll: () -> Unit,
) {
    val swipePx = with(LocalDensity.current) { 60.dp.toPx() }
    val excluded = view.categories.any { state.exclusions.excludes(it.key) } || view.unknown.ms > 0 && state.exclusions.excludes(GlanceKey.UnknownKey)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = Gutter, end = Gutter, top = 12.dp, bottom = 20.dp)
            .pointerInput(state.period) {
                var travel = 0f
                detectHorizontalDragGestures(
                    onDragStart = { travel = 0f },
                    onDragEnd = { if (abs(travel) > swipePx) onSwipe(if (travel < 0) 1 else -1) },
                ) { _, dx -> travel += dx }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        val focusCategory = focus?.let { k -> view.categories.firstOrNull { it.key == k } }?.takeIf { shares.of(it.key) != null }
        GlanceRing(shares, focusCategory, centre = shares.takeIf { view.wakingMs > 0 }?.let { it.totalMs to excluded }, onTap = onWedge)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (shares.empty == GlanceEmpty.ALL_EXCLUDED) {
                Text("Nothing is included.", style = MaterialTheme.typography.bodyMedium, color = Ink.Text2)
                IncludeAll(onIncludeAll)
            } else if (excluded) {
                Stat("Shown", durationText(shares.totalMs), note = AnnotatedString("of ") + durationText(view.wakingMs) + AnnotatedString(" awake")) {
                    IncludeAll(onIncludeAll)
                }
            } else {
                Stat("Awake", if (view.wakingMs > 0) durationText(view.wakingMs) else AnnotatedString("—"))
            }
            if (state.period.scale != GlanceScale.DAY) {
                val pd = view.wakingPerDay
                Stat(
                    "Per day",
                    pd?.let { durationText(it.meanMs) } ?: AnnotatedString("—"),
                    note = pd?.let { AnnotatedString("median ") + durationText(it.medianMs) },
                )
            }
            val s = view.stats
            Stat("Observed", AnnotatedString("${s.daysObserved} / ${s.daysElapsed} DAY${if (s.daysElapsed == 1) "" else "S"}"))
            val ahead = s.daysInPeriod - s.daysElapsed
            val before = s.daysElapsed - s.daysObserved
            val notes = buildList {
                if (ahead > 0) add("So far · $ahead day${if (ahead == 1) "" else "s"} to come")
                if (before > 0 && s.daysObserved > 0) add("$before day${if (before == 1) "" else "s"} before tracking began")
            }
            if (notes.isNotEmpty()) {
                Text(notes.joinToString("\n"), style = MaterialTheme.typography.labelSmall, color = Ink.Text3)
            }
        }
    }
}

@Composable
private fun IncludeAll(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.padding(start = 0.dp).heightIn(min = 40.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        Text("Include all", style = MaterialTheme.typography.labelLarge, color = Ink.Text)
    }
}

@Composable
private fun Stat(label: String, figure: AnnotatedString, note: AnnotatedString? = null, extra: @Composable () -> Unit = {}) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = Ink.Text3)
        Text(figure, style = Mono.Label, color = Ink.Text)
        if (note != null) Text(note, style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = Modifier.padding(top = 2.dp))
        extra()
    }
}

/** One drawn wedge: start angle and sweep in degrees, from 12 o'clock clockwise. */
private data class Wedge(val key: GlanceKey, val color: Color?, val start: Float, val sweep: Float, val percent: Int)

private fun layout(shares: GlanceShares?): List<Wedge> {
    if (shares == null) return emptyList()
    var a = -90f
    return shares.slices.map { s ->
        val sweep = (360.0 * s.fraction).toFloat()
        Wedge(s.key, s.category?.color, a, sweep, s.percent).also { a += sweep }
    }
}

private fun interpolate(from: List<Wedge>, to: List<Wedge>, t: Float): List<Wedge> {
    if (t >= 1f) return to
    val old = from.associateBy { it.key }
    val out = to.map { w ->
        val o = old[w.key]
        if (o == null) w.copy(sweep = w.sweep * t) else w.copy(start = o.start + (w.start - o.start) * t, sweep = o.sweep + (w.sweep - o.sweep) * t)
    }.toMutableList()
    val kept = to.map { it.key }.toSet()
    from.filter { it.key !in kept }.forEach { out += it.copy(sweep = it.sweep * (1 - t)) }
    return out
}

/**
 * The waking ring: wedges in list order from 12 o'clock, unknown as minute ticks, percentages on
 * wedges of 8% and more. With a category open the others dim and its wedge splits into subcategories.
 */
@Composable
private fun GlanceRing(
    shares: GlanceShares?,
    focus: GlanceCategory?,
    /** Included time, and whether anything is left out; null shows a dash. */
    centre: Pair<Long, Boolean>?,
    onTap: (GlanceKey) -> Unit,
) {
    val target = remember(shares) { layout(shares) }
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (to == target) return@LaunchedEffect
        from = interpolate(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(220, easing = FastOutSlowInEasing))
    }
    val focusAlpha by animateFloatAsState(if (focus != null) 1f else 0f, tween(220, easing = FastOutSlowInEasing), label = "focus")
    val measurer = rememberTextMeasurer()
    val labelStyle = Mono.Small.copy(fontWeight = FontWeight(600), letterSpacing = 0.sp)
    val description = shares?.slices?.joinToString(prefix = "Waking time: ") { s ->
        "${s.category?.label ?: "Unknown"} ${if (s.belowOnePercent) "under 1" else "${s.percent}"} percent"
    } ?: "Waking time"
    // A category with one group has nothing to split.
    val groups = remember(focus) {
        focus?.groups?.takeIf { it.size > 1 }?.map { g -> Triple(g.subcategory?.color ?: g.category.color, g.ms, g.subcategory == null) }.orEmpty()
    }

    Box(
        Modifier
            .size(RingSize)
            .semantics {
                contentDescription = description
                customActions = shares?.slices.orEmpty().map { s ->
                    CustomAccessibilityAction("Open ${s.category?.label ?: "Unknown"}") { onTap(s.key); true }
                }
            }
            .pointerInput(to) {
                detectTapGestures { p ->
                    val c = size.width / 2f
                    val dist = kotlin.math.hypot(p.x - c, p.y - c)
                    val r = RingSize.toPx() / 2f
                    if (dist < r - RingStroke.toPx() - 8.dp.toPx() || dist > r + 4.dp.toPx()) return@detectTapGestures
                    var angle = Math.toDegrees(atan2((p.y - c).toDouble(), (p.x - c).toDouble())).toFloat()
                    if (angle < -90f) angle += 360f
                    to.firstOrNull { angle >= it.start && angle < it.start + it.sweep }?.let { onTap(it.key) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = RingStroke.toPx()
            val radius = size.minDimension / 2f - stroke / 2f
            val topLeft = Offset(center.x - radius, center.y - radius)
            val arc = Size(radius * 2, radius * 2)
            drawCircle(Ink.Hairline, radius, center, style = Stroke(stroke))
            val t = progress.value
            val wedges = interpolate(from, to, t)
            val settled = t >= 1f
            wedges.forEach { w ->
                if (w.sweep <= RING_GAP_DEG) return@forEach
                val dim = if (focus != null && w.key != focus.key) 1f - 0.68f * focusAlpha else 1f
                val a0 = w.start + RING_GAP_DEG / 2
                val sweep = w.sweep - RING_GAP_DEG
                if (w.color == null) {
                    minuteTicks(a0, sweep, radius, stroke, dim)
                } else {
                    drawArc(w.color, a0, sweep, false, topLeft, arc, alpha = dim, style = Stroke(stroke))
                }
                if (settled && w.percent >= 8) {
                    val mid = Math.toRadians((w.start + w.sweep / 2).toDouble())
                    val layoutResult = measurer.measure("${w.percent}", labelStyle.copy(color = if (w.color == null) Ink.Text2 else Ink.Ground))
                    val x = center.x + radius * cos(mid).toFloat() - layoutResult.size.width / 2f
                    val y = center.y + radius * sin(mid).toFloat() - layoutResult.size.height / 2f
                    drawText(layoutResult, topLeft = Offset(x, y), alpha = dim)
                }
                if (settled && focus != null && w.key == focus.key && groups.isNotEmpty()) {
                    val inner = radius - stroke / 2f - 7.dp.toPx() - 2.5.dp.toPx()
                    val total = groups.sumOf { it.second }.toFloat()
                    var s = a0
                    groups.forEach { (color, ms, unspecified) ->
                        val gs = sweep * ms / total
                        if (gs > 1.2f) {
                            drawArc(
                                color, s + 0.6f, gs - 1.2f, false,
                                Offset(center.x - inner, center.y - inner), Size(inner * 2, inner * 2),
                                alpha = focusAlpha,
                                style = Stroke(5.dp.toPx(), pathEffect = if (unspecified) PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 2.dp.toPx())) else null),
                            )
                        }
                        s += gs
                    }
                }
            }
        }
        RingCentre(centre)
    }
}

/** Unknown time: radial minute ticks in Unknown Grey, never a solid grey wedge. */
private fun DrawScope.minuteTicks(start: Float, sweep: Float, radius: Float, stroke: Float, alpha: Float) {
    var a = start + 0.6f
    val w = 1.4.dp.toPx()
    while (a < start + sweep) {
        val r = Math.toRadians(a.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        drawLine(
            Ink.Unknown,
            Offset(center.x + (radius - stroke / 2) * c, center.y + (radius - stroke / 2) * s),
            Offset(center.x + (radius + stroke / 2) * c, center.y + (radius + stroke / 2) * s),
            w,
            StrokeCap.Butt,
            alpha = alpha,
        )
        a += 2.2f
    }
}

@Composable
private fun RingCentre(centre: Pair<Long, Boolean>?) {
    val big = Mono.Display.copy(fontSize = 26.sp, lineHeight = 26.sp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (centre == null) {
            Text("—", style = big, color = Ink.Text)
            return@Column
        }
        val (ms, excluded) = centre
        val word = if (excluded) "shown" else "awake"
        val minutes = (ms + 30_000) / 60_000
        if (minutes >= 60) {
            Text(hoursText(ms), style = big, color = Ink.Text)
            Row(Modifier.padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(durationText((minutes % 60) * 60_000), style = Mono.Tiny, color = Ink.Text3)
                Text(" $word", style = MaterialTheme.typography.labelSmall, color = Ink.Text3)
            }
        } else {
            Text(durationText(ms, 0.62f), style = big, color = Ink.Text)
            Text(word, style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = Modifier.padding(top = 7.dp))
        }
    }
}

// ---- list

@Composable
private fun ListHead(state: GlanceUiState, onMetric: (GlanceMetric) -> Unit) {
    val perDay = state.shownMetric == GlanceMetric.PER_DAY
    Column(Modifier.padding(horizontal = Gutter)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.Hairline))
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            // The tabs' own 8 dp padding hangs into the gutter so their words line up with the list.
            Row(Modifier.weight(1f).graphicsLayer { translationX = -8.dp.toPx() }) {
                BracketTab("TOTAL", selected = !perDay, enabled = true, onClick = { onMetric(GlanceMetric.TOTAL) })
                BracketTab(
                    "PER DAY",
                    selected = perDay,
                    enabled = state.perDayAvailable,
                    onClick = { onMetric(GlanceMetric.PER_DAY) },
                    disabledNote = "Needs a full day",
                )
            }
            ColumnHead(if (perDay) "MEAN" else "TIME", if (perDay) PerDayColumn else TimeColumn)
            ColumnHead(if (perDay) "MEDIAN" else "%", if (perDay) PerDayColumn else PercentColumn)
            Spacer(Modifier.width(ChevronRoom))
        }
        if (perDay) {
            val view = state.view
            val n = view?.stats?.fullDays ?: 0
            val parts = buildList {
                add("A typical day, from $n full day${if (n == 1) "" else "s"}.")
                if (view?.stats?.includesToday == true) add("Today is still going.")
                view?.stats?.partialFirstDay?.let { add("Tracking began partway through ${DateTimeFormatter.ofPattern("d MMM").format(it)}.") }
            }
            Text(parts.joinToString(" "), style = MaterialTheme.typography.labelSmall, color = Ink.Text3, modifier = Modifier.padding(bottom = 10.dp))
        }
    }
}

@Composable
private fun ColumnHead(text: String, width: Dp) {
    Text(text, Modifier.width(width), style = Mono.Tiny, color = Ink.Text3, textAlign = TextAlign.End)
}

private fun stretchesText(count: Int): String = "$count stretch${if (count == 1) "" else "es"}"

private fun perDayLine(pd: PerDay?, fullDays: Int): String = "on ${pd?.daysWith ?: 0} of $fullDays day${if (fullDays == 1) "" else "s"}"

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.categoryItems(
    c: GlanceCategory,
    first: Boolean,
    state: GlanceUiState,
    shares: GlanceShares,
    perDay: Boolean,
    fullDays: Int,
    dates: LedgerDates,
    onToggleInclude: () -> Unit,
    onToggleOpen: () -> Unit,
    viewModel: MainViewModel,
    onOpenStretch: (GlanceInstance) -> Unit,
) {
    val open = c.key in state.expanded
    val included = !state.exclusions.excludes(c.key)
    val share = shares.of(c.key)
    val kinds = c.groups.count { it.subcategory != null }
    val sub = if (perDay) perDayLine(c.perDay, fullDays) else stretchesText(c.instanceCount) + if (kinds > 0) " · $kinds kind${if (kinds == 1) "" else "s"}" else ""
    val row: @Composable () -> Unit = {
        CategoryRow(
            name = c.category.label,
            color = c.category.color,
            unknown = false,
            included = included,
            open = open,
            sub = sub,
            figures = figures(perDay, c.ms, c.perDay, share?.let { if (it.belowOnePercent) "<1" else "${it.percent}" } ?: "–"),
            perDay = perDay,
            divider = if (first) null else Ink.Hairline,
            onToggleInclude = onToggleInclude,
            onToggleOpen = onToggleOpen,
            spoken = buildString {
                append(c.category.label).append(", ")
                if (perDay) {
                    append("a typical day: mean ${durationSpoken(c.perDay?.meanMs ?: 0)}, median ${durationSpoken(c.perDay?.medianMs ?: 0)}, ${perDayLine(c.perDay, fullDays)}")
                } else {
                    append(durationSpoken(c.ms))
                    share?.let { append(", ${if (it.belowOnePercent) "under 1" else it.percent} percent") }
                    append(", ${stretchesText(c.instanceCount)}")
                }
            },
        )
    }
    if (open) stickyHeader(key = "c:${c.category.id}") { row() } else item(key = "c:${c.category.id}") { row() }
    if (!open) return
    if (c.ungroupedOnly) {
        stretchItems(GlanceKey.GroupKey(c.category.id, null), grouped = false, state, perDay, dates, viewModel, onOpenStretch)
        return
    }
    c.groups.forEach { g ->
        val gKey = g.key
        val gOpen = gKey in state.expanded
        item(key = "g:${c.category.id}/${g.subcategory?.id}") {
            GroupRow(g, gOpen, perDay, included, onClick = { viewModel.toggleGlanceRow(gKey) })
        }
        if (gOpen) stretchItems(gKey, grouped = true, state, perDay, dates, viewModel, onOpenStretch)
    }
    item(key = "c-end:${c.category.id}") { Spacer(Modifier.height(6.dp)) }
}

@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.unknownItems(
    view: GlanceView,
    state: GlanceUiState,
    shares: GlanceShares,
    perDay: Boolean,
    fullDays: Int,
    dates: LedgerDates,
    viewModel: MainViewModel,
    onOpenStretch: (GlanceInstance) -> Unit,
) {
    val key = GlanceKey.UnknownKey
    val open = key in state.expanded
    val share = shares.of(key)
    val u = view.unknown
    val row: @Composable () -> Unit = {
        CategoryRow(
            name = "Unknown",
            color = null,
            unknown = true,
            included = !state.exclusions.excludes(key),
            open = open,
            sub = if (perDay) perDayLine(u.perDay, fullDays) else stretchesText(u.instanceCount),
            figures = figures(perDay, u.ms, u.perDay, share?.let { if (it.belowOnePercent) "<1" else "${it.percent}" } ?: "–"),
            perDay = perDay,
            divider = Ink.Outline,
            onToggleInclude = { viewModel.toggleGlanceExcluded(key) },
            onToggleOpen = { viewModel.toggleGlanceRow(key) },
            spoken = "Unknown, " + if (perDay) {
                "a typical day: mean ${durationSpoken(u.perDay?.meanMs ?: 0)}, median ${durationSpoken(u.perDay?.medianMs ?: 0)}"
            } else {
                durationSpoken(u.ms) + (share?.let { ", ${it.percent} percent" } ?: "")
            },
        )
    }
    if (open) stickyHeader(key = "unknown") { row() } else item(key = "unknown") { row() }
    if (open) stretchItems(key, grouped = false, state, perDay, dates, viewModel, onOpenStretch)
}

/** The two figure columns of a row: time and percent, or mean and median per day. */
private fun figures(perDay: Boolean, ms: Long, pd: PerDay?, percent: String): Pair<AnnotatedString, AnnotatedString> =
    if (perDay) {
        durationText(pd?.meanMs ?: 0) to durationText(pd?.medianMs ?: 0)
    } else {
        durationText(ms) to AnnotatedString(percent)
    }

@Composable
private fun CategoryRow(
    name: String,
    color: Color?,
    unknown: Boolean,
    included: Boolean,
    open: Boolean,
    sub: String,
    figures: Pair<AnnotatedString, AnnotatedString>,
    perDay: Boolean,
    divider: Color?,
    onToggleInclude: () -> Unit,
    onToggleOpen: () -> Unit,
    spoken: String,
) {
    val chevron by animateFloatAsState(if (open) 180f else 0f, tween(220, easing = FastOutSlowInEasing), label = "chevron")
    Row(
        Modifier
            .fillMaxWidth()
            .background(Ink.Ground)
            .drawBehind {
                if (divider != null) drawLine(divider, Offset(NameStart.toPx() - 1.dp.toPx() + Gutter.toPx() - 16.dp.toPx(), 0f), Offset(size.width - Gutter.toPx(), 0f), 1.dp.toPx())
                if (open) drawLine(Ink.Hairline, Offset(Gutter.toPx(), size.height - 0.5f), Offset(size.width - Gutter.toPx(), size.height - 0.5f), 1.dp.toPx())
            }
            .heightIn(min = 56.dp)
            .padding(start = Gutter - 15.dp, end = Gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (unknown) {
            DashedCheckbox(included, onToggleInclude)
        } else {
            Checkbox(
                checked = included,
                onCheckedChange = { onToggleInclude() },
                colors = CheckboxDefaults.colors(checkedColor = color!!, uncheckedColor = color, checkmarkColor = Ink.Ground),
                modifier = Modifier.semantics { contentDescription = "Include $name in the chart" },
            )
        }
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onToggleOpen)
                .semantics(mergeDescendants = true) {
                    contentDescription = spoken
                    stateDescription = if (open) "Open" else "Closed"
                }
                .padding(start = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (included) Ink.Text else Ink.Text3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(sub, style = MaterialTheme.typography.labelSmall, color = Ink.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val figureColor = if (included) Ink.Text else Ink.Text3
            if (perDay) {
                Text(figures.first, Modifier.width(PerDayColumn), style = Mono.Figure, color = figureColor, textAlign = TextAlign.End, maxLines = 1)
                Text(figures.second, Modifier.width(PerDayColumn), style = Mono.Figure, color = figureColor, textAlign = TextAlign.End, maxLines = 1)
            } else {
                Text(figures.first, Modifier.width(TimeColumn), style = Mono.Figure, color = if (included) Ink.Text2 else Ink.Text3, textAlign = TextAlign.End, maxLines = 1)
                Text(figures.second, Modifier.width(PercentColumn), style = Mono.Label, color = figureColor, textAlign = TextAlign.End, maxLines = 1)
            }
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = if (included) Ink.Text2 else Ink.Text3,
                modifier = Modifier.padding(start = 6.dp).size(24.dp).graphicsLayer { rotationZ = chevron },
            )
        }
    }
}

/** Unknown's checkbox: a dashed box, the same mark the legend uses for unknown time. */
@Composable
private fun DashedCheckbox(checked: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle() })
            .semantics { contentDescription = "Include unknown time in the chart" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(18.dp)) {
            val w = 1.5.dp.toPx()
            drawRoundRect(
                Ink.Text3,
                topLeft = Offset(w / 2, w / 2),
                size = Size(size.width - w, size.height - w),
                cornerRadius = CornerRadius(2.dp.toPx()),
                style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.4.dp.toPx(), 1.6.dp.toPx()))),
            )
            if (checked) {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(size.width * 0.21f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.72f)
                    lineTo(size.width * 0.79f, size.height * 0.31f)
                }
                drawPath(p, Ink.Text2, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

@Composable
private fun GroupRow(g: GlanceGroup, open: Boolean, perDay: Boolean, included: Boolean, onClick: () -> Unit) {
    val chevron by animateFloatAsState(if (open) 180f else 0f, tween(220, easing = FastOutSlowInEasing), label = "chevron")
    val color = g.subcategory?.color ?: g.category.color
    val name = g.subcategory?.label ?: "Unspecified"
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "$name, " + if (perDay) {
                    "a typical day: mean ${durationSpoken(g.perDay?.meanMs ?: 0)}, median ${durationSpoken(g.perDay?.medianMs ?: 0)}"
                } else {
                    "${durationSpoken(g.ms)}, ${stretchesText(g.instanceCount)}"
                }
                stateDescription = if (open) "Open" else "Closed"
            }
            .padding(start = NameStart + 3.dp, end = Gutter),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(10.dp)) {
            if (g.subcategory != null) {
                drawCircle(color)
            } else {
                drawCircle(color, radius = size.minDimension / 2 - 0.7.dp.toPx(), style = Stroke(1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 1.6.dp.toPx()))))
            }
        }
        Text(
            name,
            Modifier.weight(1f).padding(start = 9.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = if (g.subcategory == null || !included) Ink.Text3 else Ink.Text2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val figure = if (included) Ink.Text2 else Ink.Text3
        if (perDay) {
            Text(durationText(g.perDay?.meanMs ?: 0), Modifier.width(PerDayColumn), style = Mono.Small, color = figure, textAlign = TextAlign.End)
            Text(durationText(g.perDay?.medianMs ?: 0), Modifier.width(PerDayColumn), style = Mono.Small, color = figure, textAlign = TextAlign.End)
        } else {
            Text(durationText(g.ms), Modifier.width(TimeColumn), style = Mono.Small, color = figure, textAlign = TextAlign.End)
            Text("${g.instanceCount}", Modifier.width(PercentColumn), style = Mono.Small, color = Ink.Text3, textAlign = TextAlign.End)
        }
        Icon(
            Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = Ink.Text3,
            modifier = Modifier.padding(start = 6.dp).size(24.dp).graphicsLayer { rotationZ = chevron },
        )
    }
}

/**
 * How a ledger names its days, as short as the period allows so the time range keeps its room
 * (12-hour times are wide): `TUE 29` within one month, `29 DEC` across months, `29 DEC 26` only when
 * a long period crosses a new year (a week over New Year is unambiguous without it).
 */
internal enum class LedgerDates(private val pattern: DateTimeFormatter, val width: Dp) {
    WEEKDAY(DateTimeFormatter.ofPattern("EEE d"), 52.dp),
    MONTH(DateTimeFormatter.ofPattern("d MMM"), 52.dp),
    YEAR(DateTimeFormatter.ofPattern("d MMM yy"), 72.dp);

    fun format(date: LocalDate): String = pattern.format(date).uppercase(Locale.getDefault())

    companion object {
        fun of(period: GlancePeriod): LedgerDates = when {
            period.start.year != period.end.year && period.days > 31 -> YEAR
            period.start.month != period.end.month -> MONTH
            else -> WEEKDAY
        }
    }
}

private fun LazyListScope.stretchItems(
    key: GlanceKey.InstancesKey,
    grouped: Boolean,
    state: GlanceUiState,
    perDay: Boolean,
    dates: LedgerDates,
    viewModel: MainViewModel,
    onOpenStretch: (GlanceInstance) -> Unit,
) {
    val window = state.window(key)
    val total = state.view?.instances(key)?.size ?: window.size
    val prefix = when (key) {
        is GlanceKey.GroupKey -> "s:${key.categoryId}/${key.subcategoryId}:"
        GlanceKey.UnknownKey -> "s:unknown:"
    }
    window.forEachIndexed { i, instance ->
        val firstOfDay = i == 0 || window[i - 1].date != instance.date
        item(key = prefix + instance.interval.start) {
            StretchRow(instance, firstOfDay, grouped, perDay, dates, onClick = { onOpenStretch(instance) })
        }
    }
    if (state.hasMore(key)) {
        val left = total - window.size
        item(key = prefix + "more") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { viewModel.showMoreGlanceInstances(key) }
                    .padding(start = if (grouped) NameStart + 20.dp else NameStart),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Show ${minOf(Glance.PAGE, left)} more", style = MaterialTheme.typography.labelLarge, color = Ink.Text)
                Text("%,d left".format(left), Modifier.padding(start = 8.dp), style = Mono.Small, color = Ink.Text3)
            }
        }
    }
}

@Composable
private fun StretchRow(instance: GlanceInstance, firstOfDay: Boolean, grouped: Boolean, perDay: Boolean, dates: LedgerDates, onClick: () -> Unit) {
    val date = remember(instance.date, dates) { dates.format(instance.date) }
    val start = Format.time(instance.interval.start)
    val end = if (instance.ongoing) null else Format.time(instance.interval.end)
    val note = instance.label?.let { if (instance.source == BlockSource.LOCATION) "$it · place" else it }
    val start0 = if (grouped) NameStart + 8.dp else NameStart - 16.dp
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .drawBehind {
                if (grouped) {
                    val x = start0.toPx()
                    drawLine(Ink.Hairline, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                }
            }
            .clickable(role = Role.Button, onClickLabel = "Open in Timeline", onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(DateTimeFormatter.ofPattern("EEEE d MMMM").format(instance.date))
                    append(", $start to ${end ?: "now"}, ${durationSpoken(instance.interval.durationMs)}")
                    if (note != null) append(", $note")
                }
            }
            .padding(start = start0 + 12.dp, end = Gutter + ChevronRoom + (if (perDay) PerDayColumn else PercentColumn), top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(if (firstOfDay) date else "", Modifier.width(dates.width).padding(top = 1.dp), style = Mono.Small, color = Ink.Text2, maxLines = 1)
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedRange(start, end),
                style = Mono.Small,
                color = Ink.Text,
                maxLines = 1,
                modifier = Modifier.padding(top = 1.dp),
            )
            if (note != null) {
                Text(note, style = MaterialTheme.typography.labelSmall, color = Ink.Text3, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
        Text(durationText(instance.interval.durationMs), Modifier.padding(top = 1.dp), style = Mono.Small, color = Ink.Text2, textAlign = TextAlign.End)
    }
}

private fun buildAnnotatedRange(start: String, end: String?): AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        append("$start – ")
        if (end != null) {
            append(end)
        } else {
            pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight(700)))
            append("NOW")
            pop()
        }
    }
