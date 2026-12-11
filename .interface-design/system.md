# Tilevio Design System

## Direction

**Personality:** Artwork-first, quiet, and cinematic. The TV viewer should recognize and open an App with minimal reading and no unnecessary navigation.

**Foundation:** The configurable Wallpaper is the canvas. App artwork supplies the color; Tilevio adds no brand palette or decorative background to the home screen.

**Depth:** Flat at rest. No Tile shadows, permanent frames, or card surfaces. A white outline communicates remote focus.

**Signature:** Android TV App banners fill borderless 16:9 Tiles directly, with the original App icon as an undistorted fallback.

## Tokens

### Spacing

Base: 4dp

| Token | Value | Use |
| --- | --- | --- |
| `space-micro` | 4dp | Small optical adjustments |
| `space-inline` | 8dp | Compact inline gaps |
| `space-control` | 12dp | Control-internal spacing |
| `space-component` | 16dp | Component padding |
| `space-header` | 24dp | Header outer padding |
| `space-grid-gutter` | 24dp | Horizontal and vertical Tile gaps |
| `space-grid-margin` | 32dp | Minimum grid outer margin |

### Color

| Token | Value | Use |
| --- | --- | --- |
| `wallpaper-default` | `#1A1A1A` | Charcoal, the default Wallpaper; user-configurable |
| `wallpaper-solid` | `#1A1A1A`, `#14223A`, `#14291E`, `#2B1830` | Charcoal, Ink blue, Forest green and Aubergine, in that order |
| `foreground-on-wallpaper` | `#FFFFFF` | Clock and essential home-screen text |
| `tile-surface` | Transparent | No added color behind App artwork |
| `tile-border-resting` | Transparent | No permanent Tile frame |
| `tile-border-focused` | `#FFFFFF` | Remote focus indication |
| `tile-border-focus-contrast` | `#171717` | Inner contrast edge on light App artwork |
| `settings-surface-resting` | Transparent | Gear without a permanent container |
| `settings-panel-surface` | `#171717` | Opaque surface over the right third of the Launcher |
| `settings-scrim` | Black at 32% opacity | Dims the Launcher while Settings is open |
| `control-surface` | `#292929` | Settings option and action container |
| `control-border-resting` | `#666666` | Settings control at rest (1dp) |
| `control-border-focused` | `#FFFFFF` | Settings control with remote focus (3dp) |

App banners and icons retain their original colors. Do not assign per-App brand colors or place artwork on invented card backgrounds.

### Shape and depth

| Token | Value |
| --- | --- |
| `tile-corner-radius` | 12dp |
| `tile-focus-outline` | 4dp white + 2dp inner contrast edge |
| `tile-shadow` | None |
| `tile-resting-frame` | None |
| `control-corner-radius` | 8dp |

### Typography

Use the existing Android system sans-serif family; add no font dependency.

| Token | Value | Use |
| --- | --- | --- |
| `clock-style` | 20sp, medium weight, tabular numerals | Top-right clock |
| `home-app-label` | Hidden visually; accessible App name retained | Tiles |
| `home-title` | None | No "App" heading |

The clock follows the device's 12-hour or 24-hour preference and displays no seconds.

## Layout

- Use exactly five grid columns on TV screens.
- Derive Tile width from the available width; every Tile has a 16:9 layout box.
- Center the grid in the home-screen body rather than attaching it directly below the header.
- Preserve regular 24dp gutters and at least 32dp outer margins.
- Keep the final row incomplete when necessary; never stretch Tiles to fill it.
- Add vertically scrollable rows for larger catalogs without shrinking Tiles.
- Place only the clock and Settings action at the top right. The clock is not focusable.

## Component Patterns

### App Tile

- Prefer the App's Android TV banner.
- Fit artwork without stretching or cropping. Native 16:9 banners fill the Tile.
- If no banner exists, center the original icon with transparent space around it.
- Clip artwork to the Tile's rounded shape, without internal artwork padding.
- Add no background, shadow, visible resting border, or visible App label.
- Keep the App name as the accessibility description.
- Show a 4dp white outline with a 2dp anthracite inner contrast edge on focus and preserve remote activation.

### Header clock

- Show the current local time in the system 12-hour or 24-hour format.
- Update only while the home screen is visible, aligned to minute changes.
- Use no resident service or background polling.

### Settings action

- Show the gear without a permanent card or background.
- Preserve its accessible name and remote activation.
- Show the white outline when the gear has remote focus.

### Wallpaper

- Offer both kinds of Wallpaper: the solid colors listed in `wallpaper-solid` and an imported image.
- Show the four colors (Charcoal, Ink blue, Forest green, Aubergine) and the image option in one row of thumbnails, with the focused name below.
- Mark the active Wallpaper with a check mark. Use the white outline for remote focus.
- Show the active image in the image thumbnail. Show a photo icon when a solid color is active.
- Do not bundle or impose the landscape from the visual reference.
- Keep essential text and focus indicators legible over the selected Wallpaper.

### Apps

- Show the Hidden App count on the Apps entry in Settings.
- Open a scrollable Apps level in the same panel, in Launcher order. Each row shows the App icon, name and an eye for visibility. Dim the content and cross out the eye for Hidden Apps.
- Keep the white focus outline at full opacity. Back returns focus to the Apps entry.

### Default Home and version

- Place Default Home after Apps and pin the version in small text at the bottom of the main level.
- On opening Settings, focus the activation action if Tilevio still needs to become the Default Home. With Default Home active, focus the selected Wallpaper thumbnail and show a confirmation with a check mark. Remote navigation skips the confirmation.

## Motion and Resource Use

- Add no decorative Tile animations or animated Wallpaper.
- Preserve lazy grid rendering and bound decoded artwork dimensions.
- Add no image-loading library, resident service, or unrelated background work.

## Decisions

- 2026-10-27: Adopted the five-column, banner-led home screen and restrained clock/Settings header from the validated design discussion. Full product and testing contract: GitHub issue #14.
- 2026-11-07. Settings opens as a two-level panel on the right of the Launcher using `settings-panel-surface`. The Launcher stays visible under `settings-scrim`, so Wallpaper and App visibility changes appear immediately. The main level holds the Wallpaper choices, the Apps entry, the Default Home line and the version. The Apps level controls App visibility. Remote focus stays inside the panel and uses a white outline. A check mark identifies the active Wallpaper. Back from Apps returns to the main level. Back from the main level or Home from either level closes Settings and returns focus to the gear.
