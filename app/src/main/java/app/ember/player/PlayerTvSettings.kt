package app.ember.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import app.ember.tv.R
import app.ember.tv.ui.*
import kotlinx.coroutines.launch

internal val LocalTvSettingsTitle = compositionLocalOf<String?> { null }
private const val SearchPage = "search"

@Composable
internal fun PlayerTvSettings(close: () -> Unit, content: @Composable (String) -> Unit) {
    val resources = LocalResources.current
    val keyboard = LocalSoftwareKeyboardController.current
    var category by rememberSaveable { mutableStateOf(playerSettingsCategories.first().id) }
    val initialCategory = remember { category }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    var returnTopic by rememberSaveable { mutableStateOf<String?>(null) }
    var backToSearch by rememberSaveable { mutableStateOf(false) }
    var enterPane by remember { mutableStateOf(false) }
    var paneHasFocus by remember { mutableStateOf(false) }
    var railReady by remember { mutableStateOf(false) }
    val rail = remember { playerSettingsCategories.associate { it.id to FocusRequester() } + (SearchPage to FocusRequester()) }
    val pane = remember { FocusRequester() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val current = playerSettingsCategories.firstOrNull { it.id == category }
    val sections = PlayerSettingsIndex.sections.filter { it.category == category }
    val selected = sections.firstOrNull { it.id == page }
    val title = resources.getString(selected?.title ?: if (page == AdvancedSettingsPage) R.string.player_settings_advanced
        else current?.label ?: R.string.ui_search_settings)
    val summary = resources.getString(selected?.summary ?: if (page == AdvancedSettingsPage) R.string.player_settings_advanced_summary
        else current?.description ?: R.string.player_settings_search_summary)
    val backFocus = remember { FocusRequester() }

    fun select(id: String) {
        if (category == id) return
        category = id
        page = null
        returnTopic = null
        backToSearch = false
    }
    fun back() {
        if (backToSearch) {
            select(SearchPage)
            enterPane = true
        } else if (page != null) {
            returnTopic = page
            page = if (selected?.advanced == true) AdvancedSettingsPage else null
            enterPane = true
        } else if (paneHasFocus) rail.getValue(category).requestFocus()
        else close()
    }
    fun open(id: String) {
        page = id
        returnTopic = null
        enterPane = true
    }
    BackHandler { back() }

    CompositionLocalProvider(LocalSlate provides true) {
        val backdrop = if (Ui.isOled) Modifier.background(Color.Black) else Modifier.background(
            Brush.horizontalGradient(listOf(Tint.of(.18f), Tint.of(.05f))))
        BoxWithConstraints(Modifier.fillMaxSize().then(backdrop).safeDrawingPadding()) {
            val sideWidth = (maxWidth * .21f).coerceIn(144.dp, 210.dp)
            Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.width(sideWidth).fillMaxHeight().testTag("settingsCategories")
                    .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(resources.getString(R.string.ui_settings), fontSize = 23.sp,
                        fontWeight = FontWeight.SemiBold, color = Fg,
                        modifier = Modifier.padding(start = 9.dp, bottom = 7.dp).semantics { heading() })
                    val entries = listOf(Triple(SearchPage, R.string.ui_search, Icons.Outlined.Search)) +
                        playerSettingsCategories.map { Triple(it.id, it.label, it.icon) }
                    entries.forEach { (id, label, icon) ->
                        val picked = category == id
                        TvSettingsCategory(resources.getString(label), icon, picked,
                            Modifier.focusRequester(rail.getValue(id)).focusProperties {
                                if (rtl) left = pane else right = pane
                            }.onFocusChanged { if (it.isFocused && railReady && !enterPane) select(id) }) {
                            select(id)
                            enterPane = true
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight()
                    .background(PanelHi.copy(alpha = .45f), RoundedCornerShape(TvTokens.Shape.Panel.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (page != null) PlayerIconAction(resources.getString(R.string.ui_back), Icons.AutoMirrored.Outlined.ArrowBack,
                            modifier = Modifier.focusRequester(backFocus), onClick = ::back)
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = Fg,
                                modifier = Modifier.semantics { heading() })
                            Text(summary, fontSize = TvTokens.Type.Compact.sp, color = Mute,
                                modifier = Modifier.padding(top = 2.dp, bottom = 7.dp))
                        }
                    }
                    key(category, page) {
                        val list = rememberLazyListState()
                        val focusAnchor = remember { FocusRequester() }
                        val topics = sections.filter { it.advanced == (page == AdvancedSettingsPage) }
                        val showAdvanced = page == null && sections.any { it.advanced }
                        val firstTopic = returnTopic ?: topics.firstOrNull()?.id ?: AdvancedSettingsPage
                        LazyColumn(
                            Modifier.weight(1f).fillMaxWidth().testTag("settingsContent")
                                .focusRequester(pane).onFocusChanged { paneHasFocus = it.hasFocus }.focusGroup()
                                .settingsRemoteScroll(list, rail.getValue(category), rtl),
                            state = list,
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            when {
                                current == null -> {
                                    item { TvTextField(query, { query = it.take(120) }, Modifier.fillMaxWidth(),
                                        placeholder = title, focusRequester = focusAnchor, fontSize = TvTokens.Type.Body.sp,
                                        imeAction = androidx.compose.ui.text.input.ImeAction.Search) }
                                    if (query.isNotBlank()) {
                                        val results = PlayerSettingsIndex.search(query, resources)
                                        if (results.isEmpty()) item {
                                            Text(resources.getString(R.string.ui_no_settings_match, query), color = Mute,
                                                fontSize = TvTokens.Type.Compact.sp)
                                        }
                                        items(results, key = { it.id }) { result ->
                                            val group = playerSettingsCategories.first { it.id == result.category }
                                            TvSettingsResult(resources.getString(result.title), resources.getString(group.label), result.icon) {
                                                keyboard?.hide()
                                                category = result.category
                                                backToSearch = true
                                                open(result.id)
                                            }
                                        }
                                    }
                                }
                                selected != null -> item(selected.id) {
                                    Box(Modifier.fillMaxWidth().focusRequester(focusAnchor)) {
                                        CompositionLocalProvider(LocalTvSettingsTitle provides title) { content(selected.id) }
                                    }
                                }
                                else -> {
                                    items(topics, key = { it.id }) { topic ->
                                        val row = if (firstTopic == topic.id) Modifier.focusRequester(focusAnchor) else Modifier
                                        TvSettingsResult(resources.getString(topic.title), resources.getString(topic.summary), topic.icon, row) {
                                            open(topic.id)
                                        }
                                    }
                                    if (showAdvanced) item(AdvancedSettingsPage) {
                                        val row = if (firstTopic == AdvancedSettingsPage) Modifier.focusRequester(focusAnchor) else Modifier
                                        TvSettingsResult(resources.getString(R.string.player_settings_advanced),
                                            resources.getString(R.string.player_settings_advanced_summary), Icons.Outlined.Tune, row) {
                                            open(AdvancedSettingsPage)
                                        }
                                    }
                                }
                            }
                        }
                        LaunchedEffect(category, page, enterPane) {
                            if (enterPane) {
                                if (returnTopic != null && selected == null) {
                                    val index = if (firstTopic == AdvancedSettingsPage && showAdvanced) topics.size
                                        else topics.indexOfFirst { it.id == firstTopic }.coerceAtLeast(0)
                                    list.scrollToItem(index)
                                }
                                withFrameNanos {}
                                if (!focusAnchor.requestFocus() && !pane.requestFocus() && page != null) backFocus.requestFocus()
                                enterPane = false
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        rail.getValue(initialCategory).requestFocus()
        railReady = true
    }
}

@Composable
private fun TvSettingsCategory(label: String, icon: ImageVector, picked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Focusable(onClick, modifier.fillMaxWidth().semantics { selected = picked }, radius = TvTokens.Shape.Pill,
        container = if (picked) WashHi else Color.Transparent, focusedContainer = PillColor,
        focusedContent = OnPillColor, outline = false, focusedScale = TvTokens.Focus.None) {
        Row(Modifier.fillMaxWidth().heightIn(min = 36.dp).padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(18.dp))
            Text(label, Modifier.weight(1f), fontSize = TvTokens.Type.Label.sp,
                fontWeight = if (picked) FontWeight.SemiBold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (picked) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun TvSettingsResult(title: String, description: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Focusable(onClick, modifier.fillMaxWidth(), radius = TvTokens.Shape.Large, container = Wash,
        focusedContainer = PillColor, focusedContent = OnPillColor, outline = false, focusedScale = TvTokens.Focus.None) {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(32.dp).background(LocalContentColor.current.copy(alpha = .10f), RoundedCornerShape(9.dp)),
                contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(18.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = TvTokens.Type.Label.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                Text(description, fontSize = TvTokens.Type.Caption.sp, color = LocalContentColor.current.copy(alpha = .75f),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, Modifier.size(18.dp))
        }
    }
}

@Composable
private fun Modifier.settingsRemoteScroll(list: LazyListState, side: FocusRequester, rtl: Boolean): Modifier {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val step = with(LocalDensity.current) { 220.dp.toPx() }
    val sideKey = if (rtl) Key.DirectionRight else Key.DirectionLeft
    return onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
        when (event.key) {
            sideKey -> {
                val direction = if (rtl) FocusDirection.Right else FocusDirection.Left
                focus.moveFocus(direction) || side.requestFocus()
            }
            Key.DirectionDown, Key.DirectionUp -> {
                val down = event.key == Key.DirectionDown
                val direction = if (down) FocusDirection.Down else FocusDirection.Up
                if (focus.moveFocus(direction)) return@onKeyEvent true
                if (!(if (down) list.canScrollForward else list.canScrollBackward)) return@onKeyEvent false
                scope.launch { list.animateScrollBy(if (down) step else -step) }
                true
            }
            else -> false
        }
    }
}
