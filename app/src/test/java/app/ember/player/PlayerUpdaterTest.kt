package app.ember.player

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class PlayerUpdaterTest {
    private val digest = "a".repeat(64)

    private fun asset(name: String, checksum: String = "sha256:$digest", size: Long = 100) =
        """{"name":"$name","size":$size,"digest":"$checksum","browser_download_url":"https://untrusted.example/pkg"}"""

    private fun payload(vararg assets: String, tag: String = "v1.10.0", flags: String = "") =
        """{"tag_name":"$tag","body":"Fixes","assets":[${assets.joinToString(",")}]$flags}"""

    @Test fun selectsTheSignedReleaseNamingConventionForTheDevicesPreferredAbi() {
        val metadata = payload(asset("ember-player-1.10.0.apk"), asset("ember-player-1.10.0-arm64-v8a.apk"),
            asset("ember-player-1.10.0-armeabi-v7a.apk"), asset("ember-player-1.10.0.aab"))
        val release = PlayerUpdater.parse(metadata, listOf("armeabi-v7a"))!!
        assertEquals("1.10.0", release.version)
        assertEquals("Fixes", release.notes)
        assertEquals(digest, release.sha256)
        assertEquals("https://github.com/PrimeN/Ember-Player/releases/download/v1.10.0/ember-player-1.10.0-armeabi-v7a.apk",
            release.asset.toString())
        assertTrue(PlayerUpdater.parse(metadata, listOf("arm64-v8a", "armeabi-v7a"))!!.asset.encodedPath.endsWith("-arm64-v8a.apk"))
        assertNull(PlayerUpdater.parse(metadata, listOf("x86_64")))
    }

    @Test fun usesUniversalAsFallbackAndRejectsUnverifiedOrUnpublishedBuilds() {
        val universal = asset("ember-player-1.10.0.apk")
        val arm = asset("ember-player-1.10.0-arm64-v8a.apk", checksum = "")
        val abis = listOf("arm64-v8a")
        assertTrue(PlayerUpdater.parse(payload(arm, universal), abis)!!.asset.encodedPath.endsWith("/ember-player-1.10.0.apk"))
        assertNull(PlayerUpdater.parse(payload(arm), abis))
        assertNull(PlayerUpdater.parse(payload(universal, flags = ""","draft":true"""), abis))
        assertNull(PlayerUpdater.parse(payload(universal, flags = ""","prerelease":true"""), abis))
        assertNull(PlayerUpdater.parse(payload(universal, tag = "beta-build"), abis))
        assertNull(PlayerUpdater.parse(payload(asset("ember-player-1.10.0.apk", size = Long.MAX_VALUE)), abis))
    }

    @Test fun comparesVersionsNumericallyAndRestrictsArtifactRedirects() {
        assertTrue(PlayerUpdater.newer("1.10.0", "1.9.99"))
        assertFalse(PlayerUpdater.newer("1.9.99", "1.10.0"))
        assertFalse(PlayerUpdater.newer("1.10.0", "1.10.0"))
        assertTrue(PlayerUpdater.redirectAllowed("https://release-assets.githubusercontent.com/blob".toHttpUrl()))
        assertFalse(PlayerUpdater.redirectAllowed("http://release-assets.githubusercontent.com/blob".toHttpUrl()))
        assertFalse(PlayerUpdater.redirectAllowed("https://release-assets.githubusercontent.com.evil.example/blob".toHttpUrl()))
        assertFalse(PlayerUpdater.redirectAllowed("https://release-assets.githubusercontent.com:444/blob".toHttpUrl()))
    }
}
