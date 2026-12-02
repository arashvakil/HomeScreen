package nyc.arash.homescreen.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import nyc.arash.homescreen.apps.LauncherLayout
import nyc.arash.homescreen.sync.rememberFavoriteSync
import nyc.arash.homescreen.apps.TvApp
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import nyc.arash.homescreen.weather.rememberWeather
import nyc.arash.homescreen.weather.weatherDescription
import nyc.arash.homescreen.weather.precipitationSummary
import java.time.Instant
import java.time.ZoneId

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(apps: List<TvApp>, resumeGeneration: Int = 0, updateVersion: String? = null, updateInstalling: Boolean = false, onInstallUpdate: () -> Unit = {}, onUninstallApp: (TvApp) -> Unit = {}, onLaunchApp: (TvApp) -> Unit) {
    val weather = rememberWeather(resumeGeneration)
    var settingsOpen by remember { mutableStateOf(false) }
    var forecastOpen by remember { mutableStateOf(false) }
    val inputMode = LocalInputModeManager.current
    val sync = rememberFavoriteSync(resumeGeneration)
    val favoriteIds = sync.favoriteIds
    var syncOpen by remember { mutableStateOf(false) }
    var allApps by remember(resumeGeneration) { mutableStateOf(false) }
    var arranging by remember(resumeGeneration) { mutableStateOf<TvApp?>(null) }
    val firstTile = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var focusRequest by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val layout = remember { LauncherLayout(context) }
    var hiddenIds by remember { mutableStateOf(layout.hiddenIds()) }
    // Home tile to focus once the tile that had focus is removed; null when nothing is pending.
    var followFocusId by remember { mutableStateOf<String?>(null) }
    val followFocus = remember { FocusRequester() }
    val favorites = favoriteIds.mapNotNull { id -> apps.find { it.id == id } }
    val watchOrder = listOf("tv.twitch.android.viewer", "com.netflix.ninja", "com.amazon.avod", "com.disney.disneyplus", "com.apple.atve.amazon.appletv", "org.jellyfin.androidtv")
    val more = apps.filter { !it.isUtility && it.id !in favoriteIds && it.id !in hiddenIds }.sortedBy {
        watchOrder.indexOf(it.id).let { rank -> if (rank < 0) Int.MAX_VALUE else rank }
    }
    val now = currentTime()
    val (time, period) = formatHM(now, hour12 = true)
    val location = weather.settings.location
    val reading = weather.reading?.takeIf { it.usable(location, now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }
    val weatherTitle = when {
        location == null -> "Set up your local weather."
        reading != null -> "${weather.settings.unit.format(reading.celsius)} · ${weatherDescription(reading.code)} · ${location.name}"
        weather.failed -> "Weather unavailable · ${location.name}"
        else -> "Loading weather · ${location.name}"
    }
    val weatherCredit = reading?.let {
        val observed = Instant.ofEpochMilli(it.observedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))
        "${if (weather.failed) "Update unavailable · " else ""}Open-Meteo · as of $observed"
    } ?: "Weather by Open-Meteo"
    fun save(ids: List<String>) { sync.saveFavorites(ids, favoriteIds) }
    fun saveHidden(ids: Set<String>) { hiddenIds = ids; layout.saveHidden(ids) }
    fun removeFromHome(app: TvApp) {
        if (!allApps) followFocusId = LauncherLayout.focusAfterRemoval((favorites + more).map { it.id }, app.id)
        val (nextFavorites, nextHidden) = LauncherLayout.removeFromHome(favoriteIds, hiddenIds, app.id)
        if (nextFavorites != favoriteIds) save(nextFavorites)
        saveHidden(nextHidden)
    }
    fun addFavorite(app: TvApp) {
        val (nextFavorites, nextHidden) = LauncherLayout.addFavorite(favoriteIds, hiddenIds, app.id)
        save(nextFavorites)
        saveHidden(nextHidden)
    }
    fun tileModifier(app: TvApp, first: Boolean): Modifier =
        (if (first) Modifier.focusRequester(firstTile) else Modifier)
            .then(if (app.id == followFocusId) Modifier.focusRequester(followFocus) else Modifier)

    LaunchedEffect(apps.isNotEmpty(), allApps, focusRequest, resumeGeneration) {
        if (apps.isNotEmpty()) {
            gridState.scrollToItem(0)
            // Lazy grids dispose off-screen tiles. Wait for the first tile to be placed.
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo.any { it.index == 1 } }.first { it }
            withFrameNanos { }
            // Fire OS may retain touch mode after settings/helper setup. TV tiles need keyboard focus.
            inputMode.requestInputMode(InputMode.Keyboard)
            firstTile.requestFocus()
        }
    }
    LaunchedEffect(followFocusId, arranging) {
        // Wait for the dialog to close and the grid to drop the removed tile, then move focus next door.
        if (followFocusId == null || arranging != null) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        inputMode.requestInputMode(InputMode.Keyboard)
        if (runCatching { followFocus.requestFocus() }.isFailure) runCatching { firstTile.requestFocus() }
        followFocusId = null
    }
    BackHandler {
        if (arranging != null) arranging = null
        else if (allApps) allApps = false
        else if (apps.isNotEmpty()) focusRequest++
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF070D19))) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Brush.radialGradient(listOf(Color(0xFF203D64), Color.Transparent), Offset(size.width * .25f, 0f), size.width * .82f))
            drawRect(Brush.radialGradient(listOf(Color(0xFF251D43), Color.Transparent), Offset(size.width * .94f, size.height * .85f), size.width * .8f))
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99040912))))
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 44.dp).padding(top = 25.dp, bottom = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    NavChip("Home", selected = !allApps, onClick = { allApps = false })
                    NavChip("All Apps", selected = allApps, onClick = { allApps = true })
                    NavChip(if (location == null) "Set up weather" else "Weather", onClick = { if (location == null) settingsOpen = true else forecastOpen = true })
                    if (updateVersion != null) {
                        NavChip(if (updateInstalling) "Installing…" else "Update $updateVersion", onClick = onInstallUpdate, enabled = !updateInstalling)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Text("$time $period", color = Color(0xFFE9EFFA), fontSize = 16.sp, fontWeight = FontWeight.Light)
                    SettingsButton { settingsOpen = true }
                }
            }
            Spacer(Modifier.height(26.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.getDefault())).uppercase(Locale.getDefault()), color = Color(0xFF9CACCA), fontSize = 10.sp, letterSpacing = 1.7.sp)
                if (!allApps && location != null) SourceLink(weatherCredit, "https://open-meteo.com/")
            }
            Spacer(Modifier.height(5.dp))
            if (!allApps && reading != null && location != null) {
                Row(Modifier.fillMaxWidth().height(63.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    Box(Modifier.size(52.dp).background(Color(0x0CFFFFFF), RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                        WeatherGlyph(reading.code, Modifier.size(33.dp), reading.isDay)
                    }
                    Text(weather.settings.unit.format(reading.celsius), color = Color.White, fontSize = 43.sp, fontWeight = FontWeight.Light, letterSpacing = (-1.8).sp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(location.name, color = Color(0xFFF0F4FA), fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(weatherDescription(reading.code), color = Color(0xFF9EB3CB), fontSize = 12.sp)
                    }
                    WeatherOutlook(reading.precipitationSummary(now.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()), Modifier.width(330.dp), onClick = { forecastOpen = true })
                }
                Spacer(Modifier.height(8.dp))
            } else {
                Text(if (allApps) "All your apps." else weatherTitle, color = Color.White, fontSize = 31.sp, fontWeight = FontWeight.Light, letterSpacing = (-.7).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(22.dp))
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                state = gridState,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                modifier = Modifier.weight(1f),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    val hiddenCount = apps.count { it.id in hiddenIds }
                    SectionHeading(
                        if (allApps) "App Library" else "Favorites",
                        if (!allApps) "Hold OK or tap ☰ to arrange or remove"
                        else if (hiddenCount > 0) "${apps.size} apps · $hiddenCount hidden from Home" else "${apps.size} apps",
                    )
                }
                if (allApps) {
                    itemsIndexed(apps, key = { _, app -> app.id }) { index, app ->
                        AppTile(app, { onLaunchApp(app) }, { arranging = app }, tileModifier(app, index == 0), dimmed = app.id in hiddenIds)
                    }
                } else {
                    itemsIndexed(favorites, key = { _, app -> "favorite:${app.id}" }) { index, app ->
                        AppTile(app, { onLaunchApp(app) }, { arranging = app }, tileModifier(app, index == 0))
                    }
                    if (apps.isEmpty()) {
                        items(6) {
                            Column {
                                Box(Modifier.fillMaxWidth().aspectRatio(1.5f).clip(RoundedCornerShape(18.dp)).background(Color(0x13FFFFFF)))
                                Spacer(Modifier.height(23.dp))
                            }
                        }
                    }
                    if (apps.isNotEmpty() && favorites.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            NavChip("Choose favorites in All Apps", onClick = { allApps = true }, modifier = Modifier.focusRequester(firstTile))
                        }
                    }
                    if (more.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column { Spacer(Modifier.height(8.dp)); SectionHeading("More to watch", "") }
                        }
                        items(more, key = { "more:${it.id}" }) { app -> AppTile(app, { onLaunchApp(app) }, { arranging = app }, tileModifier(app, first = false)) }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Your apps. Nothing extra.", color = Color(0xFF7486A3), fontSize = 10.sp)
                Text("← ↑ ↓ →  Navigate     OK  Open     ☰  Arrange or remove", color = Color(0xFF7486A3), fontSize = 10.sp)
            }
        }
        if (forecastOpen) WeatherForecastDialog(weather, onSettings = { forecastOpen = false; settingsOpen = true }, onDismiss = { forecastOpen = false })
        if (settingsOpen) WeatherSettingsDialog(weather, syncStatus = if (sync.linked) sync.status else "Link another TV", onSync = {
            settingsOpen = false
            syncOpen = true
        }, onDismiss = { settingsOpen = false })
        if (syncOpen) FavoriteSyncDialog(sync, onDismiss = { syncOpen = false; settingsOpen = true })
        arranging?.let { app ->
            ArrangeDialog(
                app, favoriteIds, hidden = app.id in hiddenIds,
                onSave = ::save,
                onAddFavorite = { addFavorite(app) },
                onRemoveFromHome = { removeFromHome(app) },
                onShowOnHome = { saveHidden(hiddenIds - app.id) },
                onUninstall = { onUninstallApp(app) },
                onDismiss = { arranging = null },
            )
        }
    }
}

