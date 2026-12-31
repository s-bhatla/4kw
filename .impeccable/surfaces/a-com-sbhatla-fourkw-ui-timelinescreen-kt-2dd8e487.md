---
version: 1
slug: "a-com-sbhatla-fourkw-ui-timelinescreen-kt-2dd8e487"
primary_target: "app/src/main/java/com/sbhatla/fourkw/ui/TimelineScreen.kt"
related_targets: ["app/src/main/java/com/sbhatla/fourkw/ui/MonthsCalendar.kt"]
---

# Timeline surface

Mode: Operate. Owner's daily look-back: today so far, past days, the month at a glance. He reaches it from a "What were you doing?" notification, in the evening, and when scanning weeks.

Constraints: month calendar always present; ruled-line day timeline (one line per 10 min, padded), computer lanes with app names beside it; Phone line kept; waking-day shares as a ring with percentages; no scores; unknown vs not-collected visibly distinct; no purple; Material 3 navigation and controls.

## Direction contract

THESIS: A month of colour that folds into the day. The month grid leads as solid colour cells, and scrolling into the day folds it and the day header away into a 64dp day strip. This refuses the dashboard of cards and charts, and the spreadsheet grid.

OWN-WORLD: Black-grey ground (#0E0E0F, surfaces #151517/#1C1D20/#24252A, 1px hairlines #2A2C31). Colour belongs only to categories, with red for unaccounted time. Martian Mono for measurements (times, dates, percentages, codes), wide for the large date and numbers; Roboto Flex for words. Selection is precise corner brackets. The hour axis is a ruler with 10-minute, half-hour, hour and two-hour ticks.

STORY: He sees what the month was made of, how today's waking hours split, and which stretch is still unknown; he taps a line for detail or answers the red question.

FIRST VIEWPORT: App bar "DECEMBER 2026" + week code + fold toggle. Sunday-first 7×5 grid of 38dp colour cells (waking-time bands, tiny numbers), today bracketed. Day header: wide 44sp date, day code, 72dp ring + 2-column share legend. Ruled day below with ruler axis, 48dp lines, stacked labels at changes, computer lanes with app names, Phone marks at the right edge, now line. M3 nav bar.

FORM: Month that folds away; #2 of my re-rolled list; seed:aa0d3d870948a869.

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance
