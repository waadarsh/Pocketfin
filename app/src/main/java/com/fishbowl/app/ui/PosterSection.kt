package com.fishbowl.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.carousel.HorizontalUncontainedCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import com.fishbowl.app.JellyfinLinks

data class Poster(
    val id: String,
    val serverId: String,
    val title: String,
    val subtitle: String,
    val image: Bitmap?,
)

/** The recently added movies and episodes. Draws nothing while there are none. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PosterSection(posters: List<Poster>, openable: Boolean, modifier: Modifier = Modifier) {
    if (posters.isEmpty()) return
    val context = LocalContext.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Dimens.s)) {
        Text("Recently added", style = MaterialTheme.typography.titleMediumEmphasized)
        HorizontalUncontainedCarousel(
            state = rememberCarouselState { posters.size },
            itemWidth = Dimens.posterWidth,
            modifier = Modifier.fillMaxWidth().height(Dimens.posterHeight),
            itemSpacing = Dimens.s,
        ) { index ->
            // The list can shrink a frame before the carousel hears of it
            val poster = posters.getOrNull(index) ?: return@HorizontalUncontainedCarousel
            PosterCard(
                poster,
                Modifier.maskClip(MaterialTheme.shapes.extraLarge)
                    // An item opens in the web client, so without it the poster only shows
                    .clickable(enabled = openable, onClickLabel = "Open in Jellyfin") {
                        JellyfinLinks.openItem(context, poster.id, poster.serverId)
                    },
            )
        }
    }
}

@Composable
private fun PosterCard(poster: Poster, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val picture = remember(poster.image) { poster.image?.asImageBitmap() }
    Box(
        modifier.fillMaxSize().background(scheme.surfaceContainerHighest),
        contentAlignment = Alignment.BottomStart,
    ) {
        if (picture != null) {
            // The words below say which title this is
            Image(picture, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        // Over a picture the words need a dark ground, whatever the theme
        val words = if (picture != null) Color.White else scheme.onSurface
        val ground = if (picture != null) {
            Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
        } else {
            Modifier
        }
        Column(Modifier.fillMaxWidth().then(ground).padding(Dimens.m)) {
            Text(
                poster.title, style = MaterialTheme.typography.labelLarge, color = words,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (poster.subtitle.isNotEmpty()) {
                Text(
                    poster.subtitle, style = MaterialTheme.typography.labelSmall, color = words,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
