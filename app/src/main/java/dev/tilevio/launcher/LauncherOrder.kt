package dev.tilevio.launcher

import android.content.Context

/** The Launcher order: the ids of the Tiles in the order the user set, empty until the first move. */
interface LauncherOrderStore {
    val tileIds: List<String>

    fun store(tileIds: List<String>)
}

class SharedPreferencesLauncherOrderStore(context: Context) : LauncherOrderStore {
    private val preferences = context.getSharedPreferences("launcher-order", Context.MODE_PRIVATE)

    override val tileIds: List<String>
        get() = preferences.getString(PACKAGE_NAMES, null)?.split(SEPARATOR).orEmpty()

    override fun store(tileIds: List<String>) {
        // A string set would not keep the order; a Tile id never contains a line break.
        preferences.edit().putString(PACKAGE_NAMES, tileIds.joinToString(SEPARATOR)).apply()
    }

    private companion object {
        const val PACKAGE_NAMES = "package-names"
        const val SEPARATOR = "\n"
    }
}
