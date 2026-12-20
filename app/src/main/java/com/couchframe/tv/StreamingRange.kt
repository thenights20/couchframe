package com.couchframe.tv

/** Strict validation: never read a full-body HTTP 200 in progressive streaming mode. */
object StreamingRange {
    const val CHUNK = 4L * 1024 * 1024
    data class Span(val first:Long,val last:Long,val total:Long)
    fun validated(status:Int,header:String?,start:Long,end:Long):Span {
        require(status==206) { "Servidor não permite streaming por intervalos (HTTP $status)." }
        val m=Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)",RegexOption.IGNORE_CASE).matchEntire(header.orEmpty().trim())
            ?: error("Content-Range inválido.")
        val (a,b,t)=m.destructured
        val first=a.toLong();val last=b.toLong();val total=t.toLong()
        require(first==start && total>first && last==minOf(end,total-1) && last>=first) {
            "Servidor enviou intervalo diferente do solicitado."
        }
        return Span(first,last,total)
    }
}
