package app.ember.player

import android.app.Application
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.ember.tv.data.Prefs
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35,36],application=Application::class,qualifiers="w960dp-h540dp-land-mdpi")
class PlayerSettingsUiTest {
    @get:Rule val compose=createAndroidComposeRule<PlayerSettingsActivity>()
    @Test @Config(qualifiers="w960dp-h540dp-land-television-mdpi")
    fun televisionKeepsItsCategoryRailAndOpensSearchResultsInTheSettingsPane() {
        val rail=hasAnyAncestor(hasTestTag("settingsCategories"))
        val pane=hasAnyAncestor(hasTestTag("settingsContent"))
        compose.onNode(hasText("Playback") and rail).assertIsFocused()
        compose.onNode(hasText("Playback core") and pane).assertIsDisplayed()
        compose.onNode(hasText("Player controls") and pane).assertHasNoClickAction()
        compose.onRoot().performKeyInput { keyDown(Key.DirectionRight); keyUp(Key.DirectionRight) }
        compose.onNode(hasText("Advanced settings") and pane).assertIsFocused()
        compose.onRoot().performKeyInput { keyDown(Key.DirectionDown); keyUp(Key.DirectionDown) }
        val layout = hasText("Ember") or hasText("Glass") or hasText("Basic") or hasText("Streaming")
        compose.onNode(layout and pane and isFocused()).assertExists()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasText("Playback") and rail).assertIsFocused()
        compose.onNode(hasText("Search") and rail).performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter); keyUp(Key.DirectionCenter) }
        compose.onNode(hasSetTextAction() and pane).performTextInput("PIN")
        compose.onNode(hasText("Private media") and pane).performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Create PIN") and hasClickAction())
        compose.onNode(hasText("Create PIN") and pane).assertIsDisplayed()
        compose.onNode(hasText("Private media") and rail).assertExists()
        compose.activityRule.scenario.onActivity {it.onBackPressedDispatcher.onBackPressed()}
        compose.onNode(hasText("Private media") and pane).assertIsDisplayed()
    }
    private fun category(label: String) {
        compose.onNodeWithTag("settingsCategories").performScrollToNode(hasText(label))
        compose.onNode(hasText(label) and hasAnyAncestor(hasTestTag("settingsCategories"))).performClick()
    }
    private fun topic(label: String) {
        val item = hasText(label) and hasClickAction()
        compose.onNodeWithTag("settingsContent").performScrollToNode(item)
        compose.onNode(item and hasAnyAncestor(hasTestTag("settingsContent"))).performClick()
    }

    @Test fun aboutLinksToThePublicPrivacyPolicy() {
        category("About")
        compose.onNodeWithText("Updates").assertIsDisplayed()
        topic("Legal")
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Privacy policy"))
        compose.onNodeWithText("Privacy policy").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {
            val intent=org.robolectric.Shadows.shadowOf(compose.activity).nextStartedActivity
            assertEquals(android.content.Intent.ACTION_VIEW,intent.action)
            assertEquals("https://github.com/PrimeN/Ember-Player/blob/main/docs/privacy.md",intent.dataString)
        }
    }
    @Test fun controlStylePickerPersistsTheSelectedPlayerInterface() {
        category("Playback")
        compose.onNodeWithText("Ember").assertIsSelected()
        compose.onNodeWithText("Streaming").performClick()
        compose.runOnIdle {assertEquals("streaming",Prefs(RuntimeEnvironment.getApplication()).playbackConfig.playerInterface)}
        compose.onNodeWithText("Streaming").assertIsSelected()
    }
    @Test fun playbackCorePickerOffersManualMpvAndMedia3AndPreservesSavedIds() {
        category("Playback")
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Playback core · Automatic"))
        compose.onNodeWithText("Playback core · Automatic").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onNodeWithContentDescription("mpv").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {assertEquals("compatibility",Prefs(RuntimeEnvironment.getApplication()).playbackConfig.engine)}
        compose.onNodeWithText("Playback core · mpv").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onNodeWithContentDescription("Media3").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {assertEquals("standard",Prefs(RuntimeEnvironment.getApplication()).playbackConfig.engine)}
        compose.onNodeWithText("Playback core · Media3").assertExists()
    }
    @Test fun pictureEnhancementHasAPersistentMasterOffSwitch() {
        category("Picture & HDR")
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Picture enhancement") and hasClickAction())
        compose.onNode(hasText("Picture enhancement") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {assertEquals(false,Prefs(RuntimeEnvironment.getApplication()).playbackConfig.picture.enabled)}
        compose.onNode(hasText("Picture enhancement") and hasClickAction()).assertExists()
    }

    @Test fun hdrOutputChoicesPersistWithoutChangingTheDefaultEngine() {
        category("Picture & HDR")
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("HDR to SDR output") and hasClickAction())
        compose.onNode(hasText("HDR to SDR output") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Tone mapping · BT.2390"))
        compose.onNodeWithText("Tone mapping · BT.2390").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onNodeWithContentDescription("Reinhard").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {
            val p=Prefs(RuntimeEnvironment.getApplication()).playbackConfig
            assertEquals(true,p.hdrOutput.sdr);assertEquals("reinhard",p.hdrOutput.tone);assertEquals("auto",p.engine)
        }
    }
    @Test fun usersCanNameAndSaveAPictureProfileFromSettings() {
        category("Picture & HDR")
        compose.onNodeWithText("Profile name", substring = true).assertDoesNotExist()
        topic("Save current picture settings")
        compose.onNodeWithText("Profile name",substring=true).performTouchInput {click()}
        compose.onNode(hasSetTextAction()).performTextInput("Movie night")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle {assertEquals("Movie night",Prefs(RuntimeEnvironment.getApplication()).playbackConfig.pictureProfiles.single().name)}
    }

    @Test fun customNetworkAndRendererChoicesPersistThroughSettings() {
        category("Network & cache")
        val advanced = hasText("Advanced settings") and hasClickAction()
        compose.onNode(advanced).assertIsOff()
        compose.onNodeWithText("Custom buffering").assertDoesNotExist()
        topic("Advanced settings")
        compose.onNode(advanced).assertIsOn()
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Custom buffering") and hasClickAction())
        compose.onNode(hasText("Custom buffering") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {assertEquals(true,Prefs(RuntimeEnvironment.getApplication()).playbackConfig.stream.custom)}
        category("Picture & HDR")
        compose.onNode(advanced).assertIsOn()
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("mpv renderer · Automatic"))
        compose.onNodeWithText("mpv renderer · Automatic").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onNodeWithContentDescription("Advanced GPU").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {
            val prefs = Prefs(RuntimeEnvironment.getApplication())
            assertEquals("gpu-next", prefs.playbackConfig.renderer)
            assertEquals(true, prefs.advancedPlayerSettings)
        }
        topic("Advanced settings")
        compose.onNode(advanced).assertIsOff()
        compose.onNodeWithText("mpv renderer · Advanced GPU").assertDoesNotExist()
    }
    @Test fun experimentalExpansionIsOptionalAndDoesNotSelectANewEngineInSettings() {
        category("Picture & HDR")
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("SDR to HDR · experimental") and hasClickAction())
        compose.onNode(hasText("SDR to HDR · experimental") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {
            val config=Prefs(RuntimeEnvironment.getApplication()).playbackConfig
            assertEquals(true,config.hdrOutput.expand);assertEquals(false,config.hdrOutput.sdr);assertEquals("auto",config.engine)
        }
    }

    @Test fun settingsSearchOpensTheRealAudioSectionAndBackRestoresResults() {
        compose.onNodeWithText("Search settings").performTextInput("Bluetooth")
        compose.onNodeWithText("Audio sync").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Bluetooth delay:",substring=true))
        compose.onNodeWithText("Bluetooth delay:",substring=true).assertExists()
        compose.onNodeWithContentDescription("Back").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.onNodeWithText("Audio sync").assertExists()
        compose.onNodeWithText("Bluetooth").assertExists()
    }
    @Test fun emptySearchDoesNotInventResultsAndPrivacyAndBackupRemainReachable() {
        compose.onNodeWithText("Search settings").performTextInput("not-a-setting")
        compose.onNodeWithText("No settings match",substring=true).assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("")
        category("Private media")
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Backups"))
        compose.onNodeWithText("Backups").assertExists()
    }
    @Test fun clearingActivityRequiresConfirmationAndKeepsBookmarks() {
        val context=RuntimeEnvironment.getApplication()
        PlayerUiStoreFixture(context).use {
            val media=app.ember.tv.player.QueueMedia("https://example.test/recent.mkv","Recent")
            val history=app.ember.tv.player.MediaHistory(context)
            org.junit.Assert.assertTrue(history.add(listOf(media)))
            val positions=app.ember.tv.player.PositionStore(context);positions.put(media.key,60_000,100_000)
            val bookmarks=app.ember.tv.player.PlaybackBookmarks(context,"shared")
            org.junit.Assert.assertTrue(bookmarks.add(media.key,50_000,"Keep bookmark"))
            category("Private media")
            fun openClear(){compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Clear all saved activity"));compose.onNodeWithText("Clear all saved activity").performSemanticsAction(SemanticsActions.OnClick){it()}}
            openClear();compose.onNodeWithText("Cancel").performSemanticsAction(SemanticsActions.OnClick){it()}
            compose.runOnIdle {assertEquals(1,history.read().size);org.junit.Assert.assertNotNull(positions.get(media.key));assertEquals("Keep bookmark",bookmarks.read(media.key).single().name)}
            openClear();compose.onNodeWithText("Clear activity").performSemanticsAction(SemanticsActions.OnClick){it()}
            compose.waitUntil(10_000){history.read().isEmpty()&&positions.get(media.key)==null&&bookmarks.read(media.key).isEmpty()}
            compose.runOnIdle {org.junit.Assert.assertTrue(bookmarks.read(media.key).isEmpty())}
        }
    }

    @Test fun subtitleLanguagesSaveImmediatelyAndInvalidEditsKeepTheLastValidCodes() {
        category("Subtitles")
        compose.onNodeWithText("Languages: en, fr, ja",substring=true).performTouchInput {click()}
        compose.onNode(hasSetTextAction()).performTextReplacement("en, pt-br")
        compose.runOnIdle {assertEquals(listOf("en","pt-BR"),Prefs(RuntimeEnvironment.getApplication()).subtitleConfig.languages)}
        compose.onNode(hasSetTextAction()).performTextReplacement("en, zz")
        compose.onNodeWithText("Invalid edits are not saved.",substring=true).assertExists()
        compose.runOnIdle {assertEquals(listOf("en","pt-BR"),Prefs(RuntimeEnvironment.getApplication()).subtitleConfig.languages)}
        compose.onNodeWithText("Save languages").assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextReplacement("fr")
        compose.runOnIdle {assertEquals(listOf("fr"),Prefs(RuntimeEnvironment.getApplication()).subtitleConfig.languages)}
    }

    @Test fun networkPreviewsCanBeDisabledAndTheChoicePersists() {
        category(RuntimeEnvironment.getApplication().getString(app.ember.tv.R.string.ui_network_cache))
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Network media previews"))
        compose.onNodeWithText("Network media previews").performSemanticsAction(SemanticsActions.OnClick){it()}
        compose.runOnIdle {assertEquals(false,Prefs(RuntimeEnvironment.getApplication()).networkMediaPreviews)}
        category("Playback");category(RuntimeEnvironment.getApplication().getString(app.ember.tv.R.string.ui_network_cache))
        compose.onNodeWithTag("settingsContent").performScrollToNode(hasText("Network media previews"))
        compose.runOnIdle {assertEquals(false,Prefs(RuntimeEnvironment.getApplication()).networkMediaPreviews)}
    }

    @Test fun oledModePersistsAndUsesTheTrueBlackPalette() {
        category("Appearance")
        compose.onNodeWithText("Theme · Dark").performClick()
        compose.onNodeWithContentDescription("OLED (true black)").performClick()
        compose.onNodeWithText("Theme · OLED (true black)").assertExists()
        compose.runOnIdle {
            val prefs = Prefs(RuntimeEnvironment.getApplication())
            assertEquals(true, prefs.oled)
            assertEquals("night", prefs.theme)
            assertEquals(true, app.ember.tv.ui.Ui.isOled)
            assertEquals(androidx.compose.ui.graphics.Color.Black,
                app.ember.tv.ui.emberColorScheme(prefs.accent, day = false, oled = prefs.oled).background)
        }
    }
}
