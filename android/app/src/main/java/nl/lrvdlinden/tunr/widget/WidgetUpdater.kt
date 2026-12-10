package nl.lrvdlinden.tunr.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import nl.lrvdlinden.tunr.AppScope
import nl.lrvdlinden.tunr.data.Library

/** Widgets bijwerken: "Nu speelt" vanuit PlaybackService, "Favorieten" bij elke wijziging van de favorieten. */
object WidgetUpdater {
    private var watching = false

    /** Nieuwe toestand van de speler bewaren en de widget "Nu speelt" opnieuw tekenen (alleen bij een verschil) */
    suspend fun nowPlaying(context: Context, value: WidgetNowPlaying) {
        val app = context.applicationContext
        if (WidgetStore.read(app) == value.copy(episode = value.episode?.copy(description = "", shortDescription = ""))) return
        WidgetStore.write(app, value)
        runCatching { NowPlayingWidget().updateAll(app) }
    }

    /** Eén keer per proces: favorieten volgen (TunrApp) */
    @OptIn(FlowPreview::class)
    fun watchFavorites(context: Context) {
        if (watching) return
        watching = true
        val app = context.applicationContext
        AppScope.launch {
            Library.favorites.map { list -> list.take(8).map { it.uuid to it.displayName } }
                .distinctUntilChanged().drop(1).debounce(600)
                .collect { runCatching { FavoritesWidget().updateAll(app) } }
        }
    }
}
