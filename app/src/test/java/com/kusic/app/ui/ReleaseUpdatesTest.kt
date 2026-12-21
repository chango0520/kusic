package com.kusic.app.ui
import com.kusic.app.data.*
import org.junit.Assert.*
import org.junit.Test
class ReleaseUpdatesTest {
    @Test fun numericStableComparison() {
        assertTrue(isNewer("v1.10.0","1.9.9"))
        assertFalse(isNewer("v1.3.0","1.3.1"))
        assertFalse(isNewer("1.3.1","1.3.1"))
        assertFalse(isNewer("v2.0.0-beta","1.3.1"))
        assertFalse(isNewer("v2.0.0/redirect","1.3.1"))
    }
    @Test fun requirePublicReleaseWithApk() {
        val data="""{"tag_name":"v1.3.2","draft":false,"prerelease":false,"assets":[{"name":"signed.apk"}]}"""
        assertEquals("v1.3.2",stableTag(data))
        assertTrue(runCatching {stableTag(data.replace("false","true"))}.isFailure)
        assertTrue(runCatching {stableTag(data.replace(".apk",".zip"))}.isFailure)
    }
}
