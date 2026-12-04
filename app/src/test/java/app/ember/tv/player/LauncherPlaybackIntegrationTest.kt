package app.ember.tv.player

import android.app.Activity
import android.app.Application
import android.net.Uri
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.ui.PlayerView
import app.ember.tv.player.nuvio.HlsParameterSetInitDataSource
import app.ember.tv.player.nuvio.PlaybackHttp
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import java.io.ByteArrayOutputStream
import java.io.File
import androidx.media3.exoplayer.source.BundledExtractorsAdapter
import androidx.media3.extractor.DiscardingTrackOutput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import app.ember.tv.player.nuvio.DolbyVisionConversionConfig
import app.ember.tv.player.nuvio.DolbyVisionExtractorsFactory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LauncherPlaybackIntegrationTest {
    @Test fun httpPcmReachesReadyThroughThePlaybackThread() {
        val app = org.robolectric.RuntimeEnvironment.getApplication()
        val dataSize = 48_000 * 2 * 4
        val wave = java.nio.ByteBuffer.allocate(44 + dataSize).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(dataSize + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(48_000).putInt(96_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(dataSize).array()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/download") { request ->
            request.responseHeaders.add("Content-Type", "application/octet-stream")
            request.sendResponseHeaders(200, wave.size.toLong())
            request.responseBody.use { it.write(wave) }
        }
        server.start()
        val config = PlaybackConfig()
        val source = Playback.mediaSources(androidx.media3.datasource.DefaultDataSource.Factory(app, PlaybackHttp.factory(3, 3)))
        val player = androidx.media3.exoplayer.ExoPlayer.Builder(app, Playback.Renderers(app, config))
            .setLoadControl(Playback.loadControl(config, app))
            .setMediaSourceFactory(source)
            .build()
        try {
            player.setMediaItem(androidx.media3.common.MediaItem.fromUri("http://127.0.0.1:${server.address.port}/download"))
            player.prepare()
            val deadline = System.nanoTime() + 15_000_000_000L
            val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            while (player.playbackState != androidx.media3.common.Player.STATE_READY && player.playerError == null &&
                System.nanoTime() < deadline) {
                main.idle()
                Thread.sleep(10)
            }
            player.playerError?.let { throw AssertionError("Media3 startup failed with ${it.errorCode}", it) }
            assertEquals(androidx.media3.common.Player.STATE_READY, player.playbackState)
            assertTrue(player.currentTracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSelected })
        } finally {
            player.release()
            server.stop(0)
        }
    }

    @Test fun compatibilityDetachKeepsMedia3SurfaceAndShutter() {
        Robolectric.buildActivity(Activity::class.java).setup().use { activity ->
            val playerView = PlayerView(activity.get())
            activity.get().setContentView(playerView)
            val standard = playerView.videoSurfaceView as SurfaceView
            val parent = standard.parent as ViewGroup
            val shutter = playerView.findViewById<View>(androidx.media3.ui.R.id.exo_shutter)
            val holder = standard.holder

            val compatibility = MpvSurfaceView(standard)
            compatibility.attach()
            assertNotSame(holder, compatibility.view.holder)
            assertTrue(parent.indexOfChild(compatibility.view) < parent.indexOfChild(shutter))
            compatibility.detach()
            assertNull(compatibility.view.parent)
            assertSame(standard, playerView.videoSurfaceView)
            assertSame(holder, standard.holder)
        }
    }

    @Test fun unlabelledDolbyVisionProfile8CanUseHevcWithoutAcceptingProfile5OrExplicitSdr() {
        val unlabelled = Format.Builder().setCodecs("dvhe.08.06").build()
        val sdr = ColorInfo.Builder().setColorSpace(C.COLOR_SPACE_BT709)
            .setColorTransfer(C.COLOR_TRANSFER_SDR).build()
        assertTrue(DolbyVisionPolicy.hdr10Base(unlabelled))
        assertFalse(DolbyVisionPolicy.hdr10Base(unlabelled.buildUpon().setColorInfo(sdr).build()))
        assertFalse(DolbyVisionPolicy.hdr10Base(unlabelled.buildUpon().setCodecs("dvhe.05.06").build()))
    }

    @Test fun signedProgressiveLinksAreEligibleButManifestsAndUrlCredentialsAreExcluded() {
        assertTrue(StreamSeekThumbs.supported("https://example.test/file.MKV?token=value"))
        assertTrue(StreamSeekThumbs.supported("https://example.test/download?token=value"))
        assertFalse(StreamSeekThumbs.supported("https://example.test/file.m3u8?token=value"))
        assertFalse(StreamSeekThumbs.supported("https://example.test/show.ism/Manifest"))
        assertFalse(StreamSeekThumbs.supported("https://name:token@example.test/file.mp4"))
        assertFalse(StreamSeekThumbs.supported("content://storage/file.mp4"))
    }

    @Test fun opaqueManifestDetectionDoesNotRewriteProgressiveBytesOrTreatErrorPagesAsHls() {
        val url = Uri.parse("https://example.test/download?signature=abc")
        for ((body, expected) in listOf(
            "#EXTM3U\n#EXT-X-TARGETDURATION:10\n" to MimeTypes.APPLICATION_M3U8,
            "<?xml version=\"1.0\"?>\n<MPD type=\"static\">" to MimeTypes.APPLICATION_MPD,
            "<html>Download expired</html>" to null,
            "....ftypmp42...." to null,
        )) {
            val bytes = body.toByteArray()
            val hint = AdaptiveManifestHint(url)
            val reader = hint.wrap { ByteArrayDataSource(bytes) }.createDataSource()
            try {
                assertEquals(bytes.size.toLong(), reader.open(DataSpec(url)))
                val result = ByteArray(bytes.size)
                var at = 0
                while (at < result.size) at += reader.read(result, at, minOf(3, result.size - at))
                assertArrayEquals(bytes, result)
                assertEquals(expected, hint.mimeType)
            } finally {
                reader.close()
            }
        }
    }

    @Test fun redirectsKeepPlaybackHeadersButDropCredentialsOffOrigin() {
        val origCookie = AtomicReference<String?>()
        val redirectCookie = AtomicReference<String?>()
        val redirectReferer = AtomicReference<String?>()
        val redirectAgent = AtomicReference<String?>()
        val redirectOrigin = AtomicReference<String?>()
        val origin = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val cdn = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        cdn.createContext("/opaque") { request ->
            redirectCookie.set(request.requestHeaders.getFirst("Cookie"))
            redirectReferer.set(request.requestHeaders.getFirst("Referer"))
            redirectAgent.set(request.requestHeaders.getFirst("User-Agent"))
            redirectOrigin.set(request.requestHeaders.getFirst("Origin"))
            val body = "#EXTM3U\n#EXT-X-ENDLIST\n".toByteArray()
            request.responseHeaders.add("Content-Type", "application/x-mpegURL")
            request.sendResponseHeaders(200, body.size.toLong())
            request.responseBody.use { it.write(body) }
        }
        origin.createContext("/watch") { request ->
            origCookie.set(request.requestHeaders.getFirst("Cookie"))
            if (origCookie.get() == "session=example" && request.requestURI.rawQuery == "access=opaque%2Fkey") {
                request.responseHeaders.add("Location", "http://127.0.0.1:${cdn.address.port}/opaque")
                request.sendResponseHeaders(302, -1)
            } else request.sendResponseHeaders(403, -1)
            request.close()
        }
        origin.start()
        cdn.start()
        val url = "http://127.0.0.1:${origin.address.port}/watch?access=opaque%2Fkey"
        val hint = AdaptiveManifestHint(Uri.parse(url))
        val data = hint.wrap(PlaybackHttp.factory(5, 5, mapOf("Cookie" to "session=example",
            "Referer" to "https://private.example/", "User-Agent" to "Stream agent", "Origin" to "https://private.example"), onlyFor = url)).createDataSource()
        try {
            assertTrue(data.open(DataSpec(Uri.parse(url))) > 0)
            assertEquals(MimeTypes.APPLICATION_M3U8, hint.mimeType)
            assertEquals("session=example", origCookie.get())
            assertNull(redirectCookie.get())
            assertEquals("https://private.example/", redirectReferer.get())
            assertEquals("Stream agent", redirectAgent.get())
            assertEquals("https://private.example", redirectOrigin.get())
        } finally {
            data.close()
            origin.stop(0)
            cdn.stop(0)
        }
    }

    @Test fun manualStreamHeadersStayOnTheOriginalOriginAcrossRedirects() {
        val sameOriginKey = AtomicReference<String?>()
        val redirectedKey = AtomicReference<String?>()
        val targetAgent = AtomicReference<String?>()
        val target = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        target.createContext("/media") { exchange ->
            redirectedKey.set(exchange.requestHeaders.getFirst("X-Stream-Key"))
            targetAgent.set(exchange.requestHeaders.getFirst("User-Agent"))
            exchange.sendResponseHeaders(200, 1)
            exchange.responseBody.use { it.write(1) }
        }
        target.start()
        val source = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        source.createContext("/start") { exchange ->
            exchange.responseHeaders.add("Location", "/same-origin")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        source.createContext("/same-origin") { exchange ->
            sameOriginKey.set(exchange.requestHeaders.getFirst("X-Stream-Key"))
            exchange.responseHeaders.add("Location", "http://127.0.0.1:${target.address.port}/media")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        source.start()
        val factory = PlaybackHttp.factory(5, 5, mapOf("X-Stream-Key" to "test-key", "User-Agent" to "Signed stream"))
        val dataSource = factory.createDataSource()
        try {
            assertEquals(1L, dataSource.open(DataSpec(Uri.parse("http://127.0.0.1:${source.address.port}/start"))))
            assertEquals("test-key", sameOriginKey.get())
            assertNull(redirectedKey.get())
            val segment = factory.createDataSource()
            try {
                assertEquals(1L, segment.open(DataSpec(Uri.parse("http://127.0.0.1:${target.address.port}/media"))))
                assertNull(redirectedKey.get())
                assertEquals("Signed stream", targetAgent.get())
            } finally {
                segment.close()
            }
        } finally {
            dataSource.close()
            source.stop(0)
            target.stop(0)
        }
    }

    @Test fun signedOpaqueProgressiveResponseReachesTheLauncherMp4Extractor() {
        val file = File("src/benchmark/assets/profile-sample.mp4").readBytes()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/stream") { request ->
            if (request.requestHeaders.getFirst("User-Agent") == "External provider" &&
                request.requestHeaders.getFirst("Referer") == "https://provider.example/" &&
                request.requestURI.rawQuery == "signature=opaque%2Fkey") {
                request.responseHeaders.add("Content-Type", "application/octet-stream")
                request.sendResponseHeaders(200, file.size.toLong())
                request.responseBody.use { it.write(file) }
            } else {
                request.sendResponseHeaders(403, -1)
                request.close()
            }
        }
        server.start()
        val url = "http://127.0.0.1:${server.address.port}/stream?signature=opaque%2Fkey"
        val uri = Uri.parse(url)
        val hint = AdaptiveManifestHint(uri)
        val http = PlaybackHttp.factory(5, 5, mapOf("User-Agent" to "External provider",
            "Referer" to "https://provider.example/"), onlyFor = url)
        val data = HlsParameterSetInitDataSource.Factory(hint.wrap(http)).createDataSource()
        val adapter = BundledExtractorsAdapter(Playback.extractors {
            DolbyVisionExtractorsFactory(it, DolbyVisionConversionConfig(active = false), stripDvRpu = true, hdr10BaseLayerMode = true)
        })
        val formats = mutableListOf<String?>()
        val output = object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = object : TrackOutput by DiscardingTrackOutput() {
                override fun format(format: Format) { formats += format.sampleMimeType }
            }
            override fun endTracks() = Unit
            override fun seekMap(seekMap: SeekMap) = Unit
        }
        try {
            val size = data.open(DataSpec(uri))
            adapter.init(data, data.uri ?: uri, data.responseHeaders, 0, size, output)
            val position = PositionHolder()
            repeat(10) { if (formats.isEmpty()) adapter.read(position) }
            assertTrue(formats.any(MimeTypes::isVideo))
            assertNull(hint.mimeType)
        } finally {
            adapter.release()
            data.close()
            server.stop(0)
        }
    }

    @Test fun oversizedUnknownLengthPlaylistStreamsThePrefixAndRemainingBytes() {
        val payload = ByteArray(1024 * 1024 + 97) { (it % 127).toByte() }
        val upstream = ByteArrayDataSource(payload)
        val unknownLength = object : DataSource by upstream {
            override fun open(dataSpec: DataSpec): Long {
                upstream.open(dataSpec)
                return C.LENGTH_UNSET.toLong()
            }
        }
        val repair = HlsParameterSetInitDataSource(unknownLength) { error("Oversized playlist probed a segment") }
        try {
            assertEquals(C.LENGTH_UNSET.toLong(), repair.open(DataSpec(Uri.parse("https://example.test/stream.m3u8"))))
            val output = ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val count = repair.read(chunk, 0, chunk.size)
                if (count == C.RESULT_END_OF_INPUT) break
                output.write(chunk, 0, count)
            }
            assertArrayEquals(payload, output.toByteArray())
        } finally {
            repair.close()
        }
    }
}
