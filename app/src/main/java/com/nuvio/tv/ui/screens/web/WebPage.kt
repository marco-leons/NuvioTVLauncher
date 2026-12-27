package com.nuvio.tv.ui.screens.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.nuvio.tv.R
import com.nuvio.tv.core.profile.ActiveProfile
import com.nuvio.tv.core.tvremote.KeepsTextBox
import com.nuvio.tv.core.tvremote.OpenTextBox
import com.nuvio.tv.core.util.withAppLocale
import com.nuvio.tv.core.web.WebGuard
import com.nuvio.tv.core.web.WebProfiles
import com.nuvio.tv.core.web.hostOf

/** A web view a phone can type in: only the keyboard gets the way into its text box, so that is kept. */
@SuppressLint("ViewConstructor")
private class SiteView(context: Context) : WebView(context), KeepsTextBox {
    override var textBox: OpenTextBox? = null
        private set

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        super.onCreateInputConnection(outAttrs)?.also { textBox = OpenTextBox(it, outAttrs) }
}

/**
 * An open website, signed in as the Nuvio profile in use. It can't download files, open other apps or read this device.
 * Main thread only. [view] is null when this device has no web view. Call [release] when done with it.
 */
internal class WebPage(private val context: Context, private val start: String, desktop: Boolean) {
    var title by mutableStateOf("")
        private set
    var address by mutableStateOf(start)
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    /** The site that couldn't be reached, not this device's web view. */
    var broken by mutableStateOf(false)
        private set
    /** A video the site shows in full screen. */
    var fullScreen by mutableStateOf<View?>(null)
        private set
    /** The site asks for the camera or microphone: [answer] it. */
    var asking by mutableStateOf<PermissionRequest?>(null)
        private set
    /** It got them: a call may be going on. */
    var calling by mutableStateOf(false)
        private set
    /** Whether it gets the site for computers or the one for phones. */
    var desktop by mutableStateOf(desktop)
        private set

    private var leaveFullScreen: WebChromeClient.CustomViewCallback? = null
    private var released = false
    private var phoneAgent = ""

    val view: WebView? = runCatching { build() }.getOrNull()

    init {
        val site = view
        val ready = site != null && runCatching {
            WebProfiles.prepare(context, site, ActiveProfile.id) {
                if (released) return@prepare
                WebProfiles.cookies(site).setAcceptThirdPartyCookies(site, true)
                open(start)
            }
        }.isSuccess
        if (!ready) { failed = true; broken = true }
    }

    fun open(address: String) {
        if (WebGuard.holds(context, address) { load(address) }) return
        load(address)
    }

    private fun load(address: String) {
        if (released) return
        failed = false
        loading = true
        this.address = address
        view?.loadUrl(address)
    }

    fun reload() = open(address)

    fun useDesktop(on: Boolean) {
        desktop = on
        view?.let { dress(it.settings) }
        reload()
    }

    /** Back in the site; false when there is nothing before this. */
    fun back(): Boolean {
        val view = view ?: return false
        if (fullScreen != null) { leaveFullScreen?.onCustomViewHidden(); return true }
        if (failed || !view.canGoBack()) return false
        view.goBack()
        return true
    }

    /** Allows [resources] out of what [asking] asks for; none is a no. */
    fun answer(resources: List<String>) {
        val request = asking ?: return
        asking = null
        if (resources.isEmpty()) return request.deny()
        calling = true
        request.grant(resources.toTypedArray())
    }

    fun playPause() = run("(function(){var a=[].slice.call(document.querySelectorAll('video,audio'));var p=a.filter(function(m){return !m.paused});if(p.length)p.forEach(function(m){m.pause()});else if(a.length)a[0].play()})()")

    fun pause() = run("document.querySelectorAll('video,audio').forEach(function(m){m.pause()})")

    /** The app went away: nothing plays on unseen. */
    fun suspend() {
        pause()
        view?.let { it.onPause(); WebProfiles.cookies(it).flush() }
    }

    fun resume() { view?.onResume() }

    fun release() {
        if (released) return
        answer(emptyList())
        released = true
        view?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
    }

    private fun run(script: String) {
        if (!released) view?.evaluateJavascript(script, null)
    }

    /** A TV has room for the site made for computers; web views ask for the phone's by default. */
    private fun dress(settings: WebSettings) {
        settings.userAgentString = if (desktop) desktopAgent(phoneAgent) else phoneAgent
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
        val now = WebSettingsCompat.getUserAgentMetadata(settings)
        WebSettingsCompat.setUserAgentMetadata(
            settings, UserAgentMetadata.Builder(now).setMobile(!desktop).setPlatform(if (desktop) "Linux" else "Android").build()
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun build(): WebView = SiteView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        phoneAgent = settings.userAgentString.orEmpty()
        dress(settings)
        setDownloadListener { _, _, _, _, _ ->
            Toast.makeText(context, context.withAppLocale().getString(R.string.web_no_downloads), Toast.LENGTH_LONG).show()
        }
        webViewClient = Client()
        webChromeClient = Chrome()
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            // Links that open an app instead. Many sites do that by themselves.
            if (request.url.scheme?.lowercase() !in WEB) return true
            return request.isForMainFrame && WebGuard.holds(context, request.url.toString()) { load(request.url.toString()) }
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            // A site that got here another way, such as with a form.
            if (WebGuard.holds(context, url) { load(url) }) { loading = false; return view.stopLoading() }
            failed = false
            loading = true
            address = url
        }

        override fun onPageCommitVisible(view: WebView, url: String) { loading = false }
        override fun onPageFinished(view: WebView, url: String) { loading = false }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) { address = url }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) { failed = true; loading = false }
        }

        // Without this, Android ends the whole app when the page runs out of memory.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            asking = null
            fullScreen = null
            loading = false
            failed = true
            broken = true
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onReceivedTitle(view: WebView, title: String?) { this@WebPage.title = title.orEmpty() }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (fullScreen != null) return callback.onCustomViewHidden()
            leaveFullScreen = callback
            fullScreen = view
        }

        override fun onHideCustomView() {
            fullScreen = null
            leaveFullScreen = null
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            val wanted = request.resources.toSet()
            when {
                wanted.any { it in CAPTURE } -> { asking?.deny(); asking = request }
                // Protected music and video, as every browser on Android plays them.
                PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID in wanted -> request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
                else -> request.deny()
            }
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest) { if (asking === request) asking = null }

        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) = callback.invoke(origin, false, false)
    }

    companion object {
        val CAPTURE = listOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE, PermissionRequest.RESOURCE_AUDIO_CAPTURE)
        private val WEB = listOf("http", "https")
    }
}

/** What Chrome on a computer calls itself, in the version of the web view that calls itself [phone]. */
internal fun desktopAgent(phone: String): String {
    val version = Regex("""Chrome/(\d+)""").find(phone)?.groupValues?.get(1) ?: return phone
    return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version.0.0.0 Safari/537.36"
}

/** The name for a site's shortcut: its page's, or else its address. */
internal fun siteName(title: String, address: String): String = title.trim().ifEmpty { hostOf(address) }.take(MOST_NAME)

private const val MOST_NAME = 40
