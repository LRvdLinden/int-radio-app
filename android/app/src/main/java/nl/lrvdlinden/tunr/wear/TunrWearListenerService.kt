package nl.lrvdlinden.tunr.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.launch
import nl.lrvdlinden.tunr.AppScope

/** Ontvangt opdrachten van de Wear OS-app (pad `/tunr/cmd`, zie [WearSync]); ook als de telefoon-app niet open is. */
class TunrWearListenerService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WearSync.PATH_CMD) return
        val data = event.data ?: return
        val ctx = applicationContext
        AppScope.launch { runCatching { WearSync.handle(ctx, data) } }
    }
}
