package com.couchframe.tv

import android.net.Uri
import android.webkit.URLUtil
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object SourceResolver {
    fun normalize(raw: String): String {
        val value=raw.trim()
        if(value.matches(Regex("[0-9]{3,12}")))return "https://aftv.news/$value"
        val uri=Uri.parse(value)
        require(uri.scheme.equals("https",true)&&!uri.host.isNullOrBlank()&&uri.userInfo==null&&(uri.port==-1||uri.port==443)&&value.length<=8192) {
            "Informe um endereço HTTPS ou código Downloader válido."
        }
        return uri.buildUpon().fragment(null).build().toString()
    }
    fun isManifest(mime:String?,name:String):Boolean{
        val type=mime.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
        val lower=name.substringBefore('?').lowercase(Locale.ROOT)
        return type in listOf("application/vnd.apple.mpegurl","application/x-mpegurl","application/dash+xml") || lower.endsWith(".m3u8") || lower.endsWith(".mpd")
    }
    fun isVideo(mime:String?,name:String):Boolean{
        val type=mime.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
        val lower=name.substringBefore('?').lowercase(Locale.ROOT)
        if(type.startsWith("text/")||type.contains("json")||type.contains("zip"))return false
        return type.startsWith("video/")||isManifest(mime,name)||listOf(".mp4",".mkv",".webm",".mov",".m4v",".ts",".avi").any{lower.endsWith(it)}
    }
    data class Result(val url:String,val filename:String,val mime:String?,val seekable:Boolean,val video:Boolean)
    fun connectRange(input:String,start:Long,end:Long):HttpURLConnection{
        var current=normalize(input)
        val headers=TransferIt.requestHeaders(current)
        repeat(8){
            val conn=URL(current).openConnection() as HttpURLConnection
            try{
                conn.instanceFollowRedirects=false;conn.connectTimeout=12000;conn.readTimeout=20000
                conn.setRequestProperty("Range","bytes=$start-$end")
                conn.setRequestProperty("Accept-Encoding","identity")
                if(Uri.parse(current).host=="bt7.api.mega.co.nz")headers.forEach{(k,v)->conn.setRequestProperty(k,v)}
                TransferIt.storageHeaders(current).forEach{(k,v)->conn.setRequestProperty(k,v)}
                val status=conn.responseCode
                if(status !in 300..399)return conn
                val location=conn.getHeaderField("Location")?:error("Redirecionamento sem destino.")
                current=normalize(URL(URL(current),location).toString())
            }catch(e:Exception){conn.disconnect();throw e}
            conn.disconnect()
        }
        error("Excesso de redirecionamentos.")
    }
    private fun checkManifest(url:String):Boolean {
        val c=connectRange(url,0,65535)
        try {
            if(c.responseCode !in 200..299)return false
            val bytes=ByteArray(65536)
            var used=0
            c.inputStream.use { input ->
                while(used<bytes.size){val n=input.read(bytes,used,bytes.size-used);if(n<=0)break;used+=n}
            }
            val text=String(bytes,0,used,Charsets.UTF_8).trimStart('﻿',' ','\n','\r','\t')
            if(text.contains("ContentProtection",true)||text.contains("SAMPLE-AES",true)||text.contains("KEYFORMAT=",true))return false
            return text.startsWith("#EXTM3U")||Regex("(?s)^(?:<\\?xml.*?\\?>\\s*)?<MPD(?:\\s|>)").containsMatchIn(text)
        }finally{c.disconnect()}
    }
    fun probe(input:String,suggested:String=""):Result{
        val source=normalize(input)
        val resolved=TransferIt.resolveFile(MediaLinks.driveFile(source) ?: source)
        val conn=connectRange(resolved,0,0)
        try {
            val status=conn.responseCode
            require(status in 200..299){"Servidor respondeu HTTP $status. Verifique o acesso ou a validade do link."}
            val mime=conn.contentType
            val guessed=URLUtil.guessFileName(conn.url.toString(),conn.getHeaderField("Content-Disposition"),mime)
            val name=suggested.ifBlank{guessed}
            val video=isVideo(mime,name)
            val manifest=isManifest(mime,name)
            val span=runCatching{StreamingRange.validated(status,conn.getHeaderField("Content-Range"),0,0)}.getOrNull()
            val finalUrl=conn.url.toString()
            conn.disconnect()
            val seekable=span!=null && (span.total==1L || runCatching {
                val offset=minOf(1048576L,span.total-1)
                val next=connectRange(resolved,offset,offset)
                try{StreamingRange.validated(next.responseCode,next.getHeaderField("Content-Range"),offset,offset).total==span.total}
                finally{next.disconnect()}
            }.getOrDefault(false))
            // Keep the original per-file endpoint to obtain fresh storage redirects per range.
            val stable=if(TransferIt.requestHeaders(source).isNotEmpty()) source else MediaLinks.driveFile(source) ?: finalUrl
            val validManifest=manifest && video && checkManifest(finalUrl)
            return Result(stable,name,mime,if(manifest) validManifest else seekable,video)
        }finally{conn.disconnect()}
    }
}
