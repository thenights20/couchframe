package com.couchframe.tv

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Merge-only backup, includes torrent metainfo but excludes any credentials and video bytes. */
object LibraryBackup {
    private val uuid=Regex("[a-f0-9-]{36}")
    private const val limit=12*1024*1024
    fun export(movies:List<JSONObject>,files:File):ByteArray {
        val data=JSONArray()
        for(movie in movies){
            val copy=JSONObject(movie.toString())
            val id=copy.optString("torrent_meta")
            if(id.matches(uuid)){
                val f=File(File(files,"torrent-meta"),id)
                if(f.isFile&&f.length()<=2*1024*1024)copy.put("torrent_backup",Base64.encodeToString(f.readBytes(),Base64.NO_WRAP))
            }
            data.put(copy)
        }
        return JSONObject().put("schema",1).put("movies",data).toString().toByteArray().also{require(it.size<=limit){"Backup muito grande."}}
    }
    fun restore(bytes:ByteArray,existing:List<JSONObject>,files:File):List<JSONObject>{
        require(bytes.size<=limit)
        val obj=JSONObject(String(bytes,Charsets.UTF_8));require(obj.optInt("schema")==1)
        val arr=obj.getJSONArray("movies");require(arr.length()<=2000)
        val known=existing.map{it.optString("id")}.toMutableSet()
        val out=mutableListOf<JSONObject>()
        for(i in 0 until arr.length()){
            val m=arr.getJSONObject(i);val id=m.optString("id");if(!id.matches(uuid)||!known.add(id))continue
            val source=m.optString("source")
            if(source.startsWith("torrent:")){
                val metadata=m.optString("torrent_backup");if(metadata.isBlank())continue
                val raw=Base64.decode(metadata,Base64.DEFAULT);require(raw.size<=2*1024*1024)
                val t=m.optJSONArray("torrent_trackers")?:JSONArray()
                val meta=TorrentMeta.parseInfo(raw,(0 until t.length()).map{t.getString(it)})
                require(meta.files.any{it.index==m.optInt("torrent_index")})
                val new=java.util.UUID.randomUUID().toString()
                File(File(files,"torrent-meta").apply{mkdirs()},new).writeBytes(raw)
                m.put("torrent_meta",new).put("source","torrent://$new")
            }else if(m.optBoolean("cloud_pending")){
                val origin=m.optString("origin");if(origin.startsWith("magnet:",true))Magnet.parse(origin) else SourceResolver.normalize(origin)
            }else SourceResolver.normalize(source)
            m.remove("torrent_backup");out.add(m)
        }
        return out
    }
}
