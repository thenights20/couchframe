package com.couchframe.tv

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import java.io.Closeable
import java.io.IOException
import java.util.LinkedHashMap

/** LRU RAM cache, never creates media files. Reserve remaining memory for Media3 and decoder. */
class PieceCache(private val limit:Int=48*1024*1024) {
    private val data=LinkedHashMap<Int,ByteArray>(16,0.75f,true)
    var size=0;private set
    @Synchronized fun get(i:Int)=data[i]
    @Synchronized fun put(i:Int,bytes:ByteArray){
        require(bytes.size<=limit)
        data.remove(i)?.let{size-=it.size}
        while(size+bytes.size>limit){val it=data.entries.iterator();val e=it.next();size-=e.value.size;it.remove()}
        data[i]=bytes;size+=bytes.size
    }
    @Synchronized fun clear(){data.clear();size=0}
}
class TorrentStream(val meta:TorrentMeta,val file:TorrentFile):Closeable {
    private val wire=TorrentWire(meta.hash,meta.trackers,meta.total)
    private val cache=PieceCache()
    @Volatile private var done=false
    @Volatile var speed=0L;private set
    val seeders:Int get()=wire.peers.seeders
    val peerCount:Int get()=wire.peers.addresses.size
    @Synchronized fun copy(position:Long,buffer:ByteArray,offset:Int,length:Int):Int {
        if(done)throw IOException("Torrent encerrado.")
        if(position>=file.length)return -1
        val absolute=file.offset+position;val index=(absolute/meta.pieceLength).toInt();val start=(absolute%meta.pieceLength).toInt()
        val piece=cache.get(index)?:run {
            val now=System.nanoTime()
            val p=wire.piece(meta,index)
            speed=(p.size*1_000_000_000L/(System.nanoTime()-now).coerceAtLeast(1))
            synchronized(cache){
                if(done)throw IOException("Torrent encerrado.")
                cache.put(index,p)
            };p
        }
        val n=minOf(length,piece.size-start,(file.length-position).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        piece.copyInto(buffer,offset,start,start+n);return n
    }
    override fun close(){done=true;wire.close();cache.clear()}
}
@UnstableApi
class TorrentDataSource(private val stream:TorrentStream):BaseDataSource(true){
    private var spec:DataSpec?=null
    private var pos=0L;private var remaining=0L;private var opened=false
    override fun open(dataSpec:DataSpec):Long {
        transferInitializing(dataSpec);spec=dataSpec;pos=dataSpec.position
        if(pos>stream.file.length)throw IOException("Posição fora do arquivo.")
        remaining=if(dataSpec.length==C.LENGTH_UNSET.toLong())stream.file.length-pos else minOf(dataSpec.length,stream.file.length-pos)
        opened=true;transferStarted(dataSpec);return remaining
    }
    override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
        if(length==0)return 0;if(remaining==0L)return C.RESULT_END_OF_INPUT
        val n=try{stream.copy(pos,buffer,offset,minOf(length.toLong(),remaining).toInt())}catch(e:Exception){throw IOException("Torrent: ${e.message}",e)}
        if(n<=0)return C.RESULT_END_OF_INPUT;remaining-=n;pos+=n;bytesTransferred(n);return n
    }
    override fun getUri():Uri?=spec?.uri
    override fun close(){if(opened){opened=false;transferEnded()};spec=null}
}
