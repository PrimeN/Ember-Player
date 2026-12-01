package app.ember.player

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MimeTypes
import app.ember.tv.player.PlayRequest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class)
class ExternalIntentRoutingTest {
    private fun resolves(url:String,type:String?):Boolean {
        val app:Application=RuntimeEnvironment.getApplication()
        val intent=Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url),type)
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(app.packageName)
        return app.packageManager.queryIntentActivities(intent,PackageManager.MATCH_DEFAULT_ONLY)
            .any {it.activityInfo.name==OpenMediaActivity::class.java.name}
    }
    @Test fun dedicatedStreamSchemesResolveWithAndWithoutMediaTypes() {
        for(scheme in listOf("rtsp","rtmp","rtmps","rtp","srtp","udp","tcp")) {
            val url="$scheme://media.example:1234/live"
            assertTrue(url,ExternalMedia.allowed(url))
            assertTrue(url,resolves(url,null))
            assertTrue(url,resolves(url,"video/mp4"))
            assertTrue(url,resolves(url,"audio/mpeg"))
        }
    }
    @Test fun webLinksNeedAMediaTypeAndNeverMatchTheBrowserRole() {
        for(scheme in listOf("http","https")) {
            assertFalse(resolves("$scheme://www.example.com/",null))
            assertFalse(resolves("$scheme://media.example/video.mp4",null))
            assertFalse(resolves("$scheme://www.example.com/page","text/html"))
            assertTrue(resolves("$scheme://media.example/live","video/mp4"))
            assertTrue(resolves("$scheme://media.example/live","audio/mpeg"))
            assertTrue(resolves("$scheme://media.example/live","application/vnd.apple.mpegurl"))
        }
    }
    @Test fun contentUrisStillNeedAMediaTypeAndLocalFilesAreNotExposed() {
        assertTrue(resolves("content://documents.example/video/1","video/mp4"))
        assertFalse(resolves("content://documents.example/video/1",null))
        assertFalse(resolves("file:///data/private.mp4","video/mp4"))
        assertFalse(resolves("unknown://media.example/live",null))
    }
    @Test fun externalStreamHandoffPreservesAdaptiveMimeAndSanitizedHeaders() {
        val app = RuntimeEnvironment.getApplication()
        val uri = Uri.parse("https://media.example/play?id=opaque%2Fsignature")
        val request = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.apple.mpegurl")
            .putExtra("headers", Bundle().apply {
                putString("Referer", "https://media.example/")
                putString("Cookie", "session=example")
                putString("Range", "bytes=30-89")
                putString("Broken", "one\r\ntwo")
            })
            .putExtra("User-Agent", "External player")
            .putExtra(PlayRequest.EXTRA_START_OVER, true)
        val forwarded = ExternalMedia.forward(app, request, uri)
        assertEquals(uri.toString(), forwarded.getStringExtra(PlayRequest.EXTRA_URL))
        assertEquals(MimeTypes.APPLICATION_M3U8, forwarded.getStringExtra(PlayRequest.EXTRA_STREAM_MIME))
        assertTrue(forwarded.getBooleanExtra(PlayRequest.EXTRA_EXTERNAL_HTTP, false))
        assertFalse(forwarded.hasExtra(PlayRequest.EXTRA_START_OVER))
        assertEquals(mapOf("Referer" to "https://media.example/", "Cookie" to "session=example", "User-Agent" to "External player"),
            PlayRequest.headers(forwarded))
    }

    @Test fun externalHeaderArraysAreAcceptedOnlyForWebStreams() {
        val app = RuntimeEnvironment.getApplication()
        val request = Intent(Intent.ACTION_VIEW).putExtra("headers", arrayOf("Origin", "https://media.example", "Host", "other.example", "orphan"))
        for ((url, expected) in listOf(
            "https://media.example/download" to mapOf("Origin" to "https://media.example"),
            "content://documents.example/1" to emptyMap(),
        )) {
            val uri = Uri.parse(url)
            val forwarded = ExternalMedia.forward(app, request, uri)
            assertEquals(expected, PlayRequest.headers(forwarded))
        }
    }

    @Test fun voiceSearchDoesNotAdvertiseAnUnsupportedServiceIntent() {
        val app:Application=RuntimeEnvironment.getApplication()
        val request=Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").setPackage(app.packageName)
        assertTrue(app.packageManager.queryIntentServices(request,0).isEmpty())
    }
}
