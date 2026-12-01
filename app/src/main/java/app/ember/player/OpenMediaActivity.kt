package app.ember.player

import app.ember.tv.R

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.ember.tv.player.PlayRequest
import app.ember.tv.player.PlayerActivity

/** The exported boundary passes media grants, not private session/profile commands. */
class OpenMediaActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        val uri=intent.data
        if(uri==null || !ExternalMedia.allowed(uri.toString())) {
            Toast.makeText(this,resources.getString(R.string.ui_choose_a_media_file_or_a_supported_stream_url),Toast.LENGTH_LONG).show();finish();return
        }
        if(PrivateMedia.hidden(uri.toString())&&!PrivateMedia.unlocked.value) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            setContent {PlayerTheme(app.ember.tv.data.Prefs(this)) {PrivatePinPrompt({finish()},{open(uri)})}}
        } else open(uri)
    }
    private fun open(uri:android.net.Uri) {
        try {
            val next = ExternalMedia.forward(this, intent, uri)
            startActivity(next)
        } catch(_:Exception){Toast.makeText(this,resources.getString(R.string.ui_could_not_open_this_media),Toast.LENGTH_LONG).show()}
        finish()
    }
}
internal object ExternalMedia {
    fun forward(context: android.content.Context, request: Intent, uri: android.net.Uri): Intent {
        val target = Intent(context, PlayerActivity::class.java).setData(uri)
            .putExtra(PlayRequest.EXTRA_URL, uri.toString())
            .putExtra(PlayRequest.EXTRA_RESUME_KEY, app.ember.tv.player.QueueMedia(uri.toString(), context.getString(R.string.ui_media)).key)
            .putExtra(PlayRequest.EXTRA_TITLE, runCatching { request.getStringExtra("title") }.getOrNull()?.take(180)
                ?: uri.lastPathSegment?.take(180) ?: context.getString(R.string.ui_media))
        target.clipData = request.clipData
        target.addFlags(request.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) {
            target.putExtra(PlayRequest.EXTRA_EXTERNAL_HTTP, true)
            app.ember.tv.player.PlaybackErrors.adaptiveMime(request.type)?.let { target.putExtra(PlayRequest.EXTRA_STREAM_MIME, it) }
            val headers = headers(request)
            target.putExtra(PlayRequest.EXTRA_HEADER_NAMES, headers.keys.toTypedArray())
            target.putExtra(PlayRequest.EXTRA_HEADER_VALUES, headers.values.toTypedArray())
        }
        return target
    }

    private fun headers(request: Intent): Map<String, String> {
        val pairs = mutableListOf<Pair<String, String>>()
        for (key in listOf(android.provider.Browser.EXTRA_HEADERS, "headers")) {
            // Android browsers use a Bundle. External players also accept alternating name/value strings.
            @Suppress("DEPRECATION")
            when (val value = runCatching { request.extras?.get(key) }.getOrNull()) {
                is Bundle -> runCatching {
                    value.keySet().take(32).forEach { name -> value.getString(name)?.let { pairs += name to it } }
                }
                is Array<*> -> value.asList().take(64).chunked(2).forEach { pair ->
                    if (pair.size == 2 && pair[0] is String && pair[1] is String) pairs += pair[0] as String to pair[1] as String
                }
                is ArrayList<*> -> value.take(64).chunked(2).forEach { pair ->
                    if (pair.size == 2 && pair[0] is String && pair[1] is String) pairs += pair[0] as String to pair[1] as String
                }
            }
        }
        for (name in listOf("User-Agent", "Referer", "Origin")) {
            runCatching { request.getStringExtra(name) }.getOrNull()?.let { pairs += name to it }
        }
        return app.ember.tv.data.StreamHeaders.clean(pairs)
    }

    fun allowed(value:String):Boolean=runCatching {
        require(value.length in 1..16_384 && value.none {it=='\r'||it=='\n'||it=='\u0000'})
        val uri=java.net.URI(value)
        when(uri.scheme?.lowercase()) {
            "content"->!uri.authority.isNullOrBlank()
            "http","https","rtsp","rtmp","rtmps","rtp","srtp","udp","tcp"->!uri.host.isNullOrBlank() && (uri.port==-1 || uri.port in 1..65535)
            else->false
        }
    }.getOrDefault(false)
}
