package app.ember.tv.data

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import app.ember.tv.data.Http
import app.ember.tv.data.arr
import app.ember.tv.data.bool
import app.ember.tv.data.dbl
import app.ember.tv.data.int
import app.ember.tv.data.list
import app.ember.tv.data.long
import app.ember.tv.data.obj
import app.ember.tv.data.str
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** Settings > Subtitles. Saved as JSON in preferences (in backups). */
@Serializable
data class SubtitleConfig(
    val assistance:SubtitleAssistance=SubtitleAssistance(),
    /** Preferred languages, most wanted first (ISO 639-1, e.g. "en", "fr", "pt-BR"). Empty: the TV's language. */
    val languages: List<String> = emptyList(),
    /** Turn a subtitle on at start: "off", "always", "foreign" (only when the audio is not in my first language). */
    val autoSelect: String = "foreign",
    // ---- providers ----
    /** Stremio's OpenSubtitles addon: free, no key, matches by file hash. */
    val stremioOpenSubs: Boolean = true,
    /** OpenSubtitles.com REST API: needs an API key; a login raises the daily download limit. */
    val openSubsCom: Boolean = false,
    /** SubDL: needs a free API key. */
    val subdl: Boolean = false,
    // ---- matching ----
    /** Read 128 KB of the video to compute its OpenSubtitles hash, for subtitles made for this exact file. */
    val hashMatch: Boolean = true,
    /** Hearing-impaired subtitles: "include", "avoid", "prefer". */
    val hearingImpaired: String = "avoid",
    /** Leave out machine- and AI-translated subtitles. */
    val skipMachine: Boolean = true,
    /** Candidates kept per language. */
    val perLanguage: Int = 6,
    // ---- look ----
    /** Text size: "small", "normal", "large", "xlarge". */
    val size: String = "normal",
    /** "outline", "shadow", "box". */
    val background: String = "outline",
    /** "white", "yellow". */
    val color: String = "white",
    /** Distance from the bottom of the picture: "low", "normal", "high" (e.g. above a projector's masking). */
    val position: String = "normal",
    val authoredStyles: Boolean = true,
    val systemStyle: Boolean = false,
    /** #219: "default", "sans", "serif", "mono", "condensed", or "custom" (a font loaded from a link). */
    val font: String = "default",
    /** Where the custom font came from and its family name, for showing which one is loaded. */
    val customFontName: String = "",
    val encoding:String="auto",
    val defaultDelayMs:Long=0,
    val layout:SubtitleLayout=SubtitleLayout(),
)

/** One subtitle file Ember can show, with what is known about how well it fits the video. */
data class SubtitleCandidate(
    val provider: String,
    /** ISO 639-1 language code, e.g. "en". */
    val lang: String,
    /** Release name it was made for, if known. */
    val release: String?,
    /** Direct link, or null when it needs [resolve] first (OpenSubtitles.com download quota). */
    val url: String?,
    val hashMatch: Boolean = false,
    val hearingImpaired: Boolean = false,
    val machine: Boolean = false,
    val fps: Double? = null,
    val downloads: Int = 0,
    val trusted: Boolean = false,
    /** OpenSubtitles.com file id, resolved to a link on first use. */
    val fileId: Long? = null,
    /** SubDL and some providers serve zip files. */
    val zipped: Boolean = false,
    /** Filled by [Subtitles.rank]. */
    val score: Int = 0,
    val forced: Boolean = false,
) {
    val languageName: String get() = Subtitles.languageName(lang)
}

object Subtitles {
    // ---- languages ----

    /** Provider language aliases; display names come from the current locale. */
    private val LANGS=linkedMapOf(
        "en" to "eng",
        "fr" to "fre",
        "es" to "spa",
        "de" to "ger",
        "it" to "ita",
        "pt" to "por",
        "pt-BR" to "pob",
        "nl" to "dut",
        "pl" to "pol",
        "ru" to "rus",
        "uk" to "ukr",
        "tr" to "tur",
        "ar" to "ara",
        "fa" to "per",
        "he" to "heb",
        "hi" to "hin",
        "ja" to "jpn",
        "ko" to "kor",
        "zh" to "chi",
        "zh-TW" to "zht",
        "vi" to "vie",
        "th" to "tha",
        "id" to "ind",
        "ms" to "may",
        "sv" to "swe",
        "no" to "nor",
        "da" to "dan",
        "fi" to "fin",
        "el" to "ell",
        "hu" to "hun",
        "cs" to "cze",
        "sk" to "slo",
        "ro" to "rum",
        "bg" to "bul",
        "hr" to "hrv",
        "sr" to "scc",
        "sl" to "slv",
        "et" to "est",
        "lv" to "lav",
        "lt" to "lit"
    )
    val LANGUAGE_CHOICES:List<Pair<String,String>> get()=LANGS.keys.map {it to languageName(it)}

