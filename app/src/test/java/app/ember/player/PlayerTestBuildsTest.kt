package app.ember.player

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PlayerTestBuildsTest {
    @get:Rule val temporary = TemporaryFolder()
    private val now = Instant.parse("2026-12-03T00:00:00Z")
    private val checksum = "b".repeat(64)

    private fun run(branch: String = "beta", repository: String = "PrimeN/Ember-Player", event: String = "push",
                    conclusion: String = "success") =
        """{"workflow_runs":[{"id":7,"run_number":143,"head_branch":"$branch","status":"completed","conclusion":"$conclusion","event":"$event","head_repository":{"full_name":"$repository"}}]}"""

    private fun artifact(name: String = "ember-player-test-1.0.2-test.143-100100143", expires: String = "2026-12-04T00:00:00Z",
                         digest: String = "sha256:$checksum", bytes: Long = 250, expired: Boolean = false) =
        """{"artifacts":[{"id":12,"name":"$name","size_in_bytes":$bytes,"expired":$expired,"expires_at":"$expires","digest":"$digest"}]}"""

    @Test fun onlySuccessfulRunsOnTheRepositoryBetaBranchAreCandidates() {
        assertEquals(7L, PlayerTestBuilds.runs(run()).single().id)
        assertEquals(7L, PlayerTestBuilds.runs(run(event = "workflow_dispatch")).single().id)
        assertTrue(PlayerTestBuilds.runs(run(branch = "main")).isEmpty())
        assertTrue(PlayerTestBuilds.runs(run(repository = "someone/fork")).isEmpty())
        assertTrue(PlayerTestBuilds.runs(run(event = "pull_request")).isEmpty())
        assertTrue(PlayerTestBuilds.runs(run(conclusion = "failure")).isEmpty())
    }

    @Test fun expectsAnUnexpiredSingleApkArtifactWithMatchingBuildNumberAndDigest() {
        val run = PlayerTestBuilds.runs(run()).single()
        val build = PlayerTestBuilds.candidate(run, artifact(), now)!!
        assertEquals("1.0.2-test.143", build.version)
        assertEquals(100100143L, build.testVersionCode)
        assertEquals("ember-player-1.0.2-test.143.apk", build.archiveEntry)
        assertEquals("https://nightly.link/PrimeN/Ember-Player/actions/artifacts/12.zip", build.asset.toString())
        assertNull(PlayerTestBuilds.candidate(run, artifact(name = "Ember-Player-signed-APKs-143"), now))
        assertNull(PlayerTestBuilds.candidate(run, artifact(name = "ember-player-test-1.0.2-test.999-100100999"), now))
        assertNull(PlayerTestBuilds.candidate(run, artifact(name = "ember-player-test-1.0.2-test.143-100100144"), now))
        assertNull(PlayerTestBuilds.candidate(run, artifact(expires = "2026-12-02T00:00:00Z"), now))
        assertNull(PlayerTestBuilds.candidate(run, artifact(expired = true), now))
        assertNull(PlayerTestBuilds.candidate(run, artifact(digest = "none"), now))
        assertNull(PlayerTestBuilds.candidate(run, artifact(bytes = Long.MAX_VALUE), now))
    }

    @Test fun testBuildsAdvanceInOrderAndCanReturnToTheMatchingStableVersion() {
        val beta = PlayerTestBuilds.candidate(PlayerTestBuilds.runs(run()).single(), artifact(), now)!!
        val stable = PlayerRelease("1.0.2", "", "https://github.com".toHttpUrl(), 1, checksum)
        assertTrue(beta.isNewer("1.0.1", 1001))
        assertTrue(beta.isNewer("1.0.2-test.142", 100100142))
        assertFalse(beta.isNewer("1.0.2-test.144", 100100144))
        assertFalse(beta.isNewer("1.0.2", 100200000))
        assertTrue(stable.isNewer(beta.version, 100100143))
        assertFalse(stable.copy(version = "1.0.1").isNewer(beta.version, 100100143))
    }

    @Test fun archivesCannotWriteUnexpectedFiles() = runBlocking {
        val name = "ember-player-1.0.2-test.143.apk"
        fun zip(vararg entries: String): File = temporary.newFile().also { file ->
            ZipOutputStream(file.outputStream()).use { stream ->
                entries.forEach {
                    stream.putNextEntry(ZipEntry(it))
                    stream.write("APK data".toByteArray())
                    stream.closeEntry()
                }
            }
        }
        val destination = temporary.newFile()
        PlayerTestBuilds.extract(zip(name), destination, name)
        assertEquals("APK data", destination.readText())
        for (archive in listOf(zip("../$name"), zip(name, "extra"), zip("incorrect.apk"))) {
            try {
                PlayerTestBuilds.extract(archive, destination, name)
                fail("Unexpected archive accepted")
            } catch (_: IOException) { }
        }
        assertEquals("APK data", destination.readText())
    }

    @Test fun betaRedirectsAreRestrictedToKnownArtifactStorage() {
        val artifact = "https://productionresultssa19.blob.core.windows.net/asset".toHttpUrl()
        assertTrue(PlayerUpdater.redirectAllowed(artifact, testBuild = true))
        assertFalse(PlayerUpdater.redirectAllowed(artifact))
        assertFalse(PlayerUpdater.redirectAllowed("https://other.blob.core.windows.net/asset".toHttpUrl(), testBuild = true))
        assertFalse(PlayerUpdater.redirectAllowed("http://productionresultssa19.blob.core.windows.net/asset".toHttpUrl(), testBuild = true))
    }
}
