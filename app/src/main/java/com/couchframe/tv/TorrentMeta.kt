package com.couchframe.tv

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest

/** Strict, size/depth-bounded bencode, preserving exact info-dictionary bytes. */
object Bencode {
    class Node(val value:Any,val start:Int,val end:Int) {
        fun dict()=value as? Map<*,*> ?: error("Dicionário torrent inválido.")
        fun get(k:String)=dict()[k] as? Node
        fun bytes()=value as? ByteArray ?: error("Campo torrent inválido.")
        fun text()=bytes().toString(Charsets.UTF_8)
        fun num()=value as? Long ?: error("Número torrent inválido.")
        fun list()=(value as? List<*>)?.map{it as Node} ?: error("Lista torrent inválida.")
    }
    fun parse(bytes:ByteArray,exact:Boolean=true):Node {
        require(bytes.size<=4*1024*1024)
        var p=0;var nodes=0
        fun read(depth:Int):Node {
            require(depth<32 && ++nodes<=100000 && p<bytes.size)
            val start=p
            val type=bytes[p++].toInt().toChar()
            val value:Any=when(type){
                'i'->{val e=bytes.indexFrom(p,'e'.code.toByte());require(e>=p&&e-p<=20);val s=String(bytes,p,e-p,Charsets.US_ASCII);require(s.matches(Regex("0|-?[1-9][0-9]*")));p=e+1;s.toLong()}
                'l'->{val a=mutableListOf<Node>();while(p<bytes.size&&bytes[p]!='e'.code.toByte())a.add(read(depth+1));require(p<bytes.size);p++;a}
                'd'->{val a=linkedMapOf<String,Node>();while(p<bytes.size&&bytes[p]!='e'.code.toByte()){val k=read(depth+1).text();require(!a.containsKey(k));a[k]=read(depth+1)};require(p<bytes.size);p++;a}
                in '0'..'9'->{p--;val e=bytes.indexFrom(p,':'.code.toByte());require(e>=p&&e-p<=8);val len=String(bytes,p,e-p,Charsets.US_ASCII).toInt();p=e+1;require(len>=0&&len<=bytes.size-p);bytes.copyOfRange(p,p+len).also{p+=len}}
                else->error("Metadados torrent inválidos.")
            }
            return Node(value,start,p)
        }
        val n=read(0);require(!exact||p==bytes.size);return n
    }
    private fun ByteArray.indexFrom(start:Int,v:Byte):Int {for(i in start until size)if(this[i]==v)return i;return -1}
}
data class TorrentFile(val index:Int,val name:String,val offset:Long,val length:Long)
data class TorrentMeta(val hash:ByteArray,val pieceLength:Int,val hashes:ByteArray,val files:List<TorrentFile>,val total:Long,val trackers:List<String>) {
    fun pieceSize(index:Int):Int {require(index in 0 until hashes.size/20);return minOf(pieceLength.toLong(),total-index.toLong()*pieceLength).toInt()}
    fun verify(index:Int,data:ByteArray)=data.size==pieceSize(index)&&sha1(data).contentEquals(hashes.copyOfRange(index*20,index*20+20))
    companion object {
        fun sha1(data:ByteArray)=MessageDigest.getInstance("SHA-1").digest(data)
        fun parseTorrent(data:ByteArray):TorrentMeta {
            val root=Bencode.parse(data);val info=root.get("info")?:error("Torrent sem metadados.")
            val trackers=(listOfNotNull(root.get("announce")?.text())+(root.get("announce-list")?.list()?.flatMap { it.list().map{n->n.text()} }?:emptyList())).distinct()
            return parseInfo(data.copyOfRange(info.start,info.end),trackers)
        }
        fun parseInfo(raw:ByteArray,trackers:List<String>):TorrentMeta {
            val info=Bencode.parse(raw)
            require(info.get("private")?.num()!=1L){"Torrents privados não são suportados."}
            val length=info.get("piece length")?.num()?:0
            require(length in 16384L..8L*1024*1024){"Tamanho de trecho não suportado."}
            val hashes=info.get("pieces")?.bytes()?:error("Somente BitTorrent v1/híbrido com hashes v1 é suportado.")
            require(hashes.isNotEmpty()&&hashes.size%20==0)
            var offset=0L
            val list=info.get("files")?.list()
            val files=if(list!=null)list.mapIndexed{i,f->
                val n=f.get("length")!!.num();require(n>=0&&n<=Long.MAX_VALUE-offset)
                val name=f.get("path.utf-8")?:f.get("path")?:error("Arquivo sem nome.")
                TorrentFile(i,name.list().joinToString("/"){it.text()}.take(512),offset,n).also{offset+=n}
            } else {val n=info.get("length")!!.num();require(n>0);offset=n;listOf(TorrentFile(0,(info.get("name.utf-8")?:info.get("name"))!!.text().take(512),0,n))}
            require(offset>0&&(offset-1)/length+1==hashes.size.toLong()/20)
            return TorrentMeta(sha1(raw),length.toInt(),hashes,files,offset,trackers.filter{validTracker(it)}.distinct().take(12))
        }
        fun validTracker(s:String):Boolean=runCatching{val u=URI(s);u.scheme?.lowercase(java.util.Locale.ROOT) in listOf("https","udp")&&u.host!=null&&u.userInfo==null&&u.fragment==null&&s.length<=1024&&(u.port==-1||u.port in 1..65535)&&( !u.scheme.equals("udp",true)||u.port in 1..65535)}.getOrDefault(false)
    }
}
data class Magnet(val hash:ByteArray,val trackers:List<String>) {
    companion object {
        fun parse(value:String):Magnet {
            require(value.startsWith("magnet:?",true)&&value.length<=8192)
            val q=value.substringAfter('?').split('&').map{it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=',""),"UTF-8")}
            val xt=q.firstOrNull{it.first=="xt"&&it.second.startsWith("urn:btih:",true)}?.second?.substring(9)?:error("Magnet sem hash BitTorrent v1.")
            val hash=if(xt.matches(Regex("[a-fA-F0-9]{40}")))ByteArray(20){xt.substring(it*2,it*2+2).toInt(16).toByte()}
            else {require(xt.matches(Regex("[A-Za-z2-7]{32}")));val abc="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";val out=ByteArray(20);var bits=0;var v=0;var n=0;for(c in xt.uppercase(java.util.Locale.ROOT)){v=(v shl 5) or abc.indexOf(c);bits+=5;if(bits>=8){bits-=8;out[n++]=(v shr bits).toByte()}};out}
            val trackers=q.filter{it.first.equals("tr",true)}.map{it.second.trim().replace("\\://","://")}.filter(TorrentMeta::validTracker).distinct().take(12)
            // Trackerless public magnets use bounded DHT discovery.
            return Magnet(hash,trackers)
        }
    }
}
