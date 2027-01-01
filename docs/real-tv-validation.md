# Real-TV validation checklist

Use this checklist with the signed release APK on a physical Android TV or Google TV device. Record observable results, not numerical performance benchmarks. A check passes only when its expected result occurs; record any failure. A known unresolved failure blocks publication until it is fixed and the affected checks pass again.

Device and manufacturer:

Android version:

APK version and commit:

Date and tester:

Use only the TV remote unless a step explicitly asks for ADB or another device. Record **Pass**, **Fail**, or **Not run**, and add an observable result for every row.

| Check | Steps | Expected result | Result and observations |
| --- | --- | --- | --- |
| HOME selection | Open Tilevio settings and activate default home. Accept the system HOME request, then press HOME from another App. | Android offers Tilevio as a HOME choice; pressing HOME opens Tilevio with the expected Wallpaper, visible Tiles, and usable focus. | |
| HOME replacement | In Android settings, select the previous home screen, press HOME, then select Tilevio again and press HOME. | Each selected home screen opens. Tilevio can replace and be replaced by another HOME without errors or repeated prompts. | |
| Manufacturer settings fallback | On a device where the role request does not complete HOME selection, use Tilevio's default-home action and the manufacturer or Android home-screen settings route. | A usable settings route opens, and Tilevio can be selected as HOME. Record the manufacturer-specific path used. | |
| Reboot | Configure a solid or imported Wallpaper, hide at least one App and move a Tile. Reboot the TV and allow startup to finish. | Tilevio opens as HOME. The chosen Wallpaper, Hidden App state and Launcher order persist, the App grid is usable, and no crash or configuration reset occurs. | |
| Sleep/wake | While Tilevio is displayed, put the TV to sleep with the remote, then wake it. Repeat while another App is open, then press HOME. | Tilevio remains usable after waking and after returning HOME, with the expected Wallpaper, Tiles, and focus. | |
| Process recreation | Note the Wallpaper, Hidden App state, and focused Tile. Run `adb shell am force-stop dev.tilevio.launcher`, then press HOME to recreate the process. | Tilevio restarts without a crash or blank screen. Wallpaper and visibility settings persist; cold-launch focus starts on the first visible App. | |
| USB removal after Wallpaper import | Import an image from USB storage as the Wallpaper and confirm it appears. Remove the USB storage safely, return HOME, then reboot the TV. | The imported Wallpaper remains visible after USB removal and reboot, without an error or blank background. | |
| Focus outline on every Wallpaper | Sit at viewing distance. With a dark, a mid-tone and a light Wallpaper in turn (set them with the color sliders), move the focus across several Tiles and to the gear, then lift a Tile. | On each Wallpaper, the focused Tile or gear is recognizable at a glance, and the clock, gear and move arrows are legible. | |
| Held key on a color slider | With the TV's own remote, open the color sliders and hold Right, then Left, on Hue, Saturation and Lightness. Release part-way to aim for a color, then adjust it with single presses. | The value moves faster and faster, crosses the whole hue range in about four seconds and stops at both ends with the focus still on the slider. It stops as soon as the key is released, holding feels controllable, and each single press changes the value by 1. | |
| Remote-only navigation | Disconnect or avoid touch and mouse input. Using only direction keys, OK, Back, and HOME, open settings, change a Wallpaper, hide and show an App, return to the grid, and open an App. | Every control and Tile is reachable. Focus remains visible and never becomes stranded; Back closes settings and does nothing on the HOME grid. | |
| App installation while in use | Keep Tilevio in use, install a new launchable App, then return to Tilevio. | The new App appears once, at the end of the grid, without reordering the other Tiles; the grid refreshes without a crash, and a valid Tile retains focus. | |
| Move a Tile | Long-press OK on a Tile and choose Move. Move it with each direction key, including past the grid's ends, and press OK. Move another Tile, then press Back; move a third, then press HOME. Hide an App placed between moved Tiles, then show it again from Settings. | The lifted Tile is slightly enlarged, keeps its focus outline, shows arrows on both sides and a hint at the bottom. Left and right move it by one place, up and down by one row, and it stops at the grid's ends. OK keeps the new place; Back and HOME restore the previous order. The Hidden App comes back at its former place, and the Settings Apps level lists Apps in the same order as the grid. | |
| Info | Long-press OK on a Tile in the top row, then on one in the bottom row, and choose Info each time. Press Back without changing anything. Open Info again on an App that can be removed and uninstall it, then return to Tilevio. | The menu lists Move, Hide, Info and fits on screen. Info opens Android's page for that App. Back in Tilevio, the menu is closed and the same Tile has the focus; after the uninstall, the Tile is gone and the nearest Tile has the focus. | |
| Open an Input | Check that nothing is playing. With devices connected to at least two HDMI ports, press OK on each Input's Tile, then press HOME. | Each connected device has one Tile, after the Apps and ordered by port; ports with nothing connected have none. OK shows that device's picture. HOME returns to Tilevio with the focus on the same Tile. | |
| Input name | Compare each Input's Tile with the TV's own input list. Rename an input in the TV Settings, then return to Tilevio. | The Tile shows the device's name, or the port's when the device has none, then the new name after the rename. It is legible on a dark and on a light Wallpaper. | |
| Input in standby | With Tilevio displayed, turn a connected device off to standby, then on again. | Its Tile keeps its place and its name throughout. | |
| Unplug and replug an Input | With Tilevio displayed, focus an Input's Tile and unplug its HDMI cable. Plug it back in and wait a few seconds. | The Tile disappears and the nearest Tile gets the focus. Once plugged back in, the Tile returns with the device's name, without moving the focus. | |
| No HDMI input | On a TV box without HDMI inputs, open Tilevio. | Only Apps are shown, without any message or error. | |
| App removal while in use | Open or focus an installed App, remove it through Android's normal App management, then return to Tilevio. | The removed App disappears, its hidden-state controls disappear, focus moves to a valid nearby Tile, and the Launcher remains usable. | |
| Absence of resident background work | With Tilevio configured, leave it idle, open another App, then inspect services with `adb shell dumpsys activity services dev.tilevio.launcher` and recent logs with `adb logcat -d`. Repeat the service inspection after reboot and HOME use. | No Tilevio foreground or background service is registered, no boot-started service appears, and no repeating Tilevio task or log activity continues while another App is in use. Package-change handling does not leave a service running. | |

If the manufacturer fallback cannot be triggered on the available hardware, record exactly how HOME selection was exercised and leave that row **Not run** until suitable hardware is available; do not mark an untested row as passed.
