package app.ember.player

import app.ember.tv.R

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import app.ember.tv.data.Prefs
import app.ember.tv.ui.Focusable
import app.ember.tv.ui.SwitchChip

internal data class PlayerSettingsCategory(val id:String,@androidx.annotation.StringRes val label:Int,@androidx.annotation.StringRes val description:Int,val icon:ImageVector)
internal val playerSettingsCategories=listOf(
    PlayerSettingsCategory("playback",PlayerUiLabels.PLAYBACK,R.string.ui_resume_controls_seeking,Icons.Outlined.PlayArrow),
    PlayerSettingsCategory("picture",PlayerUiLabels.PICTURE,R.string.ui_processing_display_decoding,Icons.Outlined.Image),
    PlayerSettingsCategory("audio",PlayerUiLabels.AUDIO,R.string.ui_output_tracks_sound_effects,Icons.AutoMirrored.Outlined.VolumeUp),
    PlayerSettingsCategory("subtitles",PlayerUiLabels.SUBTITLES,R.string.ui_language_style_timing,Icons.Outlined.Subtitles),
    PlayerSettingsCategory("network",R.string.ui_network_cache,R.string.ui_streaming_buffering_cached_data,Icons.Outlined.Wifi),
    PlayerSettingsCategory("appearance",R.string.ui_appearance,R.string.ui_colors_display_mode_performance,Icons.Outlined.Palette),
    PlayerSettingsCategory("privacy",PlayerUiLabels.PRIVATE_MEDIA,R.string.ui_pin_history_and_backups,Icons.Outlined.Lock),
    PlayerSettingsCategory("about",R.string.ui_about,R.string.ui_app_version_credits_licenses,Icons.Outlined.Info),
)

