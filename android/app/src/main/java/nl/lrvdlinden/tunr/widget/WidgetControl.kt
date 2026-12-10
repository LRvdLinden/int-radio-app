package nl.lrvdlinden.tunr.widget

import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import nl.lrvdlinden.tunr.MainActivity
import nl.lrvdlinden.tunr.data.Library
import nl.lrvdlinden.tunr.player.RadioController

/**
 * Bediening vanuit de widgets: via de MediaController van de app (ook als de app gesloten is: dan start de dienst).
 * Lege speler (app was gesloten): de laatst gespeelde zender/aflevering weer starten. Lukt verbinden niet, dan de
 * app openen (met de gekozen favoriet, die daar gaat spelen).
 */
object WidgetControl {
    const val EXTRA_PLAY_UUID = "tunr_widget_play"

    suspend fun togglePlay(context: Context) = withContext(Dispatchers.Main) {
        RadioController.awaitConnected(context) ?: return@withContext openApp(context)
        if (RadioController.hasItems) RadioController.togglePlay() else resumeLast(context)
    }

    suspend fun step(context: Context, dir: Int) = withContext(Dispatchers.Main) {
        RadioController.awaitConnected(context) ?: return@withContext openApp(context)
        when {
            !RadioController.hasItems -> resumeLast(context)
            dir > 0 -> RadioController.next()
            else -> RadioController.previous()
        }
    }

    suspend fun playFavorite(context: Context, uuid: String) = withContext(Dispatchers.Main) {
        Library.init(context)
        val favorites = Library.favorites.value
        val s = favorites.firstOrNull { it.uuid == uuid } ?: return@withContext openApp(context)
        RadioController.awaitConnected(context) ?: return@withContext openApp(context, uuid)
        RadioController.play(s, favorites)
    }

    private fun resumeLast(context: Context) {
        val snap = WidgetStore.current(context)
        val ep = snap?.episode
        val st = snap?.station
        when {
            ep != null -> RadioController.playEpisode(ep)
            st != null -> {
                val favorites = Library.favorites.value
                val queue = if (favorites.any { it.uuid == st.uuid }) favorites else Library.recents.value.ifEmpty { listOf(st) }
                RadioController.play(st, queue)
            }
            else -> openApp(context)
        }
    }

    fun openApp(context: Context, playUuid: String? = null) {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (playUuid != null) intent.putExtra(EXTRA_PLAY_UUID, playUuid)
        runCatching { context.startActivity(intent) }
    }
}

class TogglePlayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        WidgetControl.togglePlay(context)
}

class NextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        WidgetControl.step(context, +1)
}

class PreviousAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) =
        WidgetControl.step(context, -1)
}

class PlayFavoriteAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val uuid = parameters[KEY_UUID] ?: return
        WidgetControl.playFavorite(context, uuid)
    }

    companion object {
        val KEY_UUID = ActionParameters.Key<String>("uuid")
    }
}
