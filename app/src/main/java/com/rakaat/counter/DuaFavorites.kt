package com.rakaat.counter

import android.content.Context
import org.json.JSONArray

/** User-selected dua/ziyarat IDs, separate from the immutable religious text assets.
 * Stored in "settings" so the existing JSON backup automatically includes favorites.
 */
object DuaFavorites {
    private const val KEY = "dua_favorites_json"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun ids(ctx: Context): Set<String> = runCatching {
        val array = JSONArray(prefs(ctx).getString(KEY, "[]") ?: "[]")
        (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }.toSet()
    }.getOrDefault(emptySet())

    fun contains(ctx: Context, id: String): Boolean = id in ids(ctx)

    fun set(ctx: Context, id: String, favorite: Boolean) {
        if (id.isBlank()) return
        val updated = ids(ctx).toMutableSet()
        if (favorite) updated.add(id) else updated.remove(id)
        val json = JSONArray()
        updated.sorted().forEach { json.put(it) }
        prefs(ctx).edit().putString(KEY, json.toString()).apply()
    }
}
