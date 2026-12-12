# BigShelf for Android

Native Android client for BigShelf, written in Kotlin with Jetpack Compose. It talks to the
same Rust API as the React app in `../core/frontend`. The API connects both clients to the private vision service. Its components and Phosphor icons
started as ports of the web ones, but the look is now its own: minimal, true black, set in Inter.

## Run it

1. Open the `android/` folder in a recent Android Studio (Meerkat or newer), or use the Gradle wrapper.
2. Point the app at your backend. The default is `http://10.0.2.2:8000`, which is the host
   machine as seen from the emulator (`docker compose up` exposes the API on port 8000).
   ```sh
   ./gradlew installDebug -Pbigshelf.apiUrl=https://photos.example.com
   ```
   You can also set `bigshelf.apiUrl` in `gradle.properties` or `~/.gradle/gradle.properties`.
3. Sign in with an existing account, or create one from the Sign Up link.

Requires JDK 17+. minSdk 26, targetSdk 35.

## Design system

The Android look deliberately differs from the web app: true-black background, near-monochrome
greys with purple kept only as the accent, white primary buttons, borderless icon buttons and tabs,
rounder corners, a labeled bottom bar, and Inter (bundled in `res/font`) everywhere. The Photos
tab defaults to a date-grouped timeline with an optional Instagram-style burst feed; search results
use an Explore-style mosaic and each person opens as an Instagram-style profile.
Token names still follow the web's, so the tables below show where each piece came from.

| Web | Android |
| :-- | :-- |
| `@theme` colours (`--color-*`) | `ui/theme/Color.kt` → `BsColors` |
| `--text-*`, `--font-weight-*` | `ui/theme/Type.kt` → `BsText`, `BsWeight` |
| `--radius-*` / Tailwind `rounded-*` | `ui/theme/Shape.kt` → `BsShapes` |
| `@phosphor-icons/react` | `ui/theme/Icons.kt` → `BsIcons` (`com.adamglin:phosphor-icon`) |
| `font-mono` | `MonoFamily` |
| `button:active { scale(0.96) }` | `Modifier.pressScale` / `bsClickable` |

| Web component | Compose port |
| :-- | :-- |
| `Button.tsx` (primary / secondary / ghost, loading) | `BsButton` |
| header icon buttons (`p-2 bg-surface border rounded-lg`) | `BsIconButton` |
| `Input.tsx`, `Field.tsx` (password eye, hint) | `BsInput`, `BsField` |
| `SearchBar.tsx` | `BsSearchBar` |
| `CustomModal.tsx` | `BsModal` (+ `ConfirmModal` in place of `window.confirm`) |
| `ui/Tabs.tsx`, `ui/Switch.tsx`, `ui/Progress.tsx`, `ui/EmptyState.tsx` | `BsTabs`, `BsSwitch`, `BsProgress`, `EmptyState` |
| sonner `<Toaster>` (compact, top-center) | `Toaster` + `toast.success/error/info` |
| `image-card.tsx`, `face-tile.tsx`, `images-grid.tsx` | `ImageCard`, `FaceTile`, `ImagesGrid` |
| `SelectionActionBar.tsx`, `UploadProgressModal.tsx` | same names under `ui/shell/` |
| `sidebar.tsx` | bottom nav in `AppShell` + the Library tab (`ui/shell/Library.kt`) |

The same rules apply as on the web (see `../AGENTS.MD`): use the shared components as they
are, take colours only from `BsColors`, keep icons at 12 / 14 / 16 / 20 / 24 / 32 dp, page
titles `BsText.Lg` semibold, panel headers `BsText.Sm` medium, and no bold.

Where the phone has no hover, a few hover-only details are adapted for touch:

- Photo tiles show their selection circle once a selection is active, and a long press
  starts a selection.
- Face tiles always show their name caption.
- The upload drop zone opens the system photo picker.
- Images shared from another app (Gallery, Photos, Files) via the share sheet are uploaded.

## What's in the app

- Sign in / sign up, with the session kept across restarts through the `refresh_token`
  cookie, like the web.
- Home timeline with month headers, a remembered All photos / Feed switch, infinite scroll, text search and the "show AI images"
  setting. Uploads go through the same presigned flow as the web, with the progress box.
- Labeled bottom navigation (Photos, Search, Upload, People, Library) saves section state when
  switching tabs. Library groups albums, sharing, Archive and Bin first, then storage/import,
  tidy-up tools, creation tools, advanced pipelines and account settings.
