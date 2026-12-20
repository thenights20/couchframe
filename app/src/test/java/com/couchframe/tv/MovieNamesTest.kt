package com.couchframe.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class MovieNamesTest {
    @Test fun standardRelease() { assertEquals(MovieNames.Guess("Interestelar","2014"),MovieNames.guess("Interestelar.2014.2160p.mkv")) }
    @Test fun noYear() { assertEquals(MovieNames.Guess("Meu filme",null),MovieNames.guess("Meu_filme_1080p.mp4")) }
    @Test fun numericTitle() { assertEquals(MovieNames.Guess("1917","2019"),MovieNames.guess("1917.2019.1080p.mp4")) }
    @Test fun rejectHtml() { assertEquals(false,SourceResolver.isVideo("text/html","video.mp4")) }
    @Test fun acceptMkv() { assertEquals(true,SourceResolver.isVideo("application/octet-stream","video.mkv")) }
    @Test fun rejectZip() { assertEquals(false,SourceResolver.isVideo("application/zip","video.mkv")) }
}
