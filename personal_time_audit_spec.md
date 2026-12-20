# Personal Time Audit --- Product & Technical Specification

**Status:** Phone-centric local-first architecture agreed; implementation not started\
**Last researched:** 19 December 2026\
**Primary goal:** Build a privacy-first personal time-auditing app that
passively reconstructs how the user spends the day across computers,
phone, and offline life, with minimal interruption.

------------------------------------------------------------------------

## 1. Product vision

The app is a personal time-use dashboard, not a conventional screen-time
app and not an AI chatbot.

It should answer:

-   How did I spend today?
-   How much time went into work, leisure, exercise, socializing,
    hobbies, commuting, and other activities?
-   What was happening on each device at a given time?
-   How much of my day is accounted for, and how much remains unknown?
-   How have my days and weeks changed over time?

The system should collect observations passively, classify known
patterns using deterministic code, and ask the user to reconcile only
meaningful unaccounted periods.

### Product principles

1.  **Observe first, classify later, ask only when necessary.**
2.  **Do not be jumpy.** No prompt immediately after leaving home or
    detecting movement.
3.  **No LLM in the initial implementation.** Classification,
    aggregation, and reports are deterministic code.
4.  **Local-first and privacy-first.** Raw device activity and location
    history should remain under the user's control.
5.  **Preserve evidence.** Raw observations must not be overwritten by
    inferred or manually corrected activities.
6.  **Distinguish device usage from real-world activity.** Parallel
    device activity must not inflate the primary daily time budget.
7.  **Unknown is a valid result.** Never invent an activity to fill a
    gap.
8.  **The timeline is the central interface.** Calendar overview and
    synchronized device lanes are the defining UI.

------------------------------------------------------------------------

## 2. Scope and platforms

### Initial device set

- Android phone: **primary device**, unified timeline, canonical local database, location/motion collector, manual edits and reconciliation UI.
- Windows PC: ActivityWatch desktop collector.
- macOS computer: ActivityWatch desktop collector.
- Additional devices may be added later.

There is **no required home-server backend**. The phone must be able to build and display the unified history from data currently available to it. Desktop data may arrive late; missing desktop observations leave that device lane blank until synchronization completes.

### Initial technology direction

| Area | Proposed technology |
|---|---|
| Android app | Kotlin |
| Phone-local canonical database | SQLite (Room recommended) |
| Desktop activity collection | ActivityWatch |
| Android device activity collection | ActivityWatch for Android, subject to compatibility testing |
| Browser activity | ActivityWatch browser extensions |
| Android location | Fused Location Provider |
| Movement transitions | Android Activity Recognition Transition API |
| Known places | Android Geofencing API |
| Desktop-to-phone transfer | Syncthing or another private file-transfer mechanism; validate Android support and UX |
| Interchange format | Per-device append-only JSONL or immutable event batches |
| Import and normalisation | Kotlin importer on Android |
| Classification | Deterministic Kotlin rules initially |
| UI | Native Android UI; desktop companion UI is not required initially |

No LLM, FastAPI service, PostgreSQL instance, or always-on server is required for the initial implementation. An optional relay or backup host may be added later, but it must not be a dependency for normal operation.

------------------------------------------------------------------------

## 3. ActivityWatch research and integration decision

### 3.1 Compatibility

As researched on 19 December 2026, the official ActivityWatch downloads
page lists **v0.14.4** and provides:

-   Windows installer
-   macOS installers for Apple Silicon and Intel
-   Linux packages
-   Android app through Google Play and F-Droid

ActivityWatch's built-in window watcher records the active
application/window. Its AFK watcher uses keyboard and mouse activity to
infer idle time. Browser extensions can add website-level detail,
including URLs and whether a tab is playing audio.

Official sources: - Downloads and supported platforms:
https://activitywatch.net/downloads/ - Android app:
https://play.google.com/store/apps/details?id=net.activitywatch.android -
Documentation: https://docs.activitywatch.net/

**Important:** ActivityWatch tracks device usage. It does not determine
the user's complete offline activity. The app's own Android location and
manual-reconciliation features will cover that separate domain.

### 3.2 ActivityWatch data model and REST API

ActivityWatch stores events in **buckets**. A bucket groups related
events and metadata, commonly by watcher, device, or event type.

A typical event contains:

``` json
{
  "id": 123,
  "timestamp": "2026-12-19T10:00:00Z",
  "duration": 300.0,
  "data": {
    "app": "Code",
    "title": "project - Visual Studio Code"
  }
}
```

The timestamp is the event start and duration is in seconds. Event data
is watcher-specific.

