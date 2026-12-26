package com.nuvio.tv.ui.screens.ambient

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.theme.NuvioTheme

/** A painting's colours without its lines: made tiny, then doubled again and again, which leaves no edges. */
internal fun paintingGlow(picture: Bitmap): Bitmap {
    var glow = Bitmap.createScaledBitmap(picture, 8, 5, true)
    repeat(5) { glow = Bitmap.createScaledBitmap(glow, glow.width * 2, glow.height * 2, true) }
    return glow
}

/** A painting shown whole on a wall in its own colours ([glow]), with its name and who made it below. */
@Composable
internal fun PaintingSlide(
    title: String,
    painter: String,
    picture: ImageBitmap,
    glow: ImageBitmap?,
    pictureAlpha: () -> Float,
    textAlpha: () -> Float,
    motion: GraphicsLayerScope.() -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        glow?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.High, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = pictureAlpha() * 0.3f })
        }
        Image(
            picture,
            contentDescription = title,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 36.dp, end = 36.dp, top = 28.dp, bottom = 84.dp) // Room for the picture to move, and for the text
                .graphicsLayer { alpha = pictureAlpha(); motion() }
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = NuvioTheme.spacing.xxxl).padding(bottom = 22.dp).graphicsLayer { alpha = textAlpha() } // Inside what a TV may crop
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(shadow = TextShadow), color = Color.White, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis) // theme-check: ok: on a picture
            Text(painter, style = MaterialTheme.typography.labelLarge.copy(shadow = TextShadow), color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis) // theme-check: ok: on a picture
        }
    }
}
