---
version: 1
slug: "com-bigshelf-app-ui-screens-homescreen-kt-271a10dc"
primary_target: "app/src/main/java/com/bigshelf/app/ui/screens/HomeScreen.kt"
related_targets: ["app/src/main/java/com/bigshelf/app/ui/screens/photo/PhotoScreen.kt","app/src/main/java/com/bigshelf/app/ui/screens/explore/SearchScreen.kt","app/src/main/java/com/bigshelf/app/ui/shell/Library.kt"]
---

# Android main screens: Home, photo viewer, Search, Library

Mode: Operate. One owner on a phone, one hand, short sessions; jobs in order: browse and relive, find a photo, tidy up.

## Direction contract

THESIS: A gallery that reads like a story, not a folder: days and months lead, photos float as rounded cards on true black, and the only colour on screen comes from the photos. Refuses the category default of an edge-to-edge square grid under a toolbar.

OWN-WORLD: True black ground, neutral greys for structure (#141414 surfaces, #1f1f1f raised, #8e8e8e secondary text), white for text and selection; no accent hue. Photos as 12dp-rounded portrait tiles with 4dp seams; round 44dp icon buttons on #1c1c1c; one floating pill nav bar. Figtree; titles semibold, sections in sentence case ("Today", "Yesterday", "Friday").

STORY: Open the app and see today first, grouped by day; switch to a calendar to jump to any day; open a photo and see it lit by its own colour, with the date and the photos beside it one tap away; select and bin without losing your place.

FIRST VIEWPORT: Home. Title "Photos" top left, round view and Upload buttons top right; "Today" with a 4-column grid of rounded tiles; next day below. Floating pill nav centred above the gesture bar, content scrolling under it. Viewer: rounded photo card on black with a blurred glow of the same photo behind it, a date pill above, a strip of neighbouring photos below.

FORM: pinned by the user's reference. seed: none (pinned) — "A gallery designed to feel like a story, not a folder. Moments organized by time, emotion, and memory — wrapped in a calm, cinematic dark UI." (user's Pinterest reference, 2026-12-12, plus the steer "use neutral colors").

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the verdict, DESIGN.md, and every shipping raster carrying its provenance

## Constraints
- Material conventions on Android: system Back, edge-to-edge insets, 48dp targets, TalkBack labels.
- Keep every existing function: bursts feed, selection actions, upload, viewer actions, search sections, Library tools.
- Another session has uncommitted work in HomeScreen, PhotoScreen, AppShell, SelectionActionBar, ImageCard; edit around it.
