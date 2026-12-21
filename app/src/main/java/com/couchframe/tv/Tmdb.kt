package com.couchframe.tv

import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Tmdb(private val token: String) {
    private fun get(path: String, query: Map<String, String>): JSONObject {
        require(token.isNotBlank()) { "Configure o token de leitura do TMDB." }
        val uri = Uri.parse("https://api.themoviedb.org/3/$path").buildUpon()
            .appendQueryParameter("language", "pt-BR")
        query.forEach { (k,v) -> uri.appendQueryParameter(k,v) }
        val conn = URL(uri.build().toString()).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 10000
            conn.readTimeout = 10000
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/json")
            require(conn.responseCode == 200) { "TMDB indisponível (HTTP ${conn.responseCode})." }
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }
    fun search(title: String, year: String?): List<JSONObject> {
        val q = mutableMapOf("query" to title, "include_adult" to "false")
        if (!year.isNullOrBlank()) q["year"] = year
        val arr = get("search/multi", q.filterKeys{it!="year"}).getJSONArray("results")
        return (0 until minOf(arr.length(), 30)).map { arr.getJSONObject(it) }.filter{it.optString("media_type") in listOf("movie","tv")}.map{
            if(it.optString("media_type")=="tv"){it.put("title",it.optString("name"));it.put("release_date",it.optString("first_air_date"))};it
        }.sortedByDescending{year!=null&&it.optString("release_date").startsWith(year)}.take(15)
    }
    fun details(id: Int, tv:Boolean=false): JSONObject {
        require(id > 0)
        return get(if(tv)"tv/$id" else "movie/$id", mapOf("append_to_response" to "credits,videos,images",
            "include_image_language" to "pt,en,null","include_video_language" to "pt,en,null")).apply{
            if(tv){put("title",optString("name"));put("release_date",optString("first_air_date"));put("media_type","tv")}
        }
    }
}
