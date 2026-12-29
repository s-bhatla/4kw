# Glance tab: UI design

Status: built in 0.4.0 (`ui/GlanceScreen.kt`, `ui/GlanceSheet.kt`, `domain/Glance.kt`, `domain/GlancePeriod.kt`). Data and system mechanics: [glance-data.md](glance-data.md).
Mocks (393 dp wide, synthetic figures for 20–26 Dec 2026): [glance/](glance/), overview in `glance/overview.png`. Working HTML prototype, the current reference including the PER DAY view: [glance/prototype/index.html](glance/prototype/index.html) (serve the repo root over HTTP; the page loads the app's fonts from `app/src/main/res/font/`).

## Job

Mode: **Operate**. The owner looks over a stretch of his life (a day, a week, a month, a year, or any run of days) and asks two things: *what was my waking time made of*, and *when exactly did that happen*. He arrives here when scanning weeks and months, usually after the Timeline has answered "what happened today". Success: the proportions are legible in one look, and any slice can be followed down to the exact stretches behind it in three taps.

It inherits the 4kw world unchanged: ink ground, category colour as the only hue, Martian Mono for figures and Roboto Flex for words, corner brackets for selection, rules instead of cards. It describes; it never rates. No targets, averages-against-goals, trends arrows or "more than last week".

## Decisions already made by the owner

| | |
|---|---|
| Unchecking a row | Pie and percentages recompute over what is still included. |
| Exclusions last | For the session (kept in the view model; reset when the process dies). |
| Unknown time | Its own row with a checkbox, listed after the categories; opens to its stretches. |
| Tapping a stretch | Opens that day in Timeline with that stretch selected. |
| Timeline's DAY/WEEK ring | Unchanged. |
| Per-day figures | Mean and median per day for every category, subcategory and Unknown (the PER DAY view). |

## Navigation

A fifth NavigationBar item, second in order: **Timeline · Glance · Unaccounted · Places · Settings**. Label "Glance". Icon: a custom 24 dp vector drawn from the app's own ring (a 3 dp circle stroke with one gap of about 60°), since material-icons-core has no chart glyph and the extended set isn't a dependency.

Glance state (scale, period, exclusions, open rows, scroll position) lives in `MainViewModel`, so switching tabs and coming back, including the round trip through Timeline, finds it exactly as left. **Back from Timeline after a jump returns to Glance**; Timeline reached any other way keeps today's back behaviour.

## Screen, top to bottom

```
┌ status bar ───────────────────────────────┐
│ DAY [WEEK] MONTH YEAR RANGE  % of waking  │  scale row, 48dp, pinned
│ ‹        [W52]  DEC 20 – 26             › │  period row, 56dp, pinned
├───────────────────────────────────────────┤  ──── scrolls below ────
│ (ring 168dp)      Awake    112h 40m       │  ring block, ~184dp
│                   Per day  16h 06m        │
│                   Observed 7 / 7 DAYS     │
│ ───────────────────────────────────────── │
│ [TOTAL] PER DAY           TIME     %      │  40dp list header
│ ☑ Work             31h 20m   28   ⌄       │  category row, 56dp
│ ☑ Screen time      22h 10m   20   ⌄       │
│ …                                         │
│ ───────────────────────────────────────── │
│ ☑ Unknown (dashed)  9h 50m    9   ⌄       │  always last
└ nav bar ──────────────────────────────────┘
```

The two control rows are pinned; the ring block and the list scroll together in one `LazyColumn`. While a category is open and its children are on screen, its row sticks under the period row (`stickyHeader`), so it can be closed or unchecked from anywhere in a long list (mock b).

### 1. Scale row

`DAY  WEEK  MONTH  YEAR  RANGE` in Mono Small, unselected Text 3, selected Bright Ink inside corner brackets (5 dp ticks, outset 5/4 dp). The same control as the Timeline's DAY/WEEK switch, extended to five; each is a 48 dp-tall `Role.Tab`. Right-aligned caption "% of waking time" (labelSmall, Text 3), as on Timeline.

Changing scale keeps an **anchor day**: the latest day of the current period that isn't in the future. Day 23 Dec → WEEK gives W52 → MONTH gives December → YEAR gives 2026. Choosing RANGE opens the range sheet preset to the current period's days; cancelling it leaves the scale where it was.

First open in a session: **WEEK**, the week containing today.

### 2. Period row

`‹  [tag] LABEL  ›`. Chevrons are 48 dp IconButtons; the label is centred between them and is itself a button that opens the picker for the scale. Label in Mono Label (wide), the tag in the existing day-code tag style (1 dp Outline border, 2 dp corners, Mono Small, Text 2).

| Scale | Tag | Label | Chevron step |
|---|---|---|---|
| Day | `TODAY` or `D362` | `TUE 29 DEC` (year added when not the current year) | ±1 day |
| Week | `W52` | `DEC 20 – 26`, across months `DEC 27 – JAN 2` | ±1 week |
| Month | — | `DECEMBER 2026` | ±1 month |
| Year | — | `2026` | ±1 year |
| Range | `25 DAYS` | `DEC 3 – 27` | ±its own length (the 25 days before or after) |

Chevrons disable (Outline tint, not hidden, so the label never shifts) where the next period would start after today, or the previous one would end before tracking began (`GlanceUiState.canGoBack` / `canGoForward`). A horizontal swipe across the ring block steps the period the same way.

Changing the period closes every open row and resets paging; exclusions are kept.

**A current period is labelled as partial**: the Observed stat reads `3 / 7 DAYS` and the meta caption under the stats reads "So far: 4 days to come" (labelSmall, Text 3). Future days are never counted as unknown.

### 3. Pickers

All pickers are M3 ModalBottomSheets on Surface 2 (20 dp sides, 24 dp bottom), title in titleMedium, the draft selection under it in Mono Small. They confirm with a filled "Show" button (ink fill, ground text) and "Cancel"; nothing changes until Show.

- **Day, Week, Range: the month grid.** The sheet carries the app's own month pager: the same 38 dp colour-band cells, not-collected days in Surface 1, future days as hairline outlines and not selectable. The owner picks by what the days *looked* like, which a stock date picker can't offer.
  - Day: tap a day; it takes corner brackets.
  - Week: tap any day; its row takes the existing week brackets.
  - Range (mock d): first tap sets the start, second the end (taps in reverse order are swapped). Start and end cells get full corner brackets; days in between keep their colour; days outside dim to 30%. A third tap starts over. Paging months between taps keeps the start. Caption: "Tap the first day, then the last." plus, when relevant, "Days before 20 Dec weren't collected."
- **Month:** one page per year, a 3×4 grid of months. Each tile is a 2 dp-corner block showing the month name (labelMedium) and a single horizontal strip of that month's waking composition by category (the month cell's band language turned sideways). Months with no collected days are Surface 1 with Text 3 name; future months are hairline outlines, disabled. Selected month in brackets.
- **Year:** a plain list of years from the first collected one to this one, each row with the same composition strip. With one year of data this is one row, which is honest; the sheet still opens so the control never behaves differently.

