# Glance: data design

The data layer behind the Glance tab: how a period is chosen, how its waking time becomes a category → subcategory → instance tree, how exclusions re-normalise the pie, and how all of it is computed and kept up to date. The UI is designed separately and binds to the [Contract](#1-contract) below. Its type and field names are stable.

Paths are relative to `app/src/main/java/com/sbhatla/fourkw/` unless they start with `app/` or `docs/`. Line numbers refer to the tree this was written against.

Nothing here changes the Timeline. Its DAY/WEEK ring (`ui/TimelineScreen.kt:323-407`), `DayView`, `DaySummary` and `Calendar` all stay exactly as they are. Note that `ui/TimelineScreen.kt:348` already has a *private* composable called `GlanceHeader` (the Timeline ring). The new tab's composables live in their own file and should not reuse that name.

---

## 1. Contract

New domain code goes in `domain/Glance.kt` (types and the `Glance` object) and `domain/GlancePeriod.kt` (period model). It is pure Kotlin with no Android or coroutine imports, like the rest of `domain/`.

### 1.1 Period model (`domain/GlancePeriod.kt`)

```kotlin
enum class GlanceScale { DAY, WEEK, MONTH, YEAR, RANGE }

/** Reporting days [start]..[end], both inclusive. */
data class GlancePeriod(val scale: GlanceScale, val start: LocalDate, val end: LocalDate) {
    init { require(!end.isBefore(start)) }

    /** Number of reporting days in the period, inclusive. */
    val days: Int get() = (ChronoUnit.DAYS.between(start, end) + 1).toInt()

    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)

    /**
     * The period [steps] periods later (negative = earlier), same shape:
     * DAY ±1 day, WEEK ±7 days, MONTH whole calendar months, YEAR whole years,
     * RANGE moves by its own length (`days`) and keeps it.
     */
    fun shift(steps: Int): GlancePeriod

    companion object {
        /**
         * The DAY / WEEK / MONTH / YEAR period containing [anchor]. A week starts on [firstDayOfWeek],
         * with the same lead as the Timeline grid: (anchor.dayOfWeek.value - firstDayOfWeek.value + 7) % 7.
         * Not for RANGE (throws IllegalArgumentException).
         */
        fun of(scale: GlanceScale, anchor: LocalDate, firstDayOfWeek: DayOfWeek): GlancePeriod

        /** A RANGE from two picked dates, in either order, each clamped into [bounds]. */
        fun range(a: LocalDate, b: LocalDate, bounds: GlanceBounds): GlancePeriod
    }
}

/**
 * What can be looked at: [first] is the reporting day tracking began (coverage start), or [today]
 * when nothing was ever observed; [today] is the current reporting day (04:00 rule), never the calendar date.
 */
data class GlanceBounds(val first: LocalDate, val today: LocalDate) {
    fun clamp(date: LocalDate): LocalDate = date.coerceIn(first, today)

    /** Whether [period].shift(steps) still overlaps [first]..[today]; drives prev/next enabled state. */
    fun canShift(period: GlancePeriod, steps: Int): Boolean =
        period.shift(steps).let { !it.end.isBefore(first) && !it.start.isAfter(today) }
}
```

### 1.2 Result view (`domain/Glance.kt`)

```kotlin
/** Stable identity of a row, independent of labels, colours and order. */
sealed interface GlanceKey {
    /** Keys whose row expands to an instance list. */
    sealed interface InstancesKey : GlanceKey

    data class CategoryKey(val categoryId: String) : GlanceKey
    /** [subcategoryId] null = the category alone (no subcategory). */
    data class GroupKey(val categoryId: String, val subcategoryId: String?) : InstancesKey
    data object UnknownKey : InstancesKey
}

/** One stretch of waking time inside one reporting day. Unknown stretches have the same shape, with nulls. */
data class GlanceInstance(
    /** Reporting day the stretch belongs to; opening it in the Timeline is selectDate(date). */
    val date: LocalDate,
    /** The waking part only; never crosses the reporting day or its waking edges. */
    val interval: Interval,
    /** null = unknown (observed but unexplained). */
    val category: Category?,
    val subcategory: Subcategory?,
    /** Where it came from; null for unknown. */
    val source: BlockSource?,
    /**
     * The name the Timeline would show when it says more than the (sub)category name, else null:
     * LOCATION → place name / "Out" / "Away from home"; MANUAL → the owner's note (or a kept inferred name);
     * PHONE → "Phone"; APP, VACATION → null (they only repeat the subcategory / category name).
     */
    val label: String?,
    /** The day is today and the stretch runs up to now (it is still growing). */
    val ongoing: Boolean,
) {
    val ms: Long get() = interval.durationMs
}

/**
 * A typical full day for one row (section 2.8): daily totals over the period's full days, a day
 * without the row counting as zero. Null wherever the period has no full day.
 */
data class PerDay(
    val meanMs: Long,
    val medianMs: Long,
    /** Full days on which the row has any time. */
    val daysWith: Int,
    /** Full days in the period (= GlanceStats.fullDays), the denominator of [meanMs]. */
    val days: Int,
)

/** A subcategory of a category, or the category alone ([subcategory] null), over the period. */
data class GlanceGroup(
    val key: GlanceKey.GroupKey,
    val category: Category,
    val subcategory: Subcategory?,
    val ms: Long,
    val perDay: PerDay?,
    /** Chronological (date, then start), random-access; window it with subList, never rebuild it. */
    val instances: List<GlanceInstance>,
) {
    val instanceCount: Int get() = instances.size
}

data class GlanceCategory(
    val key: GlanceKey.CategoryKey,
    val category: Category,
    val ms: Long,
    val perDay: PerDay?,
    /** Largest first; ties: subcategory position, the category-alone group last. */
    val groups: List<GlanceGroup>,
) {
    val instanceCount: Int get() = groups.sumOf { it.instanceCount }

    /** The only group is "no subcategory": the row expands straight to its instances. */
    val ungroupedOnly: Boolean get() = groups.size == 1 && groups[0].subcategory == null
}

data class GlanceUnknown(
    val ms: Long,
    val perDay: PerDay?,
    /** Chronological, random-access. */
    val instances: List<GlanceInstance>,
) {
    val key: GlanceKey.UnknownKey get() = GlanceKey.UnknownKey
    val instanceCount: Int get() = instances.size
}

data class GlanceStats(
    val daysInPeriod: Int,
    /** Days of the period up to and including today. */
    val daysElapsed: Int,
    /** Days with any observed time (on or after coverage start, up to now). Today counts once it has begun. */
    val daysObserved: Int,
    /** daysInPeriod - daysObserved: before tracking began, or still ahead. Never part of the pie. */
    val daysNotCollected: Int,
    /** Days with any known (categorised) waking time. */
    val daysRecorded: Int,
    val includesToday: Boolean,
    /** Observed days covering their whole reporting day: the days a typical day is taken over (section 2.8). */
    val fullDays: Int,
    /** The observed day on which tracking began partway, when it is in the period; it is not a full day. */
    val partialFirstDay: LocalDate?,
)

data class GlanceView(
    val period: GlancePeriod,
    val today: LocalDate,
    /** Reporting day tracking began; null when nothing was ever observed. */
    val coverageStart: LocalDate?,
    val stats: GlanceStats,
    /** Sum of every category's ms plus unknown ms: waking time over the period, sleep excluded. */
    val wakingMs: Long,
    /** Waking time (categories plus unknown) of a typical full day; null without a full day. */
    val wakingPerDay: PerDay?,
    /** Every category with time in the period, largest first by full period totals; ties by category position. Exclusions never reorder it. */
    val categories: List<GlanceCategory>,
    /** Listed after all categories. */
    val unknown: GlanceUnknown,
) {
    /** O(1) lookup for windowing. */
    val groups: Map<GlanceKey.GroupKey, GlanceGroup> by lazy { categories.flatMap { it.groups }.associateBy { it.key } }

    fun instances(key: GlanceKey.InstancesKey): List<GlanceInstance> = when (key) {
        is GlanceKey.GroupKey -> groups[key]?.instances.orEmpty()
        GlanceKey.UnknownKey -> unknown.instances
    }
}

/** One reporting day's contribution, before it is folded into a period. */
data class GlanceDay(
    val date: LocalDate,
    val observed: Boolean,
    /** Observed for the whole reporting day: not today, and not begun partway by tracking (section 2.8). */
    val full: Boolean,
    /** Known and unknown stretches of the day's waking hours, chronological, disjoint, sleep left out. */
    val instances: List<GlanceInstance>,
)
```

### 1.3 Exclusions and shares (`domain/Glance.kt`)

```kotlin
/** Rows left out of the pie this session. Unknown can be left out like any category. */
data class GlanceExclusions(val categoryIds: Set<String> = emptySet(), val unknown: Boolean = false) {
    fun excludes(key: GlanceKey): Boolean
    fun toggle(key: GlanceKey): GlanceExclusions   // CategoryKey or UnknownKey; GroupKey is ignored
}

enum class GlanceEmpty {
    /** No day of the period was observed (before tracking began). */
    NOT_COLLECTED,
    /** Observed, but no waking time yet (e.g. today just after 04:00). */
    NOTHING_RECORDED,
    /** There is waking time, but every row that has some is excluded. */
    ALL_EXCLUDED,
}

/** One pie slice. [key] is a CategoryKey or UnknownKey. */
data class GlanceShare(
    val key: GlanceKey,
    val category: Category?,
    val ms: Long,
    /** ms / totalMs, exact; use it for arc sweeps. */
    val fraction: Double,
    /** Whole percent by largest remainder; the slices' percents sum to exactly 100. */
    val percent: Int,
) {
    /** Has time but rounds to 0 %: show "<1". */
    val belowOnePercent: Boolean get() = percent == 0
}

data class GlanceShares(
    /** Waking ms over the included rows: the pie's 100 %. */
    val totalMs: Long,
    /** Included rows with time, in list order (categories as in GlanceView.categories, unknown last). */
    val slices: List<GlanceShare>,
    /** Non-null exactly when slices is empty. */
    val empty: GlanceEmpty?,
) {
    /** The share of a row, or null when it is excluded or has no time. */
    fun of(key: GlanceKey): GlanceShare?
}

object Glance {
    const val PAGE = 30

    /** One reporting day's waking hours as instances (rules in section 2). */
    fun day(view: DayView, today: LocalDate): GlanceDay

    /**
     * DayViews for every observable day of [period] (coverage start..today), built lazily one day
     * at a time from [source]; the caller may check for cancellation between elements.
     */
    fun days(
        period: GlancePeriod,
        today: LocalDate,
        zone: ZoneId,
        config: Config,
        now: Long,
        coverageStart: Long?,
        source: DaySource,
        wakeOverrides: Map<LocalDate, Long>,
    ): Sequence<GlanceDay>

    /** Folds days (any order, each date at most once) into the period's tree. */
    fun assemble(period: GlancePeriod, today: LocalDate, coverageStart: LocalDate?, days: List<GlanceDay>): GlanceView

    /** assemble(days(...).toList()): the one-call form used by tests. */
    fun build(
        period: GlancePeriod,
        today: LocalDate,
        zone: ZoneId,
        config: Config,
        now: Long,
        coverageStart: Long?,
        source: DaySource,
        wakeOverrides: Map<LocalDate, Long>,
    ): GlanceView

    /** The pie over what is still included (section 3). Pure; never re-queries. */
    fun shares(view: GlanceView, exclusions: GlanceExclusions): GlanceShares

    /** Whole percents of [values] by largest remainder, summing to 100 when any value is > 0 (all 0 otherwise). */
    fun percents(values: List<Long>): List<Int>

    /** Mean and median of one row's [daily] totals, one entry per full day, zeros included; null when empty. */
    fun perDay(daily: LongArray): PerDay?
}
```

`Glance.percents` is also what the UI uses for a subcategory's share *of its category*: `percents(category.groups.map { it.ms })`. That share does not depend on exclusions.

Neither does any `PerDay`: per-day figures are absolute time, computed once in `assemble`, and `Glance.shares` never reads them.

### 1.4 Repository (`data/Repository.kt`) and DAOs (`data/AppDatabase.kt`)

```kotlin
// Repository
/** Coverage start and today as reporting days; re-emits when either changes (day rollover at config.dayStartHour). */
fun observeGlanceBounds(): Flow<GlanceBounds>

/**
 * The period's tree. First emission once computed; afterwards on any change that affects the period
 * (entries, catalog, wake times, settings, new observations) and every minute while today is in it.
 * Runs on Dispatchers.Default; cancels cleanly when the collector moves on.
 */
fun observeGlance(period: GlancePeriod): Flow<GlanceView>

// ActivityDao: a cheap change signal for a span of the stored timeline
data class ActivityVersion(val count: Int, val maxId: Long?)
@Query("SELECT COUNT(*) AS count, MAX(id) AS maxId FROM activities WHERE startAt < :to AND endAt > :from")
fun observeVersion(from: Long, to: Long): Flow<ActivityVersion>

// StoredDayDao
@Query("SELECT * FROM stored_days WHERE date BETWEEN :from AND :to")
fun observeBetween(from: String, to: String): Flow<List<StoredDayEntity>>

// WakeTimeDao
@Query("SELECT * FROM wake_times WHERE date BETWEEN :from AND :to")
fun observeBetween(from: String, to: String): Flow<List<WakeTimeEntity>>
```

### 1.5 View model (`ui/MainViewModel.kt`) and navigation

```kotlin
data class GlanceUiState(
    val period: GlancePeriod,
    /** The day the period was picked around; kept across scale changes (section 1.6). */
    val anchor: LocalDate,
    val bounds: GlanceBounds,
    /** The tree for exactly [period]; null while its first result is being computed. Never another period's. */
    val view: GlanceView?,
    val exclusions: GlanceExclusions,
    /** Glance.shares(view, exclusions); null iff view is null. */
    val shares: GlanceShares?,
    /** Rows open in the list: CategoryKey (category → groups), GroupKey and UnknownKey (→ instances). */
    val expanded: Set<GlanceKey>,
    /** Pages of Glance.PAGE shown per instance list; absent = 1. */
    val pages: Map<GlanceKey.InstancesKey, Int>,
    /** TOTAL or PER_DAY, the owner's choice for the list's figure columns; session-only, kept across periods. */
    val metric: GlanceMetric,
) {
    val loading: Boolean get() = view == null

    /** PER_DAY needs a full day; on the DAY scale it is never offered. */
    val perDayAvailable: Boolean get() = period.scale != GlanceScale.DAY && (view?.stats?.fullDays ?: 0) > 0

    /** What the list shows: the chosen metric, falling back to TOTAL while PER_DAY is unavailable. */
    val shownMetric: GlanceMetric get() = if (metric == GlanceMetric.PER_DAY && perDayAvailable) GlanceMetric.PER_DAY else GlanceMetric.TOTAL
    val canGoBack: Boolean get() = bounds.canShift(period, -1)
    val canGoForward: Boolean get() = bounds.canShift(period, +1)

    /** The visible window of an instance list: a subList view, no copy. */
    fun window(key: GlanceKey.InstancesKey): List<GlanceInstance> =
        view?.instances(key)?.let { it.subList(0, minOf(it.size, (pages[key] ?: 1) * Glance.PAGE)) }.orEmpty()

    fun hasMore(key: GlanceKey.InstancesKey): Boolean =
        (view?.instances(key)?.size ?: 0) > (pages[key] ?: 1) * Glance.PAGE
}

enum class GlanceMetric { TOTAL, PER_DAY }

// MainViewModel
val glance: StateFlow<GlanceUiState>

fun setGlanceMetric(metric: GlanceMetric)          // kept when unavailable; shownMetric falls back

fun setGlanceScale(scale: GlanceScale)
fun shiftGlance(steps: Int)                         // -1 prev, +1 next; no-op when !bounds.canShift
fun selectGlanceDate(date: LocalDate)               // picker for DAY/WEEK/MONTH/YEAR: any date inside the wanted period
fun selectGlanceRange(a: LocalDate, b: LocalDate)   // date-range picker; switches scale to RANGE
fun glanceToToday()
fun toggleGlanceExcluded(key: GlanceKey)            // CategoryKey or UnknownKey
fun includeAllInGlance()
fun toggleGlanceRow(key: GlanceKey)                 // expand/collapse; collapsing drops that row's pages
fun showMoreGlanceInstances(key: GlanceKey.InstancesKey)

// Opening an instance's day reuses the existing action (ui/MainViewModel.kt:122):
fun selectDate(date: LocalDate)
```

Navigation: `MainActivity` gains `const val TAB_GLANCE = "glance"` next to the other tab ids (`MainActivity.kt:49-52`). `AppScaffold` gets a Glance `TabSpec` and passes the screen an `onOpenDay` callback, because tab state lives in the activity (`MainActivity.kt:19`, `ui/AppScaffold.kt:34`) and not in the view model:

```kotlin
GlanceScreen(viewModel, modifier, onOpenDay = { date -> viewModel.selectDate(date); onTabSelected(MainActivity.TAB_TIMELINE) })
```

The Timeline then shows that day exactly as if it had been picked in its month grid.

### 1.6 Period selection rules (view model)

The view model holds `(period, anchor)` in one `MutableStateFlow`. `firstDayOfWeek` is `WeekFields.of(Locale.getDefault()).firstDayOfWeek`, read when a period is built. That is the same source the Timeline uses (`ui/TimelineScreen.kt:109`).

| Action | New period | New anchor |
|---|---|---|
| initial | `of(WEEK, today)` (see open question 1) | `today` |
| `setGlanceScale(s)`, s ≠ RANGE | `of(s, anchor)` | unchanged |
| `setGlanceScale(RANGE)` | current period ∩ [first, today], as a RANGE | unchanged |
| `setGlanceScale(s)` from RANGE | `of(s, anchor)` | `clamp(range.end)` |
| `shiftGlance(n)` | `period.shift(n)` if `canShift` | anchor moved by the same unit (days / weeks / months / years; RANGE: new end), then `bounds.clamp`. The result always lies inside the new period, because the new period overlaps the bounds. |
| `selectGlanceDate(d)` | `of(scale, clamp(d))` | `clamp(d)` |
| `selectGlanceRange(a, b)` | `range(a, b, bounds)` | its end |
| `glanceToToday()` | `of(scale, today)`; RANGE: same length ending today, clamped | `today` |

Periods stay calendar-shaped even when part of them is before coverage or in the future (for example, the current month runs to the 31st). Those days count in `daysNotCollected` and never reach the pie. Picker limits are `bounds.first..bounds.today`. Any period change resets `expanded` and `pages`; `exclusions` and `metric` are kept (session-only, decision 2).

Label inputs: `scale`, `start`, `end`. DAY: `start` (`D{dayOfYear}` as in `ui/TimelineScreen.kt:373`). WEEK: week number of `start` in the locale's week fields (`weekCode`, `ui/TimelineScreen.kt:538`, which is private today and should move to a shared helper rather than be copied). MONTH: `YearMonth.from(start)`. YEAR: `start.year`. RANGE: `start`–`end`.

---

## 2. Aggregation rules

### 2.1 Built per reporting day from the existing machinery

Each observable day of the period becomes one `DayView` from `DayTimeline.build` (`domain/DayTimeline.kt:207-251`). It gets the same inputs the calendar gives it (`domain/DayTimeline.kt:306`): config, zone, `now`, coverage start, a `DaySource`, no pending gaps, and the owner's wake override for that date. A reporting day runs from `config.dayStartHour` to the same hour the next day and is DST-aware (`domain/ReportingDay.kt:9-13`). Because everything sums `Interval.durationMs`, 23 h and 25 h days need no special handling.

`Glance.day(view, today)` turns one `DayView` into a `GlanceDay`. The steps follow `DayView.wakingBands` (`domain/DayTimeline.kt:173-189`) but keep intervals and identities:

1. `observed = view.observedUntil > view.observedFrom`; `full = view.observedFrom == view.window.start && view.observedUntil == view.window.end` (section 2.8).
2. Walk `view.life`, which is chronological and non-overlapping (`domain/DayTimeline.kt:32-46`), with a cursor starting at `view.waking.start`. For each block, `part = block.interval ∩ view.waking`, skipping blocks with no part.
   - If `part.start > cursor`, then `[cursor, part.start)` is an **unknown** instance.
   - If the block is Sleep (`category.id == Builtin.SLEEP`), it adds nothing: sleep is left out everywhere, as in `wakingTotals` (`domain/DayTimeline.kt:247`).
   - Otherwise it is a **known** piece with:
     - `category = block.category`
     - `subcategory = block.subcategory?.takeIf { it.category == block.category }` (see 2.6)
     - `source = block.source`
     - `label = block.label.takeIf { it != block.defaultLabel }` (the rule stored days already use, `data/Repository.kt:499`)
   - Set `cursor = max(cursor, part.end)`.
3. If `view.waking.end > cursor`, the rest is unknown.
4. Merge **touching** known pieces (`a.interval.end == b.interval.start`) that have equal category, subcategory, source and label (see 2.2). Unknown pieces are already maximal by construction.
5. `ongoing = view.isToday && interval.end == view.observedUntil`.

`Glance.assemble` folds `GlanceDay`s as follows.

- Known instances are grouped by `GroupKey(category.id, subcategory?.id)` and then by `CategoryKey`. Unknown instances are concatenated.
- Each instance list is sorted by `(date, interval.start)`. Instances are disjoint across the whole period (see 2.3), so `interval.start` alone is a unique, stable key for lazy lists.
- Each group's `ms` is the sum of its instances. Each category's `ms` is the sum of its groups. `unknown.ms` is the sum of the unknown instances.
- `wakingMs = Σ category.ms + unknown.ms`.
- Categories are sorted by `ms` descending, ties broken by `category.position`. Groups are sorted by `ms` descending, ties broken by `subcategory.position`, with the category-alone group last.
- Only rows with time > 0 appear. Unknown is always present as a row (its `ms` may be 0; the UI decides whether to show a zero row).
- `perDay` for every row and `wakingPerDay` come from the full days, as in section 2.8.

### 2.2 What one instance is

**Rule:** one instance is a maximal stretch of one reporting day's waking hours over which category, subcategory, source and label all stay the same and the time is contiguous.

Why this rule:

- It is the Timeline's own notion of "one stretch". `RuledDay.sameRun` (`domain/RuledDay.kt:62-64`) joins consecutive lines into one run exactly when category, subcategory, label and source are equal. An instance tapped in Glance is therefore what the owner will find as one stretch in the Timeline (at exact boundaries rather than 10-minute lines).
- Every instance has exactly one `source` and one `label`. Merging across different sources or labels (for example, a Gym place visit touching a manual Gym entry with a note) would mean inventing a representative source and dropping a name, which would describe something that was never recorded.
- Merging is still needed, because the stored timeline can hold touching entries that are the same thing. `cutAway` (`data/Repository.kt:388-393`) splits an entry around an edit. Repainting the middle with the same category and no note leaves three touching pieces that the Timeline shows as one run.

Splits:

- **Waking edges.** Only `block.interval ∩ waking` counts. A visit that began before waking up contributes from the wake time on.
- **Day boundary.** Never merged across reporting days. Each `DayView` is clipped to its window (`domain/DayTimeline.kt:220-222`), so an evening out that runs past 04:00 is two instances on two dates. That is right, because each opens a different day in the Timeline.
- A source or label change inside a run, such as PHONE → APP (YouTube) → PHONE, splits it.

Scale: PHONE blocks are one per unlock session, so "Screen time · no subcategory" can hold tens of thousands of instances over a year. That is why lists are windowed (section 4.6).

### 2.3 Sleep, waking time and what the pie measures

- Sleep is excluded by category id (`Builtin.SLEEP`), whatever the source (inferred or entered by hand), exactly as in `wakingTotals`.
- **Sleep inside the waking hours.** This happens, for example, when the owner sets a wake time earlier than a second morning idle that was classed as sleep (`domain/DayTimeline.kt:225-231`). That sleep is neither a category nor unknown, as in `DayView`: `wakingUnknownMs` subtracts every block inside waking, sleep included (`domain/DayTimeline.kt:233,248`). So `GlanceView.wakingMs` is defined as category ms plus unknown ms, which is what the Timeline ring calls "AWAKE" (`ui/TimelineScreen.kt:360,377-382`), and **not** `Σ waking.durationMs`. The two differ by in-waking sleep.
- **Time outside waking that is not sleep.** On a night with no detected sleep, the day starts at the first unlock (`domain/DayTimeline.kt:253-258`), so the stretch from 04:00 to the first unlock belongs to no day's waking hours. Glance inherits this and does not count it, just as the Timeline ring does not.

### 2.4 Unknown vs not collected

- **Unknown** is time inside a day's waking hours, within `[observedFrom, observedUntil)`, that no block covers. This includes time the owner cleared ("nothing known here", `data/Repository.kt:347-351`) and time under a still-pending question. Unknown instances use the shape in 1.2 with category, subcategory, source and label null.
- **Not collected** means days, or parts of days, outside `[observedFrom, observedUntil)`: before coverage start (`DayView.observedFrom`, `domain/DayTimeline.kt:146-147`) or after now. It never produces instances or ms and never enters the pie. It shows only in `GlanceStats` (`daysNotCollected`) and through `coverageStart`.
- **Days before coverage start and future days** are not built at all. `Glance.days` iterates `max(period.start, coverageDate) .. min(period.end, today)`. The rest of the period's days count as not collected. With no coverage at all (`earliest == null`), no day is built and `GlanceShares.empty == NOT_COLLECTED`.
- **The coverage day itself** is partly collected. It counts as observed. Its unknown time starts at coverage start, not at 04:00 (`app/src/test/java/com/sbhatla/fourkw/domain/CalendarTest.kt:23-30`).
- **Inherited from `DayTimeline`:** after coverage start, everything up to now is "observed". A stretch with tracking switched off reads as unknown, not as not collected (see open question 2).

### 2.5 Today, yesterday, wake overrides

- **Today** is built with `now`. `observedUntil = now`, and waking ends at now unless the night's sleep has already begun (`domain/DayTimeline.kt:218,230-231`). Its last stretch has `ongoing = true`. Today's numbers grow minute by minute (section 4.5).
- **Today and yesterday** (`LIVE_DAYS = 2`, `data/Repository.kt:469`) are inferred from observations, as in the Timeline and calendar. Older days are read from the stored timeline (`data/Repository.kt:190-201`). At rollover, yesterday becomes stored; the flow restarts on the new `today` (section 4.5).
- **Wake overrides** (`wake_times`, `data/Entities.kt:62-66`) are passed per date to `DayTimeline.build`, for stored and live days alike, exactly as the calendar does. Changing one re-emits the stored part (its inputs include the period's wake times), so Glance and the Timeline always agree on where a day's waking hours begin.

### 2.6 Catalog changes

- **Rename or recolour.** Grouping is by id (`Category.equals`, `domain/Category.kt:10`; `Subcategory.equals`, `:27`). Labels and colours come from the *current* catalog: stored entries are mapped through `toBlock(catalog)` on every emission (`data/Repository.kt:515-526`), and inference reads `observeCatalog()`. A rename relabels the whole period and moves nothing between rows.
- **A category id that no longer exists** reads as Other (`Catalog.category`, `domain/Category.kt:117`). Its time joins Other, which is the same thing the Timeline shows.
- **A subcategory id that no longer exists**, or whose category no longer exists, resolves to null (`domain/Category.kt:107,119`). Its time joins the category-alone group.
- **A subcategory that belongs to a different category than its block** (for example, an entry whose category fell back to Other while its subcategory still points at the old category) also counts as the category alone, via the `takeIf` in 2.1 step 2. This keeps the tree consistent: a group always belongs to the category it sits under.
- **Place names.** Stored days keep the place name they were stored with (`ActivityEntity.label`, written at `data/Repository.kt:499`). Live days use the current name. This matches the Timeline.

### 2.7 Vacation

- Vacation-mode time is `BlockSource.VACATION` under the Vacation category, with no subcategory (`domain/DayTimeline.kt:96-98`). Far-from-home location slots are also Vacation, as `BlockSource.LOCATION` with label "Away from home" (`domain/LocationSlots.kt:36,49`).
- Both land in Vacation · no subcategory. Instances stay distinct by source.
- Turning vacation mode off never rewrites the days it covered. Its periods stay in `vacations`, and stored days are their entries, so a past period reads the same before and after.

### 2.8 Typical day: mean and median per day

The PER DAY view shows, for every category, group and Unknown, what a typical day of the period held, as a mean and a median.

**Which days: full days only.** A day counts when it was observed for its whole reporting day: `GlanceDay.full` (2.1 step 1).

- **Today** is never full (`observedUntil = now`). Counting it would drag every median toward zero all morning and make the figures move every minute. Leaving it out keeps them steady between day rollovers.
- **The day tracking began** is full only if tracking began at the reporting-day start. Otherwise it is `GlanceStats.partialFirstDay` and left out, for the same reason.
- **Days before coverage and future days** are never observed, so they are never full.
- Days that are full but have no waking time at all are not a case that occurs (every full day has waking hours), so they need no rule.

`GlanceStats.fullDays = n`. With `n == 0` (the DAY scale on today, or the current week on its first day) every `perDay` and `wakingPerDay` is null, and the UI offers no PER DAY view (`GlanceUiState.perDayAvailable`). The UI never offers it on the DAY scale either: one day's "typical day" is the day itself.

**The daily series.** For each row, a `LongArray(n)` with one entry per full day in date order: that day's ms of the row, **zero when the row has none that day**. Zeros are included on purpose. A median over only the days the category happened ("Gym, on days you went") answers a different question. It would also make the mean and median disagree about what a day is. `daysWith` (count of non-zero entries) carries that other reading ("on 2 of 7 days"), so nothing is lost.

**Arithmetic.** `Glance.perDay(daily)`:

- `meanMs = round(Σ daily / n)`, half-up, in `Long`.
- `medianMs`: sort a copy. Odd `n` → the middle value. Even `n` → the mean of the two middle values, half-up. A median of an even count can therefore be a value no single day had; that is the standard definition, and it is stated so the tests pin it.
- `daysWith = daily.count { it > 0 }`, `days = n`.
- The UI rounds to the minute for display (`<1m` for 0 < x < 1 min).

**Rows.** Group series are built from the group's instances on full days. A category's series is the element-wise sum of its groups' series, which is the same as summing its instances, so `category.perDay.meanMs` agrees with the groups' means up to rounding (invariant 10). Unknown's series is its instances on full days. `wakingPerDay` uses the sum of every category series plus Unknown's: the "Per day" stat.

**Relation to the totals.** Totals (`ms`) cover every observed day, including today and a partial first day. Means cover full days only. So `meanMs × n` can be less than `ms`. The UI's caption ("A typical day, from 6 full days. Today is still going.") says which days were used, and the two never share a column.

**Exclusions** never touch any `PerDay` (section 3): unchecking a row removes it from the pie, not from the days.

**Cost.** In `assemble`: build `index: Map<LocalDate, Int>` over the full days, then one pass over the instances adds each full-day instance's ms into its group's array. That is O(instances) time and O(rows × n) memory. [INFERENCE] For a year with ~60 rows that is about 60 × 365 longs, about 175 KB, discarded after `assemble`. Each `perDay` sorts one array: O(rows × n log n), well under a millisecond for a year. Yesterday is full but still live (`LIVE_DAYS = 2`), so a new observation that reshapes yesterday re-emits and recomputes the series along with everything else in `assemble`. Today never enters them, so the minute tick changes no per-day figure.

---

## 3. Exclusions and re-normalisation

**Where.** `Glance.shares(view, exclusions)` is a pure function over the already-computed `GlanceView`. It is called in the view model's `combine` (1.5) whenever the view or the exclusions change. Toggling a checkbox never touches the repository or the database. It is O(number of categories), so it can run on the main thread.

**Exclusions.** `GlanceExclusions` holds category ids plus an `unknown` flag. Unknown has a checkbox like every category. Excluding it re-normalises the pie over known time only. Ids that have no time in the current period stay in the set and apply again when a period that has them comes up (exclusions are session-wide, not per period). Sleep has no row, so it cannot be excluded or included.

**Formula.** Let *I* be the included rows with `ms > 0`, in list order: categories as in `view.categories`, then unknown.

- `totalMs = Σ_{r∈I} ms_r`
- `fraction_r = ms_r / totalMs`, used for arc sweeps; exact, not rounded
- `percent_r` is assigned by **largest remainder** (Hamilton):
  - `q_r = ⌊ms_r · 100 / totalMs⌋` and `rem_r = (ms_r · 100) mod totalMs`, in `Long` arithmetic. The largest product, a multi-year range at about 1.6·10¹¹ ms × 100, fits easily.
  - `d = 100 − Σ q_r`, which is always in `0 until |I|`.
  - Give +1 to the `d` rows with the largest `rem_r`. Ties go to the larger `ms`, then to list order. This is deterministic, so a refresh never flips which row rounds up.

Σ `percent` = 100 whenever `totalMs > 0`. Largest remainder was chosen over independent half-up rounding (which the Timeline legend uses, `ui/TimelineScreen.kt:541`) because the list shows every percentage at once, and 99 % or 101 % totals read as a bug. It also minimises the largest per-row error among integer roundings that sum to 100. The Timeline ring stays as it is (decision 5). For the same day or week, Glance and the Timeline agree on milliseconds; a row's percentage can differ by one.

**Below 1 %.** A row with time can get `percent = 0`. It stays a slice (`belowOnePercent = true`) so its time is never hidden. The UI shows "<1" and draws a minimum-visible or gap-swallowed arc, as the Timeline ring does (`ui/TimelineScreen.kt:420-425`). Rows are never bumped to 1 %: that would push the sum past 100 or take a point from a larger row, which describes the period less truthfully.

**Order.** `slices` follow list order, not size. The list order is fixed by the period's full totals (`view.categories`), so excluding or including a row only removes or restores its slice and recomputes the others; nothing moves under the finger. `GlanceShares.of(key)` gives each list row its share, or null when the row is excluded (the row still shows its absolute time).

**Empty cases** (`slices` empty, `empty` set):

| Condition | `empty` |
|---|---|
| `view.stats.daysObserved == 0` | `NOT_COLLECTED` |
| `view.wakingMs == 0` (observed, nothing awake yet) | `NOTHING_RECORDED` |
| `view.wakingMs > 0` but every row with time is excluded | `ALL_EXCLUDED` |

If only unknown remains included, the pie is 100 % unknown. That is a true picture, not an empty one. Once everything is excluded the UI shows the reason instead of a ring claiming a measured zero, like the Timeline's single empty state (`ui/TimelineScreen.kt:390-402`).

---

## 4. Performance and refresh

### 4.1 Cost

Per day, `DayTimeline.build` resolves one day's blocks. The expensive part for long spans is the stored timeline. `StoredTimeline.life` filters **all** its entries for every day (`domain/DayTimeline.kt:120-121`), so one `StoredTimeline` over a whole year costs O(entries × days).

[INFERENCE] With PHONE blocks at one per unlock, a day holds roughly 50–150 entries, so a year is about 20–50 k `ActivityEntity` rows. One `StoredTimeline` over a year would cost about 10⁷ overlap checks plus about 50 k `Block` allocations, and the single Room read would hold every row at once. Measurements belong in a micro-benchmark (section 5.2).

### 4.2 Chunked stored part

The stored days of the period are read and built in **chunks of one calendar month**. For each chunk the repository:

1. reads `activities().overlapping(chunkStart, chunkEnd)` (a suspend query, `data/AppDatabase.kt:163-164`);
2. maps the rows with `toBlock(catalog)`;
3. builds one `StoredTimeline(blocks, emptyList(), firstUnlocks)`. The phone lane is not needed: the calendar does the same at `data/Repository.kt:160`, and first unlocks come from `stored_days`;
4. runs `Glance.days` over the chunk's dates;
5. drops the entities.

The per-day filter is then bounded by one month of entries. Total work is linear in the period length, and peak memory is one month of rows. Entries that cross a chunk edge are read by both chunks but clipped to each day's window, so nothing is counted twice. No change to `StoredTimeline` is needed.

### 4.3 Live part

Live days (today and yesterday, if in the period) come from `observeLayers(config, zone, boundary − DAY, bounds(today).end, clock)` (`data/Repository.kt:241-268`). This is the window the calendar uses (`data/Repository.kt:153,164`): a day either side so the night's sleep and visits crossing 04:00 are known. That covers 3 days of inference, the same work `observeDay` already does every minute.

### 4.4 Wiring `observeGlance`, and reuse with `observeCalendar`

```text
observeGlance(period) =
  combine(settings.config, observeGlanceBounds())              // restarts on settings change or day rollover
  .distinctUntilChanged()
  .flatMapLatest { (config, bounds) -> flow {
      storeSettledDays()                                       // as observeCalendar does
      first = max(period.start, coverageDate); last = min(period.end, bounds.today)
      if (first > last) → emit(Glance.assemble(period, today, coverageDate, emptyList())); return
      liveFrom = today − (LIVE_DAYS − 1)
      stored: Flow<List<GlanceDay>> = days first..min(last, liveFrom − 1), or flowOf(empty):
          combine(activities().observeVersion(spanStart, spanEnd),
                  catalog().observeCategories(), catalog().observeSubcategories(),
                  wakeTimes().observeBetween(first, storedLast),
                  storedDays().observeBetween(first, storedLast)) { … }
          .distinctUntilChanged()
          .map { inputs -> memo(inputs) ?: chunked build (4.2), ensureActive() between days }
      live:   Flow<List<GlanceDay>> = days max(first, liveFrom)..last, or flowOf(empty):
          combine(observeLayers(…, clock), wakeTimes().observeBetween(liveFrom, today)) { … Glance.days(…).toList() }
          clock = if (bounds.today in period) ticker(MINUTE) else flowOf(System.currentTimeMillis())
      emitAll(combine(stored, live) { s, l -> Glance.assemble(period, today, coverageDate, s + l) })
  } }
  .flowOn(Dispatchers.Default)
```

**Why a version signal instead of `observeOverlapping`.**

- Room's Flow re-runs its query on *any* write to the table. Observing a year's rows directly would re-read tens of thousands of rows whenever a live-day entry is written, such as a gap answer or the nightly `storeDay`.
- `observeVersion(from, to)` is a scalar over the same index, followed by `distinctUntilChanged`.
- It is a sound fingerprint because activities only change by insert and delete. `ActivityDao` has no update (`data/AppDatabase.kt:144-168`), and ids are `AUTOINCREMENT` (`data/AppDatabase.kt:323`), so they are never reused.
  - Any insert in the span raises `MAX(id)`.
  - A delete with no insert lowers `COUNT`.
  - The owner's edits (`fillGap`, `paint`, `adjust`, `deleteActivity`, `data/Repository.kt:334-369`) are all combinations of these.

**Memo.** The repository keeps one entry: `(stored inputs, period stored span, config, zone) → List<GlanceDay>`, in an `AtomicReference`.

- Moving between the Glance and Timeline tabs stops and restarts the flow (`WhileSubscribed(5_000)`). On the way back, the inputs are re-read (one scalar query and a few small tables) and, if unchanged, the year is not rebuilt.
- One entry is enough: the common path is tapping an instance (decision 4), looking at the day, and coming back.
- If the owner edited a stored day while away, the version changes and the period is rebuilt. Per-day invalidation would need reporting-day buckets in SQL (DST-aware) and would rarely save anything, since the rebuild only runs on return.

**Reuse with `observeCalendar`.** The calendar already builds every day since coverage (`domain/DayTimeline.kt:292-318`), but it keeps only `DaySummary`: category totals and bands, with no subcategories, intervals or sources. That cannot supply groups or instances.

Making `DaySummary` carry `GlanceDay` would:

- hold every instance since tracking began in memory;
- grow every 5-minute calendar rebuild (`data/Repository.kt:143-169`, which rebuilds the whole history on each tick);
- tie Glance to the calendar's 5-minute cadence and its "first month" span.

The calendar and the Glance tab are also never on screen together: each tab's flows stop 5 s after it leaves. So Glance does not read from the calendar. What *is* shared is code. The stored-source construction (entities → `toBlock` → `StoredTimeline`, first unlocks from `stored_days`) and the live-source construction (`observeLayers` over `[boundary − DAY, todayEnd]`) become two private helpers that both `observeCalendar` and `observeGlance` call, so there is one convention for "how a day is sourced". The calendar's behaviour is unchanged.

### 4.5 Refresh and cancellation

- **Today in the period:** the live part ticks every `MINUTE`, like `observeDay` (`data/Repository.kt:115`), not on `CALENDAR_REFRESH_MS` (`data/Repository.kt:463`). On the DAY scale, Glance for today is the same picture as the Timeline ring, and it should not lag it by up to 5 minutes. A tick rebuilds only the live days (at most 2) and re-runs `assemble`, which is O(instances in the period); the stored part's `List<GlanceDay>` is reused as-is. [INFERENCE] For a year that is a few milliseconds per minute.
- **Yesterday in the period, today not:** there is no ticker. The live part still re-emits on every new observation, entry or wake change through Room.
- **No live days in the period:** only edits re-emit (catalog, wake times, the period's activities, settings).
- **Day rollover:** `observeGlanceBounds` ticks every minute and emits only when `today` (via `ReportingDay.dateOf`) or coverage changes. The stored/live split moves with it.
- **Cancellation:**
  - The view model maps the period through `flatMapLatest`, so changing the period cancels the old build.
  - Inside the stored build, `currentCoroutineContext().ensureActive()` runs between days. `Glance.days` is a lazy `Sequence` for exactly this, and domain code stays free of coroutines.
  - Room's suspend queries between chunks are cancellation points too.
  - Rapid prev/next stepping therefore never queues year-sized work.
- **Dispatchers:** `flowOn(Dispatchers.Default)`, as `observeCalendar` and `observeDay` use (`data/Repository.kt:136,169`). Room runs its queries on its own executor. `Glance.shares` and windowing run on the main thread and are O(categories) and O(1) respectively.

### 4.6 View model and lazy lists

- **The view flow.** `glanceView = period.flatMapLatest { repository.observeGlance(it) }.stateIn(viewModelScope, WhileSubscribed(5_000), null)`. `glance` combines selection, bounds, `glanceView`, exclusions, expanded rows and pages. `view` is `glanceView.takeIf { it?.period == period }`, so the UI never shows another period's numbers. A `StateFlow` keeps its last value after its subscribers leave, so on return from the Timeline the same period's view shows at once (`loading == false`) and is silently replaced once recomputed.
- **Loading.** `loading` is true only for a period's first computation: a cold year or long range, roughly 0.1–0.5 s [INFERENCE]. Stepping keeps the old period's chrome but must not show its numbers.
- **Instance lists.** Lists are plain random-access `List`s, built once per emission. `GlanceUiState.window(key)` is a `subList` view, so showing 30 → 60 → 90 copies nothing and never touches the tree. Paging state (`pages`) and expansion (`expanded`) live in the view model keyed by `GlanceKey`, which is stable across refreshes and catalog renames. A minute tick or an edit swaps the lists, but the open rows and loaded pages stay. They reset on period change.
- **Memory.** [INFERENCE] About 50 k `GlanceInstance`s for a year (~40 bytes each, plus shared `Category`/`LocalDate`/`Interval` objects) is a few MB. It is held only while the Glance tab is subscribed, plus the one memo entry.

---

## 5. Correctness

### 5.1 Invariants

For every `GlanceView v` built from days `D` with views `dv(d)`:

1. `v.wakingMs == Σ_c c.ms + v.unknown.ms`.
2. `c.ms == Σ_g g.ms` for every category; `g.ms == Σ_i i.ms` for every group; `v.unknown.ms == Σ_i i.ms` over unknown instances.
3. Per day, Glance matches the Timeline: for each `d`, the time per category of that day's instances equals `dv(d).wakingTotals`, and that day's unknown equals `dv(d).wakingUnknownMs`. Hence `v.wakingMs == Σ_d (Σ dv(d).wakingTotals + dv(d).wakingUnknownMs)`.
4. **No double counting.** All instances of `v` (known and unknown) are pairwise disjoint. Each lies inside `dv(i.date).waking` and inside `[observedFrom, observedUntil)`. None has category Sleep.
5. Every instance's `date` is in `period` and in `coverageStart..today`. `stats.daysObserved + stats.daysNotCollected == stats.daysInPeriod`, and `daysObserved ≤ daysElapsed ≤ daysInPeriod`.
6. **Instance identity.** No two touching instances in the same group on the same date have equal source and label. Within a group, instances are sorted by `(date, start)`.
7. For every group, `g.subcategory == null || g.subcategory.category == g.category`, and `g.key == GroupKey(g.category.id, g.subcategory?.id)`.
8. **Shares.** With `totalMs > 0`: `Σ percent == 100`, `Σ fraction == 1` (±1e-9), and every excluded key is absent from `slices`. With `totalMs == 0`: `slices` is empty and `empty != null`.
9. **Stable order.** `shares(v, e).slices.map { it.key }` is a subsequence of `v.categories.map { it.key } + UnknownKey`, whatever `e` is.
10. **Typical day.** With `n = stats.fullDays`: `n == 0` ⇔ every `perDay` and `wakingPerDay` is null. Otherwise, for every row `r`, `r.perDay.days == n`, `0 ≤ daysWith ≤ n`, `daysWith == 0` ⇒ `meanMs == 0 && medianMs == 0` (not the converse: a sliver on one day of a year rounds to a zero mean), `medianMs ≤ max(daily)`, and `|r.perDay.meanMs × n − Σ_{full d} r.ms(d)| ≤ n / 2 + 1` (rounding only). A category's mean differs from the sum of its groups' means by at most the number of groups (rounding only). `perDay` is identical for every `GlanceExclusions`.

### 5.2 Unit tests

These are in the style of `app/src/test/java/com/sbhatla/fourkw/domain/`: JUnit 4, backtick sentence names, `ZoneId.of("Asia/Kolkata")`, an `at(day, hour, minute)` helper, `Layers.derive(Catalog.DEFAULT, …)` for inferred days and `StoredTimeline` for stored ones, and `Cat`/`Sub` from `TestCatalog.kt`. (`Sub` gains `INSTAGRAM` if a test needs a second Screen time subcategory.)

**`GlancePeriodTest.kt`**

| Test | Asserts |
|---|---|
| `` `a week starts on the locale's first day and runs seven days` `` | `of(WEEK, Wed 23 Dec 2026, MONDAY)` is 21–27 Dec; with `SUNDAY` it is 20–26 Dec; `days == 7`. |
| `` `months and years are whole calendar months and years` `` | `of(MONTH, 29 Dec)` is 1–31 Dec; Feb 2028 has 29 days; `of(YEAR, …)` is 1 Jan–31 Dec. |
| `` `stepping keeps the shape, and a range moves by its own length` `` | MONTH from 31 Jan → February 1–28/29; WEEK −1 is 7 days earlier; a 10-day RANGE +1 starts the day after it ended and keeps 10 days. |
| `` `stepping stops before tracking began and after today` `` | Bounds 20 Dec..29 Dec: `canShift(week of 21 Dec, -1)` is true (14–20 Dec overlaps the 20th), and the week before that is false; `canShift(current week, +1)` is false. |
| `` `a picked range is put in order and kept within coverage and today` `` | `range(31 Dec, 15 Dec, bounds 20..29)` is 20–29 Dec. |

**`GlanceTest.kt`**

| Test | Asserts |
|---|---|
| `` `a day's glance is the timeline's waking shares` `` | For the `WakingDayTest` night, `build(DAY)` gives category ms equal to `DayView.wakingTotals` and unknown equal to `wakingUnknownMs` (invariant 3). |
| `` `categories, groups and instances add up to the waking time` `` | Over a 3-day inferred span with work, phone, YouTube and a gym visit: invariants 1, 2 and 4 hold. |
| `` `time without a subcategory is its own group beside the subcategories` `` | Phone use with a YouTube stretch inside gives Screen time groups `[YouTube, no subcategory]` with the right ms; a category with only plain time has `ungroupedOnly`. |
| `` `touching stretches of the same kind are one instance, another source or label starts a new one` `` | Stored entries Health/Gym 10–11 and 11–12 with the same source and no label give one instance of 2 h. A touching manual Gym entry with a note gives a second instance. PHONE → APP → PHONE gives three instances in two groups. |
| `` `instances end at the waking edges and never cross a reporting day` `` | A manual Social block 22:00 → 05:00 next day gives two instances on two dates, each inside its day's waking hours. A visit that started before waking counts from the wake time. |
| `` `sleep is left out, even when it falls inside the waking hours` `` | With a wake override earlier than a second morning sleep: no instance is Sleep; `wakingMs` excludes the in-waking sleep and still equals categories plus unknown. |
| `` `unknown stretches are the waking gaps; before tracking and the future are not collected` `` | For a WEEK where tracking began mid-week and today is mid-week: `daysObserved`, `daysNotCollected` and `daysElapsed` are right; no instance before coverage start or after now; unknown instances equal the waking gaps. |
| `` `today ends at now and its last stretch is ongoing` `` | Today's last instance ends at `now` with `ongoing == true`; no other instance is ongoing; yesterday's instances never are. |
| `` `the owner's wake-up time moves where the day's glance begins` `` | With a `wakeOverrides` entry, the first instance starts at the override, and unknown grows or shrinks as in `WakingDayTest`. |
| `` `time under a missing category reads as Other, under a missing subcategory as the category alone` `` | A `StoredTimeline` with blocks from a catalog missing a category or subcategory row lands in Other, or in the category-alone group; invariant 7 holds. |
| `` `vacation is one category whatever found it` `` | VACATION-source and FAR-slot time both sit in Vacation · no subcategory, as separate instances by source. |
| `` `a week's glance equals the sum of its calendar days` `` | `Calendar.build` over the same source and week: per-category sum of `DaySummary.wakingTotals` and of `wakingUnknownMs` equal Glance's. |
| `` `stored and inferred days give the same glance` `` | A day built from `Layers` and the same day built from `StoredTimeline` (its resolved blocks stored as entries) give equal trees. This guards the stored/live split. |
| `` `days can be folded in any order` `` | `assemble(days.shuffled(Random(1)))` equals `assemble(days)`, so the stored and live parts can be concatenated freely. |
| `` `a typical day counts days without the category as zero` `` | Four full days with Gym 60, 0, 0, 90 min: mean 37.5 → 38 min (half-up), median (0 + 60) / 2 = 30 min, `daysWith == 2`, `days == 4`. |
| `` `an odd number of days takes the middle day as the median` `` | Five full days of Work 300, 0, 320, 280, 0 min: median 280 min, mean 180 min. |
| `` `today and a partly tracked first day are left out of the typical day` `` | A week where tracking began at 14:00 on its Sunday and today is Wednesday: `fullDays == 2` (Mon, Tue), `partialFirstDay == Sunday`; Sunday's and today's time is in `ms` but not in any `perDay`. |
| `` `no full day means no typical day` `` | DAY on today, and the current week on its first day: every `perDay` and `wakingPerDay` is null; `GlanceUiState.perDayAvailable` is false and `shownMetric == TOTAL` even when `metric == PER_DAY`. |
| `` `a category's typical day is its groups' days summed` `` | Screen time with YouTube and no-subcategory time on different days: the category's daily series is the element-wise sum, so its `daysWith` counts days with either. |
| `` `unchecking rows never changes a typical day` `` | `perDay` of every row and `wakingPerDay` are equal before and after excluding the largest category and Unknown (invariant 10). |

**`GlanceSharesTest.kt`**

| Test | Asserts |
|---|---|
| `` `percentages always add up to 100` `` | Three equal rows give `[34, 33, 33]` with the extra point on the first in list order; uneven sets (e.g. 1/7 splits) always sum to 100. |
| `` `excluding a row recomputes the rest and moves nothing` `` | Excluding the largest category: the remaining percents sum to 100, slice order is the list order minus that key, and `of(excluded) == null`. |
| `` `excluding unknown leaves known time only` `` | With unknown excluded, `totalMs == Σ categories` and no slice is `UnknownKey`. |
| `` `a sliver under one percent keeps its time and is marked` `` | 30 s in a 16 h day gives `percent == 0`, `belowOnePercent`, `ms == 30_000`, and the sum is still 100. |
| `` `with only unknown left the pie is all unknown` `` | Every category excluded, unknown included: one slice at 100. |
| `` `excluding everything, observing nothing and collecting nothing are different empties` `` | `ALL_EXCLUDED`, `NOTHING_RECORDED` (today at 04:05) and `NOT_COLLECTED` (no coverage) each with empty `slices`. |
| `` `ties round the same way every time` `` | Equal remainders go to the larger ms, then to list order; repeated calls are identical. |

**`GlancePerDayTest.kt`** (pure `Glance.perDay`)

| Test | Asserts |
|---|---|
| `` `an empty series has no typical day` `` | `perDay(LongArray(0)) == null`. |
| `` `the median of an even count is the mean of the middle two, rounded half up` `` | `[0, 1, 2, 3]` min → median 1.5 min = 90 000 ms; `[1, 2]` ms → 2 ms. |
| `` `a series of zeros has a zero typical day and no days with time` `` | `[0, 0, 0]` → mean 0, median 0, `daysWith == 0`. |

Performance check (`GlancePerfTest.kt`, not part of the regular suite): build 365 synthetic stored days of 120 entries each through the chunked path and assert it finishes in well under a second on the JVM. This gives a scaled-down signal for the cost in 4.1.

---

## 6. Open questions for the owner

1. **Default scale.** Resolved in glance-ui.md: the first open in a session shows the current week.
2. **Tracking switched off.** After tracking first began, time with tracking switched off currently reads as *unknown*, in the Timeline and therefore in Glance, because "observed" starts at the first ever phone event (`data/AppDatabase.kt:28-30`). Should such stretches count as *not collected* instead? That would need tracking-off periods to be recorded. It is a product rule, not a Glance one; Glance follows whatever `DayView` says.
