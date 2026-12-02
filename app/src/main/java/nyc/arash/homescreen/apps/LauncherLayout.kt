package nyc.arash.homescreen.apps

import android.content.Context
import nyc.arash.homescreen.sync.FavoriteSyncStore

/** Device-local ordering. Missing packages retain their position if installed again later. */
class LauncherLayout(private val context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("launcher_layout", Context.MODE_PRIVATE)

    fun favoriteIds(): List<String> {
        if (!preferences.contains(KEY_FAVORITES)) return DEFAULT_FAVORITES.toList()
        return normalizeFavorites(preferences.getString(KEY_FAVORITES, "").orEmpty().split('\n'))
    }

    fun saveFavorites(ids: List<String>) {
        FavoriteSyncStore(context).saveLocal(ids)
    }

    /** Apps removed from Home stay installed and remain in All Apps. Kept per TV, never synced. */
    fun hiddenIds(): Set<String> =
        normalizeFavorites(preferences.getString(KEY_HIDDEN, "").orEmpty().split('\n')).toSet()

    fun saveHidden(ids: Set<String>) {
        preferences.edit().putString(KEY_HIDDEN, ids.sorted().joinToString("\n")).apply()
    }

    companion object {
        private const val KEY_FAVORITES = "favorite_packages_v1"
        private const val KEY_HIDDEN = "hidden_from_home_v1"

        val DEFAULT_FAVORITES: List<String> = listOf(
            "com.plexapp.android",
            "com.spotify.tv.android",
            "com.amazon.firetv.youtube",
            "com.amazon.firetv.youtube.tv",
            "com.bamnetworks.mobile.android.gameday.atbat",
            "org.smarttube.stable",
        )

        /** Keep the first occurrence; never discard an ID merely because it is not installed. */
        fun normalizeFavorites(ids: List<String>): List<String> = ids
            .map(String::trim)
            .filter { it.isNotEmpty() }
            .distinct()

        /** Move an item without changing any other item's relative order. Invalid moves are ignored. */
        fun moveFavorite(ids: List<String>, fromIndex: Int, toIndex: Int): List<String> {
            val ordered = normalizeFavorites(ids)
            if (fromIndex !in ordered.indices || toIndex !in ordered.indices || fromIndex == toIndex) {
                return ordered
            }
            return ordered.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
        }

        /** Removing from Home also drops the favorite, so the app leaves every Home shelf at once. */
        fun removeFromHome(favorites: List<String>, hidden: Set<String>, id: String): Pair<List<String>, Set<String>> =
            normalizeFavorites(favorites).filterNot { it == id } to hidden + id

        /** Favoriting a hidden app is an explicit request to see it on Home again. */
        fun addFavorite(favorites: List<String>, hidden: Set<String>, id: String): Pair<List<String>, Set<String>> =
            normalizeFavorites(favorites + id) to hidden - id

        /** Which Home tile takes focus after [id] leaves: the next one, else the previous, else none. */
        fun focusAfterRemoval(visible: List<String>, id: String): String? {
            val index = visible.indexOf(id)
            if (index < 0) return null
            return visible.getOrNull(index + 1) ?: visible.getOrNull(index - 1)
        }
    }
}
