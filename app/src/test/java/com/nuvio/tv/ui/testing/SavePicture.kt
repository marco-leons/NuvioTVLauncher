package com.nuvio.tv.ui.testing

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import java.io.File

/** Writes what is on screen (the newest window) to the folder in the TABLET_SHOTS variable, for looking at; nothing without it. */
fun ComposeTestRule.savePicture(name: String) {
    val folder = System.getenv("TABLET_SHOTS") ?: return
    val view = (onAllNodes(isRoot()).fetchSemanticsNodes().last().root as ViewRootForTest).view
    runOnUiThread {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
