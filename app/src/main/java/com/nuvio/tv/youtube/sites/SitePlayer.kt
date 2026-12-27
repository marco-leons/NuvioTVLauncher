package com.nuvio.tv.youtube.sites

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * A site's own web player at [address], which shows the site's own picture, ads and buttons. Playing, pausing and the
 * sound are asked of the video on that page.
 *
 * Main thread only. [view] is null when this device has no WebView. Call [release] when done with it.
 */
internal class SitePlayer(context: Context, private val address: String) {
    var playing by mutableStateOf(false)
        private set
    var muted by mutableStateOf(false)
        private set

    /** The site's page is up (its own picture and messages show from here on). */
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    private var pausedByUser = false
    private var released = false

    val view: WebView? = runCatching { build(context) }.getOrNull()

    init {
        if (view == null) failed = true else view.loadUrl(address)
    }

    fun play() {
        pausedByUser = false
        run("v.play()")
    }

    fun pause() {
        pausedByUser = true
        run("v.pause()")
    }

    fun mute(on: Boolean) {
        muted = on
        run("v.muted=$on")
    }

    /** Presses the page's own arrow key: the site's player goes on or back by it, and its ads stay as they are. */
    fun step(forward: Boolean) {
        val (name, code) = if (forward) "ArrowRight" to 39 else "ArrowLeft" to 37
        run("['keydown','keyup'].forEach(function(t){(document.activeElement||document.body).dispatchEvent(new KeyboardEvent(t,{key:'$name',code:'$name',keyCode:$code,which:$code,bubbles:true}))})")
    }

    /** Asks the page how its video is doing. */
    fun look() {
        if (released) return
        view?.evaluateJavascript("(function(){$VIDEO;return v?(v.paused?'paused':'playing')+(v.muted?' muted':''):''})()") { answer ->
            val said = answer.orEmpty().trim('"')
            if (released || said.isEmpty() || said == "null") return@evaluateJavascript
            playing = said.startsWith("playing")
            muted = said.endsWith("muted")
        }
    }

    /** The app went away: nothing plays on unseen. */
    fun suspend() {
        run("v.pause()")
        playing = false
        view?.onPause()
    }

    fun resume() {
        view?.onResume()
        if (!pausedByUser) run("v.play()")
    }

    fun release() {
        if (released) return
        released = true
        playing = false
        view?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
    }

    private fun run(script: String) {
        if (ready && !released) view?.evaluateJavascript("(function(){$VIDEO;if(v){$script}})()", null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun build(context: Context) = WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        setBackgroundColor(android.graphics.Color.BLACK)
        isVerticalScrollBarEnabled = false
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        webViewClient = object : WebViewClient() {
            // A link in the player (its logo, an ad) would replace the player's page.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                request.isForMainFrame && !isPlayerPage(address, request.url.toString())

            override fun onPageFinished(view: WebView, url: String) {
                ready = true
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) failed = true
            }

            // Without this, Android ends the whole app when the page runs out of memory.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                playing = false
                ready = false
                failed = true
                return true
            }
        }
    }

    internal companion object {
        /** The video on the page that is playing (an ad has one of its own), or the first one. */
        private const val VIDEO = "var a=Array.from(document.querySelectorAll('video')),v=a.find(function(x){return !x.paused})||a[0]"

        /** Whether [next] is still the player [address] opened: a page of the same host. */
        fun isPlayerPage(address: String, next: String): Boolean = Uri.parse(next).let { it.scheme == "https" && it.host == Uri.parse(address).host }
    }
}
