package com.yuns.play.android

import android.content.Context
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import androidx.core.view.WindowCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.Locale

private enum class Page(val label: Int, val icon: Int) {
    Home(R.string.home, R.drawable.ic_home), List(R.string.my_list, R.drawable.ic_bookmark),
    Library(R.string.library, R.drawable.ic_library), Settings(R.string.settings, R.drawable.ic_settings),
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
    val provider = remember { ProviderConfiguration(context.applicationContext) }
    val discoveryCache = remember { DiscoveryCache(context.applicationContext) }
    var page by rememberSaveable { mutableStateOf(Page.Home) }
    var folder by rememberSaveable { mutableStateOf(LibraryStore.ROOT) }
    var playback by rememberSaveable { mutableStateOf(false) }
    var embeddedVideo by remember { mutableStateOf<Video?>(null) }
    var embeddedStart by remember { mutableLongStateOf(0) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var savingKey by remember { mutableStateOf(false) }
    var browseFilter by rememberSaveable { mutableIntStateOf(R.string.all_videos) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var discovery by remember { mutableStateOf(emptyList<Video>()) }
    var discoveryLoading by remember { mutableStateOf(false) }
    var discoveryError by remember { mutableStateOf<Int?>(null) }
    var discoveryRefresh by remember { mutableIntStateOf(0) }
    var consumedRefresh by remember { mutableIntStateOf(0) }
    var accountPanel by remember { mutableStateOf<Boolean?>(null) }
    var notices by remember { mutableStateOf(emptyList<String>()) }
    var unread by remember { mutableStateOf(false) }
    var onlineQuery by remember { mutableStateOf<OnlineQuery?>(null) }
    var onlineVideos by remember { mutableStateOf(emptyList<Video>()) }
    var channelProfile by remember { mutableStateOf<ChannelProfile?>(null) }
    var searchRevision by remember { mutableIntStateOf(0) }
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
    val checkpointLock = remember { Mutex() }
    val tvFocus = remember { FocusRequester() }
    val snackbar = remember { SnackbarHostState() }
    val operationError = stringResource(R.string.operation_error)
    val invalidCatalog = stringResource(R.string.catalog_error)
    val keyError = stringResource(R.string.provider_storage_error)
    val imported = stringResource(R.string.catalog_imported)
    val added = stringResource(R.string.media_added)
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.ENGLISH
    val region = locale.country.ifBlank { Locale.getDefault().country.ifBlank { "US" } }
    val officialOpenError = stringResource(R.string.youtube_open_error)
    val snapshot by produceState(LibrarySnapshot(emptyList(), emptyList(), emptyList(), emptyList()), revision, playback, page, embeddedVideo) {
        runCatching { checkpointLock.withLock { withContext(Dispatchers.IO) { db.snapshot() } } }
            .onSuccess { value = it }
    }
    val recentSearches by produceState(emptyList<String>(), searchOpen, searchRevision) {
        if (searchOpen) value = withContext(Dispatchers.IO) { runCatching { db.searchHistory() }.getOrDefault(emptyList()) }
    }
    LaunchedEffect(db) {
        while (true) {
            if (withContext(Dispatchers.IO) { runCatching { db.maintain() }.isSuccess }) revision++
            delay(24L * 60 * 60 * 1_000)
        }
    }

    fun changeSearchHistory(query: String?) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (query == null) db.clearSearchHistory() else db.recordSearch(query)
                }
                searchRevision++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar(operationError)
            }
        }
    }

    SideEffect {
        (context as? Activity)?.window?.let { window ->
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.isAppearanceLightStatusBars = !darkMode
            controller.isAppearanceLightNavigationBars = !darkMode
        }
    }

    fun postNotice(message: String) {
        notices = (listOf(message) + notices).distinct().take(6)
        unread = true
    }

    LaunchedEffect(provider) {
        try {
            apiKey = withContext(Dispatchers.IO) { provider.read() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            postNotice(keyError)
        }
    }

    LaunchedEffect(apiKey, region, locale.language, discoveryRefresh) {
        discovery = emptyList()
        discoveryError = null
        discoveryLoading = false
        val configuredKey = apiKey
        if (configuredKey.isBlank()) return@LaunchedEffect
        val force = discoveryRefresh != consumedRefresh
        consumedRefresh = discoveryRefresh
        discoveryLoading = true
        val cached = withContext(Dispatchers.IO) {
            discoveryCache.read(region, locale.language, System.currentTimeMillis())
        }
        discovery = cached?.videos.orEmpty()
        try {
            if (cached?.isFresh(System.currentTimeMillis()) != true || force) {
                discovery = withContext(Dispatchers.IO) {
                    YouTubeData(configuredKey).popular(region, locale.language, null).videos.also {
                        discoveryCache.save(region, locale.language, it)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            discoveryError = providerErrorMessage(error)
        }
        discoveryLoading = false
    }

    fun cancelOnline() {
        onlineJob?.cancel()
        onlineJob = null
        onlineQuery = null
        onlineVideos = emptyList()
        channelProfile = null
        nextToken = null
        onlineError = null
        onlineLoading = false
    }

    fun loadOnline(request: OnlineQuery, append: Boolean = false) {
        if (append && onlineLoading) return
        val key = apiKey.trim()
        if (key.isEmpty()) {
            page = Page.Settings
            return
        }
        val token = if (append) nextToken ?: return else null
        if (!append) cancelOnline()
        if (!append && request.text.isNotBlank()) changeSearchHistory(request.text)
        onlineQuery = request
        onlineLoading = true
        onlineError = null
        onlineJob = scope.launch {
            try {
                val (response, profile) = withContext(Dispatchers.IO) {
                    val client: ContentProvider = YouTubeData(key)
                    val response = if (request.popular) client.popular(region, locale.language, token)
                        else client.search(request.text, locale.language, token, request.channelId)
                    val profile = request.channelId?.takeUnless { append }?.let { id ->
                        runCatching { client.channel(id, locale.language) }.getOrNull()
                    }
                    response to profile
                }
                if (!append) channelProfile = profile
                onlineVideos = (onlineVideos + response.videos).distinctBy(Video::id)
                recommendationPool = (response.videos + recommendationPool).distinctBy(Video::id).take(100)
                nextToken = response.nextToken
                onlineLoading = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                onlineError = providerErrorMessage(error)
                onlineLoading = false
            }
        }
    }

    fun edit(successNotice: String? = null, block: () -> Unit) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
                revision++
                successNotice?.let(::postNotice)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar(operationError)
            }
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
            }.onSuccess {
                revision++
                postNotice(imported)
                snackbar.showSnackbar(imported)
            }.onFailure {
                if (it is CancellationException) throw it
                snackbar.showSnackbar(invalidCatalog)
            }
        }
    }

    fun play(video: Video) {
        val target = video.playbackTarget()
        val youtubeId = (target as? PlaybackTarget.YouTube)?.id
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
        val stream = target as? PlaybackTarget.Direct ?: return
        val item = MediaItem.Builder().setMediaId(video.id).setUri(stream.url)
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

    BackHandler(embeddedVideo != null || playback || page == Page.Settings ||
        page == Page.List && folder != LibraryStore.ROOT || page == Page.Home && (searchOpen || onlineQuery != null)) {
        when {
            fullscreen -> fullscreen = false
            embeddedVideo != null -> embeddedVideo = null
            playback -> playback = false
            page == Page.Settings -> page = Page.Home
            page == Page.Home && searchOpen -> { searchOpen = false; query = ""; cancelOnline() }
            page == Page.Home && onlineQuery != null -> cancelOnline()
            else -> folder = snapshot.folders.firstOrNull { it.id == folder }?.parent ?: LibraryStore.ROOT
        }
    }
    FullscreenEffect(context, (playback || embeddedVideo != null) && fullscreen && !television && !inPip)
    LaunchedEffect(television, playback, inPip) {
        if (television && !playback && !inPip) tvFocus.requestFocus()
    }

    MaterialTheme(colorScheme = if (darkMode) dark else light, typography = yunsTypography(context)) {
        val playing = player
        val embedded = embeddedVideo
        if (embedded != null) {
            key(embedded.id) {
                YouTubePlayback(embedded, embeddedStart, fullscreen,
                    { embeddedVideo = null; fullscreen = false }, { fullscreen = !fullscreen }) { position, duration ->
                    scope.launch {
                        checkpointLock.withLock {
                            withContext(Dispatchers.IO) { runCatching { db.record(embedded.id, position, duration) } }
                        }
                    }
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
                    BrowseHeader(
                        darkMode, unread, search = { page = Page.Home; searchOpen = true },
                        settings = { page = Page.Settings },
                        notifications = { unread = false; accountPanel = true }, profile = { accountPanel = false },
                    )
                },
                bottomBar = {
                    if (!television) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        listOf(Page.Home, Page.List, Page.Library).forEach { tab ->
                            NavigationBarItem(
                                selected = page == tab, onClick = { page = tab },
                                icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                                label = { Text(stringResource(tab.label)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.13f),
                                ),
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
                            BrowseSettings(mode, apiKey.isNotBlank(), savingKey, saveKey = { value ->
                                savingKey = true
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { provider.save(value) }
                                        apiKey = value.trim()
                                        cancelOnline()
                                        recommendationPool = emptyList()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        postNotice(keyError)
                                        snackbar.showSnackbar(keyError)
                                    } finally {
                                        savingKey = false
                                    }
                                }
                            }) {
                                mode = it
                                preferences.edit().putString("theme", it).apply()
                            }
                        } else {
                            if (page == Page.Home) {
                                if (searchOpen) {
                                    BrowseSearch(
                                        query, { query = it; cancelOnline() },
                                        suggestions = (recentSearches + if (query.isBlank()) emptyList()
                                            else snapshot.videos.map(Video::title))
                                            .distinctBy { it.lowercase(Locale.ROOT) }
                                            .filter { it.contains(query.trim(), ignoreCase = true) && it != query }.take(4),
                                        hasHistory = recentSearches.isNotEmpty(),
                                        choose = { term -> query = term; cancelOnline(); changeSearchHistory(term) },
                                        clearHistory = { changeSearchHistory(null) },
                                        searchLocal = { cancelOnline(); changeSearchHistory(query) },
                                        searchYouTube = { loadOnline(OnlineQuery(text = query.trim())) },
                                        close = { searchOpen = false; query = ""; cancelOnline() },
                                    )
                                } else {
                                    HomeChips(browseFilter) { selected ->
                                        cancelOnline()
                                        browseFilter = selected
                                    }
                                }
                            }
                            if (page == Page.Library) {
                                Text(stringResource(R.string.library), style = MaterialTheme.typography.headlineSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FocusButton(stringResource(R.string.add_media)) { add = true }
                                    FocusButton(stringResource(R.string.import_catalog)) {
                                        importCatalog.launch(arrayOf("application/json", "text/plain"))
                                    }
                                    FocusButton(stringResource(R.string.clear_history), enabled = snapshot.history.isNotEmpty()) { clear = true }
                                }
                                Text(stringResource(R.string.history), style = MaterialTheme.typography.titleLarge)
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
                            val rails = page == Page.Home && !searchOpen && onlineQuery == null
                            val recommendations = remember(snapshot, discovery, recommendationPool) {
                                if (snapshot.history.isEmpty()) emptyList()
                                else snapshot.suggestions((discovery + recommendationPool + snapshot.videos).distinctBy(Video::id))
                            }
                            val localSections = when (page) {
                                Page.Home -> if (!searchOpen) listOf(
                                    R.string.youtube_popular to discovery,
                                    R.string.history to snapshot.history.take(8).map(Watch::video),
                                    R.string.recommendations to recommendations,
                                    R.string.catalog to snapshot.videos
                                ).filter { browseFilter == R.string.all_videos || it.first == browseFilter }
                                else listOf(R.string.results to snapshot.videos.filter { video ->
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
                            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                if (page == Page.Home) channelProfile?.let { profile ->
                                    item(key = "channel-profile") { ChannelHeader(profile) }
                                }
                                if (rails && (browseFilter == R.string.all_videos || browseFilter == R.string.youtube_popular)) item {
                                    if (discoveryLoading && discovery.isEmpty()) {
                                        LinearProgressIndicator(Modifier.fillMaxWidth())
                                        Text(stringResource(R.string.youtube_loading))
                                    } else if (discoveryError != null) {
                                        Text(stringResource(requireNotNull(discoveryError)))
                                        FocusButton(stringResource(R.string.retry)) { discoveryRefresh++ }
                                    } else if (apiKey.isBlank()) {
                                        Text(stringResource(R.string.provider_unconfigured))
                                        FocusButton(stringResource(R.string.provider_settings)) { page = Page.Settings }
                                    }
                                }
                                if (rails && sections.all { it.second.isEmpty() } && !discoveryLoading) item {
                                    Text(stringResource(if (browseFilter == R.string.all_videos) R.string.home_empty else R.string.feed_empty))
                                }
                                if (page == Page.Home && onlineQuery != null) item {
                                    if (onlineLoading) Text(stringResource(R.string.youtube_loading))
                                    else if (onlineError != null) Text(stringResource(requireNotNull(onlineError)))
                                    else if (onlineVideos.isEmpty()) Text(stringResource(R.string.youtube_empty))
                                }
                                if (page == Page.List) items(snapshot.folders.filter { it.parent == folder }, key = { "folder-${it.uuid}" }) { item ->
                                    FolderRow(item, { folder = item.id }, { editFolder = item }, { deleteFolder = item })
                                }
                                sections.forEachIndexed { index, (label, videos) ->
                                    if (videos.isNotEmpty()) {
                                        if (page == Page.Home) item { Text(stringResource(label), style = MaterialTheme.typography.titleLarge) }
                                        val card: @Composable (Video, Modifier) -> Unit = { video, cardModifier ->
                                            VideoTile(
                                                video, snapshot.history.firstOrNull { it.video.id == video.id },
                                                cardModifier, player != null || video.youtubeId != null,
                                                page == Page.List,
                                                { play(video) }, { destination = video to null },
                                                { destination = video to folder },
                                                { val source = folder; edit { db.remove(video.id, source) } },
                                                if (page == Page.Home && video.channelId.isNotBlank()) {
                                                    { loadOnline(OnlineQuery(channelId = video.channelId)) }
                                                } else null,
                                            )
                                        }
                                        if (rails) item(key = "rail-$label") {
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                items(videos, key = Video::id) { video ->
                                                    card(video, Modifier.width(if (television) 280.dp else if (wide) 248.dp else 228.dp))
                                                }
                                            }
                                        } else items(videos.chunked(if (wide) 3 else 1), key = { "${index}-${it.first().id}" }) { row ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                row.forEach { video -> card(video, Modifier.weight(1f)) }
                                                if (wide) repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                        if (rails && label == R.string.youtube_popular && apiKey.isNotBlank()) item {
                                            FocusButton(stringResource(R.string.youtube_more), enabled = !onlineLoading) {
                                                loadOnline(OnlineQuery(popular = true))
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
        accountPanel?.let { notifications ->
            AccountPanel(notifications, apiKey.isNotBlank(), notices, { accountPanel = null }) {
                accountPanel = null; page = Page.Settings
            }
        }
        if (add) AddMediaDialog({ add = false }) { video -> edit(added) { db.putVideo(video) } }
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

private fun providerErrorMessage(error: Exception): Int = when ((error as? YouTubeApiException)?.status) {
    400, 401, 403, 429 -> R.string.youtube_api_access_error
    else -> R.string.youtube_api_error
}
