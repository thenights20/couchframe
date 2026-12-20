package com.couchframe.tv

import android.net.Uri
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Read-only access to a user-provided public transfer. Never guesses handles or passwords. */
object TransferIt {
    private const val API = "https://bt7.api.mega.co.nz/cs"
    private val handlePattern = Regex("[A-Za-z0-9_-]{8,32}")
    data class FileEntry(val name: String, val size: Long, val url: String)
    fun handle(url: String): String? {
        val uri = Uri.parse(url)
        if (uri.scheme != "https" || uri.host !in listOf("transfer.it", "www.transfer.it")) return null
        val p = uri.pathSegments
        return if (p.size == 2 && p[0] == "t" && handlePattern.matches(p[1])) p[1] else null
    }
    fun requestHeaders(url: String): Map<String,String> {
        val uri=Uri.parse(url)
        val h=uri.getQueryParameter("x")
        if (uri.host != "bt7.api.mega.co.nz" || uri.path != "/cs/g" || h == null || !handlePattern.matches(h)) return emptyMap()
        return mapOf("Origin" to "https://transfer.it", "Referer" to "https://transfer.it/",
            "User-Agent" to "Mozilla/5.0")
    }
    /** Ask the same per-file plaintext URL used by the provider's web client. */
    fun resolveFile(url:String):String {
        val uri=Uri.parse(url)
        if(requestHeaders(url).isEmpty())return url
        val transfer=uri.getQueryParameter("x") ?: error("Transferência inválida.")
        val node=uri.getQueryParameter("n") ?: error("Arquivo inválido.")
        val name=uri.getQueryParameter("fn") ?: error("Nome inválido.")
        require(handlePattern.matches(node) && name.isNotBlank())
        require(uri.getQueryParameter("pw")==null) { "Transferência protegida não suportada." }
        val info=request(transfer,JSONObject().put("a","g").put("n",node).put("pt",1).put("g",1).put("ssl",1))
        val base=SourceResolver.normalize(info.getString("g"))
        val storage=Uri.parse(base)
        require(info.optInt("e",0)==0 && storage.host?.endsWith(".mega.co.nz")==true) { "Servidor de vídeo inválido." }
        return storage.buildUpon().appendPath(name).build().toString()
    }
    fun storageHeaders(url:String):Map<String,String> {
        val host=Uri.parse(url).host.orEmpty()
        return if(host.endsWith(".userstorage.mega.co.nz")) mapOf("Origin" to "https://transfer.it","Referer" to "https://transfer.it/","User-Agent" to "Mozilla/5.0") else emptyMap()
    }
    private fun request(handle: String?, command: JSONObject): JSONObject {
        val endpoint=Uri.parse(API).buildUpon().appendQueryParameter("id",System.nanoTime().toString())
        if(handle!=null) endpoint.appendQueryParameter("x",handle)
        val conn=URL(endpoint.build().toString()).openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects=false;conn.connectTimeout=12000;conn.readTimeout=15000
            conn.requestMethod="POST";conn.doOutput=true
            conn.setRequestProperty("Content-Type","application/json")
            conn.setRequestProperty("Origin","https://transfer.it")
            conn.setRequestProperty("Referer","https://transfer.it/")
            conn.setRequestProperty("User-Agent","Mozilla/5.0")
            val data=JSONArray().put(command).toString().toByteArray(Charsets.UTF_8)
            conn.setFixedLengthStreamingMode(data.size)
            conn.outputStream.use { it.write(data) }
            require(conn.responseCode==200) { "Transfer.it indisponível (HTTP ${conn.responseCode})." }
            val body=conn.inputStream.use { input ->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
                while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=4*1024*1024){"Lista de arquivos muito grande."};out.write(buffer,0,n)}
                out.toString("UTF-8")
            }
            val response=JSONArray(body)
            return response.optJSONObject(0) ?: error("Transferência inválida, expirada ou com acesso restrito.")
        } finally { conn.disconnect() }
    }
    private fun decode(s:String)=Base64.decode(s,Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    /** Metadata decryption with the node key returned by the public share API, not media decryption. */
    private fun filename(node:JSONObject):String {
        val key=decode(node.getString("k"));require(key.size==32)
        val attrKey=ByteArray(16){i->(key[i].toInt() xor key[i+16].toInt()).toByte()}
        val cipher=Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,SecretKeySpec(attrKey,"AES"),IvParameterSpec(ByteArray(16)))
        val text=String(cipher.doFinal(decode(node.getString("a"))),Charsets.UTF_8).trimEnd('\u0000')
        require(text.startsWith("MEGA"))
        return JSONObject(text.substring(4)).getString("n")
    }
    fun list(url:String):List<FileEntry> {
        val h=handle(url) ?: error("Link Transfer.it inválido.")
        val info=request(null,JSONObject().put("a","xi").put("xh",h))
        require(info.optInt("pw",0)==0 && !info.optBoolean("pw",false)) { "Transferência protegida por senha. Não suportada neste modo." }
        val nodes=request(h,JSONObject().put("a","f").put("c",1).put("r",1)).getJSONArray("f")
        val entries=mutableListOf<FileEntry>()
        for(i in 0 until nodes.length()){
            val n=nodes.optJSONObject(i) ?: continue
            if(n.optInt("t",-1)!=0)continue
            val id=n.optString("h");if(!handlePattern.matches(id))continue
            val name=runCatching{filename(n)}.getOrNull() ?: continue
            if(!SourceResolver.isVideo(null,name))continue
            val size=n.optLong("s",0);if(size<=0)continue
            val link=Uri.parse("$API/g").buildUpon().appendQueryParameter("x",h)
                .appendQueryParameter("n",id).appendQueryParameter("fn",name).build().toString()
            entries.add(FileEntry(name,size,link))
        }
        require(entries.isNotEmpty()) { "Nenhum vídeo individual compatível nesta transferência. ZIP não é suportado." }
        return entries
    }
}