    private val alias = mapOf(
        "chinese (traditional)" to "zh-TW",
        "fra" to "fr", "deu" to "de", "nld" to "nl", "ces" to "cs", "slk" to "sk", "ron" to "ro", "fas" to "fa",
        "zho" to "zh", "msa" to "ms", "gre" to "el", "srp" to "sr", "pb" to "pt-BR", "ze" to "zh", "pt-pt" to "pt",
    )

    /** Normalises any language code or name an addon or service gives to ISO 639-1. */
    fun normalise(code: String?): String {
        val c = code.orEmpty().trim()
        if (c.isEmpty()) return "und"
        LANGS.keys.firstOrNull { it.equals(c, true) }?.let { return it }
        LANGS.entries.firstOrNull { it.value.equals(c, true) || java.util.Locale.forLanguageTag(it.key).getDisplayName(java.util.Locale.ENGLISH).equals(c,true) }?.let { return it.key }
        alias[c.lowercase()]?.let { return it }
        val locale=java.util.Locale.forLanguageTag(c.replace('_','-'))
        if(locale.language=="zh" && (locale.script=="Hant" || locale.country=="TW"))return "zh-TW"
        val two = c.lowercase().take(2)
        return LANGS.keys.firstOrNull { it == two } ?: c.lowercase()
    }

    fun languageName(code:String,locale:java.util.Locale=java.util.Locale.getDefault()):String = if(code in LANGS)java.util.Locale.forLanguageTag(code).getDisplayName(locale) else code.uppercase(locale)

    /** The languages to look for: the user's list, or the TV's language (plus English when that is not English). */
    fun wanted(c: SubtitleConfig): List<String> {
        if (c.languages.isNotEmpty()) return c.languages
        val tv = normalise(java.util.Locale.getDefault().language)
        return if (tv == "en") listOf("en") else listOf(tv, "en")
    }

    // ---- OpenSubtitles file hash ----

    private val http = Net.client(10, 15).newBuilder().cache(null).build()
    private const val HASH_CHUNK = 65_536
    private val hashHttp by lazy {http.newBuilder().followRedirects(false).followSslRedirects(false).build()}

