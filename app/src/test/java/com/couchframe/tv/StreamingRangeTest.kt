package com.couchframe.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamingRangeTest {
    @Test fun hugeFileRange() {
        val span=StreamingRange.validated(206,"bytes 1048576-1048576/60000000000",1048576,1048576)
        assertEquals(60000000000L,span.total)
    }
    @Test fun lastChunk() {
        val span=StreamingRange.validated(206,"bytes 90-99/100",90,120)
        assertEquals(99L,span.last)
    }
    @Test(expected=IllegalArgumentException::class)
    fun refuseWholeFile() { StreamingRange.validated(200,null,0,4194303) }
    @Test(expected=IllegalArgumentException::class)
    fun refuseWrongStart() { StreamingRange.validated(206,"bytes 0-3/100",4,7) }
    @Test(expected=IllegalArgumentException::class)
    fun refuseOversizedRange() { StreamingRange.validated(206,"bytes 0-99/100",0,1) }
    @Test(expected=IllegalStateException::class)
    fun refuseMissingHeader() { StreamingRange.validated(206,null,0,0) }
    @Test fun policyDoesNotExceed128MB() { assertEquals(4194304L,StreamingRange.CHUNK) }
}
