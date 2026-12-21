package com.couchframe.tv

import org.junit.Assert.*
import org.junit.Test

class UpdateTrustTest {
    private val permanent="a".repeat(64)
    private val temporary="b".repeat(64)
    @Test fun modernSignerIsPreferred(){
        assertEquals(setOf(permanent),UpdateTrust.certificateSet(setOf(permanent.uppercase()),setOf(temporary)))
    }
    @Test fun missingModernArchiveSignerUsesLegacy(){
        val archive=UpdateTrust.certificateSet(emptySet(),setOf(permanent))
        UpdateTrust.verify(setOf(permanent),archive,permanent)
    }
    @Test fun actualMismatchCannotBeHiddenByLegacy(){
        val archive=UpdateTrust.certificateSet(setOf(temporary),setOf(permanent))
        assertThrows(IllegalArgumentException::class.java){UpdateTrust.verify(setOf(permanent),archive,permanent)}
    }
    @Test fun missingBothApisIsNotMisreportedAsDifferent(){
        val err=assertThrows(IllegalArgumentException::class.java){UpdateTrust.verify(setOf(permanent),emptySet(),permanent)}
        assertTrue(err.message!!.contains("não retornou"))
    }
    @Test fun advertisedSignerMustMatchInstalledAndArchive(){
        assertThrows(IllegalArgumentException::class.java){UpdateTrust.verify(setOf(permanent),setOf(permanent),temporary)}
        assertThrows(IllegalArgumentException::class.java){UpdateTrust.verify(setOf(permanent),setOf(temporary),permanent)}
        assertFalse(UpdateTrust.compatible(setOf(permanent,temporary),permanent))
        assertFalse(UpdateTrust.compatible(emptySet(),permanent))
        assertFalse(UpdateTrust.compatible(setOf(permanent),"invalid"))
    }
    @Test fun onlyOfficialNewerReleaseQualifies(){
        assertTrue(UpdateTrust.officialTag("v2.0.33-ptbr"))
        assertFalse(UpdateTrust.officialTag("v2.0.31-beta5-test"))
        assertFalse(UpdateTrust.officialTag("v2.0.25-beta5-test"))
        assertTrue(UpdateTrust.isNewer(20005,20004))
        assertFalse(UpdateTrust.isNewer(20005,20005))
        assertFalse(UpdateTrust.isNewer(20004,20005))
    }
}
