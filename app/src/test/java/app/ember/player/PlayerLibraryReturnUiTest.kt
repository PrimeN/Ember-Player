package app.ember.player

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.ember.tv.data.Prefs
import app.ember.tv.player.*
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35,36],application=Application::class,qualifiers="w960dp-h540dp-land-mdpi")
class PlayerLibraryReturnUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun pageAndScrollSurviveProgressPrivacyAndDestinationRefreshes() {
        PlayerUiStoreFixture(RuntimeEnvironment.getApplication()).use {
            val activity=Robolectric.buildActivity(MediaFilesActivity::class.java).get()
            val values = (0 until 231).map {
                val file = File(activity.cacheDir, "clip-$it.mp4").apply { createNewFile() }
                PlayerLibraryMedia(QueueMedia(Uri.fromFile(file).toString(), "Clip $it"))
            }
            val reads=java.util.concurrent.atomic.AtomicInteger()
            val progressReads=java.util.concurrent.atomic.AtomicInteger()
            val positions=java.util.concurrent.atomic.AtomicReference(emptyMap<String,PositionStore.SavedPosition>())
            val repository=PlayerLibraryRepository({MediaLibrary.revision.get()},{_,_->reads.incrementAndGet();PlayerLibraryCatalog(values)},{emptyList()},{progressReads.incrementAndGet();positions.get()},{emptyList()})
            val revision=mutableIntStateOf(0);val shown=mutableStateOf(true)
            val restoration=StateRestorationTester(compose)
            restoration.setContent {PlayerTheme(Prefs(LocalContext.current)) {
                val holder=rememberSaveableStateHolder()
                if(shown.value)holder.SaveableStateProvider("videos") {Row {
                    PlayerVideos(activity,revision.intValue,"",false,false,PlayerLibraryFilter.ALL,PlayerLibrarySort.NAME,{},null,null,null,{},library=repository)
                }}
            }}
            compose.waitUntil(10_000){repository.peek("")?.entries?.size==231}
            waitForPage()
            compose.onNodeWithTag("library-media").performScrollToNode(hasText("Next page"))
            compose.onNodeWithText("Next page").performSemanticsAction(SemanticsActions.OnClick){it()}
            waitForPage()
            compose.onNodeWithTag("library-media").performScrollToNode(hasText("Clip 150"))
            fun scroll()=compose.onNodeWithTag("library-media").fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
            val before=scroll()
            for(version in 1..3) {
                compose.runOnIdle {
                    positions.set(mapOf(values[150].media.key to PositionStore.SavedPosition(60_000,100_000,version.toLong())))
                    revision.intValue=version
                }
                compose.waitForIdle()
                try {compose.waitUntil(10_000){progressReads.get()>=version+1 && repository.peek("")?.continuing?.singleOrNull()?.lastPlayed==version.toLong()}}
                catch(e:ComposeTimeoutException) {throw AssertionError("Version $version; reads $progressReads; continuing ${repository.peek("")?.continuing}; index reads $reads",e)}
                compose.onNodeWithText("Clip 150").assertIsDisplayed()
                compose.onNodeWithTag("library-loading").assertDoesNotExist()
                assertEquals(before,scroll(),0.01f)
            }
            compose.runOnIdle {shown.value=false}
            compose.runOnIdle {shown.value=true}
            waitForPage()
            compose.onNodeWithText("Clip 150").assertIsDisplayed()
            compose.onNodeWithTag("library-loading").assertDoesNotExist()
            assertEquals(before,scroll(),0.01f)
            restoration.emulateSavedInstanceStateRestore()
            waitForPage()
            compose.onNodeWithText("Clip 150").assertIsDisplayed()
            assertEquals(before,scroll(),0.01f)
            compose.runOnIdle {
                assertEquals(1,reads.get())
                MediaLibraryScanner.state.value=MediaLibraryScanner.state.value.copy(active=true,scanned=50)
            }
            compose.onNodeWithText("Clip 150").assertIsDisplayed()
            assertEquals(before,scroll(),0.01f)
            compose.runOnIdle {
                assertEquals(1,reads.get())
                MediaLibrary.revision.incrementAndGet()
                MediaLibraryScanner.state.value=MediaLibraryScanner.state.value.let {it.copy(active=false,revision=it.revision+1,result=ScanResult.COMPLETE)}
            }
            compose.waitUntil(10_000){reads.get()==2}
            compose.onNodeWithText("Clip 150").assertIsDisplayed()
            assertEquals(before,scroll(),0.01f)
            compose.onNodeWithTag("library-loading").assertDoesNotExist()
        }
    }

    @Test fun deletedFilesAreExcludedFromTheLibraryAndContinueWatching() {
        val app = RuntimeEnvironment.getApplication()
        PlayerUiStoreFixture(app).use {
            val activity = Robolectric.buildActivity(MediaFilesActivity::class.java).get()
            val present = File(app.cacheDir, "present.mp4").apply { createNewFile() }
            val deleted = File(app.cacheDir, "deleted.mp4")
            val presentMedia = QueueMedia(Uri.fromFile(present).toString(), "Available clip")
            val deletedMedia = QueueMedia(Uri.fromFile(deleted).toString(), "Deleted clip")
            val positions = listOf(presentMedia, deletedMedia).associate {
                it.key to PositionStore.SavedPosition(45_000, 100_000, 1)
            }
            val repository = PlayerLibraryRepository(
                { 0 }, { _, _ -> PlayerLibraryCatalog(listOf(PlayerLibraryMedia(presentMedia))) },
                { listOf(deletedMedia) }, { positions }, { emptyList() },
            )
            compose.setContent {
                PlayerTheme(Prefs(LocalContext.current)) {
                    Row {
                        PlayerVideos(activity, 0, "", false, false, PlayerLibraryFilter.ALL,
                            PlayerLibrarySort.NAME, {}, null, null, null, {}, library = repository)
                    }
                }
            }
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Available clip").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Continue watching", ignoreCase = true).assertExists()
            compose.onAllNodesWithText("Deleted clip").assertCountEquals(0)
        }
    }

    @Test fun tabletShortcutsStayUsableWhileTheLibraryLoads() {
        val app = RuntimeEnvironment.getApplication()
        PlayerUiStoreFixture(app).use {
            val activity = Robolectric.buildActivity(MediaFilesActivity::class.java).get()
            val finishLoad = CountDownLatch(1)
            val repository = PlayerLibraryRepository(
                { 0 }, { _, _ ->
                    check(finishLoad.await(15, TimeUnit.SECONDS))
                    PlayerLibraryCatalog(emptyList())
                }, { emptyList() }, { emptyMap() }, { emptyList() },
            )
            var destination: PlayerLibraryDestination? = null
            try {
                compose.setContent {
                    PlayerTheme(Prefs(LocalContext.current)) {
                        Row {
                            PlayerVideos(activity, 0, "", false, false, PlayerLibraryFilter.ALL,
                                PlayerLibrarySort.NAME, {}, null, null, null, {},
                                library = repository, shortcuts = { destination = it })
                        }
                    }
                }
                compose.onNodeWithTag("library-loading").assertIsDisplayed()
                compose.onNodeWithText("Library shortcuts").assertIsDisplayed()
                compose.onNodeWithText("Network").performClick()
                compose.runOnIdle { assertEquals(PlayerLibraryDestination.NETWORK, destination) }
            } finally {
                finishLoad.countDown()
            }
            waitForPage()
            compose.onNodeWithText("Library shortcuts").assertIsDisplayed()
        }
    }

    private fun waitForPage() {
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("library-loading").fetchSemanticsNodes().isEmpty() }
    }
}
