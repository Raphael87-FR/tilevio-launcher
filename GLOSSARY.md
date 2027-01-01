# Tilevio Launcher

Tilevio Launcher is a minimalist TV home screen focused on opening installed apps. Its on-device display name is Tilevio.

## Language

**Launcher**:
The TV home screen from which the user opens apps.
_Avoid_: launcher app

**Default Home**:
The Launcher that the TV opens when the user presses the Home button. Tilevio offers to become the Default Home on first launch and from settings.
_Avoid_: home role, default launcher

**App**:
An app installed on the TV that the user can open from the Launcher.
_Avoid_: application

**Hidden App**:
An installed App whose Tile is intentionally omitted from the main screen. It remains available in settings to be shown again. An Input can be hidden in the same way, and stays hidden after being unplugged and plugged back in.

**Input**:
A device connected to one of the TV's HDMI ports, on or in standby, that the user can open from the Launcher. An Input is not an App. Another device plugged into the same port takes its place.
_Avoid_: source, HDMI device

**Tile**:
The visual representation of an App or an Input in the Launcher. An App's Tile displays its Android TV banner when available and its original icon otherwise; an Input's Tile displays an HDMI symbol and its name.
_Avoid_: vignette

**Launcher order**:
The order of the Tiles, set by moving them from the Tile Menu. Until the first move, Apps come first, alphabetically, then the Inputs by port; a newly installed App or newly connected Input joins the end, and a hidden Tile keeps its place. An Input that was arranged also keeps its place while unplugged; an uninstalled App loses its own.
_Avoid_: custom order, sort order

**Tile Menu**:
The small menu that a long press on a Tile opens under it, with Move and Hide, then Info for an App only. Info opens Android's own page for the App, where it can be uninstalled or stopped.
_Avoid_: context menu

**Settings**:
The panel opened over the right side of the Launcher, from which the user chooses the Wallpaper, which Apps and Inputs are hidden, and the Default Home, or opens the TV's own system settings ("TV Settings"). The Launcher stays visible behind it.
_Avoid_: settings screen, settings menu

**Wallpaper**:
A static image or solid color chosen by the user and displayed behind the Tiles.
_Avoid_: animated background
