package nl.lrvdlinden.tunr.ui

import android.view.ContextThemeWrapper
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory
import nl.lrvdlinden.tunr.Device
import nl.lrvdlinden.tunr.R
import nl.lrvdlinden.tunr.cast.CastSupport

/**
 * Cast-knop (Chromecast) in de speler: de standaard MediaRouteButton met de apparatenkiezer van Google. Niet op
 * Android TV en niet zonder Google Play-services (dan niets).
 */
@Composable
fun CastButton(modifier: Modifier = Modifier) {
    if (Device.isTV) return
    val context = LocalContext.current
    val available = remember { CastSupport.isAvailable(context) }
    if (!available) return
    AndroidView(
        modifier = modifier.size(44.dp),
        factory = { ctx ->
            MediaRouteButton(ContextThemeWrapper(ctx, R.style.Theme_Tunr_Cast)).apply {
                runCatching { CastButtonFactory.setUpMediaRouteButton(ctx.applicationContext, this) }
                contentDescription = ctx.getString(R.string.cast)
            }
        }
    )
}
