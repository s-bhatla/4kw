# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users
One person, the owner: the app is personal and installed on his vivo phone (Android 16) from the GitHub releases of `s-bhatla/4kw`; it updates itself from there on request. He meets it in three situations:
- when a "What were you doing?" notification interrupts him after he unlocks the phone: answer quickly, then get on with his day;
- in the evening or at night, looking back over the day;
- now and then, scanning weeks and months in the calendar.

## Product Purpose
4kw passively reconstructs how a day was actually spent. It observes phone use, sleep and places, and asks about time only when nothing explains it. Success means a truthful picture of days and weeks for very little effort: few prompts, quick answers, and an honest "unknown" where nothing is known.

## Positioning
Named after Oliver Burkeman's *Four Thousand Weeks*. It is not a screen-time or productivity tracker. It shows how a finite life is being spent, across every kind of time (sleep, going out, the gym, travel, chores, rest), not just how much time went to apps.

## Operating Context
- The prompt fires on unlock after an idle gap of 30+ minutes that nothing explains. The reply is a category chip, optionally narrowed to a subcategory, plus an optional note.
- Sleep is assumed from overnight idle time. Time at saved places, out of home, or far from home (vacation) becomes its own slot and never prompts. Home can be more than one place (each saved as Home): being at any of them is being home, and out or far is measured from the nearest.
- Vacation mode (Settings › Vacation, needs Home): while it is on, all waking time away from Home is Vacation (except calls) and nothing is asked about it, from the moment it was turned on. Away runs from the first fix outside Home to the next fix at Home. Once he has been back home for a while, a notification asks whether the vacation is over; ending it closes the vacation when he got home. Turning it off never rewrites the days it covered.
- With Usage access granted, Android's usage record supplies exact unlock times (including history the unlock broadcast missed) and which app was in front; phone time in YouTube or Instagram is filed under Screen time with that subcategory automatically.
- Calls are observed from start to end, phone calls and internet calls (WhatsApp, Meet) alike, whatever app is in front and whether the screen is on, off or locked. A call is filed under Social › Calls and outranks everything observed (sleep, places, vacation, app use); only his own entries outrank it. Time on a call is never asked about.
- Reporting days run 04:00 to 04:00, but the timeline shows the waking hours: from waking up (the end of the night's sleep, else the first unlock; correctable per day) to falling asleep. Sleep is recorded and stays out of view unless "Show the whole day" is on.
- Today and yesterday are worked out from what the phone observed. Older days are stored as their timeline and no longer change when places or rules do.
- Any stretch of any day can be corrected. Long-press a coloured stretch to drag its start or end (times can also be typed). Long-press empty time to log something that wasn't recorded. Time given up by a shortened stretch becomes unknown; it is never filled with a guess.

## Capabilities and Constraints
- Kotlin, Jetpack Compose, Material 3, Room; Android Gradle plugin 8.13, compileSdk 36.
- Tracked data stays on the phone: no server, no cloud sync. The network is used for two things only: checking GitHub Releases for an update when asked, and reading the owner's own computers' ActivityWatch through Tailscale, from any network (Settings › Devices; a computer added before Tailscale is read at its Wi-Fi address until it's moved). Only devices signed in to the owner's tailnet can reach a computer's ActivityWatch. Tailscale on the phone is switched on only while 4kw reads (and off again after, when 4kw switched it on; turning it on by hand during such a read doesn't keep it on); another app's VPN is never pushed aside.
- Each added computer (up to 4) gets a lane beside the day's labels showing when someone was at it, tinted by the app most in front. Tapping a stretch of the day shows what each computer was used for during it: its apps in order, and for browsers the tab's title (the only window titles stored). Lanes are evidence only: they never change the day's stretches or the questions. Past a lane's last read it is shaded "not synced yet", never read as time away.
- Phone usage has its own lane alongside "life", built like a computer's: when the phone was unlocked, tinted by the app in front (from the usage record). The lanes can be moved; the phone's comes first until moved. Primary accounting never double counts time.
- "Unknown" (observed but unexplained) and "not collected" (before tracking began, or the future) are different states, and the UI keeps them visibly apart.
- Categories and subcategories are editable (add, rename, recolour; built-ins can't be removed). Built-in set: Work (Working, Office, Commute), Social (Going out, Friends, Family, Calls, filled in from calls), Health (Gym, Walk, Running, Exercise), Vacation, Errands (Paperwork, Groceries, Shopping, Chores), Learning, Hobbies, Meals, Relaxing, Sleep, Screen time (YouTube, Instagram, both filled in from app usage; other observed phone use also counts here), Other.

## Brand Commitments
- Visual direction, chosen deliberately: the Material 3 category standard, executed at the craft level of Google Digital Wellbeing and Google Calendar.
- Its identity should be distinct, in the spirit of Nothing's design: low-key, technical and clean, never visually dull.
- Black-grey ground; no purple. Colour is reserved for categories, which carry the visual grouping of days and time.
- No scores, streaks or goals.
- Wanted: a day-at-a-glance and a week-at-a-glance, showing the share of the *waking* day per category as a pie chart with percentages.
- Beyond that, the book's philosophy places no further binding constraints.

## Evidence on Hand
- Real tracked data only, starting 20 Dec 2026.
- No synthetic data in the shipped app.

## Product Principles
1. Observe first, ask rarely. An ignored question stays unknown and is never asked again.
2. Unknown is a valid answer. Never invent an activity to fill a gap.
3. It should feel like a personal app about a life, not a spreadsheet or a chart dashboard.
4. Describe, don't judge: proportions and patterns, never ratings.
