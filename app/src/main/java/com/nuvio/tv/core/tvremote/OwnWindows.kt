package com.nuvio.tv.core.tvremote

import android.os.Build
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.view.KeyEvent
import android.view.inspector.WindowInspector

/** This app's own windows (a page, or a pop-up over it): the only ones Android lets it press keys in. */
internal object OwnWindows {
    /** The window that has the highlight, null while another app is in front. Main thread. */
    fun focused(): View? = all().lastOrNull { it.hasWindowFocus() }

    private fun all(): List<View> =
        if (Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews() else runCatching { listedByOldAndroid() }.getOrDefault(emptyList())

    /** Before Android 10 the same list has no public name; those versions don't close this way off. */
    @Suppress("PrivateApi")
    private fun listedByOldAndroid(): List<View> {
        val type = Class.forName("android.view.WindowManagerGlobal")
        val windows = type.getMethod("getInstance").invoke(null)
        val names = type.getMethod("getViewRootNames").invoke(windows) as Array<*>
        val view = type.getMethod("getRootView", String::class.java)
        return names.mapNotNull { view.invoke(windows, it) as? View }
    }

    /** Presses a key as an on-screen keyboard would: it takes the whole way a remote's key takes in this app. */
    fun press(window: View, event: KeyEvent) {
        window.context.getSystemService(InputMethodManager::class.java)?.dispatchKeyEventFromInputMethod(window, event)
    }
}
