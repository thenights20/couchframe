package com.couchframe.tv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class Catalog(context: Context) {
    val vault=SecureVault(context)
    private val prefs = context.getSharedPreferences("personal_library_v2", Context.MODE_PRIVATE)
    val movies = mutableListOf<JSONObject>()
    init {
        val legacy=prefs.getString("tmdb_token","").orEmpty()
        if(legacy.isNotBlank())runCatching{if(vault.get("tmdb").isBlank())vault.put("tmdb",legacy);prefs.edit().remove("tmdb_token").commit()}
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
    // Retain the existing vault and preference names across in-place upgrades.
    fun cloudToken():String {
        val previous=prefs.getString("cloud_repo","").orEmpty()
        return if(previous.isBlank()||previous.equals(CloudLibrary.REPO,true))vault.get("github") else ""
    }
    fun saveCloudToken(token:String){
        vault.put("github",token)
        check(prefs.edit().putString("cloud_repo",CloudLibrary.REPO).commit())
    }
    fun hiddenCloudIds():Set<String> = prefs.getStringSet("cloud_hidden",emptySet())?.toSet().orEmpty()
    fun hideCloud(id:String){if(id.isNotBlank())prefs.edit().putStringSet("cloud_hidden",hiddenCloudIds()+id).apply()}
    var quality:String
        get()=prefs.getString("quality","original").orEmpty()
        set(value){prefs.edit().putString("quality",value).apply()}
    var token: String
        get() = vault.get("tmdb")
        set(value) { vault.put("tmdb",value) }
}
