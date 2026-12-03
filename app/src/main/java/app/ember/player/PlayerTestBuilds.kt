package app.ember.player

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.zip.ZipFile

/** Public beta builds prepared by the repository's production signing job. */
internal object PlayerTestBuilds {
    val runsUrl = "https://api.github.com/repos/${PlayerUpdater.repo}/actions/workflows/android.yml/runs?branch=beta&status=success&per_page=5".toHttpUrl()
    private val json = Json { ignoreUnknownKeys = true }
    private val name = Regex("""ember-player-test-(\d{1,9}\.\d{1,9}\.\d{1,9}-test\.(\d{1,5}))-(\d{1,10})""")
    private const val maxZip = 256L * 1024 * 1024
    private const val maxApk = 512L * 1024 * 1024

    @Serializable
    private data class Runs(val workflow_runs: List<Run> = emptyList())

    @Serializable
    internal data class Run(
        val id: Long, val run_number: Int, val head_branch: String, val status: String, val conclusion: String?,
        val event: String, val head_repository: Repository? = null,
    )

    @Serializable
    internal data class Repository(val full_name: String)

    @Serializable
    private data class Artifacts(val artifacts: List<Artifact> = emptyList())

    @Serializable
    private data class Artifact(
        val id: Long, val name: String, val size_in_bytes: Long, val expired: Boolean,
        val expires_at: String, val digest: String? = null,
    )

    internal fun runs(payload: String): List<Run> = json.decodeFromString<Runs>(payload).workflow_runs.take(5).filter {
        it.id > 0 && it.run_number in 1..99_999 && it.head_branch == "beta" &&
            it.status == "completed" && it.conclusion == "success" &&
            it.event in setOf("push", "workflow_dispatch") &&
            it.head_repository?.full_name.equals(PlayerUpdater.repo, ignoreCase = true)
    }

    internal fun candidate(run: Run, payload: String, now: Instant = Instant.now()): PlayerRelease? =
        json.decodeFromString<Artifacts>(payload).artifacts.mapNotNull { asset ->
            if (asset.id <= 0 || asset.expired || asset.size_in_bytes !in 1..maxZip) return@mapNotNull null
            val expires = runCatching { Instant.parse(asset.expires_at) }.getOrNull() ?: return@mapNotNull null
            if (!expires.isAfter(now)) return@mapNotNull null
            val match = name.matchEntire(asset.name) ?: return@mapNotNull null
            val version = match.groupValues[1]
            val code = match.groupValues[3].toLongOrNull() ?: return@mapNotNull null
            if (match.groupValues[2].toInt() != run.run_number || code !in 1..2_100_000_000 ||
                code % 100_000 != run.run_number.toLong()) return@mapNotNull null
            val digest = PlayerUpdater.digest(asset.digest) ?: return@mapNotNull null
            PlayerRelease(version, "", "https://nightly.link/${PlayerUpdater.repo}/actions/artifacts/${asset.id}.zip".toHttpUrl(),
                asset.size_in_bytes, digest, code, "ember-player-$version.apk")
        }.maxByOrNull { it.testVersionCode ?: 0L }

    suspend fun extract(archive: File, destination: File, apkName: String) {
        val scope = currentCoroutineContext()
        ZipFile(archive).use { zip ->
            val entry = zip.entries().asSequence().singleOrNull()
                ?: throw IOException("Expected one APK in the test build archive")
            if (entry.isDirectory || entry.name != apkName || entry.size !in 1..maxApk)
                throw IOException("Unexpected test build APK")
            zip.getInputStream(entry).use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var size = 0L
                    while (true) {
                        scope.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        if (size > entry.size) throw IOException("Test build APK exceeded the archive size")
                        output.write(buffer, 0, count)
                    }
                    if (size != entry.size) throw IOException("Incomplete test build APK")
                }
            }
        }
    }
}
