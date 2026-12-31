---
name: 4kw
description: A month of colour that folds into the day.
colors:
  ground: "#0E0E0F"
  surface-1: "#151517"
  surface-2: "#1C1D20"
  surface-3: "#24252A"
  surface-container-highest: "#2C2D33"
  outline: "#33353B"
  hairline: "#2A2C31"
  text: "#E9E9EC"
  text-2: "#9C9EA6"
  text-3: "#7E818A"
  red: "#E5483D"
  unknown: "#4A4C53"
  category-work: "#4C8DF6"
  category-social: "#FF8A3D"
  category-health: "#3DD68C"
  category-vacation: "#2EC4C9"
  category-errands: "#AF8B5E"
  category-learning: "#55C6F4"
  category-hobby: "#FF6FA8"
  category-meals: "#F2C94C"
  category-relax: "#A3E048"
  category-sleep: "#34405A"
  category-screen: "#8C9BAB"
  category-other: "#807973"
typography:
  body:
    fontFamily: "Roboto Flex"
  mono-tiny:
    fontFamily: "Martian Mono"
    fontSize: "9sp"
    fontWeight: 500
    lineHeight: "11sp"
    letterSpacing: "0.06em"
    fontVariation: "'wdth' 87.5"
  mono-small:
    fontFamily: "Martian Mono"
    fontSize: "10sp"
    fontWeight: 400
    lineHeight: "13sp"
    letterSpacing: "0.06em"
    fontVariation: "'wdth' 87.5"
  mono-label:
    fontFamily: "Martian Mono"
    fontSize: "14sp"
    fontWeight: 500
    lineHeight: "18sp"
    letterSpacing: "0.06em"
    fontVariation: "'wdth' 112.5"
  mono-figure:
    fontFamily: "Martian Mono"
    fontSize: "11sp"
    fontWeight: 500
    lineHeight: "13sp"
    fontVariation: "'wdth' 112.5"
  mono-display:
    fontFamily: "Martian Mono"
    fontSize: "44sp"
    fontWeight: 300
    lineHeight: "44sp"
    letterSpacing: "-0.02em"
    fontVariation: "'wdth' 112.5"
rounded:
  mark: "2dp"
spacing:
  cell-gap: "2dp"
  column-gap: "8dp"
  gutter: "16dp"
  row: "14dp"
components:
  month-cell:
    height: "38dp"
    rounded: "{rounded.mark}"
  month-cell-not-collected:
    backgroundColor: "{colors.surface-1}"
    height: "38dp"
    rounded: "{rounded.mark}"
  run-detail:
    backgroundColor: "{colors.surface-1}"
    textColor: "{colors.text}"
    rounded: "{rounded.mark}"
    padding: "8dp 4dp 2dp 10dp"
  day-code-tag:
    textColor: "{colors.text-2}"
    typography: "{typography.mono-small}"
    rounded: "{rounded.mark}"
    padding: "3dp 5dp"
  share-ring:
    size: "72dp"
  folded-day-strip:
    height: "64dp"
  bottom-sheet:
    backgroundColor: "{colors.surface-2}"
    padding: "0 20dp 24dp"
---

# Design System: 4kw

## Overview

**Creative North Star: "A month of colour that folds into the day"**

4kw is a dark, quiet instrument for looking back at where waking time went. A black-grey ground carries a month grid of solid colour cells; scrolling into the day folds the month and the day header away into a compact day strip, and the day reads as ruled lines, one per 10 minutes, against a ruler axis, with each computer's use in a lane beside it. Colour is information, never decoration: it belongs to the categories (twelve built in, more as the owner adds them), plus a single red for questions the owner still has to answer.

The system is measured rather than charted. Numbers, times, dates and codes speak in Martian Mono; every word speaks in Roboto Flex. Selection is a precise set of corner brackets, not a fill or a glow. Structure comes from rules, hairlines and spacing, not from cards. Standard Material 3 navigation and controls sit around this custom core, themed into the same ink.

