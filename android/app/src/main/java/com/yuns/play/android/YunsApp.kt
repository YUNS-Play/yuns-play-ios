package com.yuns.play.android

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.core.os.ConfigurationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Locale

private enum class Page(val label: Int) {
    Home(R.string.home), List(R.string.my_list), Library(R.string.library), Settings(R.string.settings)
}

private data class OnlineQuery(val text: String = "", val channelId: String? = null, val popular: Boolean = false)

private val light = lightColorScheme(
    primary = Color(0xFF2454D8), background = Color(0xFFF4F6FC), surface = Color.White,
    onSurface = Color(0xFF101426), onSurfaceVariant = Color(0xFF59647C), outlineVariant = Color(0xFFDDE2EF)
)
private val dark = darkColorScheme(
    primary = Color(0xFF00D9FF), onPrimary = Color(0xFF080B1C), background = Color(0xFF080B1C),
    surface = Color(0xFF14182B), onSurface = Color(0xFFF5F7FF),
    onSurfaceVariant = Color(0xFFA0A8C0), outlineVariant = Color(0xFF252B43)
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun YunsApp(
    context: Context, player: MediaController?, connecting: Boolean, television: Boolean,
    inPip: Boolean, pipAvailable: Boolean, enterPip: () -> Unit,
) {
    val preferences = remember { context.getSharedPreferences("interface", Context.MODE_PRIVATE) }
    var mode by remember { mutableStateOf(preferences.getString("theme", "auto") ?: "auto") }
    val darkMode = mode == "dark" || mode == "auto" && isSystemInDarkTheme()
    val db = remember { LibraryStore.shared(context) }
    var page by rememberSaveable { mutableStateOf(Page.Home) }
    var folder by rememberSaveable { mutableStateOf(LibraryStore.ROOT) }
    var playback by rememberSaveable { mutableStateOf(false) }
    var embeddedVideo by remember { mutableStateOf<Video?>(null) }
    var embeddedStart by remember { mutableLongStateOf(0) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var onlineQuery by remember { mutableStateOf<OnlineQuery?>(null) }
    var onlineVideos by remember { mutableStateOf(emptyList<Video>()) }
    var recommendationPool by remember { mutableStateOf(emptyList<Video>()) }
    var nextToken by remember { mutableStateOf<String?>(null) }
    var onlineLoading by remember { mutableStateOf(false) }
    var onlineError by remember { mutableStateOf<Int?>(null) }
    var onlineJob by remember { mutableStateOf<Job?>(null) }
    var add by remember { mutableStateOf(false) }
    var clear by remember { mutableStateOf(false) }
    var editFolder by remember { mutableStateOf<Folder?>(null) }
    var deleteFolder by remember { mutableStateOf<Folder?>(null) }
    var destination by remember { mutableStateOf<Pair<Video, Long?>?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val tvFocus = remember { FocusRequester() }
    val snackbar = remember { SnackbarHostState() }
    val operationError = stringResource(R.string.operation_error)
    val invalidCatalog = stringResource(R.string.catalog_error)
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.ENGLISH
    val officialOpenError = stringResource(R.string.youtube_open_error)
    val snapshot by produceState(LibrarySnapshot(emptyList(), emptyList(), emptyList(), emptyList()), revision, playback, page, embeddedVideo) {
        runCatching { withContext(Dispatchers.IO) { db.snapshot() } }.onSuccess { value = it }
    }

    fun cancelOnline() {
        onlineJob?.cancel()
        onlineJob = null
        onlineQuery = null
        onlineVideos = emptyList()
        nextToken = null
        onlineError = null
        onlineLoading = false
    }

    fun loadOnline(request: OnlineQuery, append: Boolean = false) {
        val key = apiKey.trim()
        if (key.isEmpty()) {
            page = Page.Settings
            return
        }
        val token = if (append) nextToken ?: return else null
        if (!append) cancelOnline()
        onlineQuery = request
        onlineLoading = true
        onlineError = null
        onlineJob = scope.launch {
            try {
                val response = withContext(Dispatchers.IO) {
                    val client = YouTubeData(key)
                    if (request.popular) client.popular(locale.country.ifBlank { "US" }, locale.language, token)
                    else client.search(request.text, locale.language, token, request.channelId)
                }
                onlineVideos = (onlineVideos + response.videos).distinctBy(Video::id)
                recommendationPool = (response.videos + recommendationPool).distinctBy(Video::id).take(100)
                nextToken = response.nextToken
                onlineLoading = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                onlineError = when ((error as? YouTubeApiException)?.status) {
                    400, 401, 403, 429 -> R.string.youtube_api_access_error
                    else -> R.string.youtube_api_error
                }
                onlineLoading = false
            }
        }
    }

    fun edit(block: () -> Unit) {
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { block() } }
                .onSuccess { revision++ }.onFailure { snackbar.showSnackbar(operationError) }
        }
    }

    val importCatalog = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                        val buffer = CharArray(8_192)
                        val result = StringBuilder()
                        while (true) {
                            val count = reader.read(buffer)
                            if (count < 0) break
                            require(result.length + count <= 524_288)
                            result.append(buffer, 0, count)
                        }
                        result.toString()
                    } ?: error("No stream")
                    val catalog = JSONArray(text)
                    require(catalog.length() in 1..2_000)
                    val entries = (0 until catalog.length()).map { index ->
                        val item = catalog.getJSONObject(index)
                        requireNotNull(Video.fromUrl(
                            item.getString("url"), item.optString("title"),
                            item.optString("channel"), item.optString("category")
                        ))
                    }
                    db.putVideos(entries)
                }
            }.onSuccess { revision++ }.onFailure { snackbar.showSnackbar(invalidCatalog) }
        }
    }

    fun play(video: Video) {
        val youtubeId = video.youtubeId
        if (youtubeId != null) {
            player?.pause()
            if (television) {
                if (!openOfficialYouTube(context, youtubeId, television = true)) {
                    scope.launch { snackbar.showSnackbar(officialOpenError) }
                }
            } else {
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) { db.putVideo(video) }
                        embeddedStart = snapshot.history.firstOrNull { it.video.id == video.id }?.resumePosition ?: 0
                        embeddedVideo = video
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        snackbar.showSnackbar(operationError)
                    }
                }
            }
            return
        }
        val controller = player ?: return
        val item = MediaItem.Builder().setMediaId(video.id).setUri(video.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(video.title).setArtist(video.channel).build())
            .build()
        if (controller.currentMediaItem?.mediaId != video.id) {
            val position = snapshot.history.firstOrNull { it.video.id == video.id }?.resumePosition ?: 0
            controller.setMediaItem(item, position)
            controller.prepare()
        } else if (controller.playbackState == Player.STATE_ENDED) {
            controller.seekToDefaultPosition()
        } else if (controller.playerError != null) {
            controller.prepare()
        }
        controller.play()
        playback = true
    }

    BackHandler(embeddedVideo != null || playback || page == Page.Settings || page == Page.List && folder != LibraryStore.ROOT) {
        when {
            embeddedVideo != null -> embeddedVideo = null
            fullscreen -> fullscreen = false
            playback -> playback = false
            page == Page.Settings -> page = Page.Home
            else -> folder = snapshot.folders.firstOrNull { it.id == folder }?.parent ?: LibraryStore.ROOT
        }
    }
    FullscreenEffect(context, playback && fullscreen && !television && !inPip)
    LaunchedEffect(television, playback, inPip) {
        if (television && !playback && !inPip) tvFocus.requestFocus()
    }

    MaterialTheme(colorScheme = if (darkMode) dark else light, typography = yunsTypography(context)) {
        val playing = player
        val embedded = embeddedVideo
        if (embedded != null) {
            key(embedded.id) {
                YouTubePlayback(embedded, embeddedStart, { embeddedVideo = null }) { position, duration ->
                    edit { db.record(embedded.id, position, duration) }
                }
            }
        } else if ((playback || inPip) && playing != null) {
            PlayerScreen(
                playing, fullscreen, inPip, pipAvailable, television, { playback = false; fullscreen = false },
                { fullscreen = !fullscreen }, enterPip
            )
        } else {
            Scaffold(
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    TopAppBar(
                        title = {
                            Image(
                                painterResource(R.drawable.yuns_logo), stringResource(R.string.app_name),
                                Modifier.width(125.dp).height(44.dp)
                            )
                        },
                        actions = {
                            FocusButton(stringResource(R.string.settings)) { page = Page.Settings }
                            Spacer(Modifier.width(12.dp))
                        }
                    )
                },
                bottomBar = {
                    if (!television) NavigationBar {
                        listOf(Page.Home, Page.List, Page.Library).forEach { tab ->
                            NavigationBarItem(
                                selected = page == tab, onClick = { page = tab },
                                icon = { Text(when (tab) { Page.Home -> "⌂"; Page.List -> "▤"; else -> "▣" }) },
                                label = { Text(stringResource(tab.label)) }
                            )
                        }
                    }
                }
            ) { inset ->
                BoxWithConstraints(Modifier.fillMaxSize().padding(inset)) {
                    val wide = maxWidth >= 720.dp
                    Column(Modifier.fillMaxSize().padding(horizontal = if (television) 48.dp else 16.dp)) {
                        if (television) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            listOf(Page.Home, Page.List, Page.Library).forEach { tab ->
                                FocusButton(
                                    stringResource(tab.label),
                                    modifier = if (tab == Page.Home) Modifier.focusRequester(tvFocus) else Modifier,
                                    selected = page == tab,
                                ) { page = tab }
                            }
                        }
                        if (page == Page.Settings) {
                            SettingsPanel(mode, apiKey, onApiKey = {
                                apiKey = it
                                cancelOnline()
                            }) {
                                mode = it
                                preferences.edit().putString("theme", it).apply()
                            }
                        } else {
                            if (page == Page.Home) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FocusButton(stringResource(R.string.add_media)) { add = true }
                                    FocusButton(stringResource(R.string.import_catalog)) {
                                        importCatalog.launch(arrayOf("application/json", "text/plain"))
                                    }
                                }
                                OutlinedTextField(
                                    query, { query = it; cancelOnline() }, Modifier.fillMaxWidth(),
                                    label = { Text(stringResource(R.string.search)) }, singleLine = true,
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FocusButton(stringResource(R.string.youtube_search), enabled = query.isNotBlank()) {
                                        loadOnline(OnlineQuery(text = query.trim()))
                                    }
                                    FocusButton(stringResource(R.string.youtube_popular)) {
                                        loadOnline(OnlineQuery(popular = true))
                                    }
                                }
                                if (snapshot.videos.isEmpty() && onlineQuery == null) {
                                    Text(stringResource(R.string.empty_catalog))
                                }
                            }
                            if (page == Page.Library) {
                                Text(stringResource(R.string.history), style = MaterialTheme.typography.titleLarge)
                                FocusButton(stringResource(R.string.clear_history), enabled = snapshot.history.isNotEmpty()) { clear = true }
                            }
                            if (page == Page.List) {
                                val current = snapshot.folders.firstOrNull { it.id == folder }
                                Text(current?.name?.takeIf(String::isNotBlank) ?: stringResource(R.string.my_list),
                                    style = MaterialTheme.typography.titleLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (folder != LibraryStore.ROOT) FocusButton(stringResource(R.string.up)) {
                                        folder = current?.parent ?: LibraryStore.ROOT
                                    }
                                    FocusButton(stringResource(R.string.new_folder)) { editFolder = Folder(0, folder, "") }
                                }
                            }
                            val localSections = when (page) {
                                Page.Home -> if (query.isBlank()) listOf(
                                    R.string.history to snapshot.history.take(8).map(Watch::video),
                                    R.string.recommendations to snapshot.suggestions(
                                        (recommendationPool + snapshot.videos).distinctBy(Video::id)
                                    ),
                                    R.string.catalog to snapshot.videos
                                ) else listOf(R.string.results to snapshot.videos.filter { video ->
                                    listOf(video.title, video.channel, video.category).any { it.contains(query.trim(), true) }
                                })
                                Page.List -> listOf(R.string.saved to snapshot.videos.filter { video ->
                                    snapshot.saved.any { it.folder == folder && it.videoId == video.id }
                                })
                                else -> listOf(R.string.history to snapshot.history.map(Watch::video))
                            }
                            val sections = if (page == Page.Home && onlineQuery != null) {
                                listOf(R.string.youtube_results to onlineVideos) + localSections
                            } else localSections
                            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (page == Page.Home && onlineQuery != null) item {
                                    if (onlineLoading) Text(stringResource(R.string.youtube_loading))
                                    else if (onlineError != null) Text(stringResource(requireNotNull(onlineError)))
                                    else if (onlineVideos.isEmpty()) Text(stringResource(R.string.youtube_empty))
                                }
                                if (page == Page.List) items(snapshot.folders.filter { it.parent == folder }, key = { "folder-${it.id}" }) { item ->
                                    FolderRow(item, { folder = item.id }, { editFolder = item }, { deleteFolder = item })
                                }
                                sections.forEachIndexed { index, (label, videos) ->
                                    if (videos.isNotEmpty()) {
                                        if (page == Page.Home) item { Text(stringResource(label), style = MaterialTheme.typography.titleLarge) }
                                        items(videos.chunked(if (wide) 3 else 1), key = { "${index}-${it.first().id}" }) { row ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                row.forEach { video ->
                                                    VideoTile(
                                                        video, snapshot.history.firstOrNull { it.video.id == video.id },
                                                        Modifier.weight(1f), player != null || video.youtubeId != null,
                                                        page == Page.List,
                                                        { play(video) }, { destination = video to null },
                                                        { destination = video to folder },
                                                        { val source = folder; edit { db.remove(video.id, source) } },
                                                        if (page == Page.Home && video.channelId.isNotBlank()) {
                                                            { loadOnline(OnlineQuery(channelId = video.channelId)) }
                                                        } else null,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (label == R.string.youtube_results && nextToken != null) item {
                                        FocusButton(stringResource(R.string.youtube_more), enabled = !onlineLoading) {
                                            onlineQuery?.let { loadOnline(it, append = true) }
                                        }
                                    }
                                }
                            }
                            if (playing?.currentMediaItem != null) {
                                FocusButton(stringResource(R.string.now_playing)) { playback = true }
                            } else if (playing == null) {
                                Text(stringResource(if (connecting) R.string.connecting else R.string.player_unavailable))
                            }
                        }
                    }
                }
            }
        }
        if (add) AddMediaDialog({ add = false }) { video -> edit { db.putVideo(video) } }
        if (clear) Confirm(R.string.clear_history, { clear = false }) { edit { db.clearHistory() } }
        editFolder?.let { item ->
            FolderDialog(item, { editFolder = null }) { name ->
                edit { if (item.id == 0L) db.folder(name, item.parent ?: LibraryStore.ROOT) else db.rename(item.id, name) }
            }
        }
        deleteFolder?.let { item ->
            Confirm(R.string.delete_folder, { deleteFolder = null }) { edit { db.deleteFolder(item.id) } }
        }
        destination?.let { (video, source) ->
            DestinationDialog(snapshot.folders, source, { destination = null }) { target ->
                edit {
                    if (source == null) {
                        db.putVideo(video)
                        db.save(video.id, target)
                    } else db.move(video.id, source, target)
                }
            }
        }
    }
}

@Composable
private fun SettingsPanel(mode: String, apiKey: String, onApiKey: (String) -> Unit, onMode: (String) -> Unit) {
    val languages = listOf("" to R.string.automatic, "en" to R.string.english, "de" to R.string.german, "ar" to R.string.arabic)
    val selected = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleLarge) }
        items(listOf("auto" to R.string.automatic, "light" to R.string.light, "dark" to R.string.dark)) { (value, label) ->
            FocusButton(stringResource(label), selected = mode == value) { onMode(value) }
        }
        item { Text(stringResource(R.string.language), style = MaterialTheme.typography.titleLarge) }
        items(languages) { (tag, label) ->
            FocusButton(stringResource(label), selected = tag == selected) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
            }
        }
        item { Text(stringResource(R.string.guest)) }
        item {
            OutlinedTextField(
                apiKey, onApiKey, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.youtube_api_key)) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            )
            Text(stringResource(R.string.youtube_api_setup))
        }
    }
}