### 4. Ring block

Left: the ring, 168 dp, 26 dp stroke on a Hairline track, 1.6° gaps between wedges, starting at 12 o'clock, clockwise, in list order (largest first, Unknown last). This is the existing waking ring scaled up into a pie, so the Timeline and Glance read as one instrument.

- **Wedges**: category colour, solid. **Unknown** is drawn as radial minute-dash ticks in Unknown Grey, never a solid grey wedge: the same rule as the timeline's dashed lines.
- **Percent on the wedge** for wedges ≥ 8%, Mono Small 600, in Ground ink on colour (all category colours clear 4.5:1 against ground-coloured text except Unknown Grey, so Unknown's figure is Text 2). Smaller wedges carry no label; their figure is in the list.
- **Centre**: included waking time: hours in Mono 26 sp light wide with its unit (`112h`), then below it the minutes in Mono Tiny and a word in labelSmall, both Text 3 (`40m awake`, or `20m shown` once anything is unchecked). Durations follow the duration rule below.

Right: three stats, each a labelSmall word in Text 3 over a Mono Label figure:

| Nothing unchecked | Something unchecked (mock c) |
|---|---|
| **Awake** 112h 40m | **Shown** 81h 20m, then "of 112h 40m awake", then an **Include all** text button |
| **Per day** 16h 06m, then "median 16h 20m" | **Per day** 16h 06m, then "median 16h 20m" (always of all waking time) |
| **Observed** 7 / 7 DAYS | **Observed** 7 / 7 DAYS |

"Per day" is the waking time of a typical full day (see "Typical day" below): the mean as the figure, the median on the line under it (labelSmall, Text 3, figure in Mono Small). It's a description, not a target; no comparison is ever drawn against it. With no full day in the period it reads `—`; on the DAY scale it's left out, since it would only repeat Awake.

**Opening a category links the ring to the row** (mock a): every other wedge dims to 32%, and a thin inner arc (5 dp, inset 7 dp inside the wedge) splits that category's wedge into its subcategory shades, in the row order below. The unspecified share is the category colour, dashed. Closing the row restores the ring. Tapping a wedge scrolls its row into view and opens it; tapping Unknown's wedge does the same for the Unknown row.

### 5. Category list

A 40 dp header row. Left: a two-way switch **`TOTAL  PER DAY`** in Mono Small, the selected one in Bright Ink inside corner brackets, the other Text 3: the same control as the scale row, each half a 48 dp `Role.Tab`. Right: the column heads in Mono Tiny Text 3, which follow the switch: `TIME  %` or `MEAN  MEDIAN`.

**Order** is the period's full totals, largest first, Unknown always last after an Outline rule. **Order never changes when rows are unchecked or the switch flips**, so nothing jumps under the finger.

#### Typical day: the PER DAY view

PER DAY swaps the two figure columns of every category, subcategory and Unknown row for **mean per day** and **median per day**; everything else on the screen (ring, percentages on the wedges, stats, stretch ledgers) stays as it is. Side by side, the two show how a category is spread: Social with a mean of `1h 40m` and a median of `0m` happens in a few long evenings, while Work at `5h 10m` / `5h 40m` is most days.

- **Which days.** The period's **full days**: observed for the whole reporting day. Today (still running) and a day on which tracking began partway are left out; days before tracking and future days never count. A day with none of the category counts as zero, so the median of something done on 2 days of 7 is `0m`. The rule and the arithmetic are glance-data.md §2.8.
- **Caption.** Directly under the header, labelSmall Text 3: "A typical day, from 6 full days." plus, when something was left out, "Today is still going." or "Tracking began partway through 20 Dec." Never more than two short sentences.
- **Category row.** Mean and median both in Mono Figure, Text, in two 64 dp right-aligned columns (they take the 70 dp time and 38 dp percent columns, 20 dp wider in total, so the name column keeps ≥ 150 dp at 393 dp). The sub-line changes from "9 stretches · 3 kinds" to "**on 5 of 6 days**", which explains a median of `0m`.
- **Subcategory row.** Mean and median in Mono Small, Text 2, in the same columns; the stretch count isn't shown in this view.
- **Unknown row.** Same as a category row: a typical day's unexplained time.
- **Unchecked rows** keep their per-day figures, in Text 3. Excluding is about the pie; a typical day is absolute time and doesn't change.
- **Formatting.** The duration rule below, rounded to the minute: `5h 40m`, `45m`, `0m`. Means and medians under a minute but above zero show `<1m`.
- **When it's unavailable.** On the DAY scale, and in any period with no full day yet (the current week on its first day), PER DAY is disabled (Text 3, not focusable as a choice) and the list shows TOTAL. The chosen view comes back as soon as a period allows it; the choice is kept for the session like the exclusions.

#### Category row, 56 dp

| Part | Spec |
|---|---|
| Checkbox | M3 `Checkbox` themed per row: checked fill = category colour, check mark = Ground, unchecked border = category colour. 48 dp touch target. Toggles inclusion only. |
| Name | titleSmall, Text; one line, ellipsised. |
| Sub-line | labelSmall, Text 3: "9 stretches · 3 kinds" (kinds = subcategories used in this period; omitted when none). |
| Time | Mono Figure, Text 2, right-aligned in a fixed 70 dp column: `31h 20m`; under an hour `45m`. PER DAY: mean, see above. |
| Percent | Mono Label, Text, right-aligned: `28`. Percentages of the included total, rounded so the visible rows sum to 100. A non-zero share under 0.5% shows `<1`. PER DAY: median, see above. |
| Chevron | 24 dp, Text 2, rotates 180° when open. |

The whole row except the checkbox opens and closes it (`Role.Button`, `stateDescription` "open"/"closed").

**Unchecked**: name, time and chevron drop to Text 3, percent becomes `–`, the wedge leaves the ring and the remaining wedges reflow. The row still opens; its children read in Text 3. Nothing is struck through.

**Everything unchecked**: the ring shows only its Hairline track, centre `0h`, and the stats column reads "Nothing is included." with Include all.

#### Subcategory rows, 48 dp, indented to the name column

10 dp dot in the subcategory's shade · name (bodyMedium, Text 2) · time (Mono Small, Text 2) · stretch count (Mono Small, Text 3) · chevron (Text 3). In PER DAY: mean and median instead of time and count.

- Time filed under the category alone forms an **Unspecified** row, always last, with a hollow dashed dot in the category colour and its name in Text 3.
- **A category whose only group is Unspecified** (Learning, Meals, any category with no subcategory used in the period) opens **straight to its stretches**; there's no one-child level.
- Subcategories aren't individually checkable. Exclusion is a category-level decision; the user asked for it on "every category listed".

#### Stretch rows, 48 dp min, indented one more step behind a 1 dp Hairline spine

A ledger: date column · time range · duration, with a second line for what names the stretch.

| Part | Spec |
|---|---|
| Date | Mono Small, Text 2, as short as the period allows so the time range keeps its room (12-hour times are wide): `SUN 20` within one month, `20 DEC` across months, `20 DEC 26` for a period longer than a month that crosses a new year. Printed **only on the first stretch of each day**, blank below it, so days read as groups. |
| Range | Mono Small, Text: `07:10 – 08:15`, following the system 12/24 h setting (`Format`). A stretch running past midnight within its reporting day shows the end as `00:40`; the date column stays the reporting day. |
| Duration | Mono Small, Text 2, right-aligned. |
| Second line | labelSmall, Text 3: `GlanceInstance.label` when it says more than the row's own name: the place for a place stretch ("Anytime Fitness · place"), the owner's note for an entered one ("Leg day"), "Phone" for unattributed phone use. Omitted when null (app usage and vacation, whose names the row already carries). |
| Ongoing | A stretch still running today (`ongoing`) ends in `NOW` (Mono Small, Bright Ink) instead of a time, and its duration updates with the minute refresh. |

Stretches are chronological. **Thirty at a time**: after the 30th, a text button "Show 30 more · 1,210 left". Opening a group never jumps the scroll position.

**Tap a stretch → Timeline**, on that day, with that run selected (brackets plus the run detail panel) and scrolled into view. The row carries a trailing semantics hint, "Opens in Timeline"; no visual arrow, the ledger stays clean.

#### Unknown row

Same anatomy as a category row. Its checkbox is drawn with a **dashed** Text 3 border and a Text 2 check, the dashed-outline swatch the legend already uses for unknown. Sub-line: "23 stretches" (PER DAY: "on 7 of 7 days"). It opens straight to its stretches; each reads like any stretch but with no second line, and tapping it opens Timeline on that run, where it can be filled in. Unchecking Unknown turns the pie into shares of known time.

## Durations

Every duration on the screen (ring centre, stats, time and per-day columns, stretch durations) is written the same way, chosen by the owner over the old `13H55`:

| Part | Spec |
|---|---|
| Figures | Martian Mono, in the style of their context (Mono Figure in rows, Mono Label in stats, Mono Small in ledgers). |
| Units | Lowercase `h` and `m`, at 78% of the figure size (62% beside the 26 sp ring centre), Text 3, 1 dp after the figure. The numbers lead; the units are read, not looked at. |
| Shape | `13h 05m` (one space between the parts; minutes zero-padded after hours so columns align), `45m` under an hour, `0m` for none, `<1m` for a sliver. Whole hours keep their minutes: `13h 00m`. |
| Not durations | Clock times (`07:10 – 08:15`), dates, codes (`W52`, `D361`), day counts (`7 / 7 DAYS`) and percentages keep their current form. |
| Spoken | contentDescription spells durations out: "13 hours 5 minutes". |

This is an app-wide rule (the owner chose it for the Timeline too): the Timeline's ring centre (`72H`) and its `AWAKE 13H01` line (`TimelineScreen.kt` `hoursMinutes`) move to it when Glance is built. See DESIGN.md, "The Duration Rule".

## States

| State | What shows |
|---|---|
| Loading a new period (`view == null`) | The screen keeps the last view it showed (remembered locally, since the state never carries another period's view), at 50% opacity with interaction off; if loading passes 300 ms a 1 dp LinearProgressIndicator runs along the bottom edge of the period row. No skeletons. |
| First load in a session | Ring track only, centre `—`, list empty, same progress line. |
| `GlanceEmpty.NOT_COLLECTED` | Ring track, centre `—`; in place of the list: "Nothing was collected in this period. Tracking began on 20 Dec 2026." (bodyMedium Text 2). Chevrons still work. |
| `GlanceEmpty.NOTHING_RECORDED` | Same layout: "Nothing observed yet." (today just after the day starts). |
| `GlanceEmpty.ALL_EXCLUDED` | See "Everything unchecked" above. |
| Collected but all unknown | Ring is all minute-dash ticks; Unknown is the only row. |
| Current period | Stats say `So far`; the result refreshes every minute while today is in the period, without resetting open rows, pages or scroll. |
| A category later renamed or recoloured | Shown with its current name and colour (identity is the id). |
| Long names, large font scale (1.3×) | Names ellipsise to one line; time and percent columns are measured from the widest figure (`999h 59m`, `100`) so they never wrap; rows grow in height, never truncate figures. |

## Motion

Two additions, both 220 ms `FastOutSlowInEasing`, the duration the month fold already uses:
1. **Ring reflow** when a row is (un)checked: wedge sweeps animate from old to new angles; the centre figure switches without counting animation.
2. **Inner split** fades and sweeps in when a category opens.

Row open/close uses M3 `AnimatedVisibility` expand defaults. With the system's animator scale at 0, all of it is instant.

## Accessibility

- Ring: one node, contentDescription "Waking time, 20 to 26 December: Work 28 percent, Screen time 20 percent, … Unknown 9 percent." Wedges are also reachable as custom actions ("Open Work").
- Category row: merged node "Work, 31 hours 20 minutes, 28 percent, 9 stretches, closed"; in PER DAY, "Work, a typical day: mean 5 hours 13 minutes, median 5 hours 40 minutes, on 5 of 6 days, closed". The checkbox is its own node, "Include Work in the chart", toggleable.
- The TOTAL / PER DAY switch is a two-tab `TabRow` semantics group; when PER DAY is disabled its state description says "needs a full day".
- Stretch row: "Sunday 20 December, 7:10 to 8:15, 1 hour 5 minutes, Anytime Fitness. Opens in Timeline."
- Every target is ≥ 48 dp tall; Text 3 is the quietest text used (clears 4.5:1 on Ground and Surface 1).

## In DESIGN.md

Recorded with the build: subcategory shades wherever a category is broken down into its subcategories, the two Glance animations (ring reflow, split arc), the Glance component itself, and **The Duration Rule** (`13h 05m`, see Durations above), app-wide. A category with a single group draws no split arc.

## Builder notes

- Data binding: everything on this screen comes from `GlanceUiState` (glance-data.md §1.5): `period`, `bounds`, `view.stats`, `shares` for the ring and the percent column, `view.categories` for order, `window(key)` / `hasMore(key)` for the ledgers, `expanded` for open rows, `metric` and each row's `perDay` (null = not available) for the PER DAY view, `view.wakingPerDay` for the Per day stat.
- Month and Year picker strips aren't in the Glance contract: aggregate `CalendarView.days[*].wakingTotals` (already observed for the Timeline) per month/year.
- Two navigation additions beyond the data contract's `onOpenDay`: Timeline must accept a run to select on arrival (e.g. a one-shot `focus: Interval?` in the view model that the Timeline consumes after scrolling to it), and a `BackHandler` that returns to Glance while the Timeline was reached from it.
- `TimelineScreen.kt` already has a private `GlanceHeader` (the Timeline's ring header). Rename it (e.g. `ShareHeader`) when the tab lands, so "Glance" means one thing.
- Reuse, don't fork: `MonthGrid`/`monthRows` for the Day/Week/Range sheets, `cornerBrackets`, the `Swatch` unknown outline, `weekCode`, `Format`.
- The mocks draw placeholder squares for the other nav icons and approximate the fonts; spacing, sizes and colours are the spec.
