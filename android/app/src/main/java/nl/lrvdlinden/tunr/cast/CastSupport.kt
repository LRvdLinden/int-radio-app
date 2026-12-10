@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package nl.lrvdlinden.tunr.cast

import android.content.Context
import android.net.Uri
import androidx.media3.cast.DefaultMediaItemConverter
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import nl.lrvdlinden.tunr.Device
import nl.lrvdlinden.tunr.player.Extras
import nl.lrvdlinden.tunr.player.isEpisodeId

/** Chromecast (telefoon/tablet; niet op Android TV): CastContext als Google Play-services er zijn. */
object CastSupport {
    @Volatile private var context: CastContext? = null
    @Volatile private var tried = false

    /** CastContext, of null (tv, geen Play-services, of Cast niet beschikbaar). Alleen op de hoofdthread aanroepen. */
    @Suppress("DEPRECATION")
    fun castContext(app: Context): CastContext? {
        if (Device.isTV) return null
        context?.let { return it }
        if (tried) return null
        tried = true
        val ok = runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(app.applicationContext) == ConnectionResult.SUCCESS
        }.getOrDefault(false)
        if (!ok) return null
        context = runCatching { CastContext.getSharedInstance(app.applicationContext) }.getOrNull()
        return context
    }

    fun isAvailable(app: Context): Boolean = castContext(app) != null
}

/**
 * MediaItem → Cast-wachtrij-item. Op de receiver: titel = zender, artiest = "Titel - Artiest" (wat er nu speelt, of
 * de genres), afbeelding = albumhoes of zenderlogo. Afleveringen: titel = aflevering, artiest = podcast. Het mimetype
 * (verplicht voor Cast) wordt uit de URL geraden. Terugvertalen doet de standaard-converter (mediaId en URI blijven).
 */
class TunrMediaItemConverter : MediaItemConverter {
    private val base = DefaultMediaItemConverter()

    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val m = mediaItem.mediaMetadata
        val ex = m.extras
        val episode = isEpisodeId(mediaItem.mediaId)
        val title: CharSequence?
        val artist: CharSequence?
        if (episode) {
            title = m.title
            artist = m.artist
        } else {
            title = m.station ?: m.displayTitle ?: m.title
            val npTitle = ex?.getString(Extras.NP_TITLE)
            val npArtist = ex?.getString(Extras.NP_ARTIST)
            artist = if (!npTitle.isNullOrBlank()) listOfNotNull(npTitle, npArtist?.takeIf { it.isNotBlank() }).joinToString(" - ")
            else ex?.getString(Extras.GENRES)?.takeIf { it.isNotBlank() } ?: m.subtitle
        }
        val art = ex?.getString(Extras.NP_ART)?.takeIf { it.startsWith("http") }?.let { Uri.parse(it) } ?: m.artworkUri
        val uri = mediaItem.localConfiguration?.uri ?: mediaItem.requestMetadata.mediaUri
        val mime = mediaItem.localConfiguration?.mimeType ?: guessMime(uri?.toString().orEmpty())
        val meta = m.buildUpon().setTitle(title).setDisplayTitle(title).setArtist(artist).setArtworkUri(art).build()
        val item = mediaItem.buildUpon().setUri(uri).setMimeType(mime).setMediaMetadata(meta).build()
        return base.toMediaQueueItem(item)
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem = base.toMediaItem(mediaQueueItem)

    private fun guessMime(url: String): String {
        val u = url.lowercase().substringBefore('?')
        return when {
            u.contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            u.endsWith(".aac") || u.endsWith(".aacp") -> MimeTypes.AUDIO_AAC
            u.endsWith(".m4a") || u.endsWith(".mp4") -> MimeTypes.AUDIO_MP4
            u.endsWith(".ogg") || u.endsWith(".oga") -> MimeTypes.AUDIO_OGG
            u.endsWith(".opus") -> MimeTypes.AUDIO_OPUS
            u.endsWith(".flac") -> MimeTypes.AUDIO_FLAC
            else -> MimeTypes.AUDIO_MPEG
        }
    }
}
