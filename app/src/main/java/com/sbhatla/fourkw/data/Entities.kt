package com.sbhatla.fourkw.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.sbhatla.fourkw.domain.BlockSource
import com.sbhatla.fourkw.domain.DeviceIcon
import com.sbhatla.fourkw.domain.PhoneEventType
import com.sbhatla.fourkw.domain.PlaceKind
import com.sbhatla.fourkw.domain.SyncProblem

/** Raw, append-only observation of a screen/lock transition. */
@Entity(tableName = "phone_events", indices = [Index("at")])
data class PhoneEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val type: PhoneEventType,
    val at: Long,
)

/** Raw, append-only location fix. */
@Entity(tableName = "location_samples", indices = [Index("at")])
data class LocationSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
)

/** One app continuously in front, from Android's usage record. Only sessions that have ended are stored. */
@Entity(
    tableName = "app_sessions",
    indices = [Index(value = ["packageName", "startAt"], unique = true), Index("startAt")],
)
data class AppSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val startAt: Long,
    val endAt: Long,
)

/** A category; built-ins are inserted on every database open if missing, so they can be recoloured but never lost. */
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val label: String,
    val argb: Long,
    val position: Int,
)

/** A subcategory; a null [argb] means "a shade of the category colour". */
@Entity(tableName = "subcategories", indices = [Index("categoryId")])
data class SubcategoryEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val label: String,
    val argb: Long?,
    val position: Int,
)

/** The owner's correction of when a day began; [date] is the reporting day, ISO yyyy-MM-dd. */
@Entity(tableName = "wake_times")
data class WakeTimeEntity(
    @PrimaryKey val date: String,
    val at: Long,
)

@Entity(tableName = "places")
data class PlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val lat: Double,
    val lon: Double,
    val radiusM: Int,
    val kind: PlaceKind,
    val categoryId: String,
    val subcategoryId: String? = null,
)

/**
 * One stretch of the stored timeline; entries never overlap.
 * - In days still being observed (today and yesterday), entries are the owner's corrections and override
 *   everything inferred; a null [categoryId] says "nothing known here" and suppresses inference.
 * - Once a day is stored (see [StoredDayEntity]), its entries are the whole day: inferred stretches are
 *   written here with their [source], and time without an entry is unknown.
 */
@Entity(tableName = "activities", indices = [Index("startAt"), Index("endAt"), Index("gapId")])
data class ActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryId: String?,
    val subcategoryId: String? = null,
    val startAt: Long,
    val endAt: Long,
    val note: String?,
    /** The gap this entry answered, if any; deleting the entry reopens the gap. */
    val gapId: Long?,
    val createdAt: Long,
    @ColumnInfo(defaultValue = "MANUAL") val source: BlockSource = BlockSource.MANUAL,
    /** The inferred name (a place, an app) when it differs from the category or subcategory name. */
    val label: String? = null,
)

/** A reporting day ([date], ISO yyyy-MM-dd) whose timeline has been written to the activities table for good. */
@Entity(tableName = "stored_days")
data class StoredDayEntity(
    @PrimaryKey val date: String,
    /** The first unlock of the day, for finding when it began without the raw phone events. */
    val firstUnlockAt: Long?,
    val storedAt: Long,
)

/** A stretch of time with vacation mode on; [endAt] is null while it still is. */
@Entity(tableName = "vacations")
data class VacationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startAt: Long,
    val endAt: Long?,
    /** The arrival home the owner was last asked about, so each return is asked about once. */
    val askedHomeAt: Long? = null,
)

/** A computer running ActivityWatch, read over the local network; [position] orders its lane. */
@Entity(tableName = "devices", indices = [Index(value = ["awDeviceId"], unique = true)])
data class DeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val icon: DeviceIcon,
    /** e.g. http://100.101.102.103:5601, the computer's tailnet address (older devices: a Wi-Fi address) */
    val baseUrl: String,
    /** ActivityWatch's own id for its installation: the same computer at a new address is the same device. */
    val awDeviceId: String,
    val hostname: String,
    val awVersion: String,
    val position: Int,
    val addedAt: Long,
    /** The last read that finished: everything up to it has been read. */
    val lastSyncAt: Long? = null,
    /** Why the last attempt failed; null once one succeeds. */
    val lastError: String? = null,
    /** The kind of failure [lastError] is; null once one succeeds, or when the kind isn't known. */
    val problem: SyncProblem? = null,
)

enum class DeviceBucketKind { WINDOW, AFK }

/** One ActivityWatch bucket read from a device; the next read starts at [cursor]. */
@Entity(tableName = "device_buckets", primaryKeys = ["deviceId", "bucketId"])
data class DeviceBucketEntity(
    val deviceId: Long,
    val bucketId: String,
    val kind: DeviceBucketKind,
    val cursor: Long?,
)

/**
 * One ActivityWatch event as last read. ActivityWatch keeps extending its newest event under the same id,
 * so a re-read replaces the row with the union of both copies. Only browser tab titles are stored.
 */
@Entity(
    tableName = "device_events",
    indices = [
        Index(value = ["deviceId", "bucketId", "eventId"], unique = true),
        Index("startAt"),
        Index("endAt"),
    ],
)
data class DeviceEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: Long,
    val bucketId: String,
    val eventId: Long,
    val kind: DeviceBucketKind,
    val startAt: Long,
    val endAt: Long,
    /** The window's app, for WINDOW events. */
    val app: String? = null,
    /** The tab's title when the app is a browser; other windows' titles are never stored. */
    val title: String? = null,
    /** Away from the keyboard, for AFK events. */
    val away: Boolean? = null,
)

enum class GapStatus { PENDING, FILLED, DISMISSED }

/** An unaccounted period the app asked about. Asked once; never re-notified. */
@Entity(tableName = "gaps", indices = [Index(value = ["startAt", "endAt"], unique = true)])
data class GapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startAt: Long,
    val endAt: Long,
    val status: GapStatus,
    val detectedAt: Long,
)
