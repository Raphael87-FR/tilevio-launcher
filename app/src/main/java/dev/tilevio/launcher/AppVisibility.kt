package dev.tilevio.launcher

import android.content.Context

/** The ids of the Tiles the user hid: Hidden Apps and hidden Inputs, uninstalled or unplugged ones included. */
interface AppVisibilityStore {
    val hiddenTileIds: Set<String>

    fun setHidden(tileId: String, hidden: Boolean)
}

class SharedPreferencesAppVisibilityStore(context: Context) : AppVisibilityStore {
    private val preferences = context.getSharedPreferences("app-visibility", Context.MODE_PRIVATE)

    override val hiddenTileIds: Set<String>
        get() = preferences.getStringSet(HIDDEN_TILE_IDS, emptySet())?.toSet().orEmpty()

    override fun setHidden(tileId: String, hidden: Boolean) {
        val updated = hiddenTileIds.toMutableSet().apply {
            if (hidden) add(tileId) else remove(tileId)
        }
        preferences.edit().putStringSet(HIDDEN_TILE_IDS, updated).apply()
    }

    private companion object {
        const val HIDDEN_TILE_IDS = "hidden-packages"
    }
}
