package nl.lrvdlinden.tunr.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import nl.lrvdlinden.tunr.MainActivity
import nl.lrvdlinden.tunr.R

/** Kleuren van de widgets (huisstijl Tunr, altijd donker) */
internal object WidgetColors {
    val text = ColorProvider(Color.White)
    val secondary = ColorProvider(Color(0xFFA8A8B3))
    val accent = ColorProvider(Color(0xFFFF5A1F))
}

/**
 * Widget "Nu speelt" (telefoon/tablet): logo of albumhoes, zender, "Titel - Artiest" en vorige · afspelen/pauze ·
 * volgende. Gegevens uit [WidgetStore] (werkt ook als de app gesloten is).
 */
class NowPlayingWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = WidgetStore.current(context)
        val px = 192
        val art: Bitmap? = when {
            snap == null -> null
            snap.art != null -> WidgetImages.square(context, snap.art, px)
                ?: snap.station?.let { WidgetImages.stationLogo(context, it, px) }
            snap.station != null -> WidgetImages.stationLogo(context, snap.station, px)
            else -> null
        }
        provideContent { Content(context, snap, art) }
    }

    @Composable
    private fun Content(context: Context, snap: WidgetNowPlaying?, art: Bitmap?) {
        Row(
            GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_bg)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val artModifier = GlanceModifier.size(76.dp).cornerRadius(14.dp).clickable(actionStartActivity<MainActivity>())
            if (art != null) {
                Image(ImageProvider(art), contentDescription = null, modifier = artModifier)
            } else {
                Box(artModifier.background(ImageProvider(R.drawable.widget_tile_bg)), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(R.drawable.tunr_symbol), contentDescription = null, modifier = GlanceModifier.size(40.dp))
                }
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(
                    snap?.title?.ifBlank { null } ?: context.getString(R.string.app_name),
                    style = TextStyle(color = WidgetColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>()),
                )
                Text(
                    snap?.subtitle?.ifBlank { null } ?: context.getString(R.string.widget_tap_to_play),
                    style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        ImageProvider(R.drawable.ic_widget_prev), context.getString(R.string.previous_station),
                        GlanceModifier.size(36.dp).padding(6.dp).clickable(actionRunCallback<PreviousAction>()),
                    )
                    Spacer(GlanceModifier.width(10.dp))
                    Box(
                        GlanceModifier.size(42.dp).background(ImageProvider(R.drawable.widget_play_bg))
                            .clickable(actionRunCallback<TogglePlayAction>()),
                        contentAlignment = Alignment.Center,
                    ) {
                        val playing = snap?.playing == true
                        Image(
                            ImageProvider(if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play),
                            context.getString(if (playing) R.string.pause else R.string.play),
                            GlanceModifier.size(24.dp),
                        )
                    }
                    Spacer(GlanceModifier.width(10.dp))
                    Image(
                        ImageProvider(R.drawable.ic_widget_next), context.getString(R.string.next_station),
                        GlanceModifier.size(36.dp).padding(6.dp).clickable(actionRunCallback<NextAction>()),
                    )
                }
            }
        }
    }
}

class NowPlayingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NowPlayingWidget()
}
