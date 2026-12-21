package com.couchframe.tv

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Merge-only: do not overwrite resolved sources, history, favorites or manually edited metadata. */
object CloudMerge {
    fun merge(movies:MutableList<JSONObject>,entries:List<CloudLibrary.Entry>,hidden:Set<String>):Int {
        var changed=0
        for(e in entries.asReversed()){
            if(e.id in hidden)continue
            val existing=movies.firstOrNull{it.optString("cloud_id")==e.id}
                ?:movies.firstOrNull{it.optString("origin")==e.url||it.optString("source")==e.url}
            if(existing!=null){
                if(existing.optString("cloud_id").isBlank()){existing.put("cloud_id",e.id);changed++}
                // Keep local resolved URLs as they may represent a selected file within a collection.
                continue
            }
            val title=e.title.ifBlank{"Sem título"}
            val m=JSONObject().put("id",UUID.randomUUID().toString()).put("cloud_id",e.id)
                .put("cloud_pending",true).put("source",e.url).put("origin",e.url)
                .put("title",title).put("filename",title).put("added",System.currentTimeMillis())
            if(e.tmdbId>0){
                val meta=JSONObject().put("id",e.tmdbId).put("title",title).put("overview",e.overview)
                    .put("release_date",e.year).put("media_type",if(e.tv)"tv" else "movie")
                    .put("genres",JSONArray(e.genres.map{JSONObject().put("name",it)}))
                if(e.poster.matches(Regex("/[A-Za-z0-9_.-]+\\.(jpg|jpeg|png|webp)",RegexOption.IGNORE_CASE)))meta.put("poster_path",e.poster)
                m.put("meta",meta)
            }
            movies.add(0,m);changed++
        }
        return changed
    }
}
