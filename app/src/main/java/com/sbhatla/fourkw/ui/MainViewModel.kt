package com.sbhatla.fourkw.ui

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sbhatla.fourkw.app
import com.sbhatla.fourkw.devices.DeviceSync
import com.sbhatla.fourkw.devices.Probe
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.CalendarView
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.Config
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.Device
import com.sbhatla.fourkw.domain.DeviceActivity
import com.sbhatla.fourkw.domain.DeviceIcon
import com.sbhatla.fourkw.domain.DeviceLane
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.Glance
import com.sbhatla.fourkw.domain.GlanceBounds
import com.sbhatla.fourkw.domain.GlanceExclusions
import com.sbhatla.fourkw.domain.GlanceInstance
import com.sbhatla.fourkw.domain.GlanceKey
import com.sbhatla.fourkw.domain.GlancePeriod
import com.sbhatla.fourkw.domain.GlanceScale
import com.sbhatla.fourkw.domain.GlanceShares
import com.sbhatla.fourkw.domain.GlanceView
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.KnownPlace
import com.sbhatla.fourkw.domain.PlaceKind
import com.sbhatla.fourkw.domain.Subcategory
import com.sbhatla.fourkw.domain.VacationStatus
import com.sbhatla.fourkw.tracking.AppLabels
import com.sbhatla.fourkw.tracking.LocationTracker
import com.sbhatla.fourkw.tracking.Notifications
import com.sbhatla.fourkw.tracking.Tracking
import com.sbhatla.fourkw.tracking.UsageSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.WeekFields
import java.util.Locale

data class PermissionState(
    val notifications: Boolean,
    val location: Boolean,
    val backgroundLocation: Boolean,
    val batteryUnrestricted: Boolean,
    val usageAccess: Boolean,
) {
    val complete: Boolean get() = notifications && location && backgroundLocation && batteryUnrestricted && usageAccess

    companion object {
        fun read(context: Context): PermissionState = PermissionState(
            notifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            location = LocationTracker.hasForegroundPermission(context),
            backgroundLocation = LocationTracker.hasBackgroundPermission(context),
            batteryUnrestricted = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
            usageAccess = UsageSync.hasAccess(context),
        )
    }
}

/** Puts back what an action just changed. */
typealias Undo = () -> Unit

enum class GlanceMetric { TOTAL, PER_DAY }

