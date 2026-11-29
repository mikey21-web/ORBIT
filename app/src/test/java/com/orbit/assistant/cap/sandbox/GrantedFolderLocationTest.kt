package com.orbit.assistant.cap.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GrantedFolderLocationTest {
    private val external = "com.android.externalstorage.documents"
    private val downloads = "com.android.providers.downloads.documents"
    private val volumes = mapOf("primary" to "/storage/emulated/10", "ABCD-1234" to "/storage/ABCD-1234")
    private fun location(authority: String, id: String) = grantedFolderLocation(authority, id, volumes::get)

    @Test fun sameNameInDifferentParentsAndVolumesHasDistinctLocations() {
        assertEquals("/storage/emulated/10/Download/Orbit", location(external, "primary:Download/Orbit"))
        assertEquals("/storage/emulated/10/Documents/Orbit", location(external, "primary:Documents/Orbit"))
        assertEquals("/storage/ABCD-1234/Download/Orbit", location(external, "ABCD-1234:Download/Orbit"))
        assertEquals("/storage/emulated/10/Download/\u5b66\u4e60 %2F", location(downloads, "raw:/storage/emulated/10/Download/\u5b66\u4e60 %2F"))
    }

    @Test fun opaqueIdentifiersAndMalformedPathsDoNotBecomeLocations() {
        assertNull(location("example.cloud", "primary:Download/Orbit"))
        assertNull(location(downloads, "msd:123"))
        assertNull(location(external, "unmounted:Download/Orbit"))
        assertNull(location(external, "primary:/Download/Orbit"))
        assertNull(location(external, "primary:Download/../Orbit"))
        assertNull(location(downloads, "raw:Download/Orbit"))
    }
}
