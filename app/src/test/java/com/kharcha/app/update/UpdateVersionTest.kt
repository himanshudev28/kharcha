package com.kharcha.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {
    @Test fun readsBuildFromReleaseTag() {
        assertEquals(12, buildFromTag("v1.0.12"))
        assertNull(buildFromTag("v2.0.1"))
        assertNull(buildFromTag("v1.0.12-beta"))
    }

    @Test fun onlyAFullSha256DigestCounts() {
        val hex = "A1".repeat(32)
        assertEquals(hex.lowercase(), sha256FromDigest("sha256:$hex"))
        assertNull(sha256FromDigest(""))
        assertNull(sha256FromDigest("sha256:abc"))
        assertNull(sha256FromDigest("md5:$hex"))
    }

    @Test fun releaseIsNewerOnlyAboveInstalledVersionCode() {
        assertTrue(isNewerBuild(1, installedVersionCode = 1)) // local build vs first CI release
        assertFalse(isNewerBuild(5, installedVersionCode = 6)) // already on 1.0.5
        assertTrue(isNewerBuild(6, installedVersionCode = 6))
    }
}
