package nl.lrvdlinden.tunr.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.withTimeoutOrNull
import nl.lrvdlinden.tunr.data.IconMap
import nl.lrvdlinden.tunr.data.LogoLook
import nl.lrvdlinden.tunr.data.LogoSources
import nl.lrvdlinden.tunr.data.Station

/** Afbeeldingen voor de widgets (RemoteViews: bitmaps), via Coil met dezelfde caches als de app. */
object WidgetImages {

    /** Vierkante bitmap van [px] uit een URL; kleine logo's gecentreerd op hun eigen achtergrond (zoals StationArt) */
    suspend fun square(context: Context, url: String?, px: Int): Bitmap? {
        val u = url?.takeIf { it.startsWith("http") } ?: return null
        return withTimeoutOrNull(8_000) {
            runCatching {
                val req = ImageRequest.Builder(context).data(u).allowHardware(false).size(px).build()
                val result = context.imageLoader.execute(req) as? SuccessResult ?: return@runCatching null
                val src = (result.drawable as? BitmapDrawable)?.bitmap ?: result.drawable.toBitmap()
                fit(u, src, px)
            }.getOrNull()
        }
    }

    /** Logo van een zender: eerst de icoontabellen (kort wachten), dan de beste bekende bron */
    suspend fun stationLogo(context: Context, s: Station, px: Int): Bitmap? {
        withTimeoutOrNull(4_000) { runCatching { IconMap.ensureFor(listOf(s)) } }
        val candidates = (listOfNotNull(LogoSources.best(s)) + LogoSources.candidates(s)).distinct()
            .filter { !LogoSources.isFailed(it) }.take(3)
        for (c in candidates) {
            val b = square(context, c, px)
            if (b != null && b.width >= 8) return b
        }
        return null
    }

    private fun fit(url: String, src: Bitmap, px: Int): Bitmap {
        val side = maxOf(src.width, src.height)
        val out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        if (side >= px * 0.6f) {
            // groot: vullen (bijsnijden tot vierkant)
            val crop = minOf(src.width, src.height)
            val l = (src.width - crop) / 2
            val t = (src.height - crop) / 2
            canvas.drawBitmap(src, Rect(l, t, l + crop, t + crop), Rect(0, 0, px, px), paint)
        } else {
            // klein: effen achtergrond uit het logo, logo gecentreerd (max. 2× en max. 62 %)
            val look = runCatching { LogoLook.of(url, src) }.getOrNull()
            canvas.drawColor(look?.background ?: Color.rgb(0x16, 0x16, 0x1A))
            val target = minOf(side * 2f, px * 0.62f)
            val scale = target / side
            val w = src.width * scale
            val h = src.height * scale
            val l = (px - w) / 2f
            val t = (px - h) / 2f
            canvas.drawBitmap(src, null, android.graphics.RectF(l, t, l + w, t + h), paint)
        }
        return out
    }
}
