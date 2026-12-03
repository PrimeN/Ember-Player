package app.ember.player

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.ember.tv.BuildConfig
import app.ember.tv.data.boundedText
import app.ember.tv.data.withResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal data class PlayerRelease(
    val version: String, val notes: String, val asset: HttpUrl, val bytes: Long, val sha256: String,
    val testVersionCode: Long? = null, val archiveEntry: String? = null,
) {
    fun isNewer(installed: String, installedCode: Long): Boolean =
        testVersionCode?.let { it > installedCode }
            ?: (PlayerUpdater.newer(version, installed.substringBefore("-test.")) ||
                (installed.startsWith("$version-test.") && version == installed.substringBefore("-test.")))

    val isNewer get() = isNewer(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toLong())
}

internal object PlayerUpdater {
    internal const val repo = "PrimeN/Ember-Player"
    private const val apkMime = "application/vnd.android.package-archive"
    private const val maxBytes = 512L * 1024 * 1024
    private val versionPattern = Regex("""\d{1,9}\.\d{1,9}\.\d{1,9}""")
    private val digestPattern = Regex("[0-9a-f]{64}")
    private val json = Json { ignoreUnknownKeys = true }
    private val downloadLock = Mutex()
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS).followRedirects(false).build()

    @Serializable
    private data class Release(val tag_name: String, val body: String? = null, val draft: Boolean = false,
                               val prerelease: Boolean = false, val assets: List<Asset> = emptyList())

    @Serializable
    private data class Asset(val name: String, val size: Long, val digest: String? = null)

    @Suppress("DEPRECATION")
    fun supported(context: Context): Boolean {
        if (!BuildConfig.GITHUB_UPDATER) return false
        val manager = context.packageManager
        val installer = if (Build.VERSION.SDK_INT >= 30) manager.getInstallSourceInfo(context.packageName).installingPackageName
            else manager.getInstallerPackageName(context.packageName)
        return installer != "com.android.vending"
    }

    suspend fun latest(testBuilds: Boolean = false, abis: List<String> = Build.SUPPORTED_ABIS.toList()): PlayerRelease? =
        withContext(Dispatchers.IO) {
            if (abis.none { it in setOf("arm64-v8a", "armeabi-v7a") }) return@withContext null
            if (!testBuilds) {
                val url = "https://api.github.com/repos/$repo/releases/latest".toHttpUrl()
                return@withContext metadata(url)?.let { parse(it, abis) }
            }
            val runs = metadata(PlayerTestBuilds.runsUrl)?.let(PlayerTestBuilds::runs).orEmpty()
            runs.mapNotNull { run ->
                val url = "https://api.github.com/repos/$repo/actions/runs/${run.id}/artifacts?per_page=20".toHttpUrl()
                metadata(url)?.let { PlayerTestBuilds.candidate(run, it) }
            }.maxByOrNull { it.testVersionCode ?: 0L }
        }

    private suspend fun metadata(url: HttpUrl): String? = kotlinx.coroutines.coroutineScope {
        withResponse(client.newCall(request(url, "application/vnd.github+json"))) { reply ->
            when {
                reply.code == 404 -> null
                reply.isSuccessful -> reply.body.boundedText(1024L * 1024)
                else -> throw IOException("Update service returned ${reply.code}")
            }
        }
    }

    internal fun digest(value: String?): String? = value?.takeIf { it.startsWith("sha256:") }
        ?.removePrefix("sha256:")?.takeIf(digestPattern::matches)

    internal fun parse(payload: String, abis: List<String>): PlayerRelease? {
        val release = json.decodeFromString<Release>(payload)
        val version = release.tag_name.removePrefix("v")
        if (release.draft || release.prerelease || release.tag_name != "v$version" || !versionPattern.matches(version)) return null
        val supported = abis.filter { it == "arm64-v8a" || it == "armeabi-v7a" }
        if (supported.isEmpty()) return null
        val base = "ember-player-$version"
        val candidates = supported.map { "$base-$it.apk" } + "$base.apk"
        return candidates.firstNotNullOfOrNull { name ->
            val entry = release.assets.singleOrNull { it.name == name } ?: return@firstNotNullOfOrNull null
            val digest = digest(entry.digest) ?: return@firstNotNullOfOrNull null
            if (entry.size !in 1..maxBytes) return@firstNotNullOfOrNull null
            PlayerRelease(version, release.body.orEmpty().take(12_000),
                "https://github.com/$repo/releases/download/${release.tag_name}/$name".toHttpUrl(), entry.size, digest)
        }
    }

    internal fun newer(candidate: String, installed: String): Boolean {
        if (!versionPattern.matches(candidate) || !versionPattern.matches(installed)) return false
        val pairs = candidate.split('.').zip(installed.split('.'))
        val difference = pairs.firstOrNull { (a, b) -> a.toInt() != b.toInt() } ?: return false
        return difference.first.toInt() > difference.second.toInt()
    }

    private val releaseHosts = setOf("release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com")
    private val actionsHosts = setOf("results-receiver.actions.githubusercontent.com", "pipelines.actions.githubusercontent.com")
    private val actionsStorage = Regex("""productionresultssa\d+\.blob\.core\.windows\.net""")

    internal fun redirectAllowed(url: HttpUrl, testBuild: Boolean = false): Boolean = url.isHttps && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() &&
        (url.host in releaseHosts || testBuild && (url.host in actionsHosts || actionsStorage.matches(url.host)))

    private fun request(url: HttpUrl, accept: String) = Request.Builder().url(url)
        .header("Accept", accept).header("X-GitHub-Api-Version", "2022-11-28")
        .header("User-Agent", "Ember-Player/${BuildConfig.VERSION_NAME}").build()

    suspend fun download(context: Context, release: PlayerRelease, progress: (Float) -> Unit): File =
        downloadLock.withLock {
            withContext(Dispatchers.IO) {
                val dir = updateCache(context)
                val verified = File(dir, "verified").apply { mkdirs() }
                val apk = File(verified, "${release.sha256}.apk")
                val partial = File(dir, "download.part")
                val unpacked = File(dir, "unpacked.part")
                val testBuild = release.archiveEntry != null
                try {
                    if (apk.isFile && (testBuild || apk.length() == release.bytes)) {
                        val matches = testBuild || apk.inputStream().use { input ->
                            val sha = MessageDigest.getInstance("SHA-256")
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                sha.update(buffer, 0, count)
                            }
                            sha.digest().hex() == release.sha256
                        }
                        if (matches && runCatching { validateArchive(context, apk, release) }.isSuccess) {
                            progress(1f)
                            return@withContext apk
                        }
                    }
                    verified.listFiles()?.forEach { it.delete() }
                    var url = release.asset
                    val sha = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    var reported = -1
                    for (redirects in 0..3) {
                        val next = withResponse(client.newCall(request(url, if (testBuild) "application/zip" else apkMime))) { reply ->
                            if (reply.isRedirect) {
                                return@withResponse reply.header("Location")?.let(url::resolve)?.takeIf { redirectAllowed(it, testBuild) }
                                    ?: throw IOException("Unexpected update redirect")
                            }
                            if (!reply.isSuccessful) throw IOException("Update download returned ${reply.code}")
                            reply.body.byteStream().use { input ->
                                partial.outputStream().use { output ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        ensureActive()
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        size += count
                                        if (size > release.bytes) throw IOException("Update exceeded the published size")
                                        sha.update(buffer, 0, count)
                                        output.write(buffer, 0, count)
                                        val percent = (100 * size / release.bytes).toInt()
                                        if (percent != reported) {
                                            reported = percent
                                            progress(percent / 100f)
                                        }
                                    }
                                }
                            }
                            null
                        }
                        if (next == null) break
                        url = next
                    }
                    if (size != release.bytes || sha.digest().hex() != release.sha256) throw IOException("Update did not match the published checksum")
                    val downloaded = release.archiveEntry?.let { entry ->
                        PlayerTestBuilds.extract(partial, unpacked, entry)
                        unpacked
                    } ?: partial
                    // Android uses the .apk suffix when inspecting a local package archive.
                    check(downloaded.renameTo(apk))
                    try {
                        validateArchive(context, apk, release)
                        apk
                    } catch (failure: Exception) {
                        apk.delete()
                        throw failure
                    }
                } finally {
                    partial.delete()
                    unpacked.delete()
                }
            }
        }

    @Suppress("DEPRECATION")
    private fun validateArchive(context: Context, apk: File, release: PlayerRelease) {
        val manager = context.packageManager
        val installed = manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val downloaded = manager.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)
        val signers = downloaded?.signingInfo?.apkContentsSigners
        val current = installed.signingInfo?.apkContentsSigners
        if (downloaded?.packageName != installed.packageName || downloaded.versionName != release.version ||
            downloaded.longVersionCode <= installed.longVersionCode ||
            (release.testVersionCode != null && downloaded.longVersionCode != release.testVersionCode) || signers.isNullOrEmpty() ||
            current.isNullOrEmpty() || signers.toSet() != current.toSet()) throw IOException("Update package identity or signature did not match")
    }

    fun enableInstall(context: Context): Boolean =
        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))) }.isSuccess ||
            runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }.isSuccess

    private fun updateCache(context: Context): File =
        File(File(context.cacheDir, "player-update"), BuildConfig.VERSION_CODE.toString())

    suspend fun clearPreviousDownloads(context: Context) = downloadLock.withLock {
        withContext(Dispatchers.IO) {
            val current = updateCache(context)
            current.parentFile?.listFiles()?.filter { it != current }?.forEach { it.deleteRecursively() }
        }
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
