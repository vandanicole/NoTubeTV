package com.ycngmn.notubetv.ui.screens

import android.app.Activity
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.multiplatform.webview.web.LoadingState
import com.multiplatform.webview.web.WebView
import com.multiplatform.webview.web.rememberWebViewNavigator
import com.multiplatform.webview.web.rememberWebViewState
import com.ycngmn.notubetv.R
import com.ycngmn.notubetv.ui.YoutubeVM
import com.ycngmn.notubetv.ui.components.UpdateDialog
import com.ycngmn.notubetv.utils.ExitBridge
import com.ycngmn.notubetv.utils.NetworkBridge
import com.ycngmn.notubetv.utils.fetchScripts
import com.ycngmn.notubetv.utils.getUpdate
import com.ycngmn.notubetv.utils.permHandler
import com.ycngmn.notubetv.utils.readRaw

private const val FA_SUBS_JS = """
(function () {
  "use strict";
  if (window.__faSubs) return;
  window.__faSubs = { count: 0, version: "1.0.0" };
  var LABEL = "فارسی (ترجمه خودکار)";
  var origParse = JSON.parse;
  function withTlang(url) {
    if (!url || typeof url !== "string") return url;
    if (/[?&]tlang=/.test(url)) return url;
    return url + (url.indexOf("?") === -1 ? "?" : "&") + "tlang=fa";
  }
  function cloneTrack(t) {
    var c = {};
    for (var k in t) if (Object.prototype.hasOwnProperty.call(t, k)) c[k] = t[k];
    c.baseUrl = withTlang(t.baseUrl);
    c.languageCode = "fa";
    c.vssId = (t.vssId || "." + (t.languageCode || "und")) + ".fa";
    c.name = { simpleText: LABEL };
    c.isTranslatable = false;
    c.isDefault = false;
    c.__faSubs = true;
    return c;
  }
  function injectIntoTracks(arr) {
    for (var x = 0; x < arr.length; x++) if (arr[x] && arr[x].__faSubs) return;
    var add = [];
    for (var i = 0; i < arr.length; i++) {
      var t = arr[i];
      if (t && typeof t === "object" && typeof t.baseUrl === "string" && t.baseUrl) add.push(cloneTrack(t));
    }
    if (!add.length) return;
    for (var j = 0; j < add.length; j++) arr.push(add[j]);
    window.__faSubs.count += add.length;
  }
  function walk(node, depth) {
    if (!node || typeof node !== "object" || depth > 12) return;
    if (Array.isArray(node)) {
      for (var i = 0; i < node.length; i++) walk(node[i], depth + 1);
      return;
    }
    for (var k in node) {
      if (!Object.prototype.hasOwnProperty.call(node, k)) continue;
      var v = node[k];
      if (k === "captionTracks" && Array.isArray(v)) { injectIntoTracks(v); continue; }
      if (v && typeof v === "object") walk(v, depth + 1);
    }
  }
  JSON.parse = function (text) {
    var r = origParse.apply(this, arguments);
    try {
      if (typeof text === "string" && text.indexOf('"captionTracks"') !== -1 && r) walk(r, 0);
    } catch (e) {}
    return r;
  };
  var CSS = ".caption-window,.ytp-caption-window-container,.ytp-caption-segment,ytlr-caption,ytlr-caption-window{unicode-bidi:plaintext!important;text-align:center!important}";
  function addCss() {
    if (document.getElementById("fa-subs-css")) return;
    var s = document.createElement("style");
    s.id = "fa-subs-css";
    s.textContent = CSS;
    (document.head || document.documentElement).appendChild(s);
  }
  addCss();
  window.faSubsDebug = function () { return window.__faSubs.count; };
})();
"""

@Composable
fun YoutubeWV(youtubeVM: YoutubeVM = viewModel()) {

    val context = LocalContext.current
    val activity = context as Activity

    val state = rememberWebViewState("https://www.youtube.com/tv")
    val navigator = rememberWebViewNavigator()

    val jsScript = youtubeVM.scriptData
    val updateData = youtubeVM.updateData

    val loadingState = state.loadingState
    val exitTrigger = remember { mutableStateOf(false) }

    BackHandler {
        if (state.loadingState is LoadingState.Finished)
            navigator.evaluateJavaScript(readRaw(context, R.raw.back_bridge))
        else exitTrigger.value = true
    }

    LaunchedEffect(Unit) {
        youtubeVM.setScript(fetchScripts() )
        getUpdate(context, navigator) { update ->
            if (update != null) youtubeVM.setUpdate(update)
        }
    }

    if (loadingState == LoadingState.Finished && jsScript != null)
        navigator.evaluateJavaScript(jsScript)
    if (updateData != null) UpdateDialog(updateData, navigator)
    if (exitTrigger.value) activity.finish()

    val loading = state.loadingState as? LoadingState.Loading
    if (loading != null) SplashLoading(loading.progress)

    WebView(
        modifier = Modifier.fillMaxSize(),
        state = state,
        navigator = navigator,
        platformWebViewParams = permHandler(context),
        captureBackPresses = false,
        onCreated = { webView ->

            (activity.window).setLayout(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT
            )

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, true)
            cookieManager.flush()

            state.webSettings.apply {
                customUserAgentString = "Mozilla/5.0 Cobalt/25 (Sony, PS4, Wired)"
                isJavaScriptEnabled = true

                androidWebSettings.apply {
                    useWideViewPort = true
                    domStorageEnabled = true
                    hideDefaultVideoPoster = true
                    mediaPlaybackRequiresUserGesture = false
                }
            }

            webView.apply {

                addJavascriptInterface(ExitBridge(exitTrigger), "ExitBridge")
                addJavascriptInterface(NetworkBridge(navigator), "NetworkBridge")

                setLayerType(View.LAYER_TYPE_HARDWARE, null)
                setInitialScale(25)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false

                val faSubsInjector = object : Runnable {
                    override fun run() {
                        evaluateJavascript(FA_SUBS_JS, null)
                        postDelayed(this, 1500L)
                    }
                }
                postDelayed(faSubsInjector, 300L)
                addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {}
                    override fun onViewDetachedFromWindow(v: View) {
                        removeCallbacks(faSubsInjector)
                    }
                })
            }
        }
    )
}