Useful REST API endpoints, all under `/api/0/`:

  -----------------------------------------------------------------------------------------
  Endpoint                                              Purpose
  ----------------------------------------------------- -----------------------------------
  `GET /info`                                           ActivityWatch server/device
                                                        metadata

  `GET /buckets/`                                       List buckets

  `GET /buckets/{bucket_id}`                            Bucket metadata

  `GET /buckets/{bucket_id}/events?start=...&end=...`   Read events for a time range

  `POST /query/`                                        Run ActivityWatch queries

  `GET /export`                                         Export all buckets as JSON

  `GET /buckets/{bucket_id}/export`                     Export one bucket

  `POST /import`                                        Import exported bucket data
  -----------------------------------------------------------------------------------------

The API uses RFC 3339 timestamps with timezone offsets and JSON
request/response bodies. The API is documented as still under
development and may change; build a small adapter layer rather than
spreading ActivityWatch endpoint assumptions throughout the app.

Official API documentation:
https://docs.activitywatch.net/en/latest/api/rest.html

Export documentation:
https://docs.activitywatch.net/en/latest/features/exporting-data.html

### 3.3 ActivityWatch integration boundary

ActivityWatch remains a **collector**, not the canonical database for this app. Its REST API and export formats are useful for extracting events from desktop installations, but the Android app should not depend on a permanently running ActivityWatch server elsewhere.

Use a small, replaceable import adapter to read exported/synchronized ActivityWatch data and convert it into the app's own observation format. Pin and test the ActivityWatch version. Do not expose ActivityWatch's normally unauthenticated local API to the public internet.

### 3.4 `aw-sync`: useful, but not sufficient for the phone-centric design

ActivityWatch's `aw-sync` is local-first and uses a shared directory transported by a separate tool such as Syncthing. Desktop devices can push and pull synchronized ActivityWatch data. However, the researched Android implementation currently pushes its own data and does not pull desktop data back onto Android.

Therefore, **do not assume that enabling `aw-sync` alone will populate the phone with desktop events**. The phone-centric architecture needs a verified inbound path for desktop data. Options to test in Phase 0:

1. Desktop ActivityWatch exports or `aw-sync` output are placed in a dedicated folder that Syncthing can deliver to Android.
2. An Android-side importer reads those files using Android's Storage Access Framework or a Syncthing-compatible folder integration.
3. If Android folder access or Syncthing integration proves unreliable, use a small desktop export job that emits immutable JSONL/JSON batches into a phone-accessible synced folder.

Do not sync ActivityWatch's live database files while they are being written. Prefer supported exports, `aw-sync` files, or an explicit export job.

### 3.5 Event-file contract

The shared transfer format belongs to this app, not ActivityWatch. Each source device writes only to its own namespace. Files should be immutable once published, or use a temporary-file-then-rename publishing pattern so Android never imports a partially written file.

Suggested layout:

```text
time-audit-sync/
├── devices/
│   ├── windows-<device-id>/
│   │   └── 2026-12-19-<batch-id>.jsonl
│   └── mac-<device-id>/
│       └── 2026-12-19-<batch-id>.jsonl
└── manifests/
    ├── windows-<device-id>.json
    └── mac-<device-id>.json
```

Each event must include a globally stable event ID, source device ID, source name/version, event type, start timestamp, optional end/duration, source event/bucket identifiers where available, and the original source payload. Each batch manifest should include device ID, batch ID, creation time, schema version, event count, and optional checksum.

Use append-only batches rather than multiple devices editing the same file. The importer records processed batch IDs and event IDs, making repeated delivery safe. A file arriving twice must not create duplicate observations.

### 3.6 Android import and delayed-data behaviour

The Android app imports available files opportunistically (on sync-folder change, app foreground, and scheduled/background opportunities permitted by Android). It must tolerate delayed, duplicated, out-of-order, and partially unavailable transfers.

- The phone's own observations are available locally without waiting for sync.
- Desktop lanes show only intervals supported by events already imported.
- A period with no desktop events because its batch has not arrived remains **unavailable/blank**, not idle and not unknown real-world activity.
- When a batch arrives, import it idempotently, update the affected device lane, and recompute only affected derived intervals and summaries.
- Show last successful sync/import time and per-device freshness so the user can distinguish an empty lane from a stale source.
- Never delay the entire timeline waiting for every machine.

The desired user experience is intentionally eventual-consistent: the timeline is immediately useful from phone data, then becomes more complete as desktop data arrives.

### 3.7 Phase 0 compatibility test

Test Android, Windows, and macOS with the exact ActivityWatch release selected. Verify watcher output, browser events, export format, event identity, timestamps/time zones, batch publishing, Syncthing delivery to Android, Android file access, duplicate imports, and behaviour after a device has been offline for several days.

