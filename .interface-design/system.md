# Tilevio Design System

## Direction

**Personality:** Artwork-first, quiet, and cinematic. The TV viewer should recognize and open an App with minimal reading and no unnecessary navigation.

**Foundation:** The configurable Wallpaper is the canvas. App artwork supplies the color; Tilevio adds no brand palette or decorative background to the home screen.

**Depth:** Flat at rest. No Tile shadows, permanent frames, or card surfaces. An outline in the Wallpaper foreground communicates remote focus.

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
| `wallpaper-default` | `#1A1A1A` | Charcoal (hue 0°, saturation 0%, lightness 10%), the default Wallpaper |
| `wallpaper-solid` | Any HSL color | Hue 0–359°, saturation and lightness 0–100%, in whole numbers, set by the user |
| `foreground-on-wallpaper` | `#FFFFFF` or `#171717` | Clock, gear, move arrows, Input symbols and names, and empty-Launcher messages: whichever has the higher WCAG contrast with the color of the Wallpaper on screen (an image counts as its average color, an unknown Wallpaper as `wallpaper-default`) |
| `tile-surface` | Transparent | No added color behind App artwork |
| `tile-border-resting` | Transparent | No permanent Tile frame |
| `tile-border-focused` | `foreground-on-wallpaper` | Remote focus indication |
| `tile-border-focus-contrast` | The other of `#FFFFFF` and `#171717` | Inner contrast edge on App artwork close to the outline color |
| `settings-surface-resting` | Transparent | Gear without a permanent container |
| `settings-panel-tint` | White at 8% over the Wallpaper color | Opaque surface over the right third of the Launcher: the previewed Wallpaper while a Wallpaper choice has the focus or a color is being adjusted, else the selected one; an imported image counts as its average color. When text would not be legible, the lightness of the Wallpaper color is lowered first, keeping its hue and saturation. Also the Tile Menu surface |
| `settings-scrim` | Black at 32% opacity | Dims the Launcher while Settings is open |
| `settings-row-focused` | White at 16% opacity | Fill of the Settings row with remote focus; its text stays white |
| `settings-secondary-text` | White at 66% opacity | Row values, the breadcrumb and hints in Settings |
| `settings-divider` | White at 14% opacity | Divider between Wallpaper choices and the import action |
| `control-border-focused` | `foreground-on-wallpaper` | Gear with remote focus (3dp) |

App banners and icons retain their original colors. Do not assign per-App brand colors or place artwork on invented card backgrounds.

### Shape and depth

| Token | Value |
| --- | --- |
| `tile-corner-radius` | 12dp |
| `tile-focus-outline` | 4dp `tile-border-focused` + 2dp `tile-border-focus-contrast` |
| `tile-shadow` | None |
| `tile-resting-frame` | None |
| `control-corner-radius` | 8dp |
| `settings-row-corner-radius` | 12dp |

### Typography

Use the existing Android system sans-serif family; add no font dependency.

| Token | Value | Use |
| --- | --- | --- |
| `clock-style` | 20sp, medium weight, tabular numerals | Top-right clock |
| `home-app-label` | Hidden visually; accessible App name retained | App Tiles |
| `home-input-label` | 16sp, centered, two lines at most, then an ellipsis | Input Tiles |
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
- Show the 4dp `tile-border-focused` outline with its 2dp inner contrast edge on focus and preserve remote activation.

### Input Tile

- An Input has no artwork: center a 32dp HDMI symbol above its name, both in `foreground-on-wallpaper`. This is the only Tile with visible text.
- Keep the 16:9 shape, focus outline and transparent surface of any other Tile.
- The name is the one set in the TV Settings, else the device's, else the port's. Accessibility services announce it.
- Until the first move, Inputs follow the Apps, ordered by port. An Input is moved and hidden like an App, and returns to its place, still hidden if it was, when plugged back in.

### Tile Menu

- A long press on a Tile opens it under the Tile, or above it when there is no room below.
- It lists Move, Hide, Info, in that order, as Settings rows without a value or chevron. An Input has no Info row. The initial focus is on Move.
- Info closes the menu and opens Android's page for the App. There is no Uninstall row: that page does it.

### Header clock

- Show the current local time in the system 12-hour or 24-hour format.
- Update only while the home screen is visible, aligned to minute changes.
- Use no resident service or background polling.

### Settings action

- Show the gear without a permanent card or background.
- Preserve its accessible name and remote activation.
- Draw the gear in `foreground-on-wallpaper`, with an outline of the same color when it has remote focus.

### Settings rows

- Each Settings option is a full-width row of at least 52dp: Wallpaper and Apps show the value below the label, with the chevron centered vertically on the right.
- Settings uses two exceptions to the 4dp spacing base. Leave 2dp between rows and 2dp between the label and its value in the Wallpaper and Apps rows to keep each pair visually grouped.
- The panel takes `settings-panel-tint`. Secondary text, dividers, radio marks and switches use translucent white, never fixed greys, so they stay legible on any tint; the thumb of an "on" switch takes the panel tint.
- Rows have no resting container or border. Remote focus fills the row with `settings-row-focused`; the text stays white.
- A row that opens a deeper level or a system screen (the Default Home request) ends with a chevron, except "Color" in the Wallpaper level, which ends with its radio mark.
- A row that leaves Tilevio for the TV's own settings (TV Settings) ends with a gear instead.

### Wallpaper

