package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

private const val MOVIES_GATEWAY_URL = "https://www.allsitehub.site/"

private class VideoBridge(
  private val onVideoPlayingChanged: (Boolean) -> Unit,
) {
  @JavascriptInterface
  fun onPlaybackState(playing: Boolean) {
    onVideoPlayingChanged(playing)
  }
}

/**
 * Fullscreen Inbuilt MMS Movie Browser.
 * - Loads https://www.allsitehub.site/ invisibly (zero URL bar / zero website name shown)
 * - Runs completely fullscreen
 * - Auto-rotates to landscape whenever a movie starts playing or enters HTML5 video fullscreen
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MoviesScreen(
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val activity = context as? Activity

  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var loadProgress by remember { mutableIntStateOf(0) }
  var errorText by remember { mutableStateOf<String?>(null) }
  var isVideoPlaying by remember { mutableStateOf(false) }
  var isCustomFullscreen by remember { mutableStateOf(false) }
  var customView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }

  // Enter immersive fullscreen & auto-rotate when movie plays
  DisposableEffect(isVideoPlaying, isCustomFullscreen) {
    val window = activity?.window
    if (activity != null && window != null) {
      val insetsController = WindowCompat.getInsetsController(window, window.decorView)
      insetsController.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      insetsController.hide(WindowInsetsCompat.Type.systemBars())

      activity.requestedOrientation =
        if (isVideoPlaying || isCustomFullscreen) {
          ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
          ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    onDispose { }
  }

  DisposableEffect(Unit) {
    onDispose {
      val window = activity?.window
      if (activity != null && window != null) {
        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      }
      webViewRef?.destroy()
    }
  }

  BackHandler {
    val wv = webViewRef
    if (isCustomFullscreen) {
      customViewCallback?.onCustomViewHidden()
      isCustomFullscreen = false
      customView = null
    } else if (wv != null && wv.canGoBack()) {
      wv.goBack()
    } else {
      onBack()
    }
  }

  Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
    AndroidView(
      factory = { ctx ->
        WebView(ctx).apply {
          layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
          }

          addJavascriptInterface(
            VideoBridge { playing ->
              post { isVideoPlaying = playing }
            },
            "MmsMovieBridge",
          )

          webViewClient =
            object : WebViewClient() {
              override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                errorText = null
                // Observe <video> play/pause/fullscreen events cleanly for auto-rotate
                view?.evaluateJavascript(
                  """
                  (function(){
                    if (window.__mmsHooked) return;
                    window.__mmsHooked = true;
                    function bindVideos(){
                      var vids = document.querySelectorAll('video');
                      vids.forEach(function(v){
                        if (v.__mmsBound) return;
                        v.__mmsBound = true;
                        v.addEventListener('play', function(){ MmsMovieBridge.onPlaybackState(true); });
                        v.addEventListener('playing', function(){ MmsMovieBridge.onPlaybackState(true); });
                        v.addEventListener('pause', function(){ MmsMovieBridge.onPlaybackState(false); });
                        v.addEventListener('ended', function(){ MmsMovieBridge.onPlaybackState(false); });
                      });
                    }
                    bindVideos();
                    new MutationObserver(bindVideos).observe(document.body || document.documentElement, {childList:true, subtree:true});
                    document.addEventListener('fullscreenchange', function(){
                      MmsMovieBridge.onPlaybackState(!!document.fullscreenElement);
                    });
                  })();
                  """.trimIndent(),
                  null,
                )
              }

              override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
              ) {
                if (request?.isForMainFrame == true) {
                  errorText = error?.description?.toString() ?: "Unable to connect to movie stream"
                }
              }
            }

          webChromeClient =
            object : WebChromeClient() {
              override fun onProgressChanged(view: WebView?, newProgress: Int) {
                loadProgress = newProgress
              }

              override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                customView = view
                customViewCallback = callback
                isCustomFullscreen = true
              }

              override fun onHideCustomView() {
                customView = null
                customViewCallback = null
                isCustomFullscreen = false
              }
            }

          loadUrl(MOVIES_GATEWAY_URL)
          webViewRef = this
        }
      },
      modifier = Modifier.fillMaxSize(),
    )

    // Native HTML5 Fullscreen Video Container
    if (isCustomFullscreen && customView != null) {
      AndroidView(
        factory = { ctx ->
          FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            addView(customView)
          }
        },
        modifier = Modifier.fillMaxSize().background(Color.Black),
      )
    }

    if (loadProgress in 1..99) {
      LinearProgressIndicator(
        progress = { loadProgress / 100f },
        modifier = Modifier.align(Alignment.TopCenter),
      )
    }

    // Minimal Floating Corner Controls (NO URL / NO site name shown)
    Surface(
      shape = RoundedCornerShape(20.dp),
      color = Color.Black.copy(alpha = 0.62f),
      modifier = Modifier.align(Alignment.TopEnd).padding(12.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { webViewRef?.let { if (it.canGoBack()) it.goBack() else onBack() } }) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        IconButton(onClick = { webViewRef?.let { if (it.canGoForward()) it.goForward() } }) {
          Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Forward", tint = Color.White)
        }
        IconButton(onClick = { webViewRef?.reload() }) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Reload", tint = Color.White)
        }
        IconButton(onClick = { isVideoPlaying = !isVideoPlaying }) {
          Icon(
            Icons.Rounded.ScreenRotation,
            contentDescription = "Toggle Landscape",
            tint = if (isVideoPlaying || isCustomFullscreen) MaterialTheme.colorScheme.secondary else Color.White,
          )
        }
        IconButton(onClick = onBack) {
          Icon(Icons.Rounded.Close, contentDescription = "Exit Movies", tint = Color.White)
        }
      }
    }

    errorText?.let { err ->
      Box(modifier = Modifier.fillMaxSize().background(Color(0xFF070B14).copy(alpha = 0.94f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(24.dp)) {
          Text("Movie Gateway Offline", style = MaterialTheme.typography.titleLarge, color = Color.White)
          Text(err, style = MaterialTheme.typography.bodySmall, color = Color(0xFF94A3B8))
          Spacer(Modifier.height(6.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
              errorText = null
              webViewRef?.loadUrl(MOVIES_GATEWAY_URL)
            }) { Text("Retry") }
            Button(onClick = onBack) { Text("Back to MMS") }
          }
        }
      }
    }
  }
}