The critical exit criterion is not that an optional relay or backup host can aggregate every device. It is that **Android can receive, import, and display desktop event batches without a server, without duplicates, and without corrupting its local database**.

------------------------------------------------------------------------

## 4. System architecture

```text
 Windows PC                         macOS computer
 ActivityWatch                      ActivityWatch
 Window / AFK / browser              Window / AFK / browser
       |                                  |
       +------ export immutable batches -+
                         |
                  Syncthing / private
                   file synchronisation
                         |
                         v
+--------------------------------------------------+
|                 Android phone                    |
|                                                  |
| ActivityWatch Android   GPS / motion / geofences |
|          |                       |               |
|          +-----------+-----------+               |
|                      v                           |
|             Local observation importer           |
|                      |                           |
|                      v                           |
|             SQLite (canonical store)             |
|                      |                           |
|          Deterministic rules + reconciliation    |
|                      |                           |
|                      v                           |
|       Calendar / unified multi-lane timeline      |
+--------------------------------------------------+
```

### Component responsibilities

**Android application**
- Owns the canonical local database and unified timeline.
- Collects phone app/device observations where supported.
- Collects location, movement transitions, and geofence events.
- Imports desktop event batches from the synchronized folder.
- Normalizes and deduplicates all observations.
- Owns places, routines, categories, primary activities, corrections, and reconciliation state.
- Displays device freshness and import status.

**Desktop ActivityWatch**
- Collects active application/window events and AFK/idle intervals.
- Browser extensions add website-level events where enabled.
- A small export/publishing task produces app-owned immutable batches for transfer to Android.

**Syncthing or equivalent transport**
- Transfers files between explicitly authorized devices.
- Is transport only; it is not the database or source of truth.
- No public endpoint or optional relay/backup host is required. A device may need to be online simultaneously with another device, or use an optional relay/always-on node if the chosen transport requires it.

**SQLite on Android**
- Canonical local store for imported observations, inferred activities, user edits, device metadata, places, routines, and summaries.
- Use transactions for imports and schema migrations.
- Keep raw observations immutable; store derived classifications and corrections separately.

**Optional future relay/backup host**
- May provide backup, relay, or archival storage.
- Must remain optional and must not be required to view, edit, or reconstruct the timeline on Android.

------------------------------------------------------------------------

## 5. Offline activity and location tracking

### 5.1 Principle: no continuous high-accuracy GPS

The app should not poll high-accuracy GPS continuously throughout the
day.

Use low-power Android signals to decide when detailed location is
justified: - Activity Recognition transitions - Geofences for known
locations - Fused Location Provider with balanced-power priority -
Short, temporary high-accuracy sessions only when needed

Exact battery impact depends on device, radio conditions, sampling
interval, and OS behaviour. Measure on the target phone rather than
assuming a fixed percentage.

### 5.2 Movement and journey lifecycle

The app should not prompt immediately when the user leaves home.

Proposed flow:

1.  **Idle/observe:** No active high-accuracy GPS polling. Listen for
    activity transitions and geofence events.
2.  **Movement candidate:** Activity Recognition reports a transition
    such as walking, cycling, or in-vehicle.
3.  **Sustain check:** Require sustained movement or corroborating
    location change; ignore brief movement around the home.
4.  **Journey observation:** Record low-power/balanced location samples
    as needed.
5.  **Delayed classification:** Wait for sufficient evidence. The system
    should generally observe an ambiguous period for at least 30 minutes
    before asking the user.
6.  **Known-place rule:** If a known place is entered and dwell time is
    met, automatically classify when confidence is high.
7.  **Reconciliation:** If still unknown, include the period in a later
    batched review.
8.  **Arrival/stop:** Use geofence exit/entry, movement transition,
    and/or sustained stationary evidence to close the journey or place
    session.

The 30-minute period is a minimum patience rule before asking about an
unknown period, not a requirement to delay every internal
classification. Strong known-place evidence can be classified
automatically earlier, subject to the routine's dwell threshold.

### 5.3 Known places and routines

Users can register recurring places such as: - Home - Office - Gym -
College - Regular café or other frequently visited place

A routine associates a place with an activity and recognition policy.

Example:

``` json
{
  "name": "Gym",
  "category_id": "exercise",
  "place_id": "place_gym",
  "minimum_dwell_minutes": 12,
  "confidence_threshold": 0.85,
  "auto_classify": true
}
```

The coordinates and radius belong in the `places` table, not hard-coded
into the routine object.

**Gym example:** 1. Phone enters gym geofence. 2. Start a provisional
place-presence interval. 3. Wait around 10--15 minutes to avoid
classifying a brief pass-by. 4. If still present and evidence meets the
routine threshold, classify the interval as a gym visit/workout. 5.
Continue until a reliable departure is detected. 6. Close the activity,
allowing a configurable departure grace period.

