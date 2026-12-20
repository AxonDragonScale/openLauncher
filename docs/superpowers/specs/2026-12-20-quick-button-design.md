# Quick Button Design

Date: 2026-12-20
Status: Approved

## Intent & Why

Users coming from Niagara Launcher requested a floating corner button (equivalent to the Niagara Button) on the Home screen that triggers a quick action on tap—such as opening a frequent app or locking the screen—and a second action on swipe-up, such as Google/web search.

## Chosen Approach

**Independent floating toggleable button** (`showQuickButton`, off by default), configured from `Settings → Navigation & Search → Gestures → Quick button` or directly via long-press on the button itself.

### Rejected Alternative

- **Fourth `BottomBarMode` option**: Rejected because replacing the bottom pill prevents users from using the Quick button alongside the Search or Gemini bar.

## Layout & Visuals

- Circular `52.dp` button matching the existing drawer Search FAB style (`Color(0xBB1C1C1E)`, `1.dp` border at `HomeTextColor.copy(alpha = 0.22f)`).
- Anchored in the thumb corner at the top of Home's bottom stack (above Quick Chips, Media Widget, and Bottom Bar when active) so it never overlaps them and follows Home's GPU `graphicsLayer` transitions.
- Always uses `64.dp` horizontal edge padding (matching the drawer Search FAB) so the entire button clears the alphabet rail's edge touch zone even when `showAlphabetOnHome` is disabled.
- Follows `leftHandMode` (bottom-left when enabled, bottom-right otherwise).
- Shows the **Tap** action's icon (or `AppIcon` respecting icon packs for apps); falls back to the **Swipe up** action's icon when Tap is `None`. Highlights white when showing an active Torch toggle and subtly highlights when showing Hub with unread notifications.

## Gestures & Isolation

- **Tap**: Executes the configured Tap action (default: **Search**).
- **Swipe up**: Executes the configured Swipe up action (default: **Web search**). Smoothly lifts vertically via `graphicsLayer { translationY }` with zero recompositions and triggers a light haptic tick upon crossing the trigger threshold.
- **Long-press**: Opens the Quick button configuration sheet directly from Home.
- Consumes initial pointer-down and drag events so Home's global swipe-up-to-Search and double-tap-to-lock never fire when interacting with the button.

## Action Set (`QuickButtonAction`)

- `None`, `Search`, `WebSearch`, `Assistant`, `LockScreen` (API 28+, reuses `ScreenLockAccessibilityService`), `AllApps`, `Timeline`, `Hub`, `Torch`, `AddTodo`, `Settings`, or `LaunchApp(appKey)`.
- **Private Space**: Excluded from pickers, rejected by ViewModel setters, and never persisted to DataStore or backups.
- **Web search**: Uses Google Search (`ACTION_WEB_SEARCH` / `GLOBAL_SEARCH`) when `WebSearchEngine.GOOGLE` is selected and installed, otherwise opens the configured search engine's home URL.

## Settings, Permissions & Backup

- Single **Quick button** row under `Navigation & Search → Gestures` showing `Off` or a compact summary of both gestures.
- Missing Accessibility permission surfaces the existing disclosure dialog and attention dot when `LockScreen` is assigned on API 28+.
- Missing Notification Access surfaces the existing prompt when `Hub` is assigned.
- Included in backups: `show_quick_button` flag in `BackupSetting.all`, and `quick_button_tap_action` / `quick_button_swipe_up_action` in `LauncherBackup` & `BackupMapping` with portable profile remapping (`personal` / `work`).

## Localization

Strings added in all four supported locales: `en`, `it`, `es`, and `pt-rBR`.
