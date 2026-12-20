package com.couchframe.tv

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection

/** Progressive source: bounded HTTPS requests, no disk writes, no full-file fallback. */
@UnstableApi
class RangeDataSource : BaseDataSource(true) {
    private var spec:DataSpec?=null
    private var connection:HttpURLConnection?=null
    private var stream:InputStream?=null
    private var pos=0L
    private var total=0L
    private var remaining=0L
    private var chunkRemaining=0L
    private var opened=false
    private var currentUri:Uri?=null
    private var resolvedUrl:String?=null

    override fun open(dataSpec:DataSpec):Long {
        transferInitializing(dataSpec)
        spec=dataSpec;pos=dataSpec.position
        try {
            require(dataSpec.httpMethod==DataSpec.HTTP_METHOD_GET)
            resolvedUrl=TransferIt.resolveFile(dataSpec.uri.toString())
            val wanted=if(dataSpec.length==C.LENGTH_UNSET.toLong()) StreamingRange.CHUNK else minOf(dataSpec.length,StreamingRange.CHUNK)
            openChunk(wanted)
            remaining=if(dataSpec.length==C.LENGTH_UNSET.toLong()) total-pos else minOf(dataSpec.length,total-pos)
            opened=true;transferStarted(dataSpec)
            return remaining
        } catch(e:Exception){ closeChunk();spec=null;throw IOException("Streaming parcial indisponível: ${e.message}",e) }
    }
    private fun openChunk(length:Long) {
        closeChunk()
        val url=resolvedUrl ?: spec!!.uri.toString()
        val end=pos+length-1
        val conn=SourceResolver.connectRange(url,pos,end)
        connection=conn
        val span=StreamingRange.validated(conn.responseCode,conn.getHeaderField("Content-Range"),pos,end)
        if(opened && span.total!=total)error("Arquivo alterado durante a reprodução.")
        total=span.total;chunkRemaining=span.last-span.first+1
        currentUri=Uri.parse(conn.url.toString())
        stream=conn.inputStream
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
        if(length==0)return 0
        if(remaining==0L)return C.RESULT_END_OF_INPUT
        try {
            if(chunkRemaining==0L)openChunk(minOf(remaining,StreamingRange.CHUNK))
            val count=minOf(length.toLong(),remaining,chunkRemaining).toInt()
            val n=stream!!.read(buffer,offset,count)
            if(n<0)throw IOException("Servidor interrompeu o trecho de vídeo.")
            pos+=n;remaining-=n;chunkRemaining-=n;bytesTransferred(n)
            return n
        }catch(e:Exception){closeChunk();throw IOException("Falha no trecho de vídeo: ${e.message}",e)}
    }
    override fun getUri():Uri?=spec?.uri ?: currentUri
    private fun closeChunk(){runCatching{stream?.close()};stream=null;connection?.disconnect();connection=null}
    override fun close(){closeChunk();spec=null;currentUri=null;resolvedUrl=null;if(opened){opened=false;transferEnded()}}
}