@Composable
internal fun PlayerNavigationRow(title:String,description:String,icon:ImageVector,modifier:Modifier=Modifier,selected:Boolean=false,onClick:()->Unit) {
    val scheme=MaterialTheme.colorScheme
    val fill=if(selected)scheme.primaryContainer else Color.Transparent
    val body:@Composable ()->Unit={
        Row(Modifier.fillMaxWidth().heightIn(min=64.dp).padding(horizontal=16.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
            Icon(icon,null,Modifier.size(24.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Text(title,style=MaterialTheme.typography.titleMedium,maxLines=2,overflow=TextOverflow.Ellipsis)
                if(description.isNotBlank())Text(description,style=MaterialTheme.typography.bodySmall,color=if(LocalPlayerTelevision.current)LocalContentColor.current.copy(alpha=.8f) else scheme.onSurfaceVariant,maxLines=2,overflow=TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight,null,Modifier.size(20.dp))
        }
    }
    if(LocalPlayerTelevision.current)Focusable(onClick,modifier.fillMaxWidth().semantics {this.selected=selected},radius=14,container=fill,
        focusedContainer=scheme.primary,focusedContent=scheme.onPrimary,outline=false,focusedScale=1f,content=body)
    else Surface(onClick,modifier.fillMaxWidth().semantics {this.selected=selected},shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp),color=fill,
        contentColor=if(selected)scheme.onPrimaryContainer else scheme.onSurface,content=body)
}

@Composable
internal fun PlayerSettingsBrowser(close:()->Unit,content:@Composable (String)->Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { Prefs(context) }
    var advanced by remember { mutableStateOf(prefs.advancedPlayerSettings) }
    fun toggleAdvanced() {
        advanced = !advanced
        prefs.advancedPlayerSettings = advanced
    }
    if (LocalPlayerTelevision.current) {
        PlayerTvSettings(close, advanced, ::toggleAdvanced, content)
        return
    }
    val uiResources=androidx.compose.ui.platform.LocalResources.current

    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var fromSearch by rememberSaveable { mutableStateOf(false) }
    val overview = rememberLazyListState()
    val current = playerSettingsCategories.firstOrNull { it.id == category }
    val sections = PlayerSettingsIndex.sections.filter { it.category == category }
    val selected = sections.firstOrNull { it.id == page }
    val results = remember(query, advanced, uiResources.configuration.locales.toLanguageTags()) { PlayerSettingsIndex.search(query, uiResources, advanced) }
    val title = uiResources.getString(selected?.title ?: current?.label ?: R.string.ui_settings)
    fun select(id: String) {
        category = id
        page = null
        fromSearch = false
    }
    fun back() {
        when {
            fromSearch || (category != null && page == null) -> {
                category = null
                page = null
                fromSearch = false
            }
            page != null -> page = null
            query.isNotEmpty() -> query = ""
            else -> close()
        }
    }
    BackHandler(enabled = category != null || query.isNotEmpty(), onBack = ::back)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding().padding(horizontal = 16.dp)) {
        PlayerHeading(title, back = ::back)
        if (current == null) {
            PlayerSearchField(query, { query = it.take(120) }, uiResources.getString(R.string.ui_search_settings))
            Spacer(Modifier.height(16.dp))
            LazyColumn(Modifier.fillMaxWidth().weight(1f, false).clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer).testTag("settingsCategories"), state = overview,
                contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (query.isBlank()) items(playerSettingsCategories, key = { it.id }) { item ->
                    PlayerNavigationRow(uiResources.getString(item.label), uiResources.getString(item.description), item.icon) { select(item.id) }
                } else {
                    if (results.isEmpty()) item {
                        Text(uiResources.getString(R.string.ui_no_settings_match, query), Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    items(results, key = { it.id }) { entry ->
                        val group = playerSettingsCategories.first { it.id == entry.category }
                        PlayerNavigationRow(uiResources.getString(entry.title), uiResources.getString(group.label), entry.icon) {
                            category = entry.category
                            page = entry.id
                            fromSearch = true
                        }
                    }
                }
            }
        } else BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val wide = maxWidth >= 840.dp
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                if (wide) LazyColumn(Modifier.width(224.dp).testTag("settingsCategories"), verticalArrangement = Arrangement.spacedBy(4.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(playerSettingsCategories, key = { it.id }) { item ->
                        PlayerNavigationRow(uiResources.getString(item.label), "", item.icon, selected = item.id == category) { select(item.id) }
                    }
                }
                key(category, page) {
                    LazyColumn(Modifier.weight(1f).testTag("settingsContent"), verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)) {
                        if (selected != null) item(selected.id) { PlayerSettingsSection(selected, content = content) }
                        else categorySettings(sections, advanced, ::toggleAdvanced, content) { topic ->
                            PlayerNavigationRow(uiResources.getString(topic.title), uiResources.getString(topic.summary), topic.icon) {
                                page = topic.id
                            }
                        }
                    }
                }
            }
        }
    }
}

internal val LocalSettingsSection = compositionLocalOf<PlayerSettingSection?> { null }

internal fun LazyListScope.categorySettings(
    sections: List<PlayerSettingSection>, expanded: Boolean, toggleAdvanced: () -> Unit,
    content: @Composable (String) -> Unit, navigation: @Composable (PlayerSettingSection) -> Unit,
) {
    if (sections.any { it.advanced }) item(AdvancedSettingsKey) {
        val resources = androidx.compose.ui.platform.LocalResources.current
        val note = resources.getString(if (expanded) R.string.player_settings_every_option else R.string.player_settings_everyday_options)
        CompositionLocalProvider(LocalTvSettingsTitle provides if (LocalPlayerTelevision.current) "" else null) {
            SwitchChip(resources.getString(R.string.player_settings_advanced), expanded, note = note, onClick = toggleAdvanced)
        }
    }
    items(sections.filter { expanded || !it.advanced }, key = { it.id }) { section ->
        if (section.opensPage) navigation(section) else PlayerSettingsSection(section, content = content)
    }
}

@Composable
internal fun PlayerSettingsSection(section: PlayerSettingSection, tvTitle: String? = null, content: @Composable (String) -> Unit) {
    val settingsTitle = if (LocalPlayerTelevision.current) tvTitle.orEmpty() else null
    CompositionLocalProvider(LocalSettingsSection provides section, LocalTvSettingsTitle provides settingsTitle) {
        content(section.id)
    }
}
