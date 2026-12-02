package com.yuns.play.android

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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

private const val PLAYER_ORIGIN = "https://com.yuns.play.android"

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
    val owner = LocalLifecycleOwner.current
    val save by rememberUpdatedState(checkpoint)
    var webView by remember { mutableStateOf<WebView?>(null) }
    var providerError by remember { mutableStateOf(false) }
    var launchError by remember { mutableStateOf(false) }
    var actuallyPlayed by remember { mutableStateOf(false) }
    var lastProgress by remember { mutableStateOf(position) }

    fun sample(view: WebView) {
        view.evaluateJavascript("window.yunsSample ? yunsSample() : null") { value ->
            if (webView !== view) return@evaluateJavascript
            val data = runCatching { JSONArray(value) }.getOrNull() ?: return@evaluateJavascript
            providerError = data.optBoolean(0)
            val state = data.optInt(1)
            val elapsed = (data.optDouble(2, 0.0) * 1_000).toLong()
            val duration = (data.optDouble(3, 0.0) * 1_000).toLong()
            if (state == 1) actuallyPlayed = true
            val now = if (state == 0 && duration > 0) duration else elapsed
            if (actuallyPlayed && now >= 1_000 && now != lastProgress) {
                lastProgress = now
                save(now, duration)
            }
        }
    }

    LaunchedEffect(webView, owner) {
        val view = webView ?: return@LaunchedEffect
        while (true) {
            if (owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) sample(view)
            delay(2_000)
        }
    }
    DisposableEffect(owner, webView) {
        val view = webView
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                view?.let(::sample)
                view?.loadUrl("about:blank")
                view?.onPause()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                view?.onResume()
                view?.loadPlayer(id, lastProgress)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().then(if (fullscreen) Modifier else Modifier.safeDrawingPadding().padding(12.dp))) {
            if (!fullscreen) Text(video.title, style = MaterialTheme.typography.titleLarge)
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                if (maxWidth >= 200.dp && maxHeight >= 200.dp) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            WebView(viewContext).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                settings.mediaPlaybackRequiresUserGesture = true
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView, request: WebResourceRequest
                                    ): Boolean = request.isForMainFrame
                                }
                                webView = this
                            }
                        },
                        onRelease = { view ->
                            webView = null
                            view.stopLoading()
                            view.destroy()
                        }
                    )
                } else {
                    Text(stringResource(R.string.youtube_embed_size))
                }
            }
            if (providerError) Text(stringResource(R.string.youtube_embed_error))
            if (launchError) Text(stringResource(R.string.youtube_open_error))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FocusButton(stringResource(R.string.back)) {
                    webView?.let(::sample)
                    close()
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

private fun WebView.loadPlayer(id: String, position: Long) {
    loadDataWithBaseURL(
        "$PLAYER_ORIGIN/", playerHtml(id, (position / 1_000).coerceAtLeast(0)),
        "text/html", "UTF-8", null,
    )
}

private fun playerHtml(id: String, start: Long) = """
<!doctype html><html><head>
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#player{margin:0;width:100%;height:100%;background:#000}</style></head>
<body><iframe id="player" title="YouTube" frameborder="0"
referrerpolicy="strict-origin-when-cross-origin"
src="https://www.youtube.com/embed/$id?enablejsapi=1&amp;origin=$PLAYER_ORIGIN&amp;playsinline=1&amp;start=$start&amp;fs=0"></iframe>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
var yunsPlayer, yunsError = false;
function onYouTubeIframeAPIReady() {
  yunsPlayer = new YT.Player('player', { events: {onError: function () { yunsError = true; }} });
}
function yunsSample() {
  if (!yunsPlayer || !yunsPlayer.getPlayerState) return [yunsError,-1,0,0];
  return [yunsError,yunsPlayer.getPlayerState(),yunsPlayer.getCurrentTime(),yunsPlayer.getDuration()];
}
</script></body></html>
""".trimIndent()
