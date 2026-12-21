package com.couchframe.tv

import org.junit.Assert.*
import org.junit.Test
import java.net.*
import kotlin.concurrent.thread
import java.io.DataInputStream
import java.io.DataOutputStream

class PublicPeersTest {
    private fun compact(vararg ips:Int)=ips.map{it.toByte()}.toByteArray()
    @Test fun filtersPrivateAndDuplicatePeers(){
        val good=compact(8,8,8,8,0x1a,0xe1)
        val list=good+compact(127,0,0,1,0x1a,0xe1)+compact(10,0,0,1,0x1a,0xe1)+
            compact(100,64,0,1,0x1a,0xe1)+compact(192,0,2,1,0x1a,0xe1)+good
        val peers=PublicPeers.compact(list)
        assertEquals(1,peers.size)
        assertEquals(6881,peers.single().port)
        assertEquals("8.8.8.8",peers.single().address.hostAddress)
    }
    @Test fun dhtUsesUnsignedXor(){
        val target=ByteArray(20)
        val near=ByteArray(20).apply{this[0]=0x7f}
        val far=ByteArray(20).apply{this[0]=0x80.toByte()}
        assertTrue(PublicPeers.compareDistance(near,far,target)<0)
        target[0]=0xff.toByte()
        assertTrue(PublicPeers.compareDistance(near,far,target)>0)
    }
    @Test fun dhtFindsCompactPeerThroughLocalUdpFixture(){
        val loop=InetAddress.getLoopbackAddress()
        val server=DatagramSocket(0,loop).apply{soTimeout=4000}
        val worker=thread(isDaemon=true){
            server.use{s->
                val packet=DatagramPacket(ByteArray(2048),2048);s.receive(packet)
                val request=Bencode.parse(packet.data.copyOf(packet.length))
                assertEquals("get_peers",request.get("q")!!.text())
                assertEquals("n4",request.get("a")!!.get("want")!!.list().single().text())
                val tx=request.get("t")!!.bytes()
                val reply="d1:rd2:id20:".toByteArray()+ByteArray(20)+
                    "6:valuesl6:".toByteArray()+compact(8,8,8,8,0x1a,0xe1)+
                    "ee1:t4:".toByteArray()+tx+"1:y1:re".toByteArray()
                val wrongTx=tx.copyOf().apply{this[0]=(this[0].toInt() xor 1).toByte()}
                val wrong="d1:rd2:id20:".toByteArray()+ByteArray(20)+
                    "6:valuesl6:".toByteArray()+compact(1,1,1,1,0x1a,0xe1)+
                    "ee1:t4:".toByteArray()+wrongTx+"1:y1:re".toByteArray()
                s.send(DatagramPacket(wrong,wrong.size,packet.socketAddress))
                s.send(DatagramPacket(reply,reply.size,packet.socketAddress))
            }
        }
        DhtLookup(ByteArray(20),testBootstrap=listOf(InetSocketAddress(loop,server.localPort))).use{
            assertEquals(listOf(InetSocketAddress("8.8.8.8",6881)),it.query())
            assertEquals(1,it.responsiveNodes.size)
        }
        worker.join(5000);assertFalse(worker.isAlive)
    }
    @Test fun refreshTriesNewPeerWithinSamePieceRequest(){
        val data=ByteArray(16384){(it%127).toByte()}
        val raw="d6:lengthi16384e4:name8:demo.mp412:piece lengthi16384e6:pieces20:".toByteArray()+TorrentMeta.sha1(data)+"e".toByteArray()
        val meta=TorrentMeta.parseInfo(raw,emptyList())
        val loop=InetAddress.getLoopbackAddress()
        val stale=ServerSocket(0,1,loop).apply{soTimeout=4000}
        val staleAddress=InetSocketAddress(loop,stale.localPort)
        val staleWorker=thread(isDaemon=true){stale.use{it.accept().close()}}
        val good=ServerSocket(0,1,loop).apply{soTimeout=4000}
        val goodAddress=InetSocketAddress(loop,good.localPort)
        val worker=thread(isDaemon=true){
            good.use{it.accept().use{s->
                s.soTimeout=4000
                val input=DataInputStream(s.getInputStream());val output=DataOutputStream(s.getOutputStream())
                val h=ByteArray(68);input.readFully(h);output.write(h);output.flush()
                assertEquals(1,input.readInt());assertEquals(2,input.readUnsignedByte())
                output.writeInt(1);output.writeByte(1);output.flush()
                assertEquals(13,input.readInt());assertEquals(6,input.readUnsignedByte())
                assertEquals(0,input.readInt());assertEquals(0,input.readInt());assertEquals(data.size,input.readInt())
                output.writeInt(data.size+9);output.writeByte(7);output.writeInt(0);output.writeInt(0);output.write(data);output.flush()
            }}
        }
        val rounds=mutableListOf<Boolean>()
        TorrentWire(meta.hash,emptyList(),meta.total).use{wire->
            wire.testDiscovery={force->rounds.add(force);TorrentWire.Peers(if(force)listOf(staleAddress,goodAddress) else listOf(staleAddress),0)}
            assertArrayEquals(data,wire.piece(meta,0))
        }
        assertEquals(listOf(false,true),rounds)
        worker.join(5000);staleWorker.join(5000);assertFalse(worker.isAlive);assertFalse(staleWorker.isAlive)
    }
    @Test fun escapedTrackerIsNormalized(){
        val hash="0123456789abcdef0123456789abcdef01234567"
        val magnet=Magnet.parse("magnet:?xt=urn:btih:$hash&tr=udp%5C%3A%2F%2Ftracker.example%3A80")
        assertEquals(listOf("udp://tracker.example:80"),magnet.trackers)
    }
    @Test fun defaultCacheRemainsBounded(){
        val cache=PieceCache()
        repeat(20){cache.put(it,ByteArray(4*1024*1024))}
        assertEquals(48*1024*1024,cache.size)
        assertNull(cache.get(0));assertNotNull(cache.get(19));cache.clear();assertEquals(0,cache.size)
    }
}