- Search tab: albums with sub-albums, places (named by the phone's Geocoder) and a map of
  where photos were taken (OpenStreetMap via osmdroid, no API key), events and trips grouped
  by time and distance from home, colour chips, Best shots (bursts with the best frame marked,
  keep best with Undo) and Unorganized (in no album, not a favourite). Typing matches
  people, albums, places and colours by name, plus photos by content, file name and tagged
  person. Places, events and map areas can be saved as albums that fill themselves, and a
  new album can be filled from a date range and/or a place. The image button searches by a
  picked photo instead (reverse image search).
- Photo viewer: swipe between photos (the bars stay put, a tap hides them), pinch or
  double-tap to zoom, swipe down to close and up for Info, plus favourite, mark as AI, rotate,
  download and delete; More holds crop to 3:4 (drag the window) and split, and videos open in
  Framer. Info shows the file, camera and exposure, where it was taken (with a link to the
  map), the faces and similar photos. Tapping a face tags it, changes or removes its tag, or
  forgets it; a photo with no detected face can be tagged as a whole.
- Location: uploads ask for media location access, since Android strips GPS from picked
  photos without it. The backend reads GPS and camera details at upload; photos uploaded
  before that have none, because the stored originals were re-encoded without metadata.
- People: the People, Detected Faces and Untagged Photos tabs, a person page with rename,
  download all and merge, and face groups with tag, merge and forget. Detected Faces can
  cluster faces into existing people, and Select picks groups to merge or forget together.
- Bin (restore, delete permanently, empty Bin), Archive folders, Settings
  (AI images, archive on download from any download button, Triptych and Triplets options,
  skipped people).
- Framer: pick a video (or open one from the viewer), extract its best frames, select and
  save them to the library, or Quick extract to do both. Long-press a frame for its score
  breakdown and a rule-of-thirds grid.
- Triplets and Composer: one set at a time with Download and Next, a person filter,
  Skip person, and Composer's copyable outfit-swap prompt.
- Manual uploads run through a persistent queue and skip files already in the library.
- Storage (Library) shows bytes used and item counts for Library, Archive and Bin.
- Sharing: Share in the selection bar makes a public link to the selected photos, and an album's
  Share button makes one to the album, adds people by username or email (they can add and
  upload their own photos to it) or lets a member leave. Library > Sharing lists albums
  shared with you and your links, to share again or revoke. Links open on the web app at
  `/s/<token>`, so they point at `bigshelf.apiUrl` and only work where the web app is served
  from the same origin (as in production behind Caddy).
- Rating rotates to landscape while open and fits both comparison photos within the available height.
- A selection bar that takes the bottom nav's place while photos are selected: add to album
  (by full album path), untag, download, archive or unarchive, move to Bin; inside an album,
  move, copy or remove. Archive, Bin and Remove offer Undo, and while selecting, a month
  header's circle selects the whole month.
- Pipelines (run, progress, run detail with step logs - polled),
  Duplicates (one pair at a time, keep / keep both / pick the best, undo) and Organize
  (review buckets, select / download all, reprocess failed).

## Layout

```
app/src/main/java/com/bigshelf/app/
  data/      Api (OkHttp + kotlinx.serialization), models, cookie jar, view settings, downloads
  state/     ports of the zustand stores (auth, selection, upload) + a tiny query/refetch helper
  ui/theme/  design tokens
  ui/components/  shared component library
  ui/photos/ grid, tiles
  ui/shell/  app shell: bottom nav, Library tab, selection bar, upload progress
  ui/screens/ pages
```

## Web parity (through web commit `0cc7132`)

- Library now includes Wardrobe (automatically fashion-tagged photos).
- Detected Faces loads every page and offers Tag all: type or pick a profile, skip, forget,
  and view the group's photos for context. Suggestions use both face and photo context.
- Renaming a profile to an existing name follows the surviving merged profile. Merge search
  focuses automatically, and deleting from a nested photo viewer returns to its source screen.
- Triplets prepares the visible set plus four more sequentially, bounds its cache, offers
  retry, and uses compact match controls and a readable photos-per-set picker. Sets may
  contain faceless photos when face matching is off; the shared server handles top-ranked
  selection, minimum set sizes, solo filtering and exposure balancing.
- Organize hides the bottom navigation and keeps an explicit exit. Rotation and autosplit
  improvements run on the shared server; no model weights are bundled in the APK.

Validation: `./gradlew :app:assembleDebug :app:testDebugUnitTest`. A push to `main` runs
release tests and publishes a versioned production APK through the existing release workflow.

## Browsing performance

The default All photos view skips burst discovery; Feed loads burst membership only while open.
Grid thumbnail prefetch is limited to the next 12 photos, decodes at 480px, and cancels requests
when the viewport or screen changes. Paging deduplicates IDs with a set, and queries cancel their
coroutine work when their keys or screens leave composition. Larger touch targets and selected-tab
semantics apply to the shared segmented controls.

Design references: [Google Photos collections](https://support.google.com/photos/thread/289829291/introducing-the-collections-view-find-what-you-need-faster?hl=en)
for grouping library destinations, and [Pinterest discovery](https://help.pinterest.com/en/article/discover-ideas-on-pinterest)
for keeping visual discovery near search. Existing swipeable posts and mosaic results remain in place.

## App updates

A normal launcher start checks the latest GitHub release without blocking sign-in. Choose
**Install** to download it, or **Later** to skip this launch. Android may ask you to allow
BigShelf to install apps and confirm the update. Installation restarts the app. Share intents
skip the launch prompt. On Android 12 and later, the existing periodic updater also checks
on unmetered networks when installation is allowed.

The release workflow publishes both APK names and, when smaller, a
`bigshelf-from-v<previous-version>.delta` asset. It reuses unchanged ZIP entry bytes from
the previous signed APK. The app checks GitHub's SHA-256 digests and the installed APK's
hash. Skipped versions, mismatched bases and failed patches fall back to the full APK.
Android still checks the package and signing identity. Test an upgrade with two builds
signed by the same key. A local debug build usually has a different key from CI.

To measure a patch locally, run
`python3 .github/scripts/apk_delta.py previous.apk current.apk update.delta`
with a fresh output path. No patch is written if it would be as large as the APK.
