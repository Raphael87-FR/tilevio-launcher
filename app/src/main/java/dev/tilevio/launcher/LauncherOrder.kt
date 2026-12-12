package dev.tilevio.launcher

import android.content.Context

/** The Launcher order: package names in the order the user set, empty until the first move. */
interface LauncherOrderStore {
    val packageNames: List<String>

    fun store(packageNames: List<String>)
}

class SharedPreferencesLauncherOrderStore(context: Context) : LauncherOrderStore {
    private val preferences = context.getSharedPreferences("launcher-order", Context.MODE_PRIVATE)

    override val packageNames: List<String>
        get() = preferences.getString(PACKAGE_NAMES, null)?.split(SEPARATOR).orEmpty()

    override fun store(packageNames: List<String>) {
        // A string set would not keep the order; a package name never contains a line break.
        preferences.edit().putString(PACKAGE_NAMES, packageNames.joinToString(SEPARATOR)).apply()
    }

    private companion object {
        const val PACKAGE_NAMES = "package-names"
        const val SEPARATOR = "\n"
    }
}
