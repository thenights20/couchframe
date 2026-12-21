package com.couchframe.tv
import org.json.JSONObject
import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL

/** Read-only TV client. Personal media links are never sent to the public code repo. */
class CloudLibrary(private val repo:String,private val token:String){
    init{require(repo.matches(Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")) && token.isNotBlank()){"Configure o repositório privado e token de leitura."}}
    private fun get(path:String):JSONObject {
        val c=URL("https://api.github.com/repos/$repo$path").openConnection() as HttpURLConnection
        try{
            c.instanceFollowRedirects=false;c.connectTimeout=10000;c.readTimeout=15000
            c.setRequestProperty("Authorization","Bearer $token");c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","FrameXTV-Private-Library")
            require(c.responseCode==200){"GitHub retornou HTTP ${c.responseCode}. Confira o token e o repositório."}
            return JSONObject(String(c.inputStream.use{bounded(it,1024*1024)},Charsets.UTF_8))
        }finally{c.disconnect()}
    }
    data class Entry(val id:String,val title:String,val url:String,val tmdbId:Int,val tv:Boolean,val year:String="",val poster:String="",val overview:String="",val genres:List<String> = emptyList())
    fun read():List<Entry>{
        require(get("").optBoolean("private")){"O repositório da biblioteca precisa ser privado."}
        val obj=get("/contents/framextv-library.json")
        require(obj.optString("encoding")=="base64"&&obj.optString("type")=="file")
        val doc=JSONObject(String(Base64.decode(obj.getString("content"),Base64.DEFAULT),Charsets.UTF_8))
        require(doc.optInt("schema")==1){"Formato de biblioteca incompatível."}
        val arr=doc.getJSONArray("entries");require(arr.length()<=500)
        val ids=mutableSetOf<String>()
        return (0 until arr.length()).map{arr.getJSONObject(it)}.map{
            val id=it.getString("id");require(id.matches(Regex("[a-zA-Z0-9_-]{8,80}"))&&ids.add(id))
            val url=it.getString("url").trim();require(url.length<=8192)
            if(url.startsWith("magnet:",true))Magnet.parse(url) else SourceResolver.normalize(url)
            val g=it.optJSONArray("genres")
            Entry(id,it.optString("title").take(200),url,it.optInt("tmdbId"),it.optBoolean("tv"),it.optString("year").take(4),it.optString("posterPath").take(200),it.optString("overview").take(2500),(0 until minOf(g?.length()?:0,12)).map{n->g!!.optString(n).take(80)})
        }
    }
    companion object{
        const val REPO="thenights20/framextv-library"
        fun bounded(input:java.io.InputStream,limit:Int):ByteArray{
            val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192)
            while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=limit){"Arquivo excede limite."};out.write(b,0,n)}
            return out.toByteArray()
        }
    }
}
