package com.couchframe.tv

import android.net.Uri
import android.webkit.URLUtil
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** Only user-supplied HTTPS media; no provider scraping or access-control bypass. */
object SourceResolver {
    fun normalize(raw: String): String {
        val value = raw.trim()
        if (value.matches(Regex("[0-9]{3,12}"))) return "https://aftv.news/$value"
        val uri = Uri.parse(value)
        require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && (uri.port == -1 || uri.port == 443) && value.length <= 8192) {
            "Informe um endereço HTTPS ou código Downloader válido."
        }
        return uri.buildUpon().fragment(null).build().toString()
    }
    fun isVideo(mime: String?, name: String): Boolean {
        val type = mime.orEmpty().substringBefore(';').trim().lowercase(Locale.ROOT)
        val lower = name.substringBefore('?').lowercase(Locale.ROOT)
        if (type.startsWith("text/") || type.contains("json") || type.contains("zip")) return false
        return type.startsWith("video/") || type in listOf("application/vnd.apple.mpegurl", "application/x-mpegurl", "application/dash+xml") ||
            listOf(".mp4", ".mkv", ".webm", ".mov", ".m4v", ".ts", ".m3u8", ".mpd", ".avi").any { lower.endsWith(it) }
    }
    data class Result(val url: String, val filename: String, val mime: String?, val seekable: Boolean, val video: Boolean)
    fun probe(input: String, suggested: String = ""): Result {
        var current = normalize(input)
        repeat(8) {
            val conn = URL(current).openConnection() as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 10000
                conn.readTimeout = 10000
                conn.setRequestProperty("Range", "bytes=0-0")
                conn.setRequestProperty("Accept-Encoding", "identity")
                val status = conn.responseCode
                if (status in 300..399) {
                    val location = conn.getHeaderField("Location") ?: error("Redirecionamento sem destino.")
                    current = normalize(URL(URL(current), location).toString())
                } else {
                    require(status in 200..299) { "Servidor respondeu HTTP $status. Verifique o acesso ou a validade do link." }
                    val mime = conn.contentType
                    val guessed = URLUtil.guessFileName(current, conn.getHeaderField("Content-Disposition"), mime)
                    val name = suggested.ifBlank { guessed }
                    val seekable = status == 206 && conn.getHeaderField("Content-Range")?.startsWith("bytes ") == true
                    return Result(current, name, mime, seekable, isVideo(mime, name))
                }
            } finally { conn.disconnect() }
        }
        error("Excesso de redirecionamentos.")
    }
}
