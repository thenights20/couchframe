package com.couchframe.tv
import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.net.*
import java.nio.ByteBuffer
import kotlin.concurrent.thread

class TorrentTest {
    private val data=ByteArray(16384){(it%127).toByte()}
    private fun raw()="d6:lengthi16384e4:name8:demo.mp412:piece lengthi16384e6:pieces20:".toByteArray()+TorrentMeta.sha1(data)+"e".toByteArray()
    @Test fun parsesAndVerifies() {
        val meta=TorrentMeta.parseInfo(raw(),listOf("udp://tracker.example:80"))
        assertEquals("demo.mp4",meta.files.single().name)
        assertEquals(16384,meta.pieceSize(0));assertTrue(meta.verify(0,data));assertFalse(meta.verify(0,ByteArray(16384)))
        val torrent="d8:announce24:udp://tracker.example:804:info".toByteArray()+raw()+"e".toByteArray()
        assertArrayEquals(meta.hash,TorrentMeta.parseTorrent(torrent).hash)
        val hash=meta.hash.joinToString(""){"%02x".format(it.toInt() and 255)}
        assertArrayEquals(meta.hash,Magnet.parse("magnet:?xt=urn:btih:$hash&tr=udp%3A%2F%2Ftracker.example%3A80").hash)
    }
    @Test fun cacheEviction() {
        val c=PieceCache(32);c.put(0,ByteArray(16));c.put(1,ByteArray(16));c.get(0);c.put(2,ByteArray(16))
        assertNull(c.get(1));assertNotNull(c.get(0));assertEquals(32,c.size);c.clear();assertEquals(0,c.size)
    }
    @Test fun peerReturnsVerifiedPiece() {
        val meta=TorrentMeta.parseInfo(raw(),emptyList())
        val server=ServerSocket(0,1,InetAddress.getLoopbackAddress())
        server.soTimeout=4000
        val worker=thread(isDaemon=true) {
            server.use{it.accept().use{s->
                s.soTimeout=4000
                val input=DataInputStream(s.getInputStream());val output=DataOutputStream(s.getOutputStream())
                val h=ByteArray(68);input.readFully(h);output.write(h);output.flush()
                assertEquals(1,input.readInt());assertEquals(2,input.readUnsignedByte())
                output.writeInt(1);output.writeByte(1);output.flush()
                assertEquals(13,input.readInt());assertEquals(6,input.readUnsignedByte());assertEquals(0,input.readInt());assertEquals(0,input.readInt());assertEquals(data.size,input.readInt())
                output.writeInt(data.size+9);output.writeByte(7);output.writeInt(0);output.writeInt(0);output.write(data);output.flush()
            }}
        }
        TorrentWire(meta.hash,emptyList(),meta.total,listOf(InetSocketAddress(InetAddress.getLoopbackAddress(),server.localPort))).use{assertArrayEquals(data,it.piece(meta,0))}
        worker.join(5000);assertFalse(worker.isAlive)
    }
    @Test fun seekAndEpisode(){
        assertEquals(0L,PlaybackRules.seek(5000,100000,-1,0))
        assertEquals(40000L,PlaybackRules.seek(10000,100000,1,5))
        assertEquals(100000L,PlaybackRules.seek(80000,100000,1,15))
        assertEquals(Triple("show",2,5),PlaybackRules.episode("Show.S02E05.1080p.mkv"))
    }
}