@Composable
private fun SectionHeading(title: String, hint: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = Color(0xFFE8EDF7), fontSize = 17.sp, fontWeight = FontWeight.Medium)
        if (hint.isNotEmpty()) Text(hint, color = Color(0xFF899BB9), fontSize = 10.sp)
    }
}

@Composable
internal fun NavChip(label: String, selected: Boolean = false, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, compact: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(if (compact) 10.dp else 14.dp)
    Box(
        modifier
            .navigationSound()
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) Color(0xFFF0F7FC) else if (selected) Color(0x26FFFFFF) else if (compact) Color(0x10FFFFFF) else Color(0x08FFFFFF))
            .border(1.dp, if (focused) Color.White else Color.Transparent, shape)
            .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = if (compact) 6.dp else 19.dp, vertical = if (compact) 6.dp else 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (!enabled) Color(0xFF617089) else if (focused) Color(0xFF111C2F) else Color(0xFFD7E0EF), fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SettingsButton(onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.size(34.dp).navigationSound()
            .onFocusChanged { focused = it.isFocused }.clip(RoundedCornerShape(50))
            .background(if (focused) Color.White else Color(0x18FFFFFF))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Settings, "Home Settings", tint = if (focused) Color(0xFF122139) else Color(0xFFD6E1F4), modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun ArrangeDialog(
    app: TvApp,
    favorites: List<String>,
    hidden: Boolean,
    onSave: (List<String>) -> Unit,
    onAddFavorite: () -> Unit,
    onRemoveFromHome: () -> Unit,
    onShowOnHome: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstAction = remember { FocusRequester() }
    val index = favorites.indexOf(app.id)
    // Utilities never appear on Home unless favorited, so "remove" only applies to favorites there.
    val onHome = index >= 0 || (!hidden && !app.isUtility)
    LaunchedEffect(app.id) { firstAction.requestFocus() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.width(370.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF111D32))
                .border(.5.dp, Color(0x33FFFFFF), RoundedCornerShape(24.dp)).padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(app.name, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Medium)
            Text(
                when {
                    index >= 0 -> "Favorite ${index + 1} of ${favorites.size}"
                    hidden -> "Hidden from Home. Still installed and in All Apps."
                    else -> "Add this app to your first row."
                },
                color = Color(0xFFA6B6D0), fontSize = 12.sp,
            )
            Spacer(Modifier.height(8.dp))
            if (index >= 0) {
                NavChip("Move earlier", onClick = { onSave(LauncherLayout.moveFavorite(favorites, index, index - 1)) }, modifier = Modifier.fillMaxWidth().focusRequester(firstAction))
                NavChip("Move later", onClick = { onSave(LauncherLayout.moveFavorite(favorites, index, index + 1)) }, modifier = Modifier.fillMaxWidth())
                NavChip("Remove from favorites", onClick = { onSave(favorites.filterNot { it == app.id }); onDismiss() }, modifier = Modifier.fillMaxWidth())
            } else if (hidden) {
                NavChip("Show on Home", onClick = { onShowOnHome(); onDismiss() }, modifier = Modifier.fillMaxWidth().focusRequester(firstAction))
                NavChip("Add to favorites", onClick = { onAddFavorite(); onDismiss() }, modifier = Modifier.fillMaxWidth())
            } else {
                NavChip("Add to favorites", onClick = { onAddFavorite(); onDismiss() }, modifier = Modifier.fillMaxWidth().focusRequester(firstAction))
            }
            if (onHome) {
                NavChip("Remove from Home", onClick = { onRemoveFromHome(); onDismiss() }, modifier = Modifier.fillMaxWidth())
            }
            if (app.removable) {
                NavChip("Uninstall from TV…", onClick = { onDismiss(); onUninstall() }, modifier = Modifier.fillMaxWidth())
            }
            NavChip("Done", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}
