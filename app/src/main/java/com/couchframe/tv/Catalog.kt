package com.couchframe.tv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class Catalog(context: Context) {
    private val prefs = context.getSharedPreferences("personal_library_v2", Context.MODE_PRIVATE)
    val movies = mutableListOf<JSONObject>()
    init {
        val arr = runCatching { JSONArray(prefs.getString("movies", "[]")) }.getOrDefault(JSONArray())
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { movies.add(it) }
    }
    fun save() { prefs.edit().putString("movies", JSONArray(movies).toString()).apply() }
    fun add(source: SourceResolver.Result, origin: String, meta: JSONObject?, title: String): JSONObject {
        val movie = JSONObject().put("id", UUID.randomUUID().toString()).put("source", source.url)
            .put("origin", origin).put("filename", source.filename).put("mime", source.mime.orEmpty())
            .put("seekable", source.seekable).put("title", title).put("added", System.currentTimeMillis())
        if (meta != null) movie.put("meta", meta)
        movies.add(0,movie); save(); return movie
    }
    var token: String
        get() = prefs.getString("tmdb_token", "").orEmpty()
        set(value) { prefs.edit().putString("tmdb_token", value.trim()).apply() }
}
