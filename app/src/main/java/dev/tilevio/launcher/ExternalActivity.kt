package dev.tilevio.launcher

import android.content.ActivityNotFoundException

/**
 * Opens an activity outside Tilevio with [start], and returns whether Android accepted. Everything that leaves Tilevio
 * goes through here, so that a refusal never crashes the Launcher.
 */
internal fun openExternally(start: () -> Unit): Boolean = try {
    start()
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