Being at the gym is evidence of a gym visit, not proof of exercise. The
UI should label the result as automatically inferred and allow
correction.

### 5.4 Location privacy and retention

-   Store only the precision needed for the product.
-   Prefer derived place visits and journey summaries over indefinite
    high-frequency coordinate histories.
-   Make raw location retention configurable.
-   Provide pause tracking and per-place/per-app exclusions.
-   Keep precise location data local and do not send it to external
    services.
-   Do not expose raw coordinates in normal timeline APIs unless needed.
-   Support deletion of a place and its associated raw location history.

------------------------------------------------------------------------

## 6. Activity classification and reconciliation

No LLM is part of the initial design. Use deterministic rules.

### 6.1 Four-stage lifecycle

1.  **Observe:** Collect device events, location transitions, geofence
    events, and manual entries.
2.  **Investigate:** Detect a candidate activity or unaccounted
    interval. Keep it provisional while more evidence arrives.
3.  **Classify:** Apply known app rules, known-place routines, time/day
    rules, and deterministic thresholds.
4.  **Reconcile:** Ask the user about meaningful unresolved gaps in a
    batched notification/review.

### 6.2 Classification confidence

Use explicit classification provenance:

-   `automatic`: matched a known deterministic rule.
-   `suggested`: likely category but needs user confirmation.
-   `manual`: user entered it.
-   `unknown`: insufficient evidence.

Confidence can be a numeric score, but it must be derived from
documented rule evidence rather than an LLM.

Example activity:

``` json
{
  "category": "exercise",
  "description": "Gym",
  "started_at": "2026-12-19T18:00:00+05:30",
  "ended_at": "2026-12-19T19:15:00+05:30",
  "classification": "automatic",
  "confidence": 0.91,
  "user_verified": false,
  "evidence": [
    "entered_known_gym_geofence",
    "dwell_threshold_met",
    "departure_detected"
  ]
}
```

### 6.3 Reconciliation behaviour

The app should detect unaccounted time using the union of available
observations and primary activities.

Proposed initial rules: - Do not ask immediately after a movement
event. - Wait at least 30 minutes before considering an unknown interval
for a prompt. - Ignore gaps shorter than a configurable threshold
(initial proposal: 15 minutes). - Combine multiple gaps into one
review. - Default to at most one reconciliation notification per day. -
If ignored, leave the period unknown; do not repeatedly nag. - Allow
defer, dismiss, and manual correction. - Do not ask about known sleep
periods or already-accounted activities. - Ask about the actual time
range, not a vague general question.

Example notification: \> We couldn't identify your activity between 4:30
PM and 6:15 PM. What were you doing?

Suggested category options: - Going out with friends - Gym / Exercise -
Meeting someone - Household chores / Errands - Relaxing / Personal
time - Work / Study - Commute - Hobby - Other

The category list must be editable in settings. Allow an optional
description and optionally a place/person/project association.

### 6.4 Avoiding double counting

The system has multiple observation lanes, but the primary time budget
must be mutually exclusive.

Example: - Phone: Spotify - Windows: coding - Real life: at home

The user is primarily coding while listening to music. The system can
show Spotify as a secondary device activity but should not count both
coding and Spotify as separate primary hours.

Maintain: - **Observation lanes:** parallel facts about what each device
or sensor saw. - **Primary activities:** one mutually exclusive activity
classification per moment for daily time accounting.

When primary activity cannot be determined, use `unknown` rather than
forcing a category.

------------------------------------------------------------------------

## 7. Data model

The following is a conceptual SQLite schema for the Android-owned database. Use Room entities/DAOs and versioned migrations in the actual Kotlin application. Store timestamps as ISO-8601 UTC instants; retain the reporting timezone separately. JSON payload columns are TEXT containing serialized JSON. Enable foreign keys and use transactions for batch imports.

### 7.1 Devices

``` sql
CREATE TABLE devices (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    platform TEXT NOT NULL,
    source_type TEXT NOT NULL,
    external_device_id TEXT,
    is_active INTEGER NOT NULL DEFAULT 1,
    last_batch_received_at TEXT,
    created_at TEXT NOT NULL
);
```

Examples: Android phone, Windows PC, Mac.

### 7.2 Observations

Raw, immutable source evidence. Store source identifiers for idempotent
imports.

``` sql
CREATE TABLE observations (
    id TEXT PRIMARY KEY,
    device_id TEXT REFERENCES devices(id),
    source TEXT NOT NULL,
    source_bucket_id TEXT,
    source_event_id TEXT,
    event_type TEXT NOT NULL,
    started_at TEXT NOT NULL,
    ended_at TEXT,
    payload_json TEXT NOT NULL DEFAULT '{}',
    received_at TEXT NOT NULL,
    UNIQUE (source, source_bucket_id, source_event_id)
);
```

