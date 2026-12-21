package com.couchframe.tv

import java.net.URI
import java.util.Locale

/** Public HTTPS links only. Never generates a confirmation token or transfers cookies. */
object MediaLinks {
    private fun uri(value:String):URI? = runCatching { URI(value) }.getOrNull()?.takeIf {
        it.scheme.equals("https",true) && it.host!=null && it.userInfo==null && it.port in listOf(-1,443)
    }
    fun https(value:String)=uri(value)!=null
    fun driveFile(value:String):String? {
        val u=uri(value)?:return null
        val host=u.host.lowercase(Locale.ROOT)
        if(host!="drive.google.com" && host!="drive.usercontent.google.com")return null
        val q=u.rawQuery.orEmpty().split('&').mapNotNull{val p=it.split('=',limit=2);if(p.size==2)p[0] to p[1] else null}.toMap()
        val id=Regex("^/file/d/([A-Za-z0-9_-]+)(?:/.*)?$").matchEntire(u.path)?.groupValues?.get(1)
            ?: if(u.path in listOf("/open","/uc","/download"))q["id"] else null
        if(id==null || !id.matches(Regex("[A-Za-z0-9_-]{5,200}")))return null
        // Preserve a user-selected download/confirmation URL exactly, never manufacture a token.
        if(u.path in listOf("/uc","/download") && (q["confirm"]!=null || q["export"]=="download"))return value
        val resource=q["resourcekey"]?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,200}"))}
        return "https://drive.google.com/uc?export=download&id=$id"+(resource?.let{"&resourcekey=$it"}?:"")
    }
    /** Documented Drive preview path, with existing resource key only. */
    fun drivePreview(value:String):String? {
        val u=uri(value)?:return null
        if(u.host.lowercase(Locale.ROOT) !in listOf("drive.google.com","drive.usercontent.google.com"))return null
        val q=u.rawQuery.orEmpty().split('&').mapNotNull{val pair=it.split('=',limit=2);if(pair.size==2)pair[0] to pair[1] else null}.toMap()
        val id=Regex("^/file/d/([A-Za-z0-9_-]+)(?:/.*)?$").matchEntire(u.path)?.groupValues?.get(1)
            ?:if(u.path in listOf("/open","/uc","/download"))q["id"] else null
        if(id==null||!id.matches(Regex("[A-Za-z0-9_-]{5,200}")))return null
        val params=listOfNotNull(q["resourcekey"]?.takeIf{it.matches(Regex("[A-Za-z0-9_-]{1,200}"))}?.let{"resourcekey=$it"},q["authuser"]?.takeIf{it.matches(Regex("[0-9]{1,3}"))}?.let{"authuser=$it"})
        return "https://drive.google.com/file/d/$id/preview"+if(params.isEmpty())"" else "?"+params.joinToString("&")
    }
    fun candidate(value:String,mime:String?=null):Boolean{
        val u=uri(value)?:return false
        val path=u.path.orEmpty().lowercase(Locale.ROOT)
        if(path.endsWith(".ts")||path.endsWith(".m4s")||path.endsWith(".cmfv")||path.endsWith(".cmfa"))return false
        if(u.host.endsWith(".googlevideo.com") || u.host=="googlevideo.com")return false // split/protected service streams
        val type=mime.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
        return listOf(".mp4",".mkv",".webm",".mov",".m4v",".m3u8",".mpd").any{path.endsWith(it)} ||
            type.startsWith("video/") || type in listOf("application/vnd.apple.mpegurl","application/x-mpegurl","application/dash+xml") ||
            (u.host in listOf("drive.google.com","drive.usercontent.google.com") && u.path in listOf("/uc","/download") && driveFile(value)!=null)
    }
}
