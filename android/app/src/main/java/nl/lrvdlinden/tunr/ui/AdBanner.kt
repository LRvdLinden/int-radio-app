package nl.lrvdlinden.tunr.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import nl.lrvdlinden.tunr.Device
import nl.lrvdlinden.tunr.R
import nl.lrvdlinden.tunr.data.Ads

/**
 * Banner van een advertentieplek ("discover", "player", "library"): afbeelding in de verhouding van de plek
 * (bijgesneden), label "Advertentie", tik = link openen in de browser. GIF en bewegende WebP spelen af (coil-gif).
 * Geen advertentie (of tv) = niets.
 */
@Composable
fun AdBanner(spot: String, modifier: Modifier = Modifier) {
    if (Device.isTV || ScreenshotMode.isActive) return
    val picks by Ads.picks.collectAsState()
    val ad = picks[spot] ?: return
    androidx.compose.runtime.LaunchedEffect(ad.id) { Ads.recordView(ad) }
    val context = LocalContext.current
    val label = stringResource(R.string.ad_label)
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .widthIn(max = 900.dp)
            .fillMaxWidth()
            .aspectRatio(ad.ratio)
            .clip(shape)
            .background(T.surface)
            .border(1.dp, T.stroke, shape)
            .clickable(role = Role.Button) {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ad.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) { }
            }
            .semantics { contentDescription = if (ad.title.isBlank()) label else "$label: ${ad.title}" }
    ) {
        AsyncImage(model = ad.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Text(
            label,
            color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(5.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