For sources without a stable event ID, generate a deterministic
fingerprint from device, source, event type, timestamps, and normalized
payload.

### 7.3 Imported batches and sync state

Track file-level import state so delayed or repeated transfers are safe:

```sql
CREATE TABLE imported_batches (
    batch_id TEXT PRIMARY KEY,
    device_id TEXT NOT NULL REFERENCES devices(id),
    schema_version INTEGER NOT NULL,
    checksum TEXT,
    event_count INTEGER NOT NULL,
    imported_at TEXT NOT NULL,
    source_file_name TEXT NOT NULL
);
```

A batch is marked imported in the same transaction that inserts its observations. If validation fails, roll back the transaction and leave the batch eligible for retry. Keep a per-device `last_batch_received_at`/`last_event_at` so the UI can show freshness. Do not infer that an empty or stale lane means the device was idle.

### 7.4 Places

``` sql
CREATE TABLE places (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    latitude REAL NOT NULL,
    longitude REAL NOT NULL,
    radius_meters INTEGER NOT NULL,
    place_type TEXT,
    is_active INTEGER NOT NULL DEFAULT 1
);
```

Do not add PostGIS initially. Android geofencing APIs handle the device-side geofence registration; SQLite stores the place metadata and coordinates.

### 7.5 Routines

``` sql
CREATE TABLE routines (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    category_id TEXT,
    place_id TEXT REFERENCES places(id),
    minimum_dwell_minutes INTEGER NOT NULL DEFAULT 12,
    confidence_threshold REAL NOT NULL DEFAULT 0.85,
    auto_classify INTEGER NOT NULL DEFAULT 1,
    rules_json TEXT NOT NULL DEFAULT '{}',
    is_active INTEGER NOT NULL DEFAULT 1
);
```

### 7.6 Activities

``` sql
CREATE TABLE activities (
    id TEXT PRIMARY KEY,
    category_id TEXT,
    description TEXT,
    started_at TEXT NOT NULL,
    ended_at TEXT,
    classification TEXT NOT NULL,
    confidence REAL,
    user_verified INTEGER NOT NULL DEFAULT 0,
    place_id TEXT REFERENCES places(id),
    routine_id TEXT REFERENCES routines(id),
    metadata_json TEXT NOT NULL DEFAULT '{}',
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
);
```

### 7.7 Activity evidence

Prefer a join table to preserve many-to-many evidence relationships.

``` sql
CREATE TABLE activity_evidence (
    activity_id TEXT REFERENCES activities(id) ON DELETE CASCADE,
    observation_id TEXT REFERENCES observations(id) ON DELETE CASCADE,
    evidence_role TEXT,
    PRIMARY KEY (activity_id, observation_id)
);
```

### 7.8 Categories

Categories should be user-configurable and have stable colors.

Examples: - Work / Study - Software development - Meetings - Media /
Entertainment - Social - Exercise - Commute - Chores / Errands -
Reading - Music / Creative hobbies - Food / Meals - Sleep - Personal
care - Unknown / Unaccounted

The exact hierarchy and default palette remain to be finalized.

### 7.9 Corrections

Keep user corrections as auditable changes rather than silently
replacing raw observations.

``` sql
CREATE TABLE activity_corrections (
    id TEXT PRIMARY KEY,
    activity_id TEXT REFERENCES activities(id),
    previous_values_json TEXT NOT NULL,
    corrected_values_json TEXT NOT NULL,
    created_at TEXT NOT NULL
);
```

### 7.10 Settings

Store: - Day boundary (default 04:00 local time) - Time zone - Minimum
gap duration (initial proposal: 15 minutes) - Unknown-gap observation
delay (initial proposal: 30 minutes) - Reconciliation frequency (initial
proposal: once daily) - Notification quiet hours - Tracking exclusions -
Location retention policy - Per-device enabled state

------------------------------------------------------------------------

## 8. Time accounting and day boundaries

### 8.1 Configurable day boundary

The product day runs from a configurable boundary to the same boundary
on the next calendar day.

Initial default: **04:00 local time to 04:00 local time**.

For example, the day labelled 19 December includes: - 19 December 04:00
through 20 December 03:59:59.

This is a logical reporting day, not a change to stored timestamps.
Store timestamps as timezone-aware instants (preferably UTC) and
calculate reporting boundaries using the user's configured IANA time
zone.

Handle daylight-saving transitions correctly even if the initial user is
in a timezone without DST.

### 8.2 Daily accounting

