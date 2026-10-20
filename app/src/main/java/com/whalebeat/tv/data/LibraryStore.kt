package com.whalebeat.tv.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

class LibraryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("whale_library", Context.MODE_PRIVATE)

    private val _favorites = MutableStateFlow(read("favorites"))
    val favorites: StateFlow<List<Song>> = _favorites.asStateFlow()

    private val _history = MutableStateFlow(read("history"))
    val history: StateFlow<List<Song>> = _history.asStateFlow()

    fun isFavorite(song: Song): Boolean = _favorites.value.any { it.hash == song.hash }

    fun toggleFavorite(song: Song) {
        val current = _favorites.value
        val next = if (current.any { it.hash == song.hash }) {
            current.filterNot { it.hash == song.hash }
        } else {
            listOf(song) + current
        }
        _favorites.value = next.take(100)
        write("favorites", _favorites.value)
    }

    fun recordPlayed(song: Song) {
        val next = (listOf(song) + _history.value.filterNot { it.hash == song.hash }).take(40)
        _history.value = next
        write("history", next)
    }

    fun clearHistory() {
        _history.value = emptyList()
        write("history", emptyList())
    }

    private fun read(key: String): List<Song> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { index ->
                val o = arr.optJSONObject(index) ?: return@mapNotNull null
                Song(
                    id = o.optString("id"),
                    hash = o.optString("hash"),
                    albumAudioId = o.optLong("albumAudioId"),
                    albumId = o.optLong("albumId"),
                    title = o.optString("title"),
                    artist = o.optString("artist"),
                    album = o.optString("album"),
                    durationMs = o.optLong("durationMs"),
                    coverUrl = o.optString("coverUrl").takeIf { it.isNotBlank() },
                    privilege = o.optInt("privilege"),
                    source = o.optString("source"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun write(key: String, songs: List<Song>) {
        val arr = JSONArray()
        songs.forEach { song ->
            arr.put(
                JSONObject().apply {
                    put("id", song.id)
                    put("hash", song.hash)
                    put("albumAudioId", song.albumAudioId)
                    put("albumId", song.albumId)
                    put("title", song.title)
                    put("artist", song.artist)
                    put("album", song.album)
                    put("durationMs", song.durationMs)
                    put("coverUrl", song.coverUrl.orEmpty())
                    put("privilege", song.privilege)
                    put("source", song.source)
                },
            )
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }
}