- Offer both kinds of Wallpaper: any solid color (`wallpaper-solid`) and an imported image. There are no predefined colors.
- The main level's Wallpaper row shows a small dot of the selected color or image, then the color's hex code or "Custom image". Hex codes are uppercase, in the form `#1A1A1A`.
- The Wallpaper level lists a "Color" row (16:9 swatch of the last saved color, name, hex code, radio mark), then a "Custom image" row with a small preview once an image has been imported, then a divider and an "Import an image…" action, named "Change image…" once an image exists.
- The level opens focused on the selected Wallpaper. Focusing a choice previews it behind the Tiles; OK on "Color" opens the color level, OK on "Custom image" selects and stores it; leaving the level without OK shows the selected Wallpaper again. A successful import selects the image.
- The color level lists three sliders, Hue, Saturation and Lightness, then a swatch with the read-only hex code. It opens focused on Hue, on the last saved color. The Launcher previews the color live.
- A slider is a Settings row: name and value above an 8dp track of the colors it leads to, with a 16dp white thumb edged in `#171717`. The Hue track always shows vivid colors, so that it stays readable for a grey. Left and Right change the value by 1, then faster and faster while held, so that the whole hue range takes about four seconds. They stop at both ends and never move the focus.
- OK on any slider saves the whole color; Back discards it. Both return to "Color" in the Wallpaper level. Home closes Settings and discards it. The last saved color, hue of a grey included, is kept while an image is selected.
- Do not bundle or impose the landscape from the visual reference.
- Keep essential text and focus indicators legible over the Wallpaper on screen, previewed or selected: what is drawn directly on it takes `foreground-on-wallpaper`.
- On the Settings panel and the Tile Menu, focused row included, white text reaches a contrast of 4.5:1 and `settings-secondary-text` 3:1. Surfaces that already pass keep the plain tint. The dimmed content of hidden rows is exempt: it is pale on purpose, and "Hidden" and the switch also tell the state.

### Apps

- Show the count of Hidden Apps and hidden Inputs on the Apps row in Settings, or "All visible" when there are none.
- Open a scrollable Apps level in the same panel, in Launcher order, connected Inputs included. Each App or Input is a Settings row: icon (the white HDMI symbol for an Input), name, a "Shown" or "Hidden" value and a switch, on while it is shown. Dim the row's content, not its focus fill, when it is hidden.
- OK toggles the App or Input at once; its Tile appears or disappears behind the panel. Back returns focus to the Apps row with the updated count.
- When the focused App or Input goes away, the nearest row takes the focus.

### Default Home and version

- Place the Default Home action after Apps, only while Tilevio is not the Default Home, and pin the version in small text at the bottom of the main level.
- On opening Settings, focus the Default Home action if Tilevio still needs to become the Default Home, otherwise the Wallpaper row. Show no confirmation once Tilevio is the Default Home.

## Motion and Resource Use

- Add no decorative Tile animations or animated Wallpaper.
- Preserve lazy grid rendering and bound decoded artwork dimensions.
- Add no image-loading library, resident service, or unrelated background work.

## Decisions

- 2026-10-27: Adopted the five-column, banner-led home screen and restrained clock/Settings header from the validated design discussion. Full product and testing contract: GitHub issue #14.
- 2026-11-07. Settings opens as a two-level panel on the right of the Launcher using `settings-panel-surface`. The Launcher stays visible under `settings-scrim`, so Wallpaper and App visibility changes appear immediately. The main level holds the Wallpaper choices, the Apps entry, the Default Home line and the version. The Apps level controls App visibility. Remote focus stays inside the panel and uses a white outline. A check mark identifies the active Wallpaper. Back from Apps returns to the main level. Back from the main level or Home from either level closes Settings and returns focus to the gear.
- 2026-12-11. Settings rows become a plain list (variant A of the `prototype/settings-panel` prototype): no resting container or border, a translucent white fill under the remote focus. The main level lists Wallpaper and Apps, then the Default Home action only when needed; the "Default home active" confirmation is removed. Wallpaper gets its own level with a live preview of the focused choice. Back goes up one level and focuses the row that opened it. Full contract: GitHub issues #46 and #48.
- 2026-12-12. The Settings panel surface follows the Wallpaper on screen (`settings-panel-tint`, replacing the fixed `settings-panel-surface`). An imported image's average color is derived once from its bounded decoded bitmap, off the main thread, with no image library. Full contract: GitHub issues #46 and #50.
- 2026-12-12. The main level gains a TV Settings row after Apps that starts the TV's system settings; it ends with an outward arrow, not a chevron, since it leaves Tilevio. When no activity handles it, the usual message appears. Full contract: GitHub issues #46 and #51.
- 2026-12-27. A gear replaces the outward arrow for TV Settings. Wallpaper and Apps keep their chevrons and place values below labels so long translations leave room for the full label.
- 2026-12-30. What is drawn directly on the Wallpaper turns `#171717` when that contrasts more than white with the Wallpaper's color, and the Tile focus outline swaps its two colors with it. The panel tint keeps the Wallpaper's hue but gets darker when its text would not be legible; text and marks inside the panel stay white. The four solid Wallpapers look as before. Full contract: GitHub issues #99 and #100.
- 2026-12-30. The solid Wallpaper becomes any HSL color, set with three sliders in a third Settings level below Wallpaper; the four named colors are removed. The hue, saturation and lightness are stored rather than the RGB result, so that a grey keeps its hue. A color being adjusted is only a preview until OK. Full contract: GitHub issues #99 and #101.
- 2027-01-01. The Tile Menu gains a third row, Info, below Move and Hide, so that the known rows keep their place. When Android's page cannot open, the usual message appears. Full contract: GitHub issues #117 and #118.
- 2027-01-01. Each device connected by HDMI, an Input, gets a Tile in the same grid as the Apps, with a symbol and a visible name since it has no artwork. Ports with nothing connected show no Tile. Full contract: GitHub issues #117 and #121.
- 2027-01-01. Inputs are moved and hidden from the Tile Menu like Apps, without an Info row, and the Apps level of Settings lists them under its current name. Full contract: GitHub issues #117 and #122.
