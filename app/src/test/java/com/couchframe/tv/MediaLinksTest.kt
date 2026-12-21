package com.couchframe.tv
import org.junit.Assert.*
import org.junit.Test

class MediaLinksTest {
    @Test fun driveCanonical(){
        assertEquals("https://drive.google.com/uc?export=download&id=abc123&resourcekey=0-xyz",MediaLinks.driveFile("https://drive.google.com/file/d/abc123/view?resourcekey=0-xyz"))
        assertEquals("https://drive.google.com/uc?export=download&id=abc123",MediaLinks.driveFile("https://drive.google.com/open?id=abc123"))
        val explicit="https://drive.usercontent.google.com/download?id=abc123&confirm=chosen"
        assertEquals(explicit,MediaLinks.driveFile(explicit))
        assertNull(MediaLinks.driveFile("https://drive.google.com.evil.example/file/d/abc123/view"))
        assertNull(MediaLinks.driveFile("https://drive.google.com/drive/folders/abc123"))
    }
    @Test fun genericCandidates(){
        for(ext in listOf("mp4","mkv","m3u8","mpd"))assertTrue(MediaLinks.candidate("https://example.com/video.$ext?token=example"))
        assertTrue(MediaLinks.candidate("https://example.com/media","video/mp4"))
        assertFalse(MediaLinks.candidate("https://example.com/segment.ts","video/mp2t"))
        assertFalse(MediaLinks.candidate("https://example.com/segment.m4s"))
        assertFalse(MediaLinks.candidate("https://example.com/page","text/html"))
        assertFalse(MediaLinks.candidate("blob:https://example.com/abc"))
        assertFalse(MediaLinks.candidate("http://example.com/test.mp4"))
    }
}
