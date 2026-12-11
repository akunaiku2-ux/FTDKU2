---
name: compose-material3-ui
description: Jetpack Compose + Material 3 Expressive UI rules for the Teldrive native app - five-tab navigation, @Immutable state, collectAsStateWithLifecycle, Paging 3 lazy lists with stable keys, edge-to-edge, bottom sheets, and the Mahmud-style visual system. Use when building or changing any Compose UI.
---

# Compose + Material 3 Expressive UI — Teldrive Native

## Visual system (Mahmud-style parity)

- **Color**: dynamic Monet color scheme on API 31+, hand-tuned fallback palette
  (deep teal primary / warm amber secondary / violet tertiary, neutral surfaces with
  subtle tonal elevation). Define in `ui/theme/Color.kt`, wire through `ColorScheme`.
- **Type**: `Typography` with expressive display/title/body scale (tight display
  tracking, large rounded titles).
- **Shapes**: `Shapes` with extra-large top-rounded sheets (28dp), pill buttons
  (28dp), 20dp cards. Expressive motion: use `animateContentSize()`,
  `spring()`-based `Animatable` for tab indicator and FAB morphs.
- **Edge-to-edge** everywhere (`enableEdgeToEdge()`), content padded with
  `WindowInsets.systemBars`, transparent bars.

## Structure

- **5-tab Bottom Navigation**: `Home`, `Files`, `Gallery`, `Transfers`, `Settings`.
  Each tab keeps its own `NavController` back stack (saveable). Selected tab uses a
  pill indicator + filled icon.
- **Top app bar** (per-tab): active workspace chip (opens account switcher sheet),
  global search entry, and the social-media-style **account avatar pill**.
- **Speed-Dial FAB** on `Files`: `Upload Files`, `New Folder`, `Download URL / Torrent /
  Magnet`.
- **File actions** = ModalBottomSheet with Preview/Download/Open With/Share Link/Rename/
  Move/Info/Favorite/Archive/Delete rows.

## State & performance rules

- All composables receiving lambdas/state must see stable types: `@Immutable` UI models,
  `List` not `LazyListScope` hacks, `key = { it.id }` on every `LazyColumn`/`LazyVerticalGrid`.
- Collect flows with `collectAsStateWithLifecycle()` (never `collectAsState` for
  lifecycle-aware data).
- **Paging 3** for any directory listing: `PagingSource` over cursor pagination
  (`/api/v1/files` `nextCursor`), `cachedIn(viewModelScope)`,
  `collectAsLazyPagingItems()`. Never load 50k rows into memory.
- Thumbnails via **Coil 3** with an authenticated `OkHttpClient` factory; gallery uses
  date-sectioned `LazyColumn` with sticky headers.

## Interaction parity (Media3 player & viewers)

- Player: fullscreen + PiP, gesture zones (left = brightness, right = volume,
  horizontal = seek with preview scrub), speed menu, audio/subtitle track picker,
  Media3 `MediaSession` notification for background audio.
- Viewers: `PdfRenderer` pager, text/code/Markdown with monospace toggle, ZIP file-tree
  browser. All native — **zero WebView** (hard rule, CI-enforced).

## Testing hooks

- Tag key nodes with `Modifier.testTag(...)` (`tab_home`, `tab_files`, …,
  `switcher_sheet`, `fab_upload`, `login_phone_field`).
- Keep screens preview-free of Android context; inject data via ViewModel state so
  `createComposeRule()` tests can render with fake state.
