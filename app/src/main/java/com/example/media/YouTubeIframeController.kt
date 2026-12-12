package com.example.media

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

enum class YouTubePlayerState(val code: Int, val label: String) {
    UNSTARTED(-1, "Ready"),
    ENDED(0, "Ended"),
    PLAYING(1, "Playing"),
    PAUSED(2, "Paused"),
    BUFFERING(3, "Buffering"),
    CUED(5, "Cued"),
    ERROR(-99, "Playback Error");

    companion object {
        fun fromIframeCode(code: Int): YouTubePlayerState =
            entries.firstOrNull { it.code == code } ?: UNSTARTED
    }
}

data class YouTubePlaybackUiState(
    val isVisible: Boolean = false,
    val videoId: String = "",
    val queryTitle: String = "",
    val playerState: YouTubePlayerState = YouTubePlayerState.UNSTARTED,
    val isReady: Boolean = false,
    val errorCode: Int? = null,
    val errorDetail: String = ""
)

/**
 * Official YouTube IFrame Player API controller (Part 6).
 * Resolves verified YouTube watch IDs via HTTPS search or direct links, loads them inside
 * YouTube's official embed JS API (https://www.youtube.com/iframe_api), and verifies real
 * playback state through JavascriptInterface callbacks.
 * Never claims search results are playing when no stream has actually entered PLAYING state.
 */
class YouTubeIframeController(
    private val context: Context
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    private val _uiState = MutableStateFlow(YouTubePlaybackUiState())
    val uiState: StateFlow<YouTubePlaybackUiState> = _uiState.asStateFlow()

    @Volatile
    private var attachedWebView: WebView? = null

    fun extractVideoIdFromInput(rawInput: String): String? {
        val text = rawInput.trim()
        val patterns = listOf(
            Regex("(?:v=|youtu\\.be/|embed/|shorts/)([a-zA-Z0-9_-]{11})")
        )
        patterns.forEach { regex ->
            val match = regex.find(text)?.groupValues?.getOrNull(1)
            if (!match.isNullOrBlank()) return match
        }
        return if (Regex("^[a-zA-Z0-9_-]{11}$").matches(text)) text else null
    }

    suspend fun resolveAndPrepareVideo(queryOrUrl: String): Pair<Boolean, String> {
        val clean = queryOrUrl.trim()
        if (clean.isBlank()) {
            return false to "Tell me the song, video name, or YouTube URL to play, Boss."
        }

        val directId = extractVideoIdFromInput(clean)
        val resolvedId = directId ?: resolveFirstWatchIdFromSearch(clean)
        if (resolvedId.isNullOrBlank()) {
            return false to "Boss, I searched YouTube for \"$clean\" but couldn't resolve a direct playable video ID right now (offline or search throttled)."
        }

        _uiState.value = YouTubePlaybackUiState(
            isVisible = true,
            videoId = resolvedId,
            queryTitle = clean,
            playerState = YouTubePlayerState.BUFFERING,
            isReady = false,
            errorCode = null,
            errorDetail = ""
        )
        return true to "Loaded YouTube video \"$clean\" ($resolvedId) in NEXOR embedded player."
    }

    private suspend fun resolveFirstWatchIdFromSearch(query: String): String? = withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("https://www.youtube.com/results?search_query=$encoded")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                val match = Regex("\"videoId\":\"([a-zA-Z0-9_-]{11})\"").find(body)
                match?.groupValues?.getOrNull(1)
            }
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun configureWebView(webView: WebView, videoId: String) {
        attachedWebView = webView
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
        }
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString().orEmpty()
                return !(url.contains("youtube.com") || url.contains("youtu.be") || url.startsWith("about:"))
            }
        }
        webView.addJavascriptInterface(JsBridge(), "NexorYouTubeBridge")
        webView.loadDataWithBaseURL(
            "https://www.youtube.com",
            buildIframeHtml(videoId),
            "text/html",
            "UTF-8",
            null
        )
    }

    fun playVideo() {
        evaluatePlayerJs("if(window.nexorYtPlayer && nexorYtPlayer.playVideo) nexorYtPlayer.playVideo();")
    }

    fun pauseVideo() {
        evaluatePlayerJs("if(window.nexorYtPlayer && nexorYtPlayer.pauseVideo) nexorYtPlayer.pauseVideo();")
    }

    fun stopAndClose() {
        evaluatePlayerJs("if(window.nexorYtPlayer && nexorYtPlayer.stopVideo) nexorYtPlayer.stopVideo();")
        _uiState.value = YouTubePlaybackUiState(isVisible = false)
    }

    private fun evaluatePlayerJs(script: String) {
        attachedWebView?.post {
            attachedWebView?.evaluateJavascript(script, null)
        }
    }

    fun buildIframeHtml(videoId: String): String {
        val safeId = videoId.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(16)
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1.0">
              <style>
                html, body { margin:0; padding:0; width:100%; height:100%; background:#000; overflow:hidden; }
                #player { width:100%; height:100%; }
              </style>
            </head>
            <body>
              <div id="player"></div>
              <script src="https://www.youtube.com/iframe_api"></script>
              <script>
                window.nexorYtPlayer = null;
                function onYouTubeIframeAPIReady() {
                  window.nexorYtPlayer = new YT.Player('player', {
                    videoId: '$safeId',
                    playerVars: { autoplay: 1, playsinline: 1, rel: 0, modestbranding: 1 },
                    events: {
                      onReady: function(e) {
                        if (window.NexorYouTubeBridge) window.NexorYouTubeBridge.onReady();
                        e.target.playVideo();
                      },
                      onStateChange: function(e) {
                        if (window.NexorYouTubeBridge) window.NexorYouTubeBridge.onStateChange(e.data);
                      },
                      onError: function(e) {
                        if (window.NexorYouTubeBridge) window.NexorYouTubeBridge.onError(e.data);
                      }
                    }
                  });
                }
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    // Callable directly in JVM unit tests as well as WebView JS
    internal fun onJsReady() {
        _uiState.value = _uiState.value.copy(isReady = true)
    }

    internal fun onJsStateChanged(code: Int) {
        val mapped = YouTubePlayerState.fromIframeCode(code)
        _uiState.value = _uiState.value.copy(playerState = mapped)
    }

    internal fun onJsError(code: Int) {
        val reason = when (code) {
            2 -> "Invalid YouTube video ID."
            5 -> "HTML5 player playback error."
            100 -> "Video removed or private."
            101, 150 -> "Video owner disabled embedded playback."
            else -> "YouTube player error ($code)."
        }
        _uiState.value = _uiState.value.copy(
            playerState = YouTubePlayerState.ERROR,
            errorCode = code,
            errorDetail = reason
        )
    }

    inner class JsBridge {
        @JavascriptInterface
        fun onReady() = onJsReady()

        @JavascriptInterface
        fun onStateChange(stateCode: Int) = onJsStateChanged(stateCode)

        @JavascriptInterface
        fun onError(errorCode: Int) = onJsError(errorCode)
    }
}
