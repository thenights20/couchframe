package com.couchframe.tv
import org.junit.Test
import org.junit.Assert.*
class Beta5Test {
    @Test fun codedResolution(){
        assertEquals("4K UHD",QualityInfo.label(3840,2160))
        assertEquals("4K UHD",QualityInfo.label(3840,1608))
        assertEquals("1080p",QualityInfo.label(1920,1080))
        assertEquals("720p",QualityInfo.label(1280,720))
        assertEquals("Não verificada",QualityInfo.label(0,0))
    }
    @Test fun trackerlessMagnet(){
        val m=Magnet.parse("magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567")
        assertEquals(20,m.hash.size);assertTrue(m.trackers.isEmpty())
    }
    @Test fun boundedRead(){
        assertArrayEquals(byteArrayOf(1,2),CloudLibrary.bounded(byteArrayOf(1,2).inputStream(),2))
        try{CloudLibrary.bounded(byteArrayOf(1,2,3).inputStream(),2);fail("Over limit")}catch(_:IllegalArgumentException){}
    }
}
