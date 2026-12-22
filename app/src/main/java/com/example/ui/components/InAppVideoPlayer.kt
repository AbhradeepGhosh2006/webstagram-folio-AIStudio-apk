package com.example.ui.components

import android.annotation.SuppressLint
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.model.VideoType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.coroutines.resume

/**
 * Dual-engine native in-app video player.
 * - DIRECT_MEDIA (.mp4, .webm, .m3u8) plays via Media3 ExoPlayer.
 * - EMBED_WEB (YouTube, Vimeo, iframe video embeds) plays via a sandboxed,
 *   in-app WebView with lifecycle synchronization, automatic software-layer
 *   fallback if the GPU renderer crashes, and external browser redirects blocked.
 */
@Composable
fun InAppVideoPlayer(
    videoUrl: String,
    videoType: VideoType,
    isPlaying: Boolean,
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    when (videoType) {
        VideoType.DIRECT_MEDIA -> {
            DirectExoPlayerView(
                videoUrl = videoUrl,
                autoPlay = isPlaying,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                modifier = modifier
            )
        }
        VideoType.EMBED_WEB -> {
            EmbeddedWebVideoPlayer(
                embedUrl = videoUrl,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                modifier = modifier
            )
        }
        VideoType.NONE -> Unit
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun DirectExoPlayerView(
    videoUrl: String,
    autoPlay: Boolean,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var playerIsPlaying by remember { mutableStateOf(autoPlay) }
    var isBuffering by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(true) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val exoPlayer = remember(videoUrl) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(videoUrl))
            repeatMode = Player.REPEAT_MODE_OFF
            playWhenReady = autoPlay
            prepare()
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                playerIsPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    durationMs = exoPlayer.duration.coerceAtLeast(0L)
                    errorMessage = null
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                isBuffering = false
                errorMessage = "Video could not be played inline."
            }
        }
        exoPlayer.addListener(listener)

        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> exoPlayer.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(playerIsPlaying) {
        while (playerIsPlaying) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            delay(250L)
        }
    }

    LaunchedEffect(isMuted) {
        exoPlayer.volume = if (isMuted) 0f else 1f
    }

    LaunchedEffect(showControls, playerIsPlaying) {
        if (showControls && playerIsPlaying) {
            delay(3000L)
            showControls = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier.aspectRatio(16f / 9f))
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { showControls = !showControls }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { it.player = exoPlayer },
            modifier = Modifier.fillMaxSize()
        )

        if (isBuffering && errorMessage == null) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(38.dp)
            )
        }

        if (errorMessage != null) {
            Text(
                text = errorMessage.orEmpty(),
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp)
            )
        }

        AnimatedVisibility(
            visible = showControls || !playerIsPlaying,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.25f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.72f)
                            )
                        )
                    )
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    IconButton(
                        onClick = {
                            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                exoPlayer.seekTo(0)
                            }
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            showControls = true
                        },
                        modifier = Modifier.testTag("video_play_pause_button")
                    ) {
                        Icon(
                            imageVector = if (playerIsPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playerIsPlaying) "Pause video" else "Play video",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatMs(positionMs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    Slider(
                        value = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                        onValueChange = { fraction ->
                            val target = (fraction * durationMs).toLong()
                            positionMs = target
                            exoPlayer.seekTo(target)
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatMs(durationMs),
                        color = Color.White.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall
                    )
                    IconButton(
                        onClick = { isMuted = !isMuted },
                        modifier = Modifier.testTag("video_mute_button")
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (onToggleFullscreen != null) {
                        IconButton(
                            onClick = onToggleFullscreen,
                            modifier = Modifier.testTag("video_fullscreen_button")
                        ) {
                            Icon(
                                imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun EmbeddedWebVideoPlayer(
    embedUrl: String,
    isFullscreen: Boolean,
    onToggleFullscreen: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var useSoftwareLayer by remember(embedUrl) { mutableStateOf(false) }
    var retryCount by remember(embedUrl) { mutableIntStateOf(0) }
    var rendererCrashed by remember(embedUrl) { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runCatching { webViewRef?.onPause() }
                Lifecycle.Event.ON_RESUME -> runCatching { webViewRef?.onResume() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (isFullscreen) Modifier.fillMaxSize() else Modifier.aspectRatio(16f / 9f))
            .background(Color.Black)
    ) {
        if (rendererCrashed) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Video player needed a reset.",
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        useSoftwareLayer = true
                        rendererCrashed = false
                        retryCount++
                    }
                ) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(16.dp))
                    Text("Retry", modifier = Modifier.padding(start = 6.dp))
                }
            }
            return@Box
        }

        key(embedUrl, retryCount, useSoftwareLayer) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setBackgroundColor(android.graphics.Color.BLACK)
                        if (useSoftwareLayer) {
                            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                        }
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            javaScriptCanOpenWindowsAutomatically = false
                            setSupportMultipleWindows(false)
                            cacheMode = WebSettings.LOAD_DEFAULT
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                val target = view ?: return true
                                target.post {
                                    if (!useSoftwareLayer) {
                                        // Auto-recover once using software compositing (handles missing GPU render nodes)
                                        useSoftwareLayer = true
                                        retryCount++
                                    } else {
                                        rendererCrashed = true
                                    }
                                }
                                return true
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                // Keep video playback inside the app — block external Chrome launches.
                                val host = request?.url?.host.orEmpty().lowercase()
                                return !(host.contains("youtube") || host.contains("youtu.be") ||
                                    host.contains("vimeo") || host.contains("dailymotion") ||
                                    host.contains("googlevideo"))
                            }
                        }
                        webChromeClient = WebChromeClient()

                        // Avoid nested same-origin iframe wrapper when URL is already a direct embed page
                        val lower = embedUrl.lowercase()
                        if (lower.contains("youtube.com/embed/") || lower.contains("youtube-nocookie.com/embed/")) {
                            val html = """
                                <!DOCTYPE html>
                                <html>
                                <head>
                                  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0">
                                  <style>
                                    html, body { margin:0; padding:0; width:100%; height:100%; background:#000; overflow:hidden; }
                                    iframe { width:100%; height:100%; border:0; }
                                  </style>
                                </head>
                                <body>
                                  <iframe src="$embedUrl" allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; fullscreen" allowfullscreen></iframe>
                                </body>
                                </html>
                            """.trimIndent()
                            loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "UTF-8", null)
                        } else {
                            loadUrl(embedUrl)
                        }
                        webViewRef = this
                    }
                },
                onRelease = { webView ->
                    if (webViewRef === webView) webViewRef = null
                    safelyDestroyWebView(webView)
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (onToggleFullscreen != null) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                IconButton(onClick = onToggleFullscreen) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = if (isFullscreen) "Exit fullscreen" else "Open fullscreen",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppArticleWebView(
    url: String,
    domain: String = "",
    onSyncArticles: ((List<com.example.data.repository.NewArticlePayload>) -> Unit)? = null,
    onAutoExtractFullArticle: ((com.example.service.FullArticleContent) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember(url) { mutableStateOf(true) }
    var isSyncingArticles by remember(url) { mutableStateOf(false) }
    var hasAutoExtracted by remember(url) { mutableStateOf(false) }
    var useSoftwareLayer by remember(url) { mutableStateOf(false) }
    var retryCount by remember(url) { mutableIntStateOf(0) }
    var rendererCrashed by remember(url) { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runCatching { webViewRef?.onPause() }
                Lifecycle.Event.ON_RESUME -> runCatching { webViewRef?.onResume() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (rendererCrashed) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "This page closed unexpectedly in the viewer.",
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        useSoftwareLayer = true
                        rendererCrashed = false
                        isLoading = true
                        retryCount++
                    }
                ) {
                    Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                    Text("Reload Page", modifier = Modifier.padding(start = 6.dp))
                }
            }
            return@Box
        }

        key(url, retryCount, useSoftwareLayer) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        if (useSoftwareLayer) {
                            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                        }
                        runCatching {
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        }
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            mediaPlaybackRequiresUserGesture = true
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            javaScriptCanOpenWindowsAutomatically = false
                            setSupportMultipleWindows(false)
                            cacheMode = WebSettings.LOAD_DEFAULT
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                val target = view ?: return true
                                target.post {
                                    if (!useSoftwareLayer) {
                                        // Auto-recover once with software compositing when GPU renderer fails
                                        useSoftwareLayer = true
                                        isLoading = true
                                        retryCount++
                                    } else {
                                        rendererCrashed = true
                                        isLoading = false
                                    }
                                }
                                return true
                            }

                            override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                                isLoading = false
                                runCatching { CookieManager.getInstance().flush() }
                                val targetView = view ?: return
                                if (onAutoExtractFullArticle != null && !hasAutoExtracted) {
                                    hasAutoExtracted = true
                                    scope.launch {
                                        delay(1200L)
                                        if (webViewRef !== targetView) return@launch
                                        val raw = kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
                                            runCatching {
                                                targetView.evaluateJavascript(FULL_ARTICLE_EXTRACTOR_JS) { result ->
                                                    if (cont.isActive) cont.resume(result)
                                                }
                                            }.onFailure {
                                                if (cont.isActive) cont.resume(null)
                                            }
                                        }
                                        val jsonStr = runCatching {
                                            org.json.JSONTokener(raw.orEmpty()).nextValue() as? String
                                        }.getOrNull().orEmpty()
                                        if (jsonStr.isNotBlank()) {
                                            val parsed = com.example.service.LinkMetadataExtractor
                                                .parseFullArticleJson(jsonStr, finishedUrl ?: url)
                                            if (parsed != null && parsed.fullText.length >= 220) {
                                                onAutoExtractFullArticle(parsed)
                                            }
                                        }
                                    }
                                }
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val scheme = request?.url?.scheme.orEmpty().lowercase()
                                return scheme != "http" && scheme != "https"
                            }
                        }
                        webChromeClient = WebChromeClient()
                        loadUrl(url)
                        webViewRef = this
                    }
                },
                onRelease = { webView ->
                    if (webViewRef === webView) webViewRef = null
                    safelyDestroyWebView(webView)
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isLoading) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (onSyncArticles != null && !isLoading) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
                    .clickable(enabled = !isSyncingArticles) {
                        val wv = webViewRef ?: return@clickable
                        isSyncingArticles = true
                        val triggerJs = """
                            (function() {
                              window.__folioSync = { done: false, kind: '', data: '[]' };
                              function cleanText(s) {
                                return (s || '').replace(/\s+/g, ' ').trim();
                              }
                              function isGoodTitle(t) {
                                if (!t || t.length < 16 || t.length > 240) return false;
                                return t.split(/\s+/).length >= 3;
                              }
                              function isGoodHref(h) {
                                if (!h || !h.startsWith('http')) return false;
                                var l = h.toLowerCase();
                                var bad = ['/category/', '/tag/', '/author/', '/login', '/signup', '/privacy', '/terms', '/contact', '/about', 'javascript:', 'mailto:'];
                                for (var b = 0; b < bad.length; b++) {
                                  if (l.indexOf(bad[b]) !== -1) return false;
                                }
                                try {
                                  var u = new URL(h);
                                  if (!u.pathname || u.pathname === '/') return false;
                                } catch (e) {}
                                return true;
                              }
                              function collectMedia(el) {
                                var imgs = el.querySelectorAll('img');
                                var imgList = [];
                                var imgSeen = {};
                                for (var j = 0; j < imgs.length && imgList.length < 6; j++) {
                                  var im = imgs[j];
                                  var u = im.currentSrc || im.getAttribute('data-lazy-src') || im.getAttribute('data-src') || im.getAttribute('src') || '';
                                  if (!u && im.getAttribute('srcset')) {
                                    var parts = im.getAttribute('srcset').split(',');
                                    u = parts[parts.length - 1].trim().split(' ')[0];
                                  }
                                  if (u && u.indexOf('http') === 0 && u.indexOf('data:') !== 0 && !imgSeen[u]) {
                                    imgSeen[u] = true;
                                    imgList.push(u);
                                  }
                                }
                                var vidList = [];
                                var vidSeen = {};
                                var iframes = el.querySelectorAll('iframe');
                                for (var k = 0; k < iframes.length; k++) {
                                  var fr = iframes[k];
                                  var vs = fr.getAttribute('src') || fr.getAttribute('data-src') || fr.getAttribute('data-lazy-src') || '';
                                  if (vs && (vs.indexOf('youtu') !== -1 || vs.indexOf('vimeo') !== -1) && !vidSeen[vs]) {
                                    vidSeen[vs] = true;
                                    vidList.push(vs);
                                  }
                                }
                                var vidSources = el.querySelectorAll('video source[src], video[src]');
                                for (var m = 0; m < vidSources.length; m++) {
                                  var vu = vidSources[m].getAttribute('src') || '';
                                  if (vu && vu.indexOf('http') === 0 && !vidSeen[vu]) {
                                    vidSeen[vu] = true;
                                    vidList.push(vu);
                                  }
                                }
                                var ytLinks = el.querySelectorAll('a[href*="youtu"], a[href*="vimeo.com/"]');
                                for (var n = 0; n < ytLinks.length; n++) {
                                  var yl = ytLinks[n].href || '';
                                  if (yl && !vidSeen[yl]) {
                                    vidSeen[yl] = true;
                                    vidList.push(yl);
                                  }
                                }
                                return { images: imgList, videos: vidList };
                              }
                              function scrapeDom() {
                                try {
                                  var items = [];
                                  var seen = {};
                                  var nodes = document.querySelectorAll('article, .post, .entry, .story, .news_Itm, .lisingNews li, .card, [class*="story"], [class*="news-item"], [class*="article-card"]');
                                  for (var i = 0; i < nodes.length && items.length < 25; i++) {
                                    var el = nodes[i];
                                    if (el.querySelectorAll('h1, h2, h3').length > 4) continue;
                                    var h = el.querySelector('h1, h2, h3, h4, .entry-title, .post-title, .newsHdng');
                                    var a = (h && h.querySelector('a[href]')) || el.querySelector('a[href]');
                                    if (!a) continue;
                                    var href = a.href || '';
                                    if (!isGoodHref(href) || seen[href]) continue;
                                    var title = cleanText((h && h.innerText) || a.innerText);
                                    if (!isGoodTitle(title)) continue;
                                    seen[href] = true;
                                    var p = el.querySelector('p, .entry-summary, .excerpt, .newsCont');
                                    var media = collectMedia(el);
                                    items.push({
                                      url: href,
                                      title: title.slice(0, 200),
                                      excerpt: p ? cleanText(p.innerText).slice(0, 280) : '',
                                      image: media.images[0] || '',
                                      images: media.images,
                                      video: media.videos[0] || '',
                                      videos: media.videos
                                    });
                                  }
                                  // Fallback: scan headline anchors directly (works on ANY news homepage layout)
                                  if (items.length < 4) {
                                    var anchors = document.querySelectorAll('h1 a[href], h2 a[href], h3 a[href], h4 a[href], a[class*="headline"][href], a[class*="title"][href]');
                                    for (var q = 0; q < anchors.length && items.length < 25; q++) {
                                      var an = anchors[q];
                                      var ah = an.href || '';
                                      if (!isGoodHref(ah) || seen[ah]) continue;
                                      var at = cleanText(an.innerText);
                                      if (!isGoodTitle(at)) continue;
                                      seen[ah] = true;
                                      var parentCard = an.closest('li, article, div');
                                      var pMedia = parentCard ? collectMedia(parentCard) : { images: [], videos: [] };
                                      var pDesc = parentCard ? parentCard.querySelector('p') : null;
                                      items.push({
                                        url: ah,
                                        title: at.slice(0, 200),
                                        excerpt: pDesc ? cleanText(pDesc.innerText).slice(0, 280) : '',
                                        image: pMedia.images[0] || '',
                                        images: pMedia.images.slice(0, 3),
                                        video: pMedia.videos[0] || '',
                                        videos: pMedia.videos.slice(0, 2)
                                      });
                                    }
                                  }
                                  window.__folioSync = { done: true, kind: 'dom', data: JSON.stringify(items) };
                                } catch (e) {
                                  window.__folioSync = { done: true, kind: 'dom', data: '[]' };
                                }
                              }
                              function tryRssLink() {
                                try {
                                  var rssLink = document.querySelector('link[rel="alternate"][type*="rss"], link[rel="alternate"][type*="atom"]');
                                  if (!rssLink || !rssLink.href) { scrapeDom(); return; }
                                  fetch(rssLink.href, { credentials: 'include' })
                                    .then(function(r) { return r.ok ? r.text() : ''; })
                                    .then(function(xmlTxt) {
                                      if (!xmlTxt || (xmlTxt.indexOf('<item') === -1 && xmlTxt.indexOf('<entry') === -1)) {
                                        scrapeDom();
                                        return;
                                      }
                                      var doc = new DOMParser().parseFromString(xmlTxt, 'text/xml');
                                      var nodes = doc.querySelectorAll('item, entry');
                                      var out = [];
                                      for (var i = 0; i < nodes.length && out.length < 25; i++) {
                                        var nd = nodes[i];
                                        var t = cleanText(nd.querySelector('title') && nd.querySelector('title').textContent);
                                        var lkEl = nd.querySelector('link');
                                        var lk = lkEl ? cleanText(lkEl.getAttribute('href') || lkEl.textContent) : '';
                                        if (!t || !lk || !lk.startsWith('http')) continue;
                                        var dEl = nd.querySelector('description, summary, content');
                                        var rawDesc = dEl ? (dEl.textContent || '') : '';
                                        var tmp = document.createElement('div');
                                        tmp.innerHTML = rawDesc;
                                        var m = collectMedia(tmp);
                                        var enc = nd.querySelector('enclosure[url], thumbnail[url]');
                                        var encUrl = enc ? enc.getAttribute('url') : '';
                                        if (encUrl && encUrl.startsWith('http') && m.images.indexOf(encUrl) === -1) {
                                          m.images.unshift(encUrl);
                                        }
                                        out.push({
                                          url: lk,
                                          title: t.slice(0, 200),
                                          excerpt: cleanText(tmp.innerText || rawDesc).slice(0, 280),
                                          image: m.images[0] || '',
                                          images: m.images,
                                          video: m.videos[0] || '',
                                          videos: m.videos
                                        });
                                      }
                                      if (out.length > 0) {
                                        window.__folioSync = { done: true, kind: 'dom', data: JSON.stringify(out) };
                                      } else {
                                        scrapeDom();
                                      }
                                    })
                                    .catch(function() { scrapeDom(); });
                                } catch (e) { scrapeDom(); }
                              }
                              try {
                                fetch('/wp-json/wp/v2/posts?per_page=20&_embed=1', { credentials: 'include' })
                                  .then(function(r) { return r.ok ? r.text() : ''; })
                                  .then(function(txt) {
                                    if (txt && txt.trim().startsWith('[') && txt.length > 40) {
                                      window.__folioSync = { done: true, kind: 'wp', data: txt };
                                    } else {
                                      tryRssLink();
                                    }
                                  })
                                  .catch(function() { tryRssLink(); });
                              } catch (e) {
                                tryRssLink();
                              }
                            })();
                        """.trimIndent()
                        wv.evaluateJavascript(triggerJs, null)

                        scope.launch {
                            var resolved = false
                            for (attempt in 0 until 24) {
                                kotlinx.coroutines.delay(350L)
                                val done = kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
                                    wv.evaluateJavascript(
                                        "window.__folioSync && window.__folioSync.done ? JSON.stringify(window.__folioSync) : ''"
                                    ) { raw ->
                                        if (cont.isActive) cont.resume(raw)
                                    }
                                }
                                val unquoted = runCatching {
                                    org.json.JSONTokener(done.orEmpty()).nextValue() as? String
                                }.getOrNull().orEmpty()
                                if (unquoted.isNotBlank()) {
                                    val obj = runCatching { org.json.JSONObject(unquoted) }.getOrNull()
                                    val kind = obj?.optString("kind").orEmpty()
                                    val payload = obj?.optString("data").orEmpty()
                                    val parsed = if (kind == "wp") {
                                        com.example.service.LinkMetadataExtractor.parseWordPressJson(payload, url)
                                    } else {
                                        com.example.service.LinkMetadataExtractor.parseLiveDomArticlesJson(
                                            payload,
                                            domain.ifBlank { "website" }
                                        )
                                    }
                                    onSyncArticles(parsed)
                                    resolved = true
                                    break
                                }
                            }
                            if (!resolved) {
                                onSyncArticles(emptyList())
                            }
                            isSyncingArticles = false
                        }
                    }
                    .testTag("live_page_sync_articles_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isSyncingArticles) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = if (isSyncingArticles) "Syncing..." else "Sync Articles",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

/**
 * Attached, crash-hardened in-app WebView extractor used strictly as a fallback
 * when OkHttp encounters HTTP 403 / Cloudflare / anti-bot gates.
 * Must always stay attached inside the active Compose hierarchy (never headless).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AttachedFullArticleExtractorWebView(
    url: String,
    onExtracted: (com.example.service.FullArticleContent) -> Unit,
    onFailed: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var webViewRef by remember(url) { mutableStateOf<WebView?>(null) }
    var finished by remember(url) { mutableStateOf(false) }
    var pageLoadedOnce by remember(url) { mutableStateOf(false) }

    fun finishSuccess(content: com.example.service.FullArticleContent) {
        if (finished) return
        finished = true
        runCatching { CookieManager.getInstance().flush() }
        onExtracted(content)
    }

    fun finishFailure(reason: String) {
        if (finished) return
        finished = true
        runCatching { CookieManager.getInstance().flush() }
        onFailed(reason)
    }

    // Hard safety timeout so the loader never spins forever on stalled/unreachable pages
    LaunchedEffect(url) {
        delay(12_000L)
        if (!finished) {
            finishFailure("Site blocked automatic reading")
        }
    }

    DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> runCatching { webViewRef?.onPause() }
                Lifecycle.Event.ON_RESUME -> runCatching { webViewRef?.onResume() }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(1, 1)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                }
                runCatching {
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                }
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    loadsImagesAutomatically = false
                    blockNetworkImage = true
                    mediaPlaybackRequiresUserGesture = true
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    cacheMode = WebSettings.LOAD_DEFAULT
                }
                webViewClient = object : WebViewClient() {
                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?
                    ): Boolean {
                        view?.post { finishFailure("Browser viewer reset") }
                        return true
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val scheme = request?.url?.scheme.orEmpty().lowercase()
                        return scheme != "http" && scheme != "https"
                    }

                    override fun onPageFinished(view: WebView?, finishedUrl: String?) {
                        runCatching { CookieManager.getInstance().flush() }
                        val targetView = view ?: return
                        if (finished || pageLoadedOnce) return
                        pageLoadedOnce = true
                        scope.launch {
                            for (attempt in 0 until 6) {
                                delay(if (attempt == 0) 900L else 1100L)
                                if (finished || webViewRef !== targetView) return@launch
                                val raw = kotlinx.coroutines.suspendCancellableCoroutine<String?> { cont ->
                                    runCatching {
                                        targetView.evaluateJavascript(FULL_ARTICLE_EXTRACTOR_JS) { result ->
                                            if (cont.isActive) cont.resume(result)
                                        }
                                    }.onFailure {
                                        if (cont.isActive) cont.resume(null)
                                    }
                                }
                                val jsonStr = runCatching {
                                    org.json.JSONTokener(raw.orEmpty()).nextValue() as? String
                                }.getOrNull().orEmpty()
                                if (jsonStr.isNotBlank()) {
                                    val parsed = com.example.service.LinkMetadataExtractor
                                        .parseFullArticleJson(jsonStr, finishedUrl ?: url)
                                    if (parsed != null && parsed.fullText.length >= 160) {
                                        finishSuccess(parsed)
                                        return@launch
                                    }
                                }
                            }
                            if (!finished) {
                                finishFailure("Site blocked automatic reading")
                            }
                        }
                    }
                }
                webChromeClient = WebChromeClient()
                loadUrl(url)
                webViewRef = this
            }
        },
        onRelease = { webView ->
            if (webViewRef === webView) webViewRef = null
            safelyDestroyWebView(webView)
        },
        modifier = modifier
            .size(1.dp)
            .alpha(0f)
    )
}

/**
 * Extracts clean full article text directly from the live DOM.
 * Reads JSON-LD articleBody + focused story containers via textContent so articles
 * clipped behind "Show full article" buttons (e.g. NDTV) are recovered completely.
 */
private const val FULL_ARTICLE_EXTRACTOR_JS = """
(function() {
  try {
    var title = (document.title || '').toLowerCase();
    var bodySnippet = ((document.body && document.body.textContent) || '').slice(0, 2500).toLowerCase();
    var isChallenge =
      title.indexOf('just a moment') !== -1 ||
      title.indexOf('attention required') !== -1 ||
      bodySnippet.indexOf('checking your browser') !== -1 ||
      bodySnippet.indexOf('verify you are human') !== -1 ||
      (bodySnippet.indexOf('enable javascript and cookies') !== -1 && bodySnippet.length < 1800);
    if (isChallenge) {
      return JSON.stringify({ isChallenge: true, fullText: '', excerpt: '', images: [], videos: [] });
    }

    function clean(s) {
      return (s || '').replace(/\s+/g, ' ').trim();
    }
    function isBoilerplate(t) {
      var l = t.toLowerCase();
      return l.indexOf('read also:') === 0 ||
        l.indexOf('also read:') === 0 ||
        l.indexOf('advertisement') === 0 ||
        l.indexOf('follow us on') === 0 ||
        l.indexOf('download the ') === 0 ||
        l.indexOf('subscribe to ') === 0 ||
        l.indexOf('all rights reserved') !== -1 ||
        l.indexOf('click here to download') !== -1 ||
        l.indexOf('get the latest news') !== -1 ||
        l.indexOf('track latest news') !== -1 ||
        l.indexOf('this story has not been edited by') !== -1;
    }

    // 1. JSON-LD articleBody (recursively handles @graph and arrays)
    var bestJsonLd = '';
    function inspectLd(node) {
      if (!node) return;
      if (Array.isArray(node)) {
        for (var i = 0; i < node.length; i++) inspectLd(node[i]);
        return;
      }
      if (typeof node === 'object') {
        if (typeof node.articleBody === 'string' && node.articleBody.length > bestJsonLd.length) {
          bestJsonLd = node.articleBody;
        }
        if (node['@graph']) inspectLd(node['@graph']);
      }
    }
    var ldNodes = document.querySelectorAll('script[type="application/ld+json"]');
    for (var l = 0; l < ldNodes.length; l++) {
      try {
        inspectLd(JSON.parse(ldNodes[l].textContent || ''));
      } catch (e) {}
    }

    // 2. Focused story-body container using textContent (captures text clipped behind Show full article)
    var selector = '#ins_storybody, #storybody, #story-body, [itemprop="articleBody"], .story_details, .story-body, .story__content, .article-body, .article-content, .article_content, .entry-content, .post-content, .Art-exp_wr, .sp-cn, .full-article, article';
    var container = document.querySelector(selector);
    var containerParas = [];
    var seenPara = {};
    if (container) {
      var ps = container.querySelectorAll('p');
      for (var p = 0; p < ps.length && containerParas.length < 70; p++) {
        var txt = clean(ps[p].textContent);
        if (txt.length >= 28 && !isBoilerplate(txt) && !seenPara[txt]) {
          seenPara[txt] = true;
          containerParas.push(txt);
        }
      }
    }

    // 3. Global <p> fallback if container had too few paragraphs
    var globalParas = [];
    if (containerParas.length < 3) {
      var allP = document.querySelectorAll('p');
      for (var g = 0; g < allP.length && globalParas.length < 55; g++) {
        var gp = clean(allP[g].textContent);
        if (gp.length >= 48 && !isBoilerplate(gp) && !seenPara[gp]) {
          seenPara[gp] = true;
          globalParas.push(gp);
        }
      }
    }

    var containerJoined = containerParas.join('\n\n');
    var bestText = '';
    if (containerJoined.length >= bestJsonLd.length && containerParas.length >= 2) {
      bestText = containerJoined;
    } else if (bestJsonLd.trim().length >= 200) {
      var norm = bestJsonLd.replace(/<[^>]+>/g, ' ').replace(/\r\n/g, '\n').replace(/[ \t]+/g, ' ').trim();
      var lines = norm.split(/\n{2,}|\n/).map(clean).filter(function(x) { return x.length >= 25 && !isBoilerplate(x); });
      if (lines.length >= 2) {
        bestText = lines.join('\n\n');
      } else {
        var sents = norm.split(/(?<=[.!?])\s+(?=[A-Z"'])/);
        var chunks = [];
        for (var s = 0; s < sents.length; s += 3) {
          chunks.push(sents.slice(s, s + 3).join(' '));
        }
        bestText = chunks.join('\n\n');
      }
    } else if (containerParas.length > 0) {
      bestText = containerJoined;
    } else {
      bestText = globalParas.join('\n\n');
    }

    // 4. Clean inline images & embedded videos from container (fallback to document)
    var mediaRoot = container || document;
    var images = [];
    var imgSeen = {};
    var ogImg = document.querySelector('meta[property="og:image"], meta[name="twitter:image"]');
    if (ogImg && ogImg.content && ogImg.content.indexOf('http') === 0) {
      imgSeen[ogImg.content] = true;
      images.push(ogImg.content);
    }
    var imgs = mediaRoot.querySelectorAll('img');
    for (var i = 0; i < imgs.length && images.length < 12; i++) {
      var im = imgs[i];
      var u = im.currentSrc || im.getAttribute('data-lazy-src') || im.getAttribute('data-src') || im.getAttribute('src') || '';
      if (u && u.indexOf('http') === 0 && u.indexOf('data:') !== 0 && !imgSeen[u]) {
        imgSeen[u] = true;
        images.push(u);
      }
    }
    var videos = [];
    var vidSeen = {};
    var iframes = mediaRoot.querySelectorAll('iframe');
    for (var k = 0; k < iframes.length && videos.length < 8; k++) {
      var fr = iframes[k];
      var vs = fr.getAttribute('src') || fr.getAttribute('data-src') || fr.getAttribute('data-lazy-src') || '';
      if (vs && (vs.indexOf('youtu') !== -1 || vs.indexOf('vimeo') !== -1) && !vidSeen[vs]) {
        vidSeen[vs] = true;
        videos.push(vs);
      }
    }
    var vsrcs = mediaRoot.querySelectorAll('video source[src], video[src]');
    for (var v = 0; v < vsrcs.length && videos.length < 8; v++) {
      var vu = vsrcs[v].getAttribute('src') || '';
      if (vu && vu.indexOf('http') === 0 && !vidSeen[vu]) {
        vidSeen[vu] = true;
        videos.push(vu);
      }
    }

    var ogDesc = document.querySelector('meta[property="og:description"], meta[name="description"]');
    var excerpt = clean((ogDesc && ogDesc.content) || (bestText.split('\n\n')[0] || '')).slice(0, 280);

    return JSON.stringify({
      isChallenge: false,
      fullText: bestText.slice(0, 25000),
      excerpt: excerpt,
      images: images,
      videos: videos
    });
  } catch (e) {
    return JSON.stringify({ isChallenge: false, fullText: '', excerpt: '', images: [], videos: [] });
  }
})();
"""

private fun safelyDestroyWebView(webView: WebView) {
    runCatching {
        webView.onPause()
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.webChromeClient = null
        webView.webViewClient = WebViewClient()
        webView.removeAllViews()
        webView.destroy()
    }
}

private fun formatMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "%d:%02d".format(minutes, seconds)
}
