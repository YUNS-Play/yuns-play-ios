package com.yuns.play.android

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONArray

private const val PLAYER_TAG = "YunsYouTubePlayer"
private const val LOAD_TIMEOUT = -1
private const val WEB_LOAD_FAILED = -2
private const val API_LOAD_FAILED = -3

internal fun openOfficialYouTube(context: Context, id: String, television: Boolean): Boolean {
    val url = Uri.parse(YoutubeVideoLink.url(id))
    val packageName = if (television) "com.google.android.youtube.tv" else "com.google.android.youtube"
    for (target in listOf(packageName, null)) {
        val intent = Intent(Intent.ACTION_VIEW, url).apply {
            if (target != null) setPackage(target)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
            return true
        } catch (_: ActivityNotFoundException) {
            // The browser is the fallback when the official application is absent.
        }
    }
    return false
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun YouTubePlayback(
    video: Video,
    position: Long,
    fullscreen: Boolean,
    close: () -> Unit,
    toggleFullscreen: () -> Unit,
    checkpoint: (Long, Long) -> Unit,
) {
    val id = requireNotNull(video.youtubeId)
    val context = LocalContext.current
    val origin = "https://${context.packageName}"
    val owner = LocalLifecycleOwner.current
    val save by rememberUpdatedState(checkpoint)
    var webView by remember { mutableStateOf<WebView?>(null) }
    var errorCode by remember { mutableStateOf<Int?>(null) }
    var ready by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var loadedView by remember { mutableStateOf<WebView?>(null) }
    var launchError by remember { mutableStateOf(false) }
    var actuallyPlayed by remember { mutableStateOf(false) }
    var lastProgress by remember { mutableStateOf(position) }

    fun fail(code: Int) {
        if (errorCode != null) return
        errorCode = code
        Log.w(PLAYER_TAG, "Embedded playback failure (code=$code)")
    }

    fun begin(view: WebView) {
        attempt++
        errorCode = null
        ready = false
        actuallyPlayed = false
        loadedView = view
        view.loadPlayer(origin, id, lastProgress)
    }

    fun sample(view: WebView) {
        val generation = attempt
        view.evaluateJavascript("window.yunsSample ? yunsSample() : null") { value ->
            if (webView !== view || loadedView !== view || generation != attempt) return@evaluateJavascript
            val data = runCatching { JSONArray(value) }.getOrNull() ?: return@evaluateJavascript
            val code = data.optInt(1)
            if (code != 0) fail(code)
            ready = data.optBoolean(0)
            val state = data.optInt(2)
            val elapsed = (data.optDouble(3, 0.0) * 1_000).toLong()
            val duration = (data.optDouble(4, 0.0) * 1_000).toLong()
            if (state == 1) actuallyPlayed = true
            val now = if (state == 0 && duration > 0) duration else elapsed
            if (actuallyPlayed && now >= 1_000 && now != lastProgress) {
                lastProgress = now
                save(now, duration)
            }
        }
    }

    LaunchedEffect(loadedView, attempt, errorCode) {
        val view = loadedView ?: return@LaunchedEffect
        var waited = 0L
        while (errorCode == null) {
            sample(view)
            val interval = if (ready) 2_000L else 350L
            delay(interval)
            if (!ready) {
                waited += interval
                if (waited >= 20_000) fail(LOAD_TIMEOUT)
            }
        }
    }
    DisposableEffect(owner, webView) {
        val view = webView
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                loadedView = null
                view?.loadUrl("about:blank")
                view?.onPause()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                view?.onResume()
                if (view != null && loadedView !== view) begin(view)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().then(if (fullscreen) Modifier else Modifier.padding(12.dp))) {
            if (!fullscreen) Text(video.title, style = MaterialTheme.typography.titleLarge)
            BoxWithConstraints(
                Modifier.fillMaxWidth().weight(1f).fillMaxHeight(),
                contentAlignment = if (fullscreen) Alignment.Center else Alignment.TopCenter,
            ) {
                if (maxWidth >= 200.dp && maxHeight >= 200.dp) {
                    val width = minOf(maxWidth, maxHeight * (16f / 9f)).coerceAtLeast(200.dp)
                    val height = maxOf(200.dp, width * (9f / 16f))
                    AndroidView(
                        modifier = Modifier.size(width, height),
                        factory = { viewContext ->
                            WebView(viewContext).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.blockNetworkLoads = false
                                settings.mediaPlaybackRequiresUserGesture = true
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView, request: WebResourceRequest
                                    ): Boolean = request.isForMainFrame

                                    override fun onReceivedError(
                                        view: WebView, request: WebResourceRequest, error: WebResourceError,
                                    ) {
                                        if (loadedView === view && request.isPlayerDocument()) fail(WEB_LOAD_FAILED)
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse,
                                    ) {
                                        if (loadedView === view && request.isPlayerDocument()) fail(WEB_LOAD_FAILED)
                                    }
                                }
                                webView = this
                                if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) begin(this)
                            }
                        },
                        onRelease = { view ->
                            if (loadedView === view) loadedView = null
                            if (webView === view) webView = null
                            view.stopLoading()
                            view.destroy()
                        }
                    )
                } else {
                    Text(stringResource(R.string.youtube_embed_size))
                }
            }
            val failure = errorCode
            if (failure != null) {
                Text(stringResource(embedErrorMessage(failure)))
            } else if (!ready && webView != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.youtube_loading))
            }
            if (launchError) Text(stringResource(R.string.youtube_open_error))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FocusButton(stringResource(R.string.back)) {
                    close()
                }
                if (failure != null) FocusButton(stringResource(R.string.retry), enabled = webView != null) {
                    webView?.let(::begin)
                }
                FocusButton(stringResource(if (fullscreen) R.string.exit_fullscreen else R.string.fullscreen),
                    onClick = toggleFullscreen)
                FocusButton(stringResource(R.string.youtube_open)) {
                    launchError = !openOfficialYouTube(context, id, television = false)
                }
            }
        }
    }
}

