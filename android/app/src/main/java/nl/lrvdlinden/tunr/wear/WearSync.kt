package nl.lrvdlinden.tunr.wear

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import nl.lrvdlinden.tunr.AppScope
import nl.lrvdlinden.tunr.Device
import nl.lrvdlinden.tunr.data.Http
import nl.lrvdlinden.tunr.data.Library
import nl.lrvdlinden.tunr.data.Station
import nl.lrvdlinden.tunr.player.RadioController

/**
 * Koppeling met de Wear OS-app (module `android/wear`) via de Wearable Data Layer. Zelfde rol als
 * `apple/Shared/App/WatchLink.swift` voor de Apple Watch.
 *
 * Telefoon → horloge (DataClient, gesynchroniseerde data-items):
 * - `/tunr/library`: `favorites` (JSON-lijst zenders, Radio Browser-sleutels, max. 100), `recents` (max. 25),
 *   `country` (ISO-code), `favoritesStamp` (ms).
 * - `/tunr/state`: `station` (JSON van de zender of ""), `title` (ruwe "Artiest - Titel"), `playing`, `art` (albumhoes),
 *   `stamp` (ms, zodat elke publicatie aankomt).
 *
 * Horloge → telefoon (MessageClient, pad `/tunr/cmd`, JSON `{"cmd": …, "station": {…}, "queue": […]}`):
 * `play` (station + queue), `toggle`, `stop`, `next`, `prev`, `favorite` (station), `state`, `volup`, `voldown`.
 * Afgehandeld door [TunrWearListenerService]. Capability van de telefoon-app: `tunr_phone` (res/values/wear.xml).
 *
 * Niet op tv's en niet zonder Google Play-services.
 */
object WearSync {
    const val PATH_LIBRARY = "/tunr/library"
    const val PATH_STATE = "/tunr/state"
    const val PATH_CMD = "/tunr/cmd"

    private var app: Context? = null
    private var started = false
    private val stations = ListSerializer(Station.serializer())

    private fun available(context: Context): Boolean =
        !Device.isTV && runCatching {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }.getOrDefault(false)

    /** Eén keer per proces (vanuit [WearSyncInitializer]): bij wijzigingen publiceren. */
    @OptIn(FlowPreview::class)
    fun start(context: Context) {
        if (started) return
        val ctx = context.applicationContext
        if (!available(ctx)) return
        started = true
        app = ctx
        AppScope.launch {
            combine(Library.favorites, Library.recents, Library.country) { _, _, _ -> Unit }
                .debounce(500)
                .collect { publishLibrary() }
        }
        AppScope.launch {
            combine(
                RadioController.station, RadioController.isPlaying, RadioController.buffering,
                RadioController.nowPlaying, RadioController.artwork,
            ) { _, _, _, _, _ -> Unit }
                .debounce(300)
                .collect { publishState() }
        }
    }

    fun publishLibrary() {
        val ctx = app ?: return
        runCatching {
            val req = PutDataMapRequest.create(PATH_LIBRARY).apply {
                dataMap.putString("favorites", Http.json.encodeToString(stations, Library.favorites.value.take(100)))
                dataMap.putString("recents", Http.json.encodeToString(stations, Library.recents.value.take(25)))
                dataMap.putString("country", Library.country.value?.code.orEmpty())
                dataMap.putLong("favoritesStamp", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(ctx).putDataItem(req)
        }
    }

    fun publishState() {
        val ctx = app ?: return
        runCatching {
            val s = RadioController.station.value
            val np = RadioController.nowPlaying.value
            val raw = when {
                np == null -> ""
                np.artist.isNullOrBlank() -> np.title
                else -> "${np.artist} - ${np.title}"
            }
            val req = PutDataMapRequest.create(PATH_STATE).apply {
                dataMap.putString("station", s?.let { Http.json.encodeToString(Station.serializer(), it) }.orEmpty())
                dataMap.putString("title", if (s == null) "" else raw)
                dataMap.putBoolean("playing", s != null && (RadioController.isPlaying.value || RadioController.buffering.value))
                dataMap.putString("art", if (s == null) "" else RadioController.artwork.value.orEmpty())
                dataMap.putLong("stamp", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(ctx).putDataItem(req)
        }
    }

    /** Opdracht van het horloge (hoofdthread). */
    fun handle(context: Context, payload: ByteArray) {
        val ctx = context.applicationContext
        if (!available(ctx)) return
        if (app == null) start(ctx)
        val obj = runCatching { Http.json.parseToJsonElement(String(payload, Charsets.UTF_8)).jsonObject }.getOrNull() ?: return
        val cmd = obj["cmd"]?.jsonPrimitive?.content ?: return
        RadioController.connect(ctx)
        when (cmd) {
            "play" -> {
                val st = station(obj) ?: return
                val queue = runCatching { Http.json.decodeFromJsonElement(stations, obj["queue"]!!) }.getOrNull().orEmpty()
                RadioController.play(st, queue.ifEmpty { listOf(st) })
            }
            "toggle" -> RadioController.togglePlay()
            "stop" -> RadioController.stop()
            "next" -> RadioController.next()
            "prev" -> RadioController.previous()
            "favorite" -> station(obj)?.let { Library.toggleFavorite(it) }
            "volup", "voldown" -> (ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                if (cmd == "volup") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0,
            )
            "state" -> { publishLibrary() }
        }
        // De speler werkt asynchroon bij: kort daarna de nieuwe stand sturen
        AppScope.launch {
            publishState()
            delay(1_200)
            publishState()
        }
    }

    private fun station(obj: JsonObject): Station? = runCatching {
        Http.json.decodeFromJsonElement(Station.serializer(), obj["station"]!!)
    }.getOrNull()?.takeIf { it.uuid.isNotEmpty() && it.streamUrl.isNotEmpty() }
}

/**
 * Start [WearSync] bij het starten van het proces, zonder TunrApp aan te passen: een ContentProvider wordt vóór
 * Application.onCreate gemaakt; de post op de hoofdthread loopt pas daarna (Library is dan geladen).
 */
class WearSyncInitializer : ContentProvider() {
    override fun onCreate(): Boolean {
        val ctx = context ?: return true
        Handler(Looper.getMainLooper()).post { runCatching { WearSync.start(ctx) } }
        return true
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?): Int = 0
}
