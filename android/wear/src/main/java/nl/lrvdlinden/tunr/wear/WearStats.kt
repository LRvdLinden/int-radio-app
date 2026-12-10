package nl.lrvdlinden.tunr.wear

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Anonieme gebruiksping van de Wear OS-app (tunr-beheer/docs/CONTRACT.md, functie `ping`): platform `wearos`,
 * device "Wear OS", model = Build.MODEL. Max. 1× per 12 uur bij openen, alleen als "Anonieme gebruiksstatistieken"
 * aan staat (standaard aan, per apparaat). Geen persoonsgegevens; fouten worden genegeerd.
 */
object WearStats {
    private const val INTERVAL_MS = 12L * 60 * 60 * 1000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = AtomicBoolean(false)

    fun pingIfDue(context: Context) {
        val base = WearBrand.STATS_URL.trim().trimEnd('/')
        if (base.isEmpty() || !WearStore.shareStats.value) return
        val p = context.applicationContext.getSharedPreferences("tunr_stats", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val last = p.getLong("last_ping", 0L)
        if (last > 0 && now >= last && now - last < INTERVAL_MS) return
        if (!inFlight.compareAndSet(false, true)) return
        var id = p.getString("install_id", null)
        if (id == null || runCatching { UUID.fromString(id) }.isFailure) {
            id = UUID.randomUUID().toString()
            p.edit().putString("install_id", id).apply()
        }
        val cc = WearStore.country.value.uppercase(Locale.ROOT)
        val body = buildJsonObject {
            put("id", id)
            put("platform", "wearos")
            put("device", "Wear OS")
            put("model", Build.MODEL.orEmpty().take(60))
            put("os", Build.VERSION.RELEASE.orEmpty().take(20))
            put("version", BuildConfig.VERSION_NAME)
            put("build", BuildConfig.TUNR_BUILD.coerceIn(0, 99999))
            put("country", if (Regex("^[A-Z]{2}$").matches(cc)) cc else "")
            put("lang", if (Locale.getDefault().language == "nl") "nl" else "en")
            put("carplay", false)
        }.toString()
        scope.launch {
            try {
                val req = Request.Builder()
                    .url("$base/functions/v1/ping")
                    .header("apikey", WearBrand.STATS_KEY)
                    .post(body.toRequestBody("application/json".toMediaType()))
                    .build()
                Http.client.newCall(req).execute().use { if (it.code == 200) p.edit().putLong("last_ping", System.currentTimeMillis()).apply() }
            } catch (_: Exception) {
            } finally {
                inFlight.set(false)
            }
        }
    }
}
