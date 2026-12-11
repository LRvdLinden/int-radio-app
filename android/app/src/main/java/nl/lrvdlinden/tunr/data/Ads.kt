package nl.lrvdlinden.tunr.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import nl.lrvdlinden.tunr.Brand
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Advertenties (tunr-beheer/docs/CONTRACT.md, Advertenties): lijst van `{STATS_URL}/functions/v1/ads`, beheerd in
 * beheer.tunr.online. Plekken: discover (1200×300), player (1200×200), library (1200×300). Geen install-id en geen
 * tracking; alleen een klik telt anoniem via de doorstuurlink [Ad.url]. Niet op tv, Wear OS en Android Auto.
 */
data class Ad(val id: String, val spot: String, val title: String, val image: String, val url: String, val w: Int, val h: Int) {
    val ratio: Float get() = if (w > 0 && h > 0) w.toFloat() / h else 4f
}

object Ads {
    private const val REFRESH_MS = 15L * 60 * 1000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = AtomicBoolean(false)
    private var loadedAt = 0L
    private val json = Json { ignoreUnknownKeys = true }

    private val _picks = MutableStateFlow<Map<String, Ad>>(emptyMap())
    /** Gekozen advertentie per plek (meerdere actieve: één willekeurige, die blijft zolang hij meedoet). */
    val picks: StateFlow<Map<String, Ad>> = _picks

    /** Bij starten en terugkomen naar de voorgrond, hoogstens elke 15 minuten. Fouten: laatste lijst houden. */
    fun refreshIfDue() {
        val base = Brand.STATS_URL.trim().trimEnd('/')
        if (base.isEmpty()) return
        if (System.currentTimeMillis() - loadedAt < REFRESH_MS) return
        if (!inFlight.compareAndSet(false, true)) return
        scope.launch {
            try {
                val req = Request.Builder().url("$base/functions/v1/ads").build()
                Http.client.newCall(req).execute().use { resp ->
                    if (resp.code != 200) return@use
                    val list = parse(resp.body?.string() ?: return@use)
                    loadedAt = System.currentTimeMillis()
                    val current = _picks.value
                    _picks.value = list.groupBy { it.spot }.mapValues { (spot, options) ->
                        current[spot]?.takeIf { it in options } ?: options.random()
                    }
                }
            } catch (_: Exception) {
                // genegeerd
            } finally {
                inFlight.set(false)
            }
        }
    }

    private val lastViews = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Weergave tellen als de banner in beeld komt: hoogstens 1× per 10 minuten per advertentie (anoniem, geen id). */
    fun recordView(ad: Ad) {
        val base = Brand.STATS_URL.trim().trimEnd('/')
        if (base.isEmpty()) return
        val now = System.currentTimeMillis()
        val last = lastViews[ad.id] ?: 0L
        if (now - last < 10L * 60 * 1000) return
        lastViews[ad.id] = now
        scope.launch {
            try {
                val req = Request.Builder().url("$base/functions/v1/ads?view=" + java.net.URLEncoder.encode(ad.id, "UTF-8"))
                    .post(ByteArray(0).toRequestBody(null)).build()
                Http.client.newCall(req).execute().close()
            } catch (_: Exception) { }
        }
    }

    internal fun parse(text: String): List<Ad> = try {
        json.parseToJsonElement(text).jsonObject["ads"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
            val ad = Ad(s("id"), s("spot"), s("title"), s("image"), s("url"),
                o["w"]?.jsonPrimitive?.intOrNull ?: 0, o["h"]?.jsonPrimitive?.intOrNull ?: 0)
            ad.takeIf { it.id.isNotEmpty() && it.image.startsWith("https://") && it.url.startsWith("https://") }
        }
    } catch (_: Exception) { emptyList() }
}
