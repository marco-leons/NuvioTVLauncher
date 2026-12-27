package com.nuvio.tv.youtube.twitch

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nuvio.tv.R
import com.nuvio.tv.core.util.withAppLocale
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

/**
 * The site Twitch's player is told it is on. Twitch only plays inside a page with an https address and checks this name;
 * nothing is loaded from it.
 */
private const val PARENT = "marco-leons.github.io"

/** A picture quality Twitch offers for the stream. */
@Serializable
internal data class TwitchQuality(val id: String, val name: String)

@Serializable
private data class PlayerFacts(val muted: Boolean = false, val quality: String = "", val qualities: List<TwitchQuality> = emptyList())

/**
 * Twitch's own web player on [login]'s live stream, with the channel's chat beside it when asked. Everything is asked of
 * the player through Twitch's Embed API; its picture, ads and buttons are Twitch's and are never covered or changed.
 *
 * Main thread only. [view] is null when this device has no WebView. Call [release] when done with it.
 */
internal class TwitchPlayer(context: Context, login: String) {
    /** Playing right now; false while paused, and once the stream has ended. */
    var playing by mutableStateOf(false)
        private set
    var muted by mutableStateOf(false)
        private set
    var quality by mutableStateOf("")
        private set
    var qualities by mutableStateOf<List<TwitchQuality>>(emptyList())
        private set

    /** Twitch's player is up (its own picture and messages show from here on). */
    var ready by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private var pageUp = false
    private var chat = false
    private var pausedByUser = false
    private var released = false

    val view: WebView? = runCatching { build(context) }.getOrNull()

    init {
        val name = login.lowercase().filter { it.isLetterOrDigit() || it == '_' }
        if (view == null) failed = true
        else view.loadDataWithBaseURL("https://$PARENT/", twitchPage(name, PARENT), "text/html", "utf-8", null)
        main.postDelayed({ if (!ready) failed = true }, START_TIMEOUT_MS)
    }

    fun play() {
        pausedByUser = false
        run("player.play()")
    }

    fun pause() {
        pausedByUser = true
        run("player.pause()")
    }

    fun mute(on: Boolean) {
        muted = on
        run("player.setMuted($on)")
    }

    fun pick(quality: TwitchQuality) {
        this.quality = quality.id
        run("player.setQuality(${TwitchJson.encodeToString(quality.id)})")
    }

    /** Shows the chat beside the video, or takes it away. */
    fun showChat(on: Boolean) {
        chat = on
        run("chat($on)")
    }

    /** The app went away: nothing plays on unseen. */
    fun suspend() {
        run("player.pause()")
        view?.onPause()
    }

    /** The app is back. */
    fun resume() {
        view?.onResume()
        if (!pausedByUser) run("player.play()")
    }

    /** Presses at [x], [y] (pixels in [view]): how a remote reaches Twitch's own buttons. */
    fun tap(x: Float, y: Float) { view?.press(x, y) }

    fun release() {
        if (released) return
        released = true
        main.removeCallbacksAndMessages(null)
        playing = false
        view?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.destroy()
        }
    }

    private fun run(script: String) {
        if (pageUp && !released) view?.evaluateJavascript(script, null)
    }

    private fun heard(event: String, facts: String) {
        if (released) return
        when (event) {
            "page" -> {
                pageUp = true
                showChat(chat)
            }
            "ready" -> ready = true
            "playing" -> { ready = true; playing = true }
            "pause", "ended", "offline" -> playing = false
            "failed" -> failed = true
        }
        if (facts.isNotEmpty()) runCatching { TwitchJson.decodeFromString<PlayerFacts>(facts) }.getOrNull()?.let {
            muted = it.muted
            quality = it.quality
            qualities = it.qualities
        }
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
        // Twitch remembers in them that a content warning was accepted.
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        addJavascriptInterface(Ears(), "NuvioTwitch")
        webViewClient = object : WebViewClient() {
            // Links in the player and the chat would replace the player's page.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame

            // Without this, Android ends the whole app when the page runs out of memory.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                pageUp = false
                playing = false
                ready = false
                failed = true
                return true
            }
        }
    }

    /** What the page reports. Any frame can call it, so it only ever changes what the buttons show. */
    private inner class Ears {
        @JavascriptInterface
        fun event(name: String, facts: String) {
            main.post { heard(name, facts) }
        }
    }

    private companion object {
        const val START_TIMEOUT_MS = 25_000L
    }
}

private const val TAP_MS = 60L

/** Presses at [x], [y] (pixels in the page), as a finger would. */
internal fun WebView.press(x: Float, y: Float) {
    val now = SystemClock.uptimeMillis()
    for ((action, at) in listOf(MotionEvent.ACTION_DOWN to now, MotionEvent.ACTION_UP to now + TAP_MS)) {
        val event = MotionEvent.obtain(now, at, action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        dispatchTouchEvent(event)
        event.recycle()
    }
}

/**
 * The page the player is in: the video, and the chat in a column of its own beside it. The video keeps the 400 pixels
 * of width Twitch asks for.
 */
internal fun twitchPage(login: String, parent: String): String = """
<!DOCTYPE html>
<html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<style>
html,body{margin:0;height:100%;background:#000;overflow:hidden}
body{display:flex}
#video{flex:1;min-width:400px;height:100%}
#video iframe{display:block;border:0}
#chat{border:0;height:100%;width:340px;max-width:calc(100vw - 400px)}
</style></head><body><div id="video"></div>
<script src="https://player.twitch.tv/js/embed/v1.js" onerror="NuvioTwitch.event('failed','')"></script>
<script>
var player;
function say(name){
  var facts="";
  try{
    facts=JSON.stringify({muted:player.getMuted(),quality:player.getQuality()||"",
      qualities:(player.getQualities()||[]).map(function(q){return{id:q.group,name:q.name}})});
  }catch(e){}
  NuvioTwitch.event(name,facts);
}
function chat(on){
  var frame=document.getElementById("chat");
  if(on&&!frame){
    frame=document.createElement("iframe");
    frame.id="chat";
    frame.src="https://www.twitch.tv/embed/$login/chat?parent=$parent&darkpopout";
    document.body.appendChild(frame);
  }else if(!on&&frame){frame.remove()}
}
if(window.Twitch){
  player=new Twitch.Player("video",{channel:"$login",width:"100%",height:"100%",parent:["$parent"],autoplay:true,muted:false});
  [["READY","ready"],["PLAYING","playing"],["PLAY","play"],["PAUSE","pause"],["ENDED","ended"],["OFFLINE","offline"],["ONLINE","online"]]
    .forEach(function(e){player.addEventListener(Twitch.Player[e[0]],function(){say(e[1])})});
  NuvioTwitch.event("page","");
}
</script></body></html>
""".trimIndent()

/** Opens [login]'s stream in the Twitch app, or says it isn't installed. */
internal fun openTwitchApp(context: Context, login: String) {
    val packages = context.packageManager
    val opened = listOfNotNull(
        Intent(Intent.ACTION_VIEW, Uri.parse("twitch://stream/$login")),
        // The TV app doesn't take links on every device; it can at least be opened.
        TWITCH_APPS.firstNotNullOfOrNull { packages.getLeanbackLaunchIntentForPackage(it) ?: packages.getLaunchIntentForPackage(it) }
    ).any { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    if (!opened) Toast.makeText(context, context.withAppLocale().getString(R.string.nutube_twitch_no_app), Toast.LENGTH_LONG).show()
}

private val TWITCH_APPS = listOf("tv.twitch.android.app", "tv.twitch.starshot64.app")
