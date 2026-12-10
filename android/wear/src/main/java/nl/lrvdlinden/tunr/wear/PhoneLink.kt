package nl.lrvdlinden.tunr.wear

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.CapabilityInfo
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Wat er op de telefoon speelt (data-item `/tunr/state`) */
data class PhoneNowPlaying(val station: Station, val streamTitle: String, val isPlaying: Boolean, val artwork: String?)

/**
 * Verbinding met de telefoon-app via de Wearable Data Layer (telefoonkant: android/app/.../wear/WearSync.kt).
 * Data-items `/tunr/library` (favorieten, recent, land) en `/tunr/state` (nu speelt); opdrachten als bericht op
 * `/tunr/cmd`: play (zender + lijst), toggle, stop, next, prev, favorite, state, volup, voldown.
 * De telefoon wordt gevonden via de capability `tunr_phone`.
 */
object PhoneLink {
    private const val CAPABILITY = "tunr_phone"
    private const val PATH_LIBRARY = "/tunr/library"
    private const val PATH_STATE = "/tunr/state"
    private const val PATH_CMD = "/tunr/cmd"

    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _nowPlaying = MutableStateFlow<PhoneNowPlaying?>(null)
    val nowPlaying: StateFlow<PhoneNowPlaying?> = _nowPlaying.asStateFlow()
    private val _reachable = MutableStateFlow(false)
    val isReachable: StateFlow<Boolean> = _reachable.asStateFlow()

    @Volatile private var nodes: Set<String> = emptySet()

    private val dataListener = DataClient.OnDataChangedListener { events: DataEventBuffer ->
        val items = events.map { it.dataItem.freeze() }
        events.release()
        scope.launch { items.forEach(::apply) }
    }

    private val capabilityListener = CapabilityClient.OnCapabilityChangedListener { info: CapabilityInfo ->
        setNodes(info.nodes.map { it.id }.toSet())
    }

    fun start(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        runCatching {
            Wearable.getDataClient(app).addListener(dataListener)
            Wearable.getCapabilityClient(app).addListener(capabilityListener, CAPABILITY)
        }
        scope.launch {
            runCatching {
                val buf = Wearable.getDataClient(app).dataItems.await()
                val items = buf.map { it.freeze() }
                buf.release()
                items.forEach(::apply)
            }
        }
        refresh()
    }

    /** Bereikbaarheid opnieuw bepalen en de telefoon om de stand vragen (bij openen van de app) */
    fun refresh() {
        if (!::app.isInitialized) return
        scope.launch {
            runCatching {
                val info = Wearable.getCapabilityClient(app).getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE).await()
                setNodes(info.nodes.map { it.id }.toSet())
            }
            send("state")
        }
    }

    private fun setNodes(set: Set<String>) {
        nodes = set
        _reachable.value = set.isNotEmpty()
    }

    private fun apply(item: DataItem) {
        val path = item.uri.path ?: return
        val map = runCatching { DataMapItem.fromDataItem(item).dataMap }.getOrNull() ?: return
        when (path) {
            PATH_LIBRARY -> WearStore.applyPhone(
                map.getString("favorites"), map.getString("recents"), map.getString("country"), map.getLong("favoritesStamp"),
            )
            PATH_STATE -> {
                val s = Station.from(map.getString("station"))
                _nowPlaying.value = s?.let {
                    PhoneNowPlaying(it, map.getString("title").orEmpty(), map.getBoolean("playing"),
                        map.getString("art")?.takeIf { a -> a.startsWith("https://") })
                }
            }
        }
    }

    fun play(station: Station, queue: List<Station>) {
        _nowPlaying.value = PhoneNowPlaying(station, "", true, null) // meteen tonen; de telefoon bevestigt
        send("play", station, queue.take(40))
    }

    fun command(cmd: String) {
        val np = _nowPlaying.value
        if (np != null && cmd == "toggle") _nowPlaying.value = np.copy(isPlaying = !np.isPlaying)
        if (np != null && cmd == "stop") _nowPlaying.value = np.copy(isPlaying = false)
        send(cmd)
    }

    fun send(cmd: String, station: Station? = null, queue: List<Station>? = null) {
        if (!::app.isInitialized) return
        val body = buildJsonObject {
            put("cmd", JsonPrimitive(cmd))
            station?.let { put("station", Http.json.encodeToJsonElement(Station.serializer(), it)) }
            queue?.let { put("queue", Http.json.encodeToJsonElement(Station.list, it)) }
        }.toString().toByteArray(Charsets.UTF_8)
        scope.launch {
            val targets = nodes.ifEmpty {
                runCatching {
                    Wearable.getCapabilityClient(app).getCapability(CAPABILITY, CapabilityClient.FILTER_REACHABLE).await()
                        .nodes.map { it.id }.toSet().also(::setNodes)
                }.getOrDefault(emptySet())
            }
            for (id in targets) runCatching { Wearable.getMessageClient(app).sendMessage(id, PATH_CMD, body).await() }
        }
    }
}
