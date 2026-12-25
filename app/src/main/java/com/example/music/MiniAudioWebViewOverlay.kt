package com.example.music

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.JavascriptInterface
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
import androidx.compose.runtime.LaunchedEffect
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
import org.json.JSONObject

/**
 * External control signal pushed from Jarvis/Maya voice commands into the corner WebView.
 */
data class MiniWebCommand(
    val seq: Long,
    val type: Type,
    val query: String = ""
) {
    enum class Type {
        PLAY,
        PAUSE,
        NEXT,
        SEARCH
    }
}

private class AdObserverBridge(
    private val onAdStateChanged: (Boolean) -> Unit
) {
    @JavascriptInterface
    fun reportAdPlaying(isAd: Boolean) {
        onAdStateChanged(isAd)
    }
}

/**
 * Compact corner audio-only mini webpage overlay (v2.31).
 *
 * Strict compliance:
 * - Video frame is visually hidden via CSS (audio-only playback).
 * - NO download hooks, NO ad skipping/blocking, NO background playback.
 * - Immediately pauses and destroys WebView when closed OR when the app leaves the foreground.
 * - Passive read-only DOM ad-state observer informs [onAdStateChanged] so the optional
 *   "Mute Mic During Ads" toggle (default OFF) can mute the mic for the ad duration only.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MiniAudioWebViewOverlay(
    url: String,
    title: String,
    isTemporarilyPaused: Boolean,
    pauseCountdownSec: Int,
    pauseDurationSec: Int,
    isAdDetected: Boolean,
    pendingCommand: MiniWebCommand?,
    onPlayClick: () -> Unit,
    onPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onCloseClick: () -> Unit,
    onAdStateChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Inject CSS to hide visual video elements only (no ad blocking, no ad skipping, no downloads)
    val audioOnlyAndReadOnlyAdObserverJs = remember {
        """
        (function() {
          try {
            if (!document.getElementById('jarvis-audio-only-style')) {
              var s = document.createElement('style');
              s.id = 'jarvis-audio-only-style';
              s.innerHTML = 'video { opacity: 0.001 !important; max-height: 2px !important; max-width: 2px !important; pointer-events: none !important; }';
              document.head.appendChild(s);
            }
            if (!window.__jarvisAdWatchInstalled) {
              window.__jarvisAdWatchInstalled = true;
              var lastAd = false;
              setInterval(function() {
                try {
                  var adEl = document.querySelector('.ad-showing, .ad-interrupting, [class*="ad-showing"]');
                  var isAd = !!adEl;
                  if (isAd !== lastAd) {
                    lastAd = isAd;
                    if (window.JarvisAdObserver && window.JarvisAdObserver.reportAdPlaying) {
                      window.JarvisAdObserver.reportAdPlaying(isAd);
                    }
                  }
                } catch (e) {}
              }, 1000);
            }
          } catch (e) {}
        })();
        """.trimIndent()
    }

    // Strict zero-background-playback: pause and destroy immediately when app leaves foreground
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                webViewRef?.let { wv ->
                    wv.evaluateJavascript(
                        "document.querySelectorAll('video,audio').forEach(function(m){try{m.pause();}catch(e){}});",
                        null
                    )
                    wv.onPause()
                }
                onAdStateChanged(false)
                onCloseClick()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            onAdStateChanged(false)
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.onPause()
                    wv.removeJavascriptInterface("JarvisAdObserver")
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
            webViewRef = null
        }
    }

    // Push Play / Pause / Next / Search commands into the active webpage
    LaunchedEffect(pendingCommand?.seq) {
        val cmd = pendingCommand ?: return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        when (cmd.type) {
            MiniWebCommand.Type.PLAY -> {
                wv.onResume()
                wv.evaluateJavascript(
                    "document.querySelectorAll('video,audio').forEach(function(m){try{m.play();}catch(e){}});",
                    null
                )
            }
            MiniWebCommand.Type.PAUSE -> {
                wv.evaluateJavascript(
                    "document.querySelectorAll('video,audio').forEach(function(m){try{m.pause();}catch(e){}});",
                    null
                )
            }
            MiniWebCommand.Type.NEXT -> {
                wv.evaluateJavascript(
                    "(function(){var btn=document.querySelector('.ytp-next-button,[aria-label*=\"Next\" i],[data-testid=\"control-button-skip-forward\"]');if(btn){btn.click();return true;}return false;})();",
                    null
                )
            }
            MiniWebCommand.Type.SEARCH -> {
                val safeQuery = JSONObject.quote(cmd.query)
                wv.evaluateJavascript(
                    """
                    (function(q){
                      var btn=document.querySelector('button[aria-label*="Search" i], .icon-button.search-icon, [data-testid="search-icon"]');
                      if(btn){try{btn.click();}catch(e){}}
                      setTimeout(function(){
                        var input=document.querySelector('input[type="search"],input[name="search_query"],input[placeholder*="Search" i],input[aria-label*="Search" i]');
                        if(input){
                          input.focus();
                          input.value=q;
                          input.dispatchEvent(new Event('input',{bubbles:true}));
                          var form=input.closest('form');
                          if(form){form.submit();}
                          else{input.dispatchEvent(new KeyboardEvent('keydown',{key:'Enter',keyCode:13,bubbles:true}));}
                        }
                      },200);
                    })($safeQuery);
                    """.trimIndent(),
                    null
                )
            }
        }
    }

    // Mirror pause state into WebView media playback
    LaunchedEffect(isTemporarilyPaused) {
        val wv = webViewRef ?: return@LaunchedEffect
        val js = if (isTemporarilyPaused) {
            "document.querySelectorAll('video,audio').forEach(function(m){try{m.pause();}catch(e){}});"
        } else {
            "document.querySelectorAll('video,audio').forEach(function(m){try{m.play();}catch(e){}});"
        }
        wv.evaluateJavascript(js, null)
    }

    Surface(
        modifier = modifier
            .width(268.dp)
            .testTag("mini_music_webview_overlay"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        shadowElevation = 6.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Top bar: Title + Play / Pause (5s/10s) / Next / Close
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
                        text = title,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            isAdDetected -> stringResource(R.string.music_ad_detected_badge)
                            isTemporarilyPaused -> stringResource(
                                R.string.music_paused_countdown_fmt,
                                pauseCountdownSec
                            )
                            else -> stringResource(R.string.music_audio_only_badge)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isAdDetected) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1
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
                    onClick = onCloseClick,
                    modifier = Modifier.testTag("mini_music_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.music_ctrl_close),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Scrollable audio-only webpage area (video visually hidden; browse freely while paused)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isTemporarilyPaused) 168.dp else 92.dp)
            ) {
                AndroidView(
                    factory = {
                        WebView(context).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = false
                            settings.cacheMode = WebSettings.LOAD_DEFAULT
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, pageUrl: String?) {
                                    super.onPageFinished(view, pageUrl)
                                    view?.evaluateJavascript(audioOnlyAndReadOnlyAdObserverJs, null)
                                }
                            }
                            addJavascriptInterface(
                                AdObserverBridge { isAd ->
                                    post { onAdStateChanged(isAd) }
                                },
                                "JarvisAdObserver"
                            )
                            loadUrl(url)
                            webViewRef = this
                        }
                    },
                    update = { wv ->
                        if (wv.url != url && url.isNotBlank() && wv.originalUrl != url) {
                            wv.loadUrl(url)
                        }
                        wv.evaluateJavascript(audioOnlyAndReadOnlyAdObserverJs, null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isTemporarilyPaused) 168.dp else 92.dp)
                )
            }
        }
    }
}
