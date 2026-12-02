package app.ember.tv.player

import android.Manifest
import android.app.Application
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.ember.player.PlayerTheme
import app.ember.player.PrivateItem
import app.ember.player.PrivateMediaIndex
import app.ember.tv.data.Prefs
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.StorageVolumeBuilder
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LocalMediaFoldersTest {
    @get:Rule val temp = TemporaryFolder()
    @get:Rule val compose = createComposeRule()
    private val app get() = RuntimeEnvironment.getApplication()
    private lateinit var storage: File
    private lateinit var provider: LocalMediaProvider

    @Before fun setUp() {
        storage = temp.newFolder().canonicalFile
        val manager = shadowOf(app.getSystemService(StorageManager::class.java))
        manager.resetStorageVolumeList()
        manager.addStorageVolume(StorageVolumeBuilder("internal", storage, "Internal storage", Process.myUserHandle(),
            Environment.MEDIA_MOUNTED).setIsPrimary(true).build())
        shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        val authority = LocalMediaFolders.authority(app)
        provider = LocalMediaProvider()
        provider.attachInfo(app, ProviderInfo().apply { this.authority = authority; grantUriPermissions = true })
        ShadowContentResolver.registerProviderInternal(authority, provider)
    }

    @Test fun builtInTreeSavesBrowsesAndOpensWithoutADocumentGrant() {
        val films = File(storage, "Films").apply { mkdir() }
        File(films, "Episode 1.mkv").writeText("media data")
        File(films, "Episode 1.srt").writeText("sidecar")
        File(films, "Extras").mkdir()
        File(films, "Notes.txt").writeText("ignore")
        var saved: String? = null
        val store = DeviceFolders({ saved }, { saved = it; true })
        val tree = LocalMediaFolders.tree(app, "primary:Films")
        val folder = saveDeviceFolder(app, tree, store)
        assertEquals(listOf(folder), store.read())
        assertEquals("Films", folder.name)
        assertFalse(DeviceFiles.writable(app, tree))
        assertTrue(app.contentResolver.persistedUriPermissions.isEmpty())
        val files = DeviceFiles.list(app, tree, DeviceFiles.root(tree)).entries
        assertEquals(listOf("Episode 1.mkv", "Extras"), files.map { it.name })
        val movie = files.first()
        assertEquals("media data", app.contentResolver.openInputStream(movie.uri)!!.bufferedReader().use { it.readText() })
        val matching = NearbySubtitles.find(app, "main", QueueMedia(movie.uri.toString(), movie.name))
        assertEquals(listOf("Episode 1.srt"), matching.map { it.name })
    }

    @Test fun pickerNavigatesIntoAFolderAndReturnsItsTree() {
        File(storage, "Films").mkdir()
        var chosen: Uri? = null
        compose.setContent {
            val context = LocalContext.current
            PlayerTheme(Prefs(context)) {
                LocalFolderPicker(context, {}, { chosen = it })
            }
        }
        fun tap(label: String) {
            val node = compose.onNodeWithText(label)
            compose.waitUntil(5_000) { runCatching { node.fetchSemanticsNode() }.isSuccess }
            node.performClick()
        }
        tap("Internal storage")
        tap("Films")
        val select = compose.onNodeWithText("Use this folder")
        compose.waitUntil(5_000) {
            runCatching {
                androidx.compose.ui.semantics.SemanticsProperties.Disabled !in select.fetchSemanticsNode().config
            }.getOrDefault(false)
        }
        select.performClick()
        compose.runOnIdle { assertEquals("primary:Films", DocumentsContract.getTreeDocumentId(chosen)) }
    }

    @Test fun providerRejectsPathsOutsideTheTreeAndPermissionRevocation() {
        val tree = LocalMediaFolders.tree(app, "primary:Films")
        listOf("primary:Films/../Secrets/video.mp4", "primary:FilmsCopy/video.mp4",
            "primary:Android/data/video.mp4").forEach { id ->
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
            assertThrows(IllegalArgumentException::class.java) { provider.openFile(uri, "r") }
        }
        shadowOf(app).denyPermissions(Manifest.permission.READ_MEDIA_VIDEO)
        assertThrows(SecurityException::class.java) { LocalMediaFolders.entries(app, "primary:") }
    }

    @Test fun privateLocalFolderHidesTheSamePathThroughTheExistingStorageProvider() {
        val tree = LocalMediaFolders.tree(app, "primary:Films")
        val index = PrivateMediaIndex(listOf(PrivateItem(tree.toString(), "Films", folder = true)))
        val system = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Films/movie.mkv")
        assertTrue(index.hidden(system.toString()))
        assertTrue(index.hidden(DocumentsContract.buildDocumentUriUsingTree(tree, "primary:Films/movie.mkv").toString()))
        assertFalse(index.hidden(Uri.parse("content://other/document/primary%3AFilms%2Fmovie.mkv").toString()))
    }
}