**Key Characteristics:**
- Black-grey tonal ground, four steps, 1dp hairlines.
- Category colour as the only chroma; red reserved for pending questions.
- Two voices: Roboto Flex for words, Martian Mono for measurements.
- Corner brackets as the one selection mark.
- Flat; depth by tone only.
- The month folds away into a compact day strip as the day scrolls.

## Colors

Neutral ink with a fixed categorical palette; nothing else carries hue.

### Primary
- **Bright Ink** (text): primary text, the selection brackets, the now line, and M3 `primary`. In this system "primary" is ink, not an accent.

### Secondary
- **Pending Red** (red): only for pending questions — the minute-dashed pending line and its label and time range — and M3 `error`. Never for unknown time.

### Tertiary: the category palette
Each category has one colour, identical in the month cells, the ruled lines, the ring, the legend and the chips: Work (category-work), Social (category-social), Health (category-health), Vacation (category-vacation), Errands (category-errands), Learning (category-learning), Hobbies (category-hobby), Meals (category-meals), Relaxing (category-relax), Sleep (category-sleep), Screen time (category-screen, also a lane's bar where no app is known), Other (category-other).

**Subcategory shades.** A subcategory (Work: Working, Office, Commute; Social: Going out, Friends, Family; Health: Gym, Walk, Running, Exercise; Errands: Paperwork, Groceries, Shopping, Chores; Screen time: YouTube, Instagram) is drawn in a shade of its category: the category colour stepped 0.06 in OKLCH lightness with hue held (one step lighter, one darker, two lighter, …, within L 0.32–0.93), chroma lowered only to stay in sRGB. Shades appear only where a single stretch of time is drawn (ruled lines, picker and place dots) or where one category is broken down into its subcategories (Glance's subcategory rows and the split arc); the month cells, ring and legend stay at category level. Every category colour and every shade stays at least 0.05 apart in OKLab, and every shade within 3° of its category's hue.

### Neutral
- **Ground** (ground): screen background, M3 `background`/`surface`; also the 62%-alpha plate behind dates on filled cells.
- **Surface 1** (surface-1): not-collected days in the month grid, the run detail panel.
- **Surface 2** (surface-2): bottom sheets, M3 `surfaceContainer`.
- **Surface 3** (surface-3): M3 primary/secondary containers (selected chips, nav indicator).
- **Outline** (outline): the day-code tag border, hour and half-hour ticks, M3 `outline`.
- **Hairline** (hairline): 1dp dividers, future-day outlines, the ring track, the ruler edge and 10-minute ticks, computer lane spines and not-synced lane bars, out-of-month dates.
- **Text 2** (text-2): secondary labels, run labels, legend names.
- **Text 3** (text-3): the quietest text that still clears 4.5:1 on ground and Surface 1; weekday letters, captions, major ruler ticks.
- **Unknown Grey** (unknown): observed but unexplained time, always drawn as minute dashes or as a dashed outline swatch, never as a solid fill in the timeline.

### Named Rules
**The Colour Is Data Rule.** Hue appears only as a category colour, a subcategory shade, pending red, or an app tint on a device's evidence. Chrome, controls and emphasis stay in the neutral ink.

**App tints.** A device's apps (a computer's or the phone's) are told apart by muted tints (OKLCH L 0.76, C 0.09) at six hues, 25°, 80°, 130°, 175°, 215° and 250°, with nothing between blue and red. Each app keeps the hue its name hashes to unless a busier app that day holds it, so two apps on screen never share one. They appear only on device lanes and in a stretch's device detail, never on the day's lines, the month or the ring, and their low chroma keeps them quieter than any category.

**The Unknown Is Never Red Rule.** Unknown time is minute-dashed grey; red means only "a question is waiting for you."

**The No Purple Rule.** No purple anywhere, including M3 defaults; the colour scheme maps every M3 role to the ink above.

## Typography

**Body Font:** Roboto Flex (variable weight 300–700), for every word: titles, labels, body.
**Label/Mono Font:** Martian Mono, at width 87.5 (MonoFamily) for times, codes and small measurements, and at width 112.5 (MonoWideFamily) for the large date and leading figures.

**Character:** A humanist sans for language beside a slightly technical mono for measurement; the split tells the reader which marks are counted.

### Hierarchy
- **Mono Display** (mono-display): the day's date, or the week code in week mode; at 28sp in the folded day strip.
- **Mono Label** (mono-label): leading numbers in headers.
- **Mono Figure** (mono-figure): ring total and legend percentages.
- **Mono Small** (mono-small): time ranges beside run labels, sheet ranges, the day-code tag.
- **Mono Tiny** (mono-tiny): month-cell dates, weekday letters, ruler hours, the NOW stamp.
- **Words**: the Material 3 type scale unchanged in size, set in Roboto Flex (titleMedium for sheet titles, labelSmall for captions, bodySmall for run detail source).

### Named Rules
**The Measurement Voice Rule.** Monospace only for numbers, times and codes, never for prose or labels.

**The Duration Rule.** A length of time is written `13h 05m`: Martian Mono figures, then lowercase `h` and `m` at 78% of the figure size in Text 3, minutes zero-padded after hours, `45m` under an hour, `0m` for none. The units are there to be read, not looked at, so the figures lead. Clock times (`07:10`), dates, codes and percentages are not durations and keep their own forms. Replaces the earlier `13H05` / `72H` form, which read as code.

## Layout

A single scrolling column. The month header (56dp app bar row) and a Sunday-first 7-column grid of 38dp cells with 2dp gaps lead; a 16dp gutter holds both edges. Below the day header (date, 72dp ring, legend) the ruled day runs: a 28dp ruler, 48dp of lines, a 100dp label column, then the device lanes sharing what is left, 8dp between each; lanes never go below 72dp, and past that they scroll sideways together, heads and all. Each line is 10 minutes on a 14dp row, so an hour is 84dp. Density is high and even; spacing steps are small (2, 3, 4, 6, 8, 10, 12, 14, 16, 20, 24dp). Touch targets keep a 48dp minimum height even when the visible mark is smaller.

**Motion: the fold.** Scrolling into the day folds the month bar, the grid, the DAY/WEEK switch and the day header away while the 64dp day strip folds in, as one 220ms FastOutSlowIn animation (the scroll only triggers it). Pulling down at the top of the day, or either chevron, brings the month back. The vacation line stays. Glance's ring reflows its wedges when a row is checked or unchecked, and its split arc appears when a category opens, both in the fold's 220ms FastOutSlowIn. Nothing else animates beyond M3 defaults and pager scrolling.

## Elevation & Depth

Flat. No shadows are authored; depth is the tonal step from ground to Surface 1/2/3 and 1dp hairline rules (`surfaceTint` is the ground, so M3 tonal elevation adds no tint). Bottom sheets are lifted only by their Surface 2 fill and the scrim.

## Shapes

Marks are near-square: 2dp corners on month cells, the run detail panel and the day-code tag. Ruled lines are 3dp strokes with round caps; unknown and pending lines are rows of 10 short 2dp dashes, one per minute, each covering 60% of its minute. Computer bars are 4dp tall with 1dp corners. Selection brackets are square-capped 1.5dp L-ticks, 7dp long (5dp on the ring/list toggle), outset 3–5dp from the element. The ring is a 9dp stroke with small gaps between segments. M3 components (nav bar, chips, sheets, switches) keep their standard shapes. Colour dots are circles.

## Components

### Month cell (signature)
- **Filled:** waking time as horizontal category bands in chronological order, top to bottom; unknown bands in Unknown Grey. Date in mono-tiny at top-left on a 62% ground plate.
- **Not collected:** Surface 1 fill, date in Text 3.
- **Future:** 1dp hairline outline, no fill.
- **Selected:** corner brackets for the day, or across the week row in week mode.

### Vacation line
- While vacation mode is on, a 48dp row sits between the month bar and the weekday letters: a 24dp × 3dp ruled line in the Vacation category colour (the owner's colour, so it matches the vacation lines in the day), "On vacation" in labelLarge Bright Ink, "SINCE" and the time (with the day when it began on an earlier day) in mono-small Text 2, and an "End" text button. Once he is seen back home it reads "Back home · SINCE 18:40" with "End vacation". It stays when the month folds.
- Settings › Vacation: the "Vacation mode" switch row with an 8dp Vacation-colour dot after the title, then the far-away distance.

### Ruled day (signature)
- Shows the waking hours: from waking up (the end of the morning's sleep, else the first unlock) to falling asleep. Sleep is recorded but not drawn; "Show the whole day" in Settings brings back the full 04:00–04:00 day.
- A 40dp key row above the lines: "Woke" in Text 2 and the time in mono-small (Bright Ink once the owner has corrected it; "—" while nothing has been observed) with a 12dp edit icon, the whole group one touch target that opens a time-input dialog with "Use the first unlock" to undo. Then each lane's line icon and name head it, scrolling with the lanes.
- One line per 10 minutes on a 14dp pitch, 48dp wide on every screen (4.8dp a minute); category lines 3dp solid, in the subcategory's shade when one is set; unknown lines are 10 short grey dashes (one per minute); pending lines are 10 red dashes.
- Ruler axis ticks: 9dp every two hours (Text 3), 6dp hour and 4.5dp half hour (Outline), 3dp per line (Hairline); every hour numbered in mono-tiny.
- Run labels appear at changes in a 100dp column, in Text 2 (red when pending): the name on the run's first line and its compact mono-small range on the next when the run spans two lines or more ("21:45–22:10", or in 12-hour time "9:45–10:10p" and "11:30a–12:15p"); a one-line run puts both on one line, cut with an ellipsis.
- Device lanes: the phone's and one per computer (up to 4), in the owner's order, the phone's first by default.
- When a computer's last read failed, its head carries a 12dp Bright Ink info icon after the name, and a tap opens its sync help sheet instead of syncing.
- Lanes share the width right of the labels, 8dp apart, at least 72dp each (two fit a 393dp screen); more than fit scroll sideways together under their heads, while the ruler, lines and labels stay put. Each has a Hairline spine at its start and, per line, a bar 30dp long at a whole line of use (3dp a minute), in the tint of the app most in front (category-screen where no app is known). The app's name follows the bar in labelSmall, in the same tint, where the app changes or comes back after 30 minutes idle, never on the NOW line. A tap on a lane selects the run on that line. A computer's head: tap syncs, long press opens a menu with when it last synced, Move left and Move right. The phone's head: tap opens Move left and Move right. After a computer's last sync its lane shows Hairline bars: not synced yet, never time away. The phone's lane is live and never shaded.
- Device detail in the run detail panel, one per device used during the stretch (the phone included), under a hairline: line icon, name, "in use" and its duration; a 10dp strip across the stretch with each app's time in its tint, hour ticks, and the stretch's ends in mono-tiny; then the stretch's apps in order as rows (mono-small range, 6dp tint dot, browser tab title or app name in bodySmall with the app after a title in Text 3, duration), five shown before "Show all". The panel scrolls when it doesn't fit.
- Now line: 1dp Bright Ink rule with a "NOW" mono-tiny stamp; a run label the stamp would cover moves just below it.
- Selection brackets hug the 48dp lines.
- Selecting a run brackets only its outer corners and opens the run detail panel (Surface 1, hairline border, 2dp corners) inline.

### Ring and legend
- 72dp ring, 9dp stroke on a hairline track, segments per category, total in mono-figure at centre. Legend: swatch, Text 2 name, mono-figure percent; one column for up to six entries so names stay whole, two columns for seven or eight (anything smaller folds into "Rest"). Unknown's swatch is an 8dp dashed outline in Text 3.

### Sync help sheet
- Opened by the info icon wherever reading a computer failed: its lane head, its Settings › Devices row (an info icon button beside the error, next to sync and remove), and the add-a-computer address check.
- M3 bottom sheet on Surface 2: the title ("Laptop isn't syncing"), the error in error red, then what 4kw knows as label/value rows (labelSmall Text 3, mono-small Bright Ink): the computer's address (marked "Wi-Fi" for a computer not yet on Tailscale), this phone's Tailscale ("100.x · Tailscale on", "Tailscale off · on while reading", or "Tailscale not installed", rechecked every two seconds), and the last sync. Under a hairline, "What to do" in labelLarge Text 2 and numbered steps (mono-small Text 3 numbers, bodyMedium Bright Ink), most likely cause first and specific to the failure: Tailscale couldn't be switched on, another VPN is on, no answer, refused, unreachable, another computer at the address, not ActivityWatch, API key, host refused, server error, unreadable times, bad address, not a Tailscale address. A computer still read at a Wi-Fi address gets the steps that move it to Tailscale instead, whatever failed.
- A step that needs the computer carries the setup command under it (what to install, where to paste, Copy and Send to computer, Windows/Mac/Linux chips when the lane icon doesn't say); a step that needs this phone's Tailscale shows "Open Tailscale" (to sign in once) while it's off, or "Get Tailscale" when it isn't installed; the "This phone" row already says which, so the step doesn't repeat it. In the add flow's setup step, which has no such row, it says it: "Tailscale is off. 4kw switches it on only while it reads…" in Text 2, or "Tailscale isn't installed on this phone." in error red.
- Ends in Try again. Once a read works, the sheet says so ("Laptop is syncing again") and offers Done.

### Adding a computer
- A bottom sheet in four steps, counted in mono-small Text 3: which system; Tailscale on both ends (this phone's Tailscale state, then on the computer what to install and one command, `tailscale serve --bg --tcp 5601 tcp://localhost:5600` followed by `tailscale ip -4`, in a copyable Ground box with Copy and Send to computer); its Tailscale address, typed and checked (an error carries the info icon); then the lane's name and icon. Typing the address of a computer that already has a lane moves that lane to it, history kept: the last step then keeps the lane's name and icon, says it is moving, and its button reads "Move lane".

### Folded day strip
- While the month is folded away, a 64dp row with a hairline under it: the date in mono-display at 28sp; the day code in mono-small Text 2 over "Awake" and the duration; the waking shares as one 6dp bar (2dp gaps, unknown as 2dp minute dashes) over the largest three as swatch, labelSmall name and mono-figure percent; then a chevron that brings the month back. In week mode it shows the week code at 20sp and the week's dates. A legend entry that no longer has room for its swatch, a few letters and its figure is left out; a name is cut before its figure ever is.

### Glance (signature)
- The Glance tab: DAY · WEEK · MONTH · YEAR · RANGE in the bracket-tab style, a period row (`‹ [W52] DEC 20 – 26 ›`, the label opens a picker sheet built on the month grid), then a 168dp ring (26dp stroke, 1.6° gaps, percentages in ground ink on wedges of 8% and more, unknown as radial minute ticks) beside Awake / Per day / Observed.
- The list below: category rows (an M3 Checkbox in the category colour includes or excludes it, and the ring and percentages recompute over what is included), subcategory rows with shade dots, and a ledger of every stretch that opens it in the Timeline. A TOTAL / PER DAY switch swaps time and percent for the mean and median of a typical full day.
- Opening a category dims the other wedges to 32% and splits its wedge into subcategory shades on a 5dp inner arc.

### Chips
- M3 FilterChip with a circular category dot as leading icon. Unselected: no fill, 1dp Outline edge, Text 2 label. Selected: Surface 3 fill, 1dp Bright Ink edge, Bright Ink label, so the choice reads on every surface.
- Category picker: one wrapping row of category chips. Choosing a category that has subcategories adds a labelMedium caption ("Health, more precisely (optional)") and a second row of subcategory chips with shade dots. One tap on a category is already a full answer; tapping the chosen subcategory again clears it.

### Categories screen and colour lines
- Settings › Categories and colours: plain rows (14dp dot + titleSmall for categories, indented 10dp dot + bodyMedium in Text 2 for subcategories), hairline between categories, an "Add to …" text button in Text 3 under each (quieter than the names), "Add category" at the end. No cards.
- Editing happens in a bottom sheet: the name field, then the category's hue line or the subcategory's shade line.
- Hue line (categories): a 32dp horizontal strip of every hue at OKLCH lightness 0.72, chroma 0.16. The other categories, unknown grey and pending red sit in an 18dp row above it as 5dp dots ringed in ground, at their own hue. Tap or drag along it; the pick is corner brackets edged in ground. A pick clashes when it is under 0.05 from a colour in OKLab or, for two vivid colours, within 15° of hue. A new category starts at the free hue farthest from the rest, never purple.
- Shade line (subcategories): a 44dp × 220dp vertical strip of the category's own hue and chroma, light (L 0.93) at the top to dark (L 0.32) at the bottom. The category and its other subcategories are marked beside it at their lightness, joined by an Outline tick and named in labelSmall Text 2. Tap or drag down it; a clash is under 0.05 in OKLab. Until the owner moves the pick, the subcategory keeps its automatic shade and follows the category's colour.
- Below either line: a 28dp swatch, the hex in mono-small, and "Clear of the colours in use" (Text 3) or "Too close to …" in error red; Save stays disabled while the owner's pick clashes.

### Updates
- Settings › Updates: installed version in mono, "Check for updates", then release notes and "Download and install X" with a linear progress bar. Installs go through Android's own confirmation.

### Navigation
- M3 NavigationBar with three items: Timeline, Questions, Settings. Indicator in Surface 3, ink icons and Roboto Flex labels; the Questions badge is pending red.
- Every tab below the Timeline opens with a 56dp title row (titleMedium, Bright Ink; a back arrow a level down, as in Categories).

### Questions
- One row per waiting question, newest first, between hairlines: a 40dp mark of red minute dashes, the range in mono-label, the day and duration in mono-small Text 2, a chevron in Text 3. Tapping opens the pick sheet. The question notification opens the newest one directly.

### Pick sheet
- The one sheet for saying what a stretch was, whether answering a question ("What were you doing?") or correcting the day ("What was this?"): title in titleMedium Bright Ink, then day, range and duration in mono-small Text 2, the category picker (preselecting what the stretch is now), an optional note, and the other way out ("Leave unknown", "Remove entry" or "Mark unknown") beside Save.

### Bottom sheets
- M3 ModalBottomSheet on Surface 2 with 20dp sides and 24dp bottom padding; title in titleMedium, range in mono-small. Every editor is a sheet, including saving a place; dialogs are kept for typing a time.

### Undo
- Removing a place, removing an entry and marking time unknown act at once and offer an M3 snackbar with "Undo" (inverse surface Bright Ink, action in Surface 3).

### Settings
- A single column of sections, each opened by a hairline with 20dp above its heading and 6dp below; headings in labelLarge Text 2, smaller than the rows they head. Sections: Timeline (whole day, day start, categories), Sleep, Questions, Places, Devices, Vacation, Updates.
- Switches: M3 Switch, off state with a Text 3 thumb and edge so it stays visible on the ground.
- Steppers: label in bodyLarge, minus and plus icon buttons, the value in mono-label. Clock times (sleep window) are a mono-label value in a 1dp Outline box that opens a time-input dialog.
- Places: rows between hairlines (Home icon or category dot, name in bodyLarge, what it counts as and its radius in mono below), a remove icon button, then "Save my current location" ("Save Home here" until Home exists).

### Permission rows
- Plain rows; in Settings all of them, with an icon in Text when action is needed and Text 3 once granted. On the Timeline, a Material card appears only while tracking is off or a grant is missing, and holds only the switch and the missing grants.

## Do's and Don'ts

### Do:
- **Do** use each category colour exactly as defined, everywhere that category appears.
- **Do** draw unknown time as minute dashes in Unknown Grey and not-collected days as a Surface 1 fill, so they stay visibly distinct.
- **Do** mark selection with corner brackets in Bright Ink.
- **Do** keep 2dp corners on custom marks and standard M3 shapes on M3 components.
- **Do** set numbers, times, dates and codes in Martian Mono; words in Roboto Flex.

### Don't:
- **Don't** use purple, or any hue that is not a category colour or pending red.
- **Don't** use colour for emphasis, chrome or decoration.
- **Don't** draw unknown time in red; red is only for pending questions.
- **Don't** set prose or labels in monospace, and don't use dot-matrix or pixel faces.
- **Don't** structure content with cards; use rules, hairlines and spacing.
- **Don't** add shadows; depth is tonal.
