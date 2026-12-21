package com.couchframe.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchRouteTest {
    @Test fun directDriveMediaAlwaysNative() {
        assertEquals(PlaybackRules.Launch.NATIVE, PlaybackRules.launchRoute(true,true,true,true))
    }
    @Test fun driveWithoutRangesRequiresExplicitPreview() {
        assertEquals(PlaybackRules.Launch.DRIVE_PREVIEW, PlaybackRules.launchRoute(false,false,true,false))
        assertEquals(PlaybackRules.Launch.DRIVE_PREVIEW, PlaybackRules.launchRoute(null,false,true,true))
    }
    @Test fun directMediaWithoutPartialIsRejected() {
        assertEquals(PlaybackRules.Launch.UNAVAILABLE, PlaybackRules.launchRoute(true,false,false,false))
        assertEquals(PlaybackRules.Launch.UNAVAILABLE, PlaybackRules.launchRoute(null,false,false,true))
    }
    @Test fun ordinaryPageRemainsSupported() {
        assertEquals(PlaybackRules.Launch.WEB_PAGE, PlaybackRules.launchRoute(false,false,false,false))
    }
}
