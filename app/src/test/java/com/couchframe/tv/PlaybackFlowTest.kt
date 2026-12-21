package com.couchframe.tv

import org.junit.Test
import org.junit.Assert.*

class PlaybackFlowTest {
    @Test fun media3WinsWhenSourceIsSeekable(){
        assertEquals(PlaybackRules.Route.NATIVE,PlaybackRules.route(true,true,true))
        assertEquals(PlaybackRules.Route.NATIVE,PlaybackRules.route(true,true,false))
        assertEquals(PlaybackRules.Route.UNAVAILABLE,PlaybackRules.route(true,false,false))
        assertEquals(PlaybackRules.Route.PROVIDER,PlaybackRules.route(true,false,true))
        assertEquals(PlaybackRules.Route.PROVIDER,PlaybackRules.route(false,false,false))
        assertEquals(PlaybackRules.Route.UNAVAILABLE,PlaybackRules.onProbeFailure(false,true))
        assertEquals(PlaybackRules.Route.PROVIDER,PlaybackRules.onProbeFailure(true,true))
    }
    @Test fun drivePreviewRetainsAccessParametersWithoutGeneratingTokens(){
        val view="https://drive.google.com/file/d/Abcde12345/view?resourcekey=abc_123&authuser=0"
        assertEquals("https://drive.google.com/file/d/Abcde12345/preview?resourcekey=abc_123&authuser=0",MediaLinks.drivePreview(view))
        assertEquals("https://drive.google.com/file/d/Abcde12345/preview",MediaLinks.drivePreview("https://drive.google.com/uc?export=download&id=Abcde12345"))
        assertNull(MediaLinks.drivePreview("https://drive.google.com.evil.example/file/d/Abcde12345/view"))
        assertNull(MediaLinks.drivePreview("http://drive.google.com/file/d/Abcde12345/view"))
        assertFalse(MediaLinks.candidate("https://r1.googlevideo.com/video.mp4"))
        assertFalse(MediaLinks.candidate("https://example.org/segment.m4s","video/mp4"))
        assertFalse(MediaLinks.candidate("blob:https://example.org/123"))
    }
    @Test fun acceleratedSeekingStaysWithinTimeline(){
        assertEquals(0L,PlaybackRules.seek(5000,120000,-1,0))
        assertEquals(120000L,PlaybackRules.seek(100000,120000,1,12))
        assertEquals(40000L,PlaybackRules.seek(10000,120000,1,5))
        assertEquals(20000L,PlaybackRules.seek(10000,120000,1,0))
    }
}