For each reporting day: - Calculate the total elapsed duration in the
reporting window. - Assign mutually exclusive primary activities. -
Preserve unknown time. - Calculate category totals. - Calculate
device-specific totals separately. - Never add overlapping device lanes
into the primary time budget.

A day can be incomplete if devices were offline or data collection was
paused. Distinguish `unknown` from `not collected` where possible.

------------------------------------------------------------------------

## 9. UI and interaction design

The home page is a calendar overview followed by a multi-lane daily
timeline.

### 9.1 Home page structure

1.  Multi-month calendar at the top.
2.  Selected-day summary.
3.  Scrollable daily timeline below.
4.  Optional compact daily category totals.

The calendar should show past days with color-coded activity
composition. Selecting a date loads that day's timeline.

### 9.2 Multi-month calendar

The calendar should show many months, not only a conventional
single-month view.

Each day should have a compact visual representation of how time was
spent.

**Preferred direction:** a miniature stacked color strip representing
category proportions, rather than a single dominant color. This
preserves more information while keeping the calendar scannable.

Calendar behaviour: - Show multiple months in a vertically scrollable
area. - Highlight today distinctly. - Highlight the selected day
distinctly. - Show future days as empty/unavailable. - Use neutral grey
for unknown or unaccounted time. - Distinguish incomplete tracking from
genuine unknown activity if feasible. - Selecting a day updates the
timeline below. - Provide month navigation and a quick jump to today.

A single blended color or dominant category color was considered, but
the stacked composition is the preferred direction because it
communicates the day's mix.

### 9.3 Daily timeline: parallel lanes

The defining UI is a timeline inspired by a video editor or audio
workstation.

-   Time runs vertically from the configured day boundary to the present
    (or through the full selected day for historical views).
-   A shared time axis aligns all lanes.
-   Each linked device gets its own lane:
    -   Phone
    -   Windows PC
    -   Mac
    -   Additional devices later
-   A separate **Real Life** lane represents offline activities and
    place-based routines.
-   Activity blocks are thick, color-coded segments.
-   All lanes use the same category color system.
-   Gaps and missing data should be visible rather than silently filled.

Activity blocks should: - Show a short label when there is enough
room. - Reveal exact start/end times on tap. - Show category and
description. - Show source device or real-life source. - Indicate
whether the activity is automatic, suggested, or manually entered. -
Show confidence/provenance in the detail view. - Allow correction and
splitting/merging where appropriate.

For narrow mobile screens, preserve the shared time axis and
side-by-side device lanes if possible. Horizontal scrolling of lanes is
preferable to changing the time orientation or making each lane a
separate unrelated screen.

### 9.4 Live and historical views

**Today** - Timeline runs from the configured day boundary to the
current time. - Show a subtle current-time marker. - New observations
update the timeline. - Provisional/unknown intervals remain visibly
distinct.

**Past day** - Show the complete reporting day. - Calendar composition
reflects the final/known category totals. - User can edit/correct
activities. - The same aligned lanes remain available.

### 9.5 Navigation

Proposed bottom navigation:

  Tab        Purpose
  ---------- ------------------------------------------------------
  Timeline   Calendar and daily multi-device timeline
  Insights   Weekly/monthly trends and time breakdowns
  Places     Known locations and routine associations
  Settings   Devices, categories, day boundary, tracking, privacy

The Timeline tab is the default landing page.

### 9.6 Color system

Use a stable category-to-color mapping across: - Calendar strips -
Timeline blocks - Category legends - Insights charts

Do not assign colors per device. Device identity is communicated by lane
labels; category identity is communicated by color.

Potential palette direction (to be finalized): - Work / Study: muted
green - Media / Entertainment: muted ochre - Social: muted blue -
Exercise: muted teal or distinct green - Commute: muted slate - Sleep:
dark neutral - Unknown: grey

Avoid relying on color alone: labels, icons, or detail views should
provide accessible identification.

------------------------------------------------------------------------

## 10. Insights and reporting (later phase)

Once sufficient data exists, deterministic reports can provide:

-   Time by category per day/week/month
-   Device usage per device
-   Primary activity totals without double counting
-   Work versus leisure patterns
-   Exercise and hobby frequency
-   Unaccounted-time percentage
-   Comparison between weekdays and weekends
-   Changes over time
-   Most common app/site categories
-   Time spent at known places

Do not produce conclusions that the observations cannot support. For
example, app foreground time is not necessarily focused work, and
presence at a gym is not proof of exercise.

------------------------------------------------------------------------

## 11. Local application interfaces

There is no network API in the initial architecture. The Android app uses internal repository/DAO interfaces over Room/SQLite. Keep boundaries explicit so a future optional API or desktop client can be added without changing the data model.

Suggested application-level operations:

