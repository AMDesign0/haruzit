package il.charuzim.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class Favorite(val word: String, val list: String)

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("charuzim_store", Context.MODE_PRIVATE)

    var history by mutableStateOf(loadHistory())
        private set
    var favorites by mutableStateOf(loadFavorites())
        private set

    private fun loadHistory(): List<String> {
        val raw = prefs.getString("history", null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadFavorites(): List<Favorite> {
        val raw = prefs.getString("favorites", null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map {
                val obj = array.getJSONObject(it)
                Favorite(HebrewPhonetics.canonical(obj.getString("word")), obj.optString("list", "מועדפים"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        val next = (listOf(trimmed) + history.filter { it != trimmed }).take(15)
        if (next == history) return
        history = next
        saveHistory()
    }

    fun clearHistory() {
        history = emptyList()
        saveHistory()
    }

    fun isFavorite(word: String): Boolean = favorites.any { it.word == HebrewPhonetics.canonical(word) }

    fun favoriteList(word: String): String? = favorites.firstOrNull { it.word == word }?.list

    fun addFavorite(word: String, list: String) {
        val name = list.trim().ifBlank { "מועדפים" }
        val canonical = HebrewPhonetics.canonical(word)
        favorites = favorites.filterNot { it.word == canonical } + Favorite(canonical, name)
        saveFavorites()
    }

    fun removeFavorite(word: String) {
        val canonical = HebrewPhonetics.canonical(word)
        favorites = favorites.filterNot { it.word == canonical }
        saveFavorites()
    }

    fun removeFavoriteList(list: String) {
        favorites = favorites.filterNot { it.list == list }
        saveFavorites()
    }

    fun clearFavorites() {
        favorites = emptyList()
        saveFavorites()
    }

    private fun saveHistory() {
        val array = JSONArray(history)
        prefs.edit().putString("history", array.toString()).apply()
    }

    private fun saveFavorites() {
        val array = JSONArray()
        favorites.forEach {
            array.put(JSONObject().put("word", it.word).put("list", it.list))
        }
        prefs.edit().putString("favorites", array.toString()).apply()
    }
}
