package app.ember.tv

import android.app.Application
import android.net.Uri
import app.ember.tv.data.HttpException
import app.ember.tv.data.OpenSubtitlesSession
import app.ember.tv.data.Subtitles
import java.io.File
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class OpenSubtitlesMatchingTest {
    @Test fun expiredTokensAreRenewedOnceAndAPasswordChangeStartsANewSession() = runBlocking {
        val session = OpenSubtitlesSession()
        var signIns = 0
        suspend fun login(): String = "token-${++signIns}"
        val tokens = mutableListOf<String?>()
        assertEquals("token-2", session.request("user", "first", "key", ::login) {
            tokens += it
            if (it == "token-1") throw HttpException(401, "")
            it
        })
        assertEquals(listOf("token-1", "token-2"), tokens)
        assertEquals("token-2", session.request("user", "first", "key", ::login) { it })
        assertEquals("token-3", session.request("user", "changed", "key", ::login) { it })

        try {
            session.request("user", "changed", "key", ::login) { throw HttpException(401, "") }
            fail("Expected the second 401 to propagate")
        } catch (error: HttpException) {
            assertEquals(401, error.code)
            assertEquals(4, signIns)
        }
        assertEquals("token-5", session.request("user", "changed", "key", ::login) { it })
    }

    @Test fun localFilesUseTheSameFingerprintAsHttpFilesAndGetSeparateSearches() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val size = 131_080
        val media = File.createTempFile("media", ".mkv", app.cacheDir).apply {
            writeBytes(ByteArray(size).also { it[0] = 1; it[65_536] = 99; it[size - 65_536] = 2 })
        }
        try {
            val hash = checkNotNull(Subtitles.movieHash(app, Uri.fromFile(media)))
            assertEquals("000000000002000b" to size.toLong(), hash)
            val q = Subtitles.Query(null, true, null, null, "The.Film.2024.2160p.WEB-DL.mkv?secret=discard", hash.first, hash.second)
            val (byHash, byTitle) = Subtitles.openSubsSearchUrls(q, listOf("en")).map { it.toHttpUrl() }
            assertEquals(hash.first, byHash.queryParameter("moviehash"))
            assertNull(byHash.queryParameter("query"))
            assertEquals("The Film", byTitle.queryParameter("query"))
            assertNull(byTitle.queryParameter("moviehash"))
            assertEquals("en", byTitle.queryParameter("languages"))
        } finally {
            media.delete()
        }
    }
}