- `registerDevice()`
- `discoverIncomingBatches()`
- `validateBatch()`
- `importBatch()`
- `getCalendarRange()`
- `getTimeline(reportingDate)`
- `createActivity()` / `updateActivity()`
- `splitActivity()` / `mergeActivities()`
- `getPendingReconciliation()` / `resolveReconciliation()`
- `createPlace()` / `updatePlace()`
- `createRoutine()` / `updateRoutine()`
- `getDeviceSyncStatus()`

Use Room transactions for batch import and user edits. The importer should be idempotent and should not mutate source event payloads. Derived timeline intervals and daily aggregates can be recomputed from observations and activity records; cache them only if profiling shows a need.

------------------------------------------------------------------------

## 12. Implementation phases

### Phase 0 --- Phone-centric sync proof of compatibility

Before building the full app:

1. Install and pin a candidate ActivityWatch release on Android, Windows, and macOS.
2. Enable window and AFK watchers; install browser extensions where desired.
3. Determine the most reliable desktop export mechanism and document its event identity/timestamp semantics.
4. Configure Syncthing (or a tested alternative) to transfer desktop export batches to Android.
5. Verify Android can access the synchronized folder reliably under its storage/background restrictions.
6. Build a small Kotlin or prototype importer that reads batches and writes to a local SQLite database.
7. Import the same batch repeatedly and verify no duplicates.
8. Test delayed delivery, out-of-order delivery, interrupted/partial file delivery, device offline for several days, and app restart during import.
9. Confirm the timeline renders phone data immediately and fills desktop lanes only after their data arrives.
10. Test export/backup and restore of the phone's SQLite database.

**Exit criterion:** Android receives desktop event batches without an optional relay or backup host, imports them idempotently into local SQLite, and displays the available device lanes correctly while delayed lanes remain blank/stale rather than being interpreted as idle.

### Phase 1 --- Android database and timeline

- Create Kotlin Android project and Room/SQLite schema.
- Implement device registry and source adapters.
- Implement append-only observation storage and import bookkeeping.
- Build reporting-day calculations with configurable 04:00 boundary.
- Implement timeline/calendar repositories and sample-data UI.
- Render per-device freshness and missing-data states.

**Exit criterion:** the phone displays its own timeline and all currently imported device lanes, with correct shared time alignment and no fabricated coverage.

### Phase 2 --- Desktop collection and phone import

- Configure ActivityWatch on Windows and macOS.
- Implement immutable desktop export batches and manifests.
- Configure private file synchronization to Android.
- Implement batch discovery, validation, idempotent import, and retry.
- Add per-device sync status and last-seen timestamps.

**Exit criterion:** a full day of desktop events can arrive late and populate the corresponding lane without blocking the phone timeline or creating duplicates.

### Phase 3 --- Android location and routines

- Implement low-power movement transition collection.
- Add known-place geofences.
- Add provisional journey/place sessions.
- Add dwell-time logic, arrival/departure detection, battery and retention settings.
- Build Places and Routines UI.

**Exit criterion:** a gym visit can be detected and provisionally classified without a prompt at departure, while short pass-bys are ignored.

### Phase 4 --- Unknown-time reconciliation

- Detect uncovered intervals while distinguishing missing device data from unknown real-world activity.
- Apply minimum gap threshold and observation delay.
- Batch gaps and add notification/in-app reconciliation UI.
- Add manual activity creation and auditable corrections.

**Exit criterion:** the system asks at most at the configured frequency, does not nag when ignored, and never fabricates a category.

### Phase 5 --- Calendar aggregation and insights

- Generate stacked daily calendar strips.
- Calculate mutually exclusive primary activity totals.
- Add weekly/monthly breakdowns, device-specific totals, and unknown/incomplete tracking indicators.
- Add trend comparisons.

**Exit criterion:** calendar and reports agree with underlying intervals and do not double-count device overlaps.

### Phase 6 --- Reliability, privacy, and polish

- Offline buffering and robust import retry.
- Sync health indicators and stale-lane UX.
- SQLite backup/restore and schema migration tests.
- Per-device pause and exclusions.
- Raw location retention controls and data export.
- Accessibility and color-contrast review.
- Battery testing on the actual Android phone.
- Regression tests against ActivityWatch upgrades.
- Evaluate optional encrypted off-device backup; keep it optional.

**Exit criterion:** the phone remains useful without network access, recovers from delayed sync, and can restore its canonical database from a verified backup.

------------------------------------------------------------------------

## 13. Initial configurable defaults