data class GlanceUiState(
    val period: GlancePeriod,
    /** The day the period was picked around; kept across scale changes (glance-data.md section 1.6). */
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

/** What the Glance tab is looking at; open rows and pages belong to the period and reset with it. */
private data class GlanceSelection(
    val period: GlancePeriod,
    val anchor: LocalDate,
    val expanded: Set<GlanceKey> = emptySet(),
    val pages: Map<GlanceKey.InstancesKey, Int> = emptyMap(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val context: Context get() = getApplication()
    private val repository = application.app.repository

    val config: StateFlow<Config> = repository.settings.config

    private val selectedDate = MutableStateFlow(repository.today())
    val date: StateFlow<LocalDate> = selectedDate.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val day: StateFlow<DayView?> = selectedDate
        .flatMapLatest { repository.observeDay(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val appLabels = AppLabels(application)

    /** Every lane beside the day, the phone's among the computers', in the owner's order. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val lanes: StateFlow<List<DeviceLane>> = combine(
        selectedDate.flatMapLatest { repository.observeDeviceLanes(it) },
        combine(day, selectedDate.flatMapLatest { repository.observeAppSessions(it) }) { day, apps ->
            day?.let { DeviceActivity.phoneLane(it.phoneSessions, apps, appLabels::of) }
        },
        config.map { it.phoneLaneIndex }.distinctUntilChanged(),
    ) { computers, phone, phoneIndex -> if (phone == null) computers else DeviceActivity.ordered(computers, phone, phoneIndex) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Moves [lane] [by] places along the lanes, left for negative. */
    fun moveLane(lane: DeviceLane, by: Int) {
        val order = lanes.value.toMutableList()
        val from = order.indexOfFirst { it.id == lane.id }
        val to = from + by
        if (from < 0 || to !in order.indices) return
        order.add(to, order.removeAt(from))
        viewModelScope.launch { repository.setLaneOrder(order.map { if (it.isThisPhone) null else it.id }) }
    }

    val devices: StateFlow<List<Device>> = repository.observeDevices()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Devices being read right now, for a progress mark on their lane icon. */
    private val syncingIds = MutableStateFlow<Set<Long>>(emptySet())
    val syncing: StateFlow<Set<Long>> = syncingIds.asStateFlow()

    val calendar: StateFlow<CalendarView?> = repository.observeCalendar()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val pendingGaps: StateFlow<List<GapInfo>> = repository.observePendingGaps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val places: StateFlow<List<KnownPlace>> = repository.observePlaces()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val catalog: StateFlow<Catalog> = repository.observeCatalog()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Catalog.DEFAULT)

    val vacation: StateFlow<VacationStatus?> = repository.observeVacation()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val focus = MutableStateFlow<Interval?>(null)

    /** A run the Timeline should select and scroll to once. */
    val timelineFocus: StateFlow<Interval?> = focus.asStateFlow()

    private val glanceSelection = MutableStateFlow(repository.today().let { GlanceSelection(GlancePeriod.of(GlanceScale.WEEK, it, firstDayOfWeek()), it) })
    private val glanceExclusions = MutableStateFlow(GlanceExclusions())
    private val glanceMetric = MutableStateFlow(GlanceMetric.TOTAL)

    private val glanceBounds: StateFlow<GlanceBounds> = repository.observeGlanceBounds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), repository.today().let { GlanceBounds(it, it) })

    @OptIn(ExperimentalCoroutinesApi::class)
    private val glanceView: StateFlow<GlanceView?> = glanceSelection
        .map { it.period }
        .distinctUntilChanged()
        .flatMapLatest { repository.observeGlance(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val glance: StateFlow<GlanceUiState> =
        combine(glanceSelection, glanceBounds, glanceView, glanceExclusions, glanceMetric) { selection, bounds, view, exclusions, metric ->
            glanceState(selection, bounds, view, exclusions, metric)
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            glanceState(glanceSelection.value, glanceBounds.value, null, glanceExclusions.value, glanceMetric.value),
        )

    private fun glanceState(selection: GlanceSelection, bounds: GlanceBounds, view: GlanceView?, exclusions: GlanceExclusions, metric: GlanceMetric) =
        view.takeIf { it?.period == selection.period }.let { shown ->
            GlanceUiState(
                period = selection.period,
                anchor = selection.anchor,
                bounds = bounds,
                view = shown,
                exclusions = exclusions,
                shares = shown?.let { Glance.shares(it, exclusions) },
                expanded = selection.expanded,
                pages = selection.pages,
                metric = metric,
            )
        }

    private val permissionState = MutableStateFlow(PermissionState.read(context))
    val permissions: StateFlow<PermissionState> = permissionState.asStateFlow()

    fun onResume() {
        refreshPermissions()
        if (config.value.trackingEnabled) {
            Tracking.start(context)
            viewModelScope.launch { UsageSync.sync(context) }
        }
        // Never Tailscale's activity here: it pauses 4kw, and resuming would start another sync.
        viewModelScope.launch { DeviceSync.syncAll(context) }
    }

    /** Reads [id] now; [onDone] gets why it failed, or null. */
    fun syncDevice(id: Long, onDone: (String?) -> Unit = {}) = viewModelScope.launch {
        syncingIds.update { it + id }
        val error = try {
            DeviceSync.sync(context, id, foreground = true)
        } finally {
            syncingIds.update { it - id }
        }
        onDone(error)
    }

    fun probeDevice(address: String, onResult: (Probe) -> Unit) = viewModelScope.launch { onResult(DeviceSync.probe(context, address)) }

    /** Saves the device found by a probe and reads it straight away; a computer already added moves to the new address with its lane. */
    fun addDevice(found: Probe.Found, name: String, icon: DeviceIcon) = viewModelScope.launch {
        val id = repository.addDevice(name, icon, found.baseUrl, found.info.deviceId, found.info.hostname, found.info.version)
        syncDevice(id)
    }

    fun deleteDevice(id: Long) = viewModelScope.launch { repository.deleteDevice(id) }

    fun refreshPermissions() {
        permissionState.value = PermissionState.read(context)
        // Location updates need background permission; re-request once it is granted.
        if (config.value.trackingEnabled) LocationTracker.start(context)
    }

    fun setTracking(enabled: Boolean) {
        repository.settings.update { it.copy(trackingEnabled = enabled) }
        if (enabled) Tracking.start(context) else Tracking.stop(context)
    }

    fun updateConfig(transform: (Config) -> Config) = repository.settings.update(transform)

    fun shiftDay(days: Long) {
        val next = selectedDate.value.plusDays(days)
        if (!next.isAfter(repository.today())) selectedDate.value = next
    }

    fun goToToday() {
        selectedDate.value = repository.today()
    }

    fun selectDate(date: LocalDate) {
        if (!date.isAfter(repository.today())) selectedDate.value = date
    }

    /** Shows [date] in the Timeline with [interval] selected and scrolled to. */
    fun openInTimeline(date: LocalDate, interval: Interval) {
        selectDate(date)
        focus.value = interval
    }

    /** The Timeline has handled [timelineFocus]. */
    fun consumeTimelineFocus() {
        focus.value = null
    }

    /** Kept when unavailable; the shown metric falls back to TOTAL. */
    fun setGlanceMetric(metric: GlanceMetric) {
        glanceMetric.value = metric
    }

    fun setGlanceScale(scale: GlanceScale) {
        val current = glanceSelection.value
        val from = current.period
        if (scale == from.scale) return
        val bounds = glanceBounds.value
        when {
            scale == GlanceScale.RANGE -> selectGlance(GlancePeriod.range(from.start, from.end, bounds), current.anchor)
            from.scale == GlanceScale.RANGE -> bounds.clamp(from.end).let { selectGlance(GlancePeriod.of(scale, it, firstDayOfWeek()), it) }
            else -> selectGlance(GlancePeriod.of(scale, current.anchor, firstDayOfWeek()), current.anchor)
        }
    }

    /** -1 the previous period, +1 the next; nothing when that period lies wholly before tracking began or after today. */
    fun shiftGlance(steps: Int) {
        val current = glanceSelection.value
        val bounds = glanceBounds.value
        if (!bounds.canShift(current.period, steps)) return
        val next = current.period.shift(steps)
        val n = steps.toLong()
        val anchor = when (next.scale) {
            GlanceScale.DAY -> current.anchor.plusDays(n)
            GlanceScale.WEEK -> current.anchor.plusWeeks(n)
            GlanceScale.MONTH -> current.anchor.plusMonths(n)
            GlanceScale.YEAR -> current.anchor.plusYears(n)
            GlanceScale.RANGE -> next.end
        }
        selectGlance(next, bounds.clamp(anchor))
    }

    /** The DAY / WEEK / MONTH / YEAR period around [date]; a range is picked with [selectGlanceRange]. */
    fun selectGlanceDate(date: LocalDate) {
        val scale = glanceSelection.value.period.scale
        if (scale == GlanceScale.RANGE) return
        val anchor = glanceBounds.value.clamp(date)
        selectGlance(GlancePeriod.of(scale, anchor, firstDayOfWeek()), anchor)
    }

    fun selectGlanceRange(a: LocalDate, b: LocalDate) {
        val period = GlancePeriod.range(a, b, glanceBounds.value)
        selectGlance(period, period.end)
    }

    fun glanceToToday() {
        val bounds = glanceBounds.value
        val period = glanceSelection.value.period
        val next = if (period.scale == GlanceScale.RANGE) {
            GlancePeriod.range(bounds.today.minusDays(period.days - 1L), bounds.today, bounds)
        } else {
            GlancePeriod.of(period.scale, bounds.today, firstDayOfWeek())
        }
        selectGlance(next, bounds.today)
    }

    /** CategoryKey or UnknownKey: leaves the row out of the pie, or puts it back. */
    fun toggleGlanceExcluded(key: GlanceKey) = glanceExclusions.update { it.toggle(key) }

    fun includeAllInGlance() {
        glanceExclusions.value = GlanceExclusions()
    }

    /** Expands or collapses a row; collapsing forgets how many of its instances were shown. */
    fun toggleGlanceRow(key: GlanceKey) = glanceSelection.update { s ->
        if (key in s.expanded) s.copy(expanded = s.expanded - key, pages = if (key is GlanceKey.InstancesKey) s.pages - key else s.pages)
        else s.copy(expanded = s.expanded + key)
    }

    fun showMoreGlanceInstances(key: GlanceKey.InstancesKey) = glanceSelection.update { s ->
        s.copy(pages = s.pages + (key to (s.pages[key] ?: 1) + 1))
    }

    /** A new period starts with every row closed; the same period keeps its open rows. */
    private fun selectGlance(period: GlancePeriod, anchor: LocalDate) = glanceSelection.update { s ->
        if (s.period == period) s.copy(anchor = anchor) else GlanceSelection(period, anchor)
    }

    /** The locale's first day of the week, as the Timeline's grid uses it. */
    private fun firstDayOfWeek() = WeekFields.of(Locale.getDefault()).firstDayOfWeek

    fun fillGap(gapId: Long, category: Category, subcategory: Subcategory?, note: String?) = launchThenSyncNotification {
        repository.fillGap(gapId, category, subcategory, note)
    }

    fun dismissGap(gapId: Long) = launchThenSyncNotification { repository.dismissGap(gapId) }

    fun relabel(interval: Interval, category: Category, subcategory: Subcategory?, note: String?) = viewModelScope.launch {
        repository.paint(interval, category, subcategory, note)
    }

    /** Moves a stretch of the day to new times, keeping what it is. */
    fun adjust(from: Interval, to: Interval, block: Block) = viewModelScope.launch { repository.adjust(from, to, block) }

    /** Nothing is known about [interval]: whatever was there, entered or inferred, gives way to unknown. */
    fun clear(interval: Interval, offerUndo: (Undo) -> Unit) = viewModelScope.launch {
        offerUndo(undoWith(repository.clear(interval)))
    }

    fun deleteActivity(id: Long, offerUndo: (Undo) -> Unit) = viewModelScope.launch {
        repository.deleteActivity(id)?.let { offerUndo(undoWith(it)) }
    }

    suspend fun newestPendingGap(): GapInfo? = repository.newestPendingGap()

    fun addPlaceHere(name: String, kind: PlaceKind, category: Category, subcategory: Subcategory?, radiusM: Int, onDone: (String?) -> Unit) =
        viewModelScope.launch {
            val fix = LocationTracker.current(context)
            if (fix == null) {
                onDone("Couldn't get your current location. Is location on and permitted?")
                return@launch
            }
            repository.addPlace(KnownPlace(0, name, fix.lat, fix.lon, radiusM, kind, category, subcategory))
            onDone(null)
        }

    fun deletePlace(place: KnownPlace, offerUndo: (Undo) -> Unit) = viewModelScope.launch {
        offerUndo(undoWith(repository.deletePlace(place)))
    }

    private fun undoWith(action: suspend () -> Unit): Undo = { viewModelScope.launch { action() } }

    fun setVacation(on: Boolean) = viewModelScope.launch {
        if (on) {
            repository.startVacation()
        } else {
            repository.endVacation()
            Notifications.cancelBackHome(context)
        }
    }

    fun addCategory(label: String, argb: Long) = viewModelScope.launch { repository.addCategory(label, argb) }

    fun addSubcategory(category: Category, label: String, argb: Long?) = viewModelScope.launch {
        repository.addSubcategory(category, label, argb)
    }

    fun updateCategory(category: Category, label: String, argb: Long) = viewModelScope.launch {
        repository.updateCategory(category, label, argb)
    }

    fun updateSubcategory(subcategory: Subcategory, label: String, argb: Long?) = viewModelScope.launch {
        repository.updateSubcategory(subcategory, label, argb)
    }

    /** Null goes back to the first unlock. */
    fun setWake(date: LocalDate, at: Long?) = viewModelScope.launch { repository.setWake(date, at) }

    private fun launchThenSyncNotification(block: suspend () -> Unit) = viewModelScope.launch {
        block()
        if (repository.pendingGapCount() == 0) Notifications.cancelGaps(context)
    }
}
