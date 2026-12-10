package nl.lrvdlinden.tunr.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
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
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import nl.lrvdlinden.tunr.MainActivity
import nl.lrvdlinden.tunr.R
import nl.lrvdlinden.tunr.data.Library
import nl.lrvdlinden.tunr.data.Station

/**
 * Widget "Favorieten" (telefoon/tablet): raster met de eerste 4 (één rij) of 8 (twee rijen, als de widget hoog
 * genoeg is) favorieten. Tik = afspelen (de app opent alleen als het anders niet lukt).
 */
class FavoritesWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Library.init(context)
        val favorites = Library.favorites.value.take(8)
        val logos: Map<String, Bitmap?> = coroutineScope {
            favorites.map { s -> async { s.uuid to WidgetImages.stationLogo(context, s, 144) } }.awaitAll().toMap()
        }
        provideContent { Content(context, favorites, logos) }
    }

    @Composable
    private fun Content(context: Context, favorites: List<Station>, logos: Map<String, Bitmap?>) {
        val rows = if (LocalSize.current.height >= LARGE.height) 2 else 1
        Column(GlanceModifier.fillMaxSize().background(ImageProvider(R.drawable.widget_bg)).padding(12.dp)) {
            Row(
                GlanceModifier.fillMaxWidth().clickable(actionStartActivity<MainActivity>()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    context.getString(R.string.tab_favorites),
                    style = TextStyle(color = WidgetColors.text, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.defaultWeight(),
                    maxLines = 1,
                )
                Text(context.getString(R.string.app_name),
                    style = TextStyle(color = WidgetColors.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(GlanceModifier.height(8.dp))
            if (favorites.isEmpty()) {
                Box(GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()), contentAlignment = Alignment.Center) {
                    Text(context.getString(R.string.widget_no_favorites),
                        style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp, textAlign = TextAlign.Center))
                }
                return@Column
            }
            favorites.take(rows * 4).chunked(4).forEachIndexed { i, row ->
                if (i > 0) Spacer(GlanceModifier.height(8.dp))
                Row(GlanceModifier.fillMaxWidth()) {
                    row.forEach { s -> Tile(s, logos[s.uuid]) }
                    // lege plekken, zodat de tegels even breed blijven
                    repeat(4 - row.size) { Box(GlanceModifier.defaultWeight()) {} }
                }
            }
        }
    }

    @Composable
    private fun RowScope.Tile(s: Station, logo: Bitmap?) {
        Column(
            GlanceModifier.defaultWeight().padding(horizontal = 3.dp)
                .clickable(actionRunCallback<PlayFavoriteAction>(actionParametersOf(PlayFavoriteAction.KEY_UUID to s.uuid))),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val m = GlanceModifier.size(52.dp).cornerRadius(12.dp)
            if (logo != null) {
                Image(ImageProvider(logo), contentDescription = s.displayName, modifier = m)
            } else {
                Box(m.background(ImageProvider(R.drawable.widget_tile_bg)), contentAlignment = Alignment.Center) {
                    Text(monogram(s.displayName), style = TextStyle(color = WidgetColors.text, fontSize = 18.sp, fontWeight = FontWeight.Bold))
                }
            }
            Spacer(GlanceModifier.height(4.dp))
            Text(s.displayName, style = TextStyle(color = WidgetColors.text, fontSize = 11.sp, textAlign = TextAlign.Center), maxLines = 1)
        }
    }

    private fun monogram(name: String): String =
        name.split(' ', '-', '.', '_').filter { it.isNotBlank() && it[0].isLetterOrDigit() }
            .take(2).joinToString("") { it.first().uppercase() }.ifEmpty { name.take(1).uppercase() }

    companion object {
        private val SMALL = DpSize(250.dp, 110.dp)
        private val LARGE = DpSize(250.dp, 180.dp)
    }
}

class FavoritesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FavoritesWidget()
}