These are starting values, not immutable product rules.

  Setting                                                        Initial default
  -------------------------------------------- ---------------------------------
  Reporting day starts                                          04:00 local time
  Unknown-period observation delay                                    30 minutes
  Known-place dwell (gym example)                                     12 minutes
  Minimum unaccounted gap worth asking about                          15 minutes
  Reconciliation frequency                                            Once daily
  High-accuracy GPS                              Only when temporarily justified
  LLM classification                                  Disabled / not implemented
  Unknown activity handling                                   Leave unclassified

The user should eventually be able to configure the day boundary, gap
threshold, observation delay, reconciliation frequency, quiet hours,
categories, device exclusions, and location retention.

------------------------------------------------------------------------

## 14. Risks and unresolved decisions

### Android inbound sync is the main technical risk

ActivityWatch Android's documented sync path is push-oriented and does not currently pull desktop observations back to the phone. The project therefore needs a separate, tested inbound file-transfer/import path. This is the highest-priority Phase 0 risk.

### ActivityWatch export compatibility

ActivityWatch APIs and export formats may evolve. Isolate extraction behind a versioned adapter, pin tested versions, and retain original event payloads so the app can re-import or migrate data if the adapter changes.

### Android background execution

Android background restrictions, permissions, manufacturer battery
management, and geofence behaviour can affect reliability. The app must
tolerate delayed events and missing updates.

### Classification ambiguity

App names and window titles do not prove the user's intent. A browser
tab with YouTube may be background audio, a tutorial, or entertainment.
Keep category rules editable and allow user correction.

### Parallel time sources

Device activity and real-life activity overlap. The primary daily
accounting must be mutually exclusive; device lanes remain independent
observations.

### Incomplete tracking versus unknown activity

A missing device heartbeat or delayed sync is not proof of inactivity. The system should distinguish:
- **No observations received yet / stale lane:** the device's data may not have synchronized.
- **Tracking unavailable:** collector stopped, permission missing, or device was offline.
- **Explicitly idle/AFK:** the collector reported inactivity.
- **Unknown real-world activity:** observations exist but do not establish what the person was doing.

### Calendar encoding

The exact daily stacked-strip design, category hierarchy, and palette
need a visual design pass. The chosen direction is proportional stacked
colors rather than a single dominant color.

### Mobile timeline density

Many device lanes may not fit on a phone screen. Preserve shared time
alignment; allow horizontal lane scrolling and consider a compact device
selector only if necessary.

------------------------------------------------------------------------

## 15. Research references

All ActivityWatch compatibility and sync statements above were checked
against official ActivityWatch sources on 19 December 2026.

1.  ActivityWatch downloads and v0.14.4 platform packages:
    https://activitywatch.net/downloads/
2.  ActivityWatch REST API:
    https://docs.activitywatch.net/en/latest/api/rest.html
3.  ActivityWatch data export:
    https://docs.activitywatch.net/en/latest/features/exporting-data.html
4.  ActivityWatch sync documentation:
    https://docs.activitywatch.net/en/latest/syncing.html
5.  ActivityWatch sync engineering update, 6 October 2026:
    https://activitywatch.net/blog/syncing-your-activitywatch-devices/
6.  ActivityWatch Android app listing:
    https://play.google.com/store/apps/details?id=net.activitywatch.android
7.  ActivityWatch release notes:
    https://docs.activitywatch.net/en/latest/changelog.html

------------------------------------------------------------------------

## 16. Current product decisions

Agreed direction:

- No LLM in the initial implementation.
- ActivityWatch collects digital activity; GPS and movement signals support offline activity recognition.
- The app waits and observes rather than prompting immediately on movement.
- Known routines and locations can be automatically classified after dwell thresholds.
- Unknown periods are reconciled through infrequent, batched notifications.
- The home page begins with a many-month calendar using proportional category color strips.
- Selecting a day shows a vertically flowing time axis with parallel lanes for each device and a Real Life lane.
- Category colors remain consistent across calendar and timeline.
- A separate mutually exclusive primary activity accounting layer prevents double counting.
- Default reporting day runs 04:00 to 04:00, configurable in settings.
- **Android is the primary device and owns the canonical unified history in local SQLite.**
- Desktop observations are transferred as immutable event batches and imported asynchronously by Android.
- A delayed or missing desktop batch leaves that device lane blank/stale; it is not interpreted as idle or unknown real-world activity.
- Imports are idempotent, out-of-order tolerant, and incremental; late data updates only affected timeline intervals and summaries.
- Syncthing or an equivalent private file-transfer mechanism is transport only.
- No home-server FastAPI/PostgreSQL backend is required. An optional home server may later provide backup or relay functionality.
- ActivityWatch remains replaceable as a collector.

**Next concrete task:** prototype desktop ActivityWatch export → Syncthing delivery → Android file access → idempotent SQLite import. Validate this phone-centric path before implementing the full UI or location subsystem.
