package nl.lrvdlinden.tunr.widget

import android.content.Context
import kotlinx.serialization.Serializable
import nl.lrvdlinden.tunr.data.Episode
import nl.lrvdlinden.tunr.data.Http
import nl.lrvdlinden.tunr.data.Library
import nl.lrvdlinden.tunr.data.Station

/**
 * Wat de widget "Nu speelt" toont: bijgehouden door PlaybackService (bij elke wijziging in de speler) en bewaard in
 * SharedPreferences, zodat de widget ook klopt als de app en de dienst gesloten zijn.
 */
@Serializable
data class WidgetNowPlaying(
    val station: Station? = null,
    val episode: Episode? = null,
    /** Zendernaam (of podcastnaam) */
    val title: String = "",
    /** "Titel - Artiest" (of de genres / de aflevering) */
    val subtitle: String = "",
    /** Albumhoes of zenderlogo (https) */
    val art: String? = null,
    val playing: Boolean = false,
)

object WidgetStore {
    private const val PREFS = "tunr_widget"
    private const val KEY_NOW = "now_playing"

    fun read(context: Context): WidgetNowPlaying? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NOW, null) ?: return null
        return runCatching { Http.json.decodeFromString(WidgetNowPlaying.serializer(), raw) }.getOrNull()
    }

    fun write(context: Context, value: WidgetNowPlaying) {
        val slim = value.copy(episode = value.episode?.copy(description = "", shortDescription = ""))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_NOW, Http.json.encodeToString(WidgetNowPlaying.serializer(), slim)).apply()
    }

    /** Wat de widget toont: het bewaarde, anders de laatst gespeelde zender (gepauzeerd) */
    fun current(context: Context): WidgetNowPlaying? {
        read(context)?.let { return it }
        Library.init(context)
        val last = Library.lastStation ?: return null
        return WidgetNowPlaying(station = last, title = last.displayName, subtitle = last.genresLine, playing = false)
    }
}
