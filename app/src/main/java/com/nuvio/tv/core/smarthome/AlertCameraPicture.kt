package com.nuvio.tv.core.smarthome

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import com.nuvio.tv.cameras.Camera
import com.nuvio.tv.cameras.CameraPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** [camera]'s live picture for the pop-up of an alert, where the picture-in-picture window can't show it. Plain views, as in the rest of the pop-up. */
internal class AlertCameraPicture(context: Context, camera: Camera) {
    private val scope: CoroutineScope = MainScope()
    private val player = CameraPlayer(context.applicationContext, camera, light = true, scope)
    private val width = (WIDTH_DP * context.resources.displayMetrics.density).toInt()
    private val height = width * 9 / 16
    private val texture = TextureView(context)
    val view: View = FrameLayout(context).apply {
        setBackgroundColor(Color.BLACK)
        minimumWidth = width
        minimumHeight = height
        addView(texture, FrameLayout.LayoutParams(width, height, Gravity.CENTER))
    }

    init {
        player.player.setVideoTextureView(texture)
        player.start()
        scope.launch {
            player.shape.collect { shape ->
                texture.layoutParams = FrameLayout.LayoutParams(minOf(width, (height * shape).toInt()), minOf(height, (width / shape).toInt()), Gravity.CENTER)
            }
        }
        // Out of reach: the words are enough.
        scope.launch { player.state.collect { if (it == CameraPlayer.State.FAILED) view.visibility = View.GONE } }
    }

    fun release() {
        scope.cancel()
        player.release()
    }

    private companion object {
        const val WIDTH_DP = 320
    }
}
