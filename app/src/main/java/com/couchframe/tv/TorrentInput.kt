package com.couchframe.tv
import java.net.URL
import java.net.HttpURLConnection
import java.io.InputStream
import java.io.ByteArrayOutputStream
object TorrentInput {
    fun read(input:InputStream):ByteArray {
        val out=ByteArrayOutputStream();val b=ByteArray(8192)
        while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=2*1024*1024){"Metadados .torrent excedem 2 MB."};out.write(b,0,n)}
        return out.toByteArray()
    }
    fun fromLink(link:String):Pair<ByteArray,TorrentMeta>{
        if(link.startsWith("magnet:",true)){
            val m=Magnet.parse(link);val raw=TorrentWire(m.hash,m.trackers).use{it.metadata()}
            return raw to TorrentMeta.parseInfo(raw,m.trackers)
        }
        val c=URL(SourceResolver.normalize(link)).openConnection() as HttpURLConnection
        try{
            c.instanceFollowRedirects=false;c.connectTimeout=12000;c.readTimeout=15000
            require(c.responseCode==200){"Endereço .torrent indisponível."}
            val data=c.inputStream.use{read(it)};return fromFile(data)
        }finally{c.disconnect()}
    }
    fun fromFile(data:ByteArray):Pair<ByteArray,TorrentMeta>{
        val meta=TorrentMeta.parseTorrent(data);val info=Bencode.parse(data).get("info")!!
        return data.copyOfRange(info.start,info.end) to meta
    }
}
