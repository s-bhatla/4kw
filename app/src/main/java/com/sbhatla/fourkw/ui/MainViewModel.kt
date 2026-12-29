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
import com.sbhatla.fourkw.domain.Block
import com.sbhatla.fourkw.domain.CalendarView
import com.sbhatla.fourkw.domain.Catalog
import com.sbhatla.fourkw.domain.Category
import com.sbhatla.fourkw.domain.Config
import com.sbhatla.fourkw.domain.DayView
import com.sbhatla.fourkw.domain.GapInfo
import com.sbhatla.fourkw.domain.Interval
import com.sbhatla.fourkw.domain.KnownPlace
import com.sbhatla.fourkw.domain.PlaceKind
import com.sbhatla.fourkw.domain.Subcategory
import com.sbhatla.fourkw.domain.VacationStatus
import com.sbhatla.fourkw.tracking.LocationTracker
import com.sbhatla.fourkw.tracking.Notifications
import com.sbhatla.fourkw.tracking.Tracking
import com.sbhatla.fourkw.tracking.UsageSync
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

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

    private val permissionState = MutableStateFlow(PermissionState.read(context))
    val permissions: StateFlow<PermissionState> = permissionState.asStateFlow()

    fun onResume() {
        refreshPermissions()
        if (config.value.trackingEnabled) {
            Tracking.start(context)
            viewModelScope.launch { UsageSync.sync(context) }
        }
    }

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