    /**
     * OpenSubtitles' movie hash: file size plus the 64-bit little-endian sums of the first and last
     * 64 KB. Read with two range requests, so a streamed file works too. Null if the server does not
     * allow ranges. Returns the hash and the file size.
     */
    suspend fun movieHash(url: String,headers:Map<String,String> = emptyMap()): Pair<String, Long>? = kotlinx.coroutines.coroutineScope {
        val chunk = HASH_CHUNK.toLong()
        val original=runCatching {url.toHttpUrl()}.getOrNull() ?: return@coroutineScope null
        val supplied=StreamHeaders.clean(headers.toList())
        suspend fun range(from: Long, to: Long, expectedSize: Long? = null): Pair<ByteArray, Long>? {
            var address=original
            repeat(6) {
                require(address.username.isEmpty()&&address.password.isEmpty())
                val sameOrigin=address.scheme==original.scheme&&address.host==original.host&&address.port==original.port
                val request=Request.Builder().url(address).header("User-Agent",StreamHeaders.userAgent(supplied) ?: HttpIdentity.userAgent).apply {
                    supplied.forEach {(name,value)->if(sameOrigin||StreamHeaders.sharedWithStreamOrigin(name))header(name,value)}
                    header("Range","bytes=$from-$to")
                }.build()
                var next:okhttp3.HttpUrl?=null
                val result=withResponse(hashHttp.newCall(request)) { r -> withContext(Dispatchers.IO) {
                if(r.code in setOf(301,302,303,307,308)) {
                    next=address.resolve(r.header("Location").orEmpty()) ?: error("Invalid media redirect")
                    require(!address.isHttps||next!!.isHttps)
                    return@withContext null
                }
                if (r.code != 206) return@withContext null
                val fields = Regex("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matchEntire(r.header("Content-Range").orEmpty())
                    ?.groupValues?.drop(1)?.map { it.toLongOrNull() ?: return@withContext null } ?: return@withContext null
                val (first, last, total) = fields
                if (first != from || last != to || total <= to || total < chunk * 2 || expectedSize != null && total != expectedSize) return@withContext null
                val body = r.body ?: return@withContext null
                val count = to - from + 1
                if (body.contentLength() >= 0 && body.contentLength() != count) return@withContext null
                val source = body.source()
                // Bound the read even when the server omits or lies about Content-Length.
                if (source.request(count + 1)) return@withContext null
                val bytes = source.readByteArray()
                if (bytes.size.toLong() != count) null else bytes to total
            } }
                if(next==null)return result
                address=next!!
            }
            return null
        }
        try {
            val head = range(0, chunk - 1) ?: return@coroutineScope null
            val size = head.second
            val tail = range(size - chunk, size - 1, size) ?: return@coroutineScope null
            fingerprint(size, head.first, tail.first)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    /** Hash the readable extent of a seekable file or provider descriptor. Pipes have no size. */
    suspend fun movieHash(context: Context, uri: Uri): Pair<String, Long>? = withContext(Dispatchers.IO) {
        try {
            val descriptor = when (uri.scheme) {
                "content" -> context.contentResolver.openAssetFileDescriptor(uri, "r")
                "file" -> uri.path?.let {
                    AssetFileDescriptor(ParcelFileDescriptor.open(File(it), ParcelFileDescriptor.MODE_READ_ONLY), 0,
                        AssetFileDescriptor.UNKNOWN_LENGTH)
                }
                else -> null
            } ?: return@withContext null
            descriptor.use { asset ->
                val size = asset.length
                val start = asset.startOffset
                if (size < 2L * HASH_CHUNK || start < 0 || size > Long.MAX_VALUE - start) return@use null
                fun chunk(offset: Long): ByteArray? {
                    val bytes = ByteArray(HASH_CHUNK)
                    var read = 0
                    while (read < bytes.size) {
                        ensureActive()
                        val count = Os.pread(asset.fileDescriptor, bytes, read, bytes.size - read, start + offset + read)
                        if (count <= 0) return null
                        read += count
                    }
                    return bytes
                }
                val first = chunk(0) ?: return@use null
                val last = chunk(size - HASH_CHUNK) ?: return@use null
                fingerprint(size, first, last)
            }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }
    }

    private fun fingerprint(size: Long, first: ByteArray, last: ByteArray): Pair<String, Long> {
        var hash = size
        for (chunk in listOf(first, last)) {
            val buffer = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN)
            while (buffer.hasRemaining()) hash += buffer.long
        }
        return java.lang.Long.toHexString(hash).padStart(16, '0') to size
    }

    // ---- search ----

    /** What the subtitle should match. [id] is the Stremio id: tt123 for films, tt123:1:2 for episodes. */
    data class Query(
        val imdb: String?,
        val movie: Boolean,
        val season: Int?,
        val episode: Int?,
        val release: String?,
        val hash: String?,
        val size: Long?,
    ) {
        val stremioId: String? get() = imdb?.let { if (!movie && season != null && episode != null) "$it:$season:$episode" else it }
    }

    /** Asks every provider that is on, in parallel. Each one fails quietly. */
    suspend fun search(q: Query, c: SubtitleConfig, onResult: (List<SubtitleCandidate>) -> Unit = {}): List<SubtitleCandidate> = coroutineScope {
        val langs=wanted(c)
        suspend fun provider(fetch:suspend()->List<SubtitleCandidate>):List<SubtitleCandidate> {
            val result=try { fetch() } catch(e:kotlinx.coroutines.CancellationException) { throw e } catch(_:Exception) { emptyList() }
            kotlinx.coroutines.currentCoroutineContext().ensureActive();onResult(result);return result
        }
        listOfNotNull(
            if(c.stremioOpenSubs)async { provider { stremioOpenSubs(q,langs) } } else null,
            if(c.openSubsCom && ApiKeys.get("OPENSUBTITLES_API_KEY").isNotBlank())async { provider { openSubsCom(q,langs) } } else null,
            if(c.subdl && ApiKeys.get("SUBDL_API_KEY").isNotBlank())async { provider { subdl(q,langs) } } else null,
        ).awaitAll().flatten()
    }

    /** Stremio's OpenSubtitles v3 addon. With the file hash it lists subtitles made for this exact file first. */
    private suspend fun stremioOpenSubs(q: Query, langs: List<String>): List<SubtitleCandidate> {
        val id = q.stremioId ?: return emptyList()
        val type = if (q.movie) "movie" else "series"
        val extra = if (q.hash != null && q.size != null) "/videoHash=${q.hash}&videoSize=${q.size}" else ""
        val j = Http.get("https://opensubtitles-v3.strem.io/subtitles/$type/$id$extra.json")
        val all = j.arr("subtitles").list().mapIndexedNotNull { i, s ->
            val url = s.str("url") ?: return@mapIndexedNotNull null
            val lang = normalise(s.str("lang"))
            // The addon puts hash matches first and marks them; position is a fair hint either way.
            val hashHit = s.str("m") == "h" || s.bool("hashMatch") == true
            SubtitleCandidate("OpenSubtitles", lang, null, url, hashMatch = hashHit, downloads = 1000 - i)
        }
        return all.filter { it.lang in langs }
    }

    // ---- OpenSubtitles.com ----

    private const val OS = "https://api.opensubtitles.com/api/v1"
    private val osSession = OpenSubtitlesSession()

    private suspend fun <T> withOpenSubtitles(send: suspend (Map<String, String>) -> T): T {
        val apiKey = ApiKeys.get("OPENSUBTITLES_API_KEY")
        val user = ApiKeys.get("OPENSUBTITLES_USERNAME")
        val password = ApiKeys.get("OPENSUBTITLES_PASSWORD")
        val commonHeaders = mapOf("Api-Key" to apiKey, "User-Agent" to HttpIdentity.userAgent, "Accept" to "application/json")
        return osSession.request(user, password, apiKey, login = {
            val body = buildJsonObject { put("username", user); put("password", password) }
            Http.privatePost("$OS/login", body, commonHeaders).str("token")
        }) { token -> send(if (token == null) commonHeaders else commonHeaders + ("Authorization" to "Bearer $token")) }
    }

    internal fun openSubsTitle(release: String?): String? {
        val filename = release.orEmpty().substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("""\.(mkv|mp4|m4v|avi|mov|webm|ts|m2ts|mpg|mpeg|wmv|flv|vob|ogv)$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[._]+"""), " ").trim()
        val releaseSuffix = Regex("""\s+(?:[12]\d{3}(?=\s|$)|(?:480|576|720|1080|1440|2160|4320)[pi]\b|4k\b|blu\s*ray\b|web[- ]?(?:dl|rip)\b|remux\b|[xh]26[45]\b|hevc\b)""", RegexOption.IGNORE_CASE)
        val cleaned = releaseSuffix.find(filename)?.range?.first?.let(filename::take) ?: filename
        return cleaned.trim(' ', '-', '[', '(').replace(Regex("""\s+"""), " ").take(160).takeIf { it.isNotBlank() }
    }

    private suspend fun openSubsCom(q: Query, langs: List<String>): List<SubtitleCandidate> {
        val requests = openSubsSearchUrls(q, langs)
        if (requests.isEmpty()) return emptyList()
        return withOpenSubtitles { headers ->
            val results = try { searchOpenSubs(requests.first(), headers) }
            catch (e: HttpException) {
                if (requests.size == 1 || e.code !in setOf(400, 404)) throw e
                emptyList()
            }
            if (requests.size == 1 || langs.all { lang -> results.any { it.hashMatch && it.lang == lang } }) results
            else {
                val fallback = try { searchOpenSubs(requests.last(), headers) }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: HttpException) { if (e.code == 401 || results.isEmpty()) throw e else emptyList() }
                (results + fallback).distinctBy { it.fileId }
            }
        }
    }

