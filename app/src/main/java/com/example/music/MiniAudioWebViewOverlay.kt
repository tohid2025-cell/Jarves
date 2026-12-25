package com.example.music

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R

/**
 * Compact corner playlist/music webpage viewer (v2.34 — STRICT ZERO-INJECTION MODE).
 *
 * Guarantees:
 * - ZERO JavaScript injection (`evaluateJavascript` / `addJavascriptInterface` completely removed).
 * - ZERO DOM reading (never reads playlist lists, never scrapes ad states).
 * - ZERO programmatic webpage button clicks, ZERO webpage search, ZERO auto-click on songs.
 * - ZERO background playback (immediately pauses and destroys WebView when leaving foreground).
 * - Top bar Play / Pause / Next buttons route strictly to Android MediaSession or the local player.
 * - Page reload / close / app background resets control state to "Tap Play again" and logs the
 *   exact reason (PAGE_CLOSED / APP_BACKGROUNDED / PAGE_RELOADED) with host and title.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MiniAudioWebViewOverlay(
    url: String,
    title: String,
    controlReady: Boolean,
    lastResetReason: MusicControlResetReason?,
    isTemporarilyPaused: Boolean,
    pauseCountdownSec: Int,
    pauseDurationSec: Int,
    onPlayClick: () -> Unit,
    onPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onCloseClick: (currentUrl: String?, pageTitle: String?) -> Unit,
    onBackgroundReset: (currentUrl: String?, pageTitle: String?) -> Unit,
    onPageReloaded: (pageUrl: String?, pageTitle: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember(url) { mutableStateOf(url) }
    var currentTitle by remember(url, title) { mutableStateOf(title) }
    var hasFinishedInitialLoad by remember(url) { mutableStateOf(false) }

    // Strict zero-background-playback: pause and destroy immediately when app leaves foreground
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                webViewRef?.onPause()
                onBackgroundReset(currentUrl, currentTitle)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.onPause()
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    val statusText = when {
        lastResetReason != null -> stringResource(R.string.music_tap_play_again_badge)
        isTemporarilyPaused -> stringResource(R.string.music_paused_countdown_fmt, pauseCountdownSec)
        !controlReady -> stringResource(R.string.music_pick_song_and_play_badge)
        else -> stringResource(R.string.music_manual_mediasession_badge)
    }

    val statusColor = when {
        lastResetReason != null || !controlReady -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .width(276.dp)
            .testTag("mini_music_webview_overlay"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top bar: Title + status + Play / Pause / Next / Close (routes to MediaSession / local player ONLY)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp)
                ) {
                    Text(
                        text = currentTitle.ifBlank { title },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("mini_music_status_badge")
                    )
                }
                IconButton(
                    onClick = onPlayClick,
                    modifier = Modifier.testTag("mini_music_play_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.music_ctrl_play),
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onPauseClick,
                    modifier = Modifier.testTag("mini_music_pause_button")
                ) {
                    Text(
                        text = if (isTemporarilyPaused) "${pauseCountdownSec}s" else "${pauseDurationSec}s",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(
                    onClick = onNextClick,
                    modifier = Modifier.testTag("mini_music_next_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = stringResource(R.string.music_ctrl_next),
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onCloseClick(currentUrl, currentTitle) },
                    modifier = Modifier.testTag("mini_music_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.music_ctrl_close),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Pure webpage viewer — user manually chooses a song and taps Play inside the page
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(186.dp)
            ) {
                AndroidView(
                    factory = {
                        WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            // Required only so the external music webpage itself renders normally.
                            // Jarvis performs ZERO JS injection, ZERO DOM reads, and ZERO button clicks.
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webChromeClient = object : WebChromeClient() {
                                override fun onReceivedTitle(view: WebView?, pageTitle: String?) {
                                    super.onReceivedTitle(view, pageTitle)
                                    val clean = pageTitle?.trim().orEmpty()
                                    if (clean.isNotEmpty() && clean != "about:blank") {
                                        currentTitle = clean
                                    }
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(
                                    view: WebView?,
                                    pageUrl: String?,
                                    favicon: android.graphics.Bitmap?
                                ) {
                                    super.onPageStarted(view, pageUrl, favicon)
                                    val safeUrl = pageUrl?.takeIf { it.isNotBlank() && it != "about:blank" } ?: return
                                    currentUrl = safeUrl
                                    if (hasFinishedInitialLoad) {
                                        onPageReloaded(safeUrl, view?.title ?: currentTitle)
                                    }
                                }

                                override fun onPageFinished(view: WebView?, pageUrl: String?) {
                                    super.onPageFinished(view, pageUrl)
                                    val safeUrl = pageUrl?.takeIf { it.isNotBlank() && it != "about:blank" } ?: return
                                    currentUrl = safeUrl
                                    val pageTitle = view?.title?.trim().orEmpty()
                                    if (pageTitle.isNotEmpty()) currentTitle = pageTitle
                                    hasFinishedInitialLoad = true
                                }
                            }
                            loadUrl(url)
                            webViewRef = this
                        }
                    },
                    update = { wv ->
                        if (wv.url != url && url.isNotBlank() && wv.originalUrl != url) {
                            hasFinishedInitialLoad = false
                            currentUrl = url
                            currentTitle = title
                            wv.loadUrl(url)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(186.dp)
                )
            }
        }
    }
}
