package app.ember.player

import android.app.Application
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.ember.tv.data.Prefs
import app.ember.tv.player.QueueMedia
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],application=Application::class,qualifiers="w360dp-h720dp-port-mdpi")
class PlayerCardUiTest {
    @get:Rule val compose=createComposeRule()
    @Test fun resumeCardKeepsItsTimeAndClickTargetWhenTextIsEnlarged() {
        val title="A long filename with several words and an episode number"
        val entry=PlayerLibraryMedia(QueueMedia("https://example.invalid/video",title),60_000,300_000)
        var opened=false
        compose.setContent {PlayerTheme(Prefs(LocalContext.current)) {
            CompositionLocalProvider(LocalDensity provides Density(1f,1.8f)) {
                PlayerMediaCard(entry,Modifier.width(280.dp),0){opened=true}
            }
        }}
        compose.onNodeWithText("1:00 / 5:00",useUnmergedTree=true).assertExists()
        compose.onNodeWithText(title).performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {assertTrue(opened)}
    }
    @Test fun unwatchedMediaDoesNotShowInventedResumeProgress() {
        val entry=PlayerLibraryMedia(QueueMedia("https://example.invalid/unwatched","Unwatched file"))
        compose.setContent {PlayerTheme(Prefs(LocalContext.current)){PlayerMediaCard(entry,Modifier.width(280.dp),0){}}}
        compose.onNodeWithText("Unwatched file").assertExists()
        compose.onAllNodesWithText("0:00",substring=true).assertCountEquals(0)
        assertFalse(entry.continuing)
    }
    @Test @Config(qualifiers="w960dp-h540dp-land-television-mdpi")
    fun postersHaveLauncherRatioAndSeparateSavedWatchedAndProgressMarks() {
        val movie=QueueMedia("content://media/video","Movie")
        compose.setContent {PlayerTheme(Prefs(LocalContext.current)) {
            Row {
                PlayerMediaCard(PlayerLibraryMedia(movie,90_000,300_000),Modifier.width(120.dp),0,portrait=true){}
                PlayerMediaCard(PlayerLibraryMedia(movie.copy(title="Finished"),300_000,300_000),
                    Modifier.width(120.dp),0,portrait=true,saved=true){}
            }
        }}
        val posters=compose.onAllNodesWithTag("library-poster",useUnmergedTree=true).fetchSemanticsNodes()
        assertEquals(2,posters.size)
        posters.forEach { assertEquals(1.5f,it.boundsInRoot.height/it.boundsInRoot.width,.01f) }
        compose.onNodeWithContentDescription("Saved to a playlist",useUnmergedTree=true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Watched",useUnmergedTree=true).assertIsDisplayed()
        val progress=compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo),useUnmergedTree=true)
        assertEquals(.3f,progress.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current,.001f)
        assertEquals(5,progress.fetchSemanticsNode().size.height)
    }
    @Test @Config(qualifiers="w640dp-h360dp-land-television-mdpi")
    fun compactTvShelfShowsSixFullPostersAndAQuarterOfTheSeventh() {
        val entries = (1..10).map { number ->
            PlayerLibraryMedia(QueueMedia("content://test/movie/$number", "Movie $number"))
        }
        compose.setContent {
            PlayerTheme(Prefs(LocalContext.current)) {
                androidx.compose.foundation.layout.Box(Modifier.width(600.dp)) {
                    val width = with(LocalDensity.current) { tvPosterWidth(600.dp, playerLibraryColumns(600f, true)) }
                    LibraryShelf("Your videos", entries, width, TvPosterGap, true, 0, emptySet(), {}, {})
                }
            }
        }
        val visible = compose.onAllNodesWithTag("library-poster", useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.boundsInRoot.width }.filter { it > 0 }
        assertEquals(7, visible.size)
        visible.take(6).forEach { assertEquals(visible.first(), it, 1f) }
        assertTrue("Visible portion of the seventh poster: ${visible.last()}", visible.last() >= visible.first() * .25f)
    }
    @Test @Config(qualifiers="w960dp-h540dp-land-television-mdpi")
    fun allTvShortcutsShareACenteredRowAndCanBeOpened() {
        var opened: PlayerLibraryDestination? = null
        compose.setContent { PlayerTheme(Prefs(LocalContext.current)) {
            LibraryShortcuts { opened = it }
        } }
        val row = compose.onNodeWithTag("tv-library-shortcuts").fetchSemanticsNode().boundsInRoot
        val tiles = listOf("FOLDERS", "NETWORK", "PLAYLISTS", "DOWNLOADS", "PRIVATE")
            .map { compose.onNodeWithTag("library-shortcut-$it") }
        val bounds = tiles.map { it.assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        assertEquals(row.left + row.right, bounds.first().left + bounds.last().right, 2f)
        bounds.forEach { assertEquals(bounds.first().top, it.top, 1f) }
        tiles[3].performSemanticsAction(SemanticsActions.RequestFocus) { it() }
        tiles[3].assertIsFocused().performKeyInput { keyDown(Key.DirectionCenter); keyUp(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(PlayerLibraryDestination.DOWNLOADS, opened) }
    }
}