private fun WebResourceRequest.isPlayerDocument(): Boolean =
    isForMainFrame || (url.host == "www.youtube.com" && url.path.orEmpty().startsWith("/embed/"))

private fun embedErrorMessage(code: Int): Int = when (code) {
    153 -> R.string.youtube_embed_identity
    100, 101, 150 -> R.string.youtube_embed_unavailable
    LOAD_TIMEOUT, WEB_LOAD_FAILED, API_LOAD_FAILED -> R.string.youtube_embed_load_failed
    else -> R.string.youtube_embed_error
}

private fun WebView.loadPlayer(origin: String, id: String, position: Long) {
    loadDataWithBaseURL(
        "$origin/", playerHtml(origin, id, (position / 1_000).coerceAtLeast(0)),
        "text/html", "UTF-8", null,
    )
}

private fun playerHtml(origin: String, id: String, start: Long) = """
<!doctype html><html><head>
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#player{margin:0;width:100%;height:100%;background:#000}</style></head>
<body><div id="player"></div>
<script>
var yunsPlayer, yunsError = 0, yunsReady = false, yunsState = -1;
function onYouTubeIframeAPIReady() {
  yunsPlayer = new YT.Player('player', {
    width: '100%', height: '100%', videoId: '$id',
    playerVars: {origin: '$origin', playsinline: 1, start: $start, fs: 0, controls: 1},
    events: {
      onReady: function () { yunsReady = true; },
      onStateChange: function (event) { yunsState = event.data; },
      onError: function (event) { yunsError = event.data; }
    }
  });
}
function yunsSample() {
  if (!yunsReady || yunsError) return [yunsReady,yunsError,yunsState,0,0];
  return [true,0,yunsState,yunsPlayer.getCurrentTime(),yunsPlayer.getDuration()];
}
var api = document.createElement('script');
api.src = 'https://www.youtube.com/iframe_api';
api.onerror = function () { yunsError = $API_LOAD_FAILED; };
document.head.appendChild(api);
</script></body></html>
""".trimIndent()
