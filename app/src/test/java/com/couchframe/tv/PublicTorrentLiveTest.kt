package com.couchframe.tv

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Opt-in external integration test. Only the licensed Blender samples listed at
 * https://www.utorrent.com/licensed-samples/ are used. No upload or complete movie.
 * Fail on unavailable public peers; never substitute a local fixture for this test.
 */
class PublicTorrentLiveTest {
    @Test(timeout=420000) fun publicDhtMetadataAndPartialVideoDecode(){
        assumeTrue("CI public network test is opt-in",System.getenv("FRAMEXTV_LIVE_TEST")=="1")
        val url=URL("https://d2rkvwn9o31ezi.cloudfront.net/Big%20Buck%20Bunny.torrent")
        val connection=url.openConnection() as HttpURLConnection
        val raw=try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout=12000;connection.readTimeout=12000
            assertEquals(200,connection.responseCode)
            connection.inputStream.use{TorrentInput.read(it)}
        } finally {connection.disconnect()}
        val original=TorrentMeta.parseTorrent(raw)
        val file=original.files.filter{it.name.endsWith(".mp4",true)||it.name.endsWith(".mkv",true)||it.name.endsWith(".avi",true)||it.name.endsWith(".mov",true)}.maxByOrNull{it.length}
            ?:error("Licensed sample has no supported video")
        assertTrue("Test requires a video larger than the partial read budget",file.length>24L*1024*1024)
        println("PUBLIC_SAMPLE bytes=${file.length}, pieceBytes=${original.pieceLength}, compatibleTrackers=${original.trackers.size}")
        val discovered=DhtLookup(original.hash).use{it.query()}
        println("PUBLIC_DHT peers=${discovered.size}")
        assertTrue("No public DHT peers returned",discovered.isNotEmpty())
        assertTrue(discovered.all{PublicPeers.allowed(it.address)})
        // Resolve metadata without the .torrent trackers, by public DHT.
        val info=TorrentWire(original.hash,emptyList()).use{it.metadata()}
        assertArrayEquals(original.hash,TorrentMeta.sha1(info))
        println("PUBLIC_MAGNET verifiedMetadataBytes=${info.size}")
        val meta=TorrentMeta.parseInfo(info,original.trackers)
        val selected=meta.files.first{it.index==file.index}
        val temp=File.createTempFile("framextv-licensed-prefix-", "."+file.name.substringAfterLast('.'))
        try {
            TorrentStream(meta,selected).use{stream->
                val cap=minOf(12L*1024*1024,selected.length/4)
                val buffer=ByteArray(64*1024)
                var pos=0L
                temp.outputStream().use{out->
                    while(pos<cap){
                        val n=stream.copy(pos,buffer,0,minOf(buffer.size.toLong(),cap-pos).toInt())
                        assertTrue("Partial stream ended early",n>0)
                        out.write(buffer,0,n);pos+=n
                    }
                }
                assertTrue("No public peers observed by streaming engine",stream.peerCount>0)
                println("PUBLIC_STREAM peers=${stream.peerCount}, partialBytes=$pos, fileBytes=${selected.length}")
                // Exercise seeking directly to a non-sequential piece; piece hashes are checked by TorrentWire.
                val seek=selected.length/2
                assertTrue(stream.copy(seek,buffer,0,buffer.size)>0)
                println("PUBLIC_SEEK offset=$seek")
            }
            // Decode actual video from the partial prefix, not from the full movie or an HTTP webseed.
            val frame=File.createTempFile("framextv-licensed-frame-",".png")
            val ffmpegLog=File.createTempFile("framextv-ffmpeg-",".log")
            try {
                val process=ProcessBuilder("ffmpeg","-nostdin","-v","error","-y","-i",temp.absolutePath,
                    "-frames:v","1",frame.absolutePath).redirectErrorStream(true).redirectOutput(ffmpegLog).start()
                try{
                    assertTrue("FFmpeg timed out",process.waitFor(30,TimeUnit.SECONDS))
                    assertTrue("Partial bytes did not produce a video frame: "+ffmpegLog.readText().takeLast(2000),frame.length()>0)
                    println("PUBLIC_DECODE frameBytes=${frame.length()} (JVM engine + FFmpeg, not Android Media3)")
                } finally {process.destroyForcibly()}
            } finally {frame.delete();ffmpegLog.delete()}
        } finally {temp.delete()}
    }
}