    internal fun openSubsSearchUrls(q: Query, langs: List<String>): List<String> {
        val imdb = q.imdb?.removePrefix("tt")?.trimStart('0')?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }
        val hash = q.hash?.takeIf { it.matches(Regex("[A-Fa-f0-9]{16}")) }
        val base = "$OS/subtitles".toHttpUrl().newBuilder()
            .addQueryParameter("languages", langs.map { it.lowercase() }.sorted().joinToString(","))
        if (!q.movie && q.season != null && q.episode != null) {
            base.addQueryParameter("season_number", q.season.toString()).addQueryParameter("episode_number", q.episode.toString())
        }
        if (imdb != null) {
            base.addQueryParameter(if (!q.movie && q.season != null && q.episode != null) "parent_imdb_id" else "imdb_id", imdb)
            hash?.let { base.addQueryParameter("moviehash", it) }
            return listOf(base.build().toString())
        }
        val search = base.build()
        return listOfNotNull(
            hash?.let { search.newBuilder().addQueryParameter("moviehash", it).build().toString() },
            openSubsTitle(q.release)?.let { search.newBuilder().addQueryParameter("query", it).build().toString() },
        )
    }

    private suspend fun searchOpenSubs(url: String, headers: Map<String, String>): List<SubtitleCandidate> {
        val j = Http.privateGet(url, headers)
        return j.arr("data").list().mapNotNull { d ->
            val a = d.obj("attributes")
            val file = a.arr("files").list().firstOrNull() ?: return@mapNotNull null
            SubtitleCandidate(
                provider = "OpenSubtitles.com",
                lang = normalise(a.str("language")),
                release = a.str("release"),
                url = null,
                hashMatch = a.bool("moviehash_match") == true,
                hearingImpaired = a.bool("hearing_impaired") == true,
                machine = a.bool("machine_translated") == true || a.bool("ai_translated") == true,
                fps = a.dbl("fps")?.takeIf { it > 0 },
                downloads = a.int("download_count") ?: 0,
                trusted = a.bool("from_trusted") == true,
                fileId = file.long("file_id"),
            )
        }
    }

    // ---- SubDL ----

    private suspend fun subdl(q: Query, langs: List<String>): List<SubtitleCandidate> {
        val imdb = q.imdb ?: return emptyList()
        val key = URLEncoder.encode(ApiKeys.get("SUBDL_API_KEY"), "UTF-8")
        val codes = langs.joinToString(",") { if (it == "pt-BR") "BR_PT" else it.substringBefore('-').uppercase() }
        val ep = if (!q.movie && q.season != null && q.episode != null) "&season_number=${q.season}&episode_number=${q.episode}" else ""
        val j = Http.get(
            "https://api.subdl.com/api/v1/subtitles?api_key=$key&imdb_id=$imdb&type=${if (q.movie) "movie" else "tv"}" +
                "&languages=$codes&subs_per_page=30$ep",
        )
        return j.arr("subtitles").list().mapNotNull { s ->
            val path = s.str("url") ?: return@mapNotNull null
            val lang = s.str("lang")?.let { if (it.equals("BR_PT", true)) "pt-BR" else normalise(it) } ?: return@mapNotNull null
            SubtitleCandidate(
                provider = "SubDL",
                lang = lang,
                release = s.str("release_name") ?: s.str("name"),
                url = "https://dl.subdl.com$path",
                hearingImpaired = s.bool("hi") == true,
                zipped = path.endsWith(".zip", true),
            )
        }
    }

    // ---- ranking ----

    /** Words that identify a release: group, source, resolution, edition, streaming service. */
    private fun tokens(name: String?): Set<String> = name.orEmpty().lowercase()
        .replace(Regex("""\.(mkv|mp4|avi|srt|sub)$"""), "")
        .split(Regex("""[\s._\-\[\]()]+"""))
        .filter { it.length >= 2 && it.toIntOrNull()?.let { n -> n in 1900..2099 } != true }
        .toSet()

    private val sourceWords = setOf("bluray", "bdrip", "brrip", "remux", "web", "webdl", "webrip", "hdtv", "dvdrip", "amzn", "nf", "dsnp", "hmax", "atvp", "hulu")

    /**
     * Scores and sorts subtitles: language order first, then hash match, release-name similarity
     * (same group and source mean the same cut and timing), frame rate, trust and popularity.
     */
    fun rank(list: List<SubtitleCandidate>, c: SubtitleConfig, release: String?, videoFps: Float?): List<SubtitleCandidate> {
        val langs = wanted(c)
        val rel = tokens(release)
        val group = release?.let { Regex("""-([A-Za-z0-9]+)(\.[a-z0-9]{2,4})?$""").find(it.trim())?.groupValues?.get(1)?.lowercase() }
        return list
            .filter { it.lang in langs }
            .filter { !(c.skipMachine && it.machine) }
            .filter { !(c.hearingImpaired == "exclude" && it.hearingImpaired) }
            .map { s ->
                var score = 0
                if (s.hashMatch) score += 1000
                val t = tokens(s.release)
                if (rel.isNotEmpty() && t.isNotEmpty()) {
                    score += (300 * (rel intersect t).size / rel.size.coerceAtLeast(1)).coerceAtMost(300)
                    if (group != null && group in t) score += 150
                    if ((rel intersect sourceWords).isNotEmpty() && (rel intersect sourceWords) == (t intersect sourceWords)) score += 80
                }
                if (videoFps != null && s.fps != null && kotlin.math.abs(s.fps - videoFps) < 0.05) score += 60
                if (videoFps != null && s.fps != null && kotlin.math.abs(s.fps - videoFps) > 0.5) score -= 120
                if (s.trusted) score += 25
                when (c.hearingImpaired) {
                    "avoid" -> if (s.hearingImpaired) score -= 40
                    "prefer" -> if (s.hearingImpaired) score += 40
                }
                score += (kotlin.math.ln(1.0 + s.downloads) * 8).toInt()
                s.copy(score = score)
            }
            .groupBy { it.lang }
            .flatMap { (_, l) -> l.sortedByDescending { it.score }.distinctBy { it.url ?: it.fileId.toString() }.take(c.perLanguage) }
            .sortedWith(compareBy<SubtitleCandidate> { langs.indexOf(it.lang) }.thenByDescending { it.score })
    }

    // ---- download ----

    /** Downloads a subtitle as UTF-8 text, unzipping and fixing the encoding. Call off the main thread. */
    suspend fun download(s: SubtitleCandidate, target: Query? = null,encoding:String="auto"): Pair<String,String>? = kotlinx.coroutines.coroutineScope {
        try {
            val url = s.url ?: s.fileId?.let { resolveOpenSubsCom(it) } ?: return@coroutineScope null
            val call = http.newCall(Request.Builder().url(url).header("User-Agent", app.ember.tv.data.HttpIdentity.userAgent).build())
            val bytes = withResponse(call) { response ->
                if (!response.isSuccessful) return@coroutineScope null
                withContext(Dispatchers.IO) { response.body.byteStream().use { SubtitleFiles.read(it) } }
            }
            val (name, raw) = if (s.zipped || SubtitleFiles.isZip(bytes)) withContext(Dispatchers.IO) {val owner=currentCoroutineContext();SubtitleFiles.archive(bytes, SubtitleFiles.Target(target?.release ?: s.release,target?.season,target?.episode,s.lang)){owner.ensureActive()}} ?: return@coroutineScope null else url.substringAfterLast('/') to bytes
            val text = SubtitleEncodings.decode(raw,s.lang,encoding)
            text to SubtitleFiles.format(name,text.toByteArray(Charsets.UTF_8))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        // #256: an archive or file too large to read is skipped like any other bad download.
        catch (_: Throwable) { null }
    }

    private suspend fun resolveOpenSubsCom(fileId: Long): String? {
        val body = buildJsonObject {
            put("file_id", fileId)
            put("sub_format", "srt")
        }
        return withOpenSubtitles { Http.privatePost("$OS/download", body, it).str("link") }
    }

    /** UTF-8 when the file is valid UTF-8; otherwise the usual Windows code page for the language. */
    fun decode(raw: ByteArray, lang: String): String {
        SubtitleFiles.bom(raw)?.let { return it }
        runCatching {
            val d = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return d.decode(ByteBuffer.wrap(raw)).toString().removePrefix("\uFEFF")
        }.exceptionOrNull()?.let { if (it !is CharacterCodingException) throw it }
        val locale=java.util.Locale.forLanguageTag(lang.replace('_','-'))
        val cp = when (locale.language) {
            "ru", "uk", "bg", "sr" -> "windows-1251"
            "ar", "fa" -> "windows-1256"
            "he" -> "windows-1255"
            "el" -> "windows-1253"
            "tr" -> "windows-1254"
            "pl", "cs", "sk", "hu", "ro", "hr", "sl" -> "windows-1250"
            "et", "lv", "lt" -> "windows-1257"
            "vi" -> "windows-1258"
            "th" -> "windows-874"
            "zh" -> if(locale.script.equals("Hant",true) || locale.country.equals("TW",true))"Big5" else "GBK"
            "ja" -> "Shift_JIS"
            "ko" -> "EUC-KR"
            else -> "windows-1252"
        }
        return String(raw, runCatching { Charset.forName(cp) }.getOrDefault(Charsets.ISO_8859_1))
    }

    @Suppress("unused")
    private fun JsonElement?.asText(): String? = (this as? JsonPrimitive)?.content
}
