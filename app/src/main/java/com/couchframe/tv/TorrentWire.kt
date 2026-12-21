package com.couchframe.tv

import java.io.*
import java.net.*
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.min

/** Outbound-only tracker/peer transport. No listener, persistent media, or upload. */
class TorrentWire(private val hash:ByteArray,private val trackers:List<String>,private val total:Long=1,internal val testPeers:List<InetSocketAddress> = emptyList()):Closeable {
    data class Peers(val addresses:List<InetSocketAddress>,val seeders:Int)
    private val random=SecureRandom()
    private val peerId=ByteArray(20).also{random.nextBytes(it);"-FX0400-".toByteArray().copyInto(it)}
    private val closed=AtomicBoolean(false)
    @Volatile private var socket:Socket?=null
    @Volatile private var udp:DatagramSocket?=null
    @Volatile private var http:HttpURLConnection?=null
    @Volatile private var dht:DhtLookup?=null
    internal var testDiscovery:((Boolean)->Peers)?=null
    private var trackerCursor=0
    @Volatile var peers=Peers(testPeers,0);private set
    private var lastAnnounce=if(testPeers.isEmpty())0L else System.currentTimeMillis()
    private fun alive(){require(!closed.get()){"Torrent encerrado."}}
    private var routingHints=emptyList<InetSocketAddress>()
    private val failedPeers=linkedMapOf<InetSocketAddress,Long>()
    private fun failed(address:InetSocketAddress){
        failedPeers.remove(address)
        failedPeers[address]=System.nanoTime()+60_000_000_000L
        while(failedPeers.size>160)failedPeers.remove(failedPeers.keys.first())
    }
    private fun choices(discovered:Peers,tried:Set<InetSocketAddress>):List<InetSocketAddress>{
        val now=System.nanoTime()
        failedPeers.entries.removeAll{it.value<=now}
        val fresh=discovered.addresses.filter{it !in tried}
        return fresh.sortedWith(compareBy<InetSocketAddress>{it in failedPeers}.thenBy{failedPeers[it]?:0L}).take(8)
    }
    private fun esc(a:ByteArray)=a.joinToString(""){"%%%02X".format(it.toInt() and 255)}
    private fun bounded(input:InputStream,max:Int):ByteArray {val out=ByteArrayOutputStream();val b=ByteArray(8192);while(true){alive();val n=input.read(b);if(n<0)break;require(out.size()+n<=max);out.write(b,0,n)};return out.toByteArray()}
    private fun https(tracker:String):Peers {
        val u=URL(tracker+(if(tracker.contains('?'))"&" else "?")+"info_hash="+esc(hash)+"&peer_id="+esc(peerId)+"&port=6881&uploaded=0&downloaded=0&left="+total+"&compact=1&numwant=50")
        require(InetAddress.getAllByName(u.host).all{PublicPeers.allowed(it)})
        val c=u.openConnection() as HttpURLConnection;http=c
        try{alive();c.instanceFollowRedirects=false;c.connectTimeout=5000;c.readTimeout=6000;require(c.responseCode==200)
            val n=Bencode.parse(c.inputStream.use{bounded(it,262144)});require(n.get("failure reason")==null)
            val v4=runCatching{PublicPeers.compact(n.get("peers")?.bytes()?:byteArrayOf())}.getOrDefault(emptyList())
            val v6=runCatching{PublicPeers.compact(n.get("peers6")?.bytes()?:byteArrayOf(),16)}.getOrDefault(emptyList())
            return Peers((v4+v6).distinct(),(n.get("complete")?.num()?:0).coerceIn(0,Int.MAX_VALUE.toLong()).toInt())
        }finally{c.disconnect();http=null}
    }
    private fun udp(tracker:String):Peers {
        val uri=URI(tracker);require(uri.port in 1..65535)
        val target=InetSocketAddress(uri.host,uri.port)
        require(!target.isUnresolved&&PublicPeers.allowed(target.address))
        val s=DatagramSocket();udp=s
        try{s.connect(target);s.soTimeout=3000
            fun exchange(bytes:ByteArray,action:Int,tx:Int):ByteBuffer {alive();s.send(DatagramPacket(bytes,bytes.size));val response=ByteArray(4096);val packet=DatagramPacket(response,response.size);s.receive(packet);require(packet.length>=8);val b=ByteBuffer.wrap(response,0,packet.length);require(b.int==action&&b.int==tx);return b}
            var tx=random.nextInt()
            val connection=exchange(ByteBuffer.allocate(16).putLong(0x41727101980L).putInt(0).putInt(tx).array(),0,tx).long
            tx=random.nextInt()
            val b=ByteBuffer.allocate(98).putLong(connection).putInt(1).putInt(tx).put(hash).put(peerId).putLong(0).putLong(total).putLong(0).putInt(0).putInt(0).putInt(random.nextInt()).putInt(50).putShort(6881.toShort())
            val reply=exchange(b.array(),1,tx);require(reply.remaining()>=12);reply.int;reply.int;val seeders=reply.int.coerceAtLeast(0);val list=ByteArray(reply.remaining());reply.get(list);return Peers(PublicPeers.compact(list,if(target.address is Inet6Address)16 else 4),seeders)
        }finally{s.close();udp=null}
    }
    fun discover(force:Boolean=false):Peers {
        alive()
        testDiscovery?.let{peers=it(force);return peers}
        if(testPeers.isNotEmpty())return Peers(testPeers,0)
        if(!force&&peers.addresses.isNotEmpty()&&System.currentTimeMillis()-lastAnnounce<120000)return peers
        var best=Peers(emptyList(),0)
        // A failed playback round always refreshes DHT, even if a tracker reports many stale peers.
        fun dhtPeers(){
            alive()
            val lookup=DhtLookup(hash,routingHints);dht=lookup
            val extra=try{runCatching{lookup.use{it.query()}}.getOrDefault(emptyList())}finally{dht=null}
            routingHints=(lookup.responsiveNodes+routingHints).distinct().take(8)
            best=Peers((best.addresses+extra).distinct().take(80),best.seeders)
        }
        if(force||trackers.isEmpty())dhtPeers()
        val rotated=if(trackers.isEmpty())emptyList() else trackers.drop(trackerCursor%trackers.size)+trackers.take(trackerCursor%trackers.size)
        for(t in if(best.addresses.size>=8)emptyList() else rotated.take(4)){
            alive();trackerCursor++
            val p=runCatching{if(t.startsWith("udp:",true))udp(t) else https(t)}.getOrNull()?:continue
            best=Peers((best.addresses+p.addresses).distinct().take(80),maxOf(best.seeders,p.seeders))
            if(best.addresses.size>=8)break
        }
        if(!force&&trackers.isNotEmpty()&&best.addresses.size<8)dhtPeers()
        alive()
        peers=Peers((best.addresses+peers.addresses).distinct().take(80),best.seeders)
        lastAnnounce=System.currentTimeMillis()
        return peers
    }
    private inner class Peer(val address:InetSocketAddress):Closeable {
        private val s=Socket()
        private val input:DataInputStream
        private val output:DataOutputStream
        val extensions:Boolean
        var choked=true
        var deadline=System.nanoTime()+25_000_000_000L
        init {
            socket=s
            try{alive();s.connect(address,4500);s.soTimeout=7000;s.tcpNoDelay=true
                input=DataInputStream(BufferedInputStream(s.getInputStream()));output=DataOutputStream(BufferedOutputStream(s.getOutputStream()))
                val reserved=ByteArray(8);reserved[5]=0x10
                output.writeByte(19);output.write("BitTorrent protocol".toByteArray());output.write(reserved);output.write(hash);output.write(peerId);output.flush()
                require(input.readUnsignedByte()==19);val protocol=ByteArray(19);input.readFully(protocol);require(String(protocol,Charsets.US_ASCII)=="BitTorrent protocol")
                input.readFully(reserved);extensions=(reserved[5].toInt() and 16)!=0
                val other=ByteArray(20);input.readFully(other);require(other.contentEquals(hash));input.readFully(other)
            }catch(e:Exception){s.close();throw e}
        }
        fun send(id:Int,payload:ByteArray=byteArrayOf()){alive();output.writeInt(payload.size+1);output.writeByte(id);output.write(payload);output.flush()}
        fun message():Pair<Int,ByteArray>{
            alive();require(System.nanoTime()<deadline){"Tempo de resposta do peer excedido."};val n=input.readInt();require(n in 0..262144)
            if(n==0)return -1 to byteArrayOf()
            val id=input.readUnsignedByte();val b=ByteArray(n-1);input.readFully(b)
            if(id==0)choked=true;if(id==1)choked=false
            return id to b
        }
        override fun close(){s.close();if(socket===s)socket=null}
    }
    private fun metadataFrom(addr:InetSocketAddress):ByteArray =
            Peer(addr).use{p->
                require(p.extensions);p.send(20,byteArrayOf(0)+"d1:md11:ut_metadatai1eee".toByteArray())
                var id=0;var size=0
                for(i in 0..35){val (type,data)=p.message();if(type==20&&data.firstOrNull()==0.toByte()){val h=Bencode.parse(data.copyOfRange(1,data.size));id=h.get("m")?.get("ut_metadata")?.num()?.toInt()?:0;size=h.get("metadata_size")?.num()?.toInt()?:0;break}}
                require(id in 1..255&&size in 1..2*1024*1024)
                val all=ByteArray(size)
                for(piece in 0 until (size+16383)/16384){
                    p.send(20,byteArrayOf(id.toByte())+"d8:msg_typei0e5:piecei${piece}ee".toByteArray())
                    var received=false
                    for(i in 0..100){val (type,data)=p.message();if(type!=20||data.firstOrNull()!=1.toByte())continue
                        val body=data.copyOfRange(1,data.size);val head=Bencode.parse(body,false)
                        if(head.get("piece")?.num()!=piece.toLong())continue
                        require(head.get("msg_type")?.num()==1L)
                        val count=min(16384,size-piece*16384);require(body.size-head.end==count);body.copyInto(all,piece*16384,head.end);received=true;break}
                    require(received)
                }
                require(TorrentMeta.sha1(all).contentEquals(hash));all
            }
    fun metadata():ByteArray {
        val tried=mutableSetOf<InetSocketAddress>()
        repeat(2){round->
            for(addr in choices(discover(round>0),tried)){
                alive();tried.add(addr)
                val result=runCatching{metadataFrom(addr)}.getOrNull()
                if(result!=null){failedPeers.remove(addr);return result}
                failed(addr)
            }
        }
        error(if(tried.isEmpty())"Nenhum peer público encontrado por trackers/DHT." else "Peers encontrados, mas nenhum forneceu metadados Magnet verificáveis.")
    }
    private var current:Peer?=null
    private fun getPiece(p:Peer,index:Int,size:Int):ByteArray {
        p.deadline=System.nanoTime()+25_000_000_000L
        p.send(2)
        for(i in 0..100){if(!p.choked)break;p.message()}
        require(!p.choked)
        val result=ByteArray(size);var offset=0
        while(offset<size){
            val batch=mutableMapOf<Int,Int>()
            repeat(12){if(offset<size){val n=min(16384,size-offset);batch[offset]=n;p.send(6,ByteBuffer.allocate(12).putInt(index).putInt(offset).putInt(n).array());offset+=n}}
            var messages=0
            while(batch.isNotEmpty()){
                require(++messages<=200);val (id,b)=p.message();require(!p.choked)
                if(id!=7||b.size<8)continue
                val buf=ByteBuffer.wrap(b);val piece=buf.int;val begin=buf.int
                if(piece!=index)continue
                val count=batch.remove(begin)?:continue;require(b.size-8==count);b.copyInto(result,begin,8)
            }
        }
        return result
    }
    fun piece(meta:TorrentMeta,index:Int):ByteArray {
        alive()
        val tried=mutableSetOf<InetSocketAddress>()
        val previous=current
        if(previous!=null){
            tried.add(previous.address)
            val data=runCatching{getPiece(previous,index,meta.pieceSize(index)).also{require(meta.verify(index,it))}}.getOrNull()
            if(data!=null)return data
            failed(previous.address);runCatching{previous.close()};current=null
        }
        repeat(2){round->
            for(addr in choices(discover(round>0),tried)){
                alive();tried.add(addr)
                val p=runCatching{Peer(addr)}.getOrNull()
                if(p==null){failed(addr);continue}
                val data=runCatching{getPiece(p,index,meta.pieceSize(index)).also{require(meta.verify(index,it))}}.getOrNull()
                if(data!=null){failedPeers.remove(addr);current=p;return data}
                failed(addr);runCatching{p.close()}
            }
        }
        error(if(tried.isEmpty())"Nenhum peer público encontrado por trackers/DHT." else "Trecho indisponível nos peers encontrados, mesmo após atualizar as conexões.")
    }
    override fun close(){closed.set(true);runCatching{socket?.close()};runCatching{udp?.close()};http?.disconnect();dht?.close()}
}
