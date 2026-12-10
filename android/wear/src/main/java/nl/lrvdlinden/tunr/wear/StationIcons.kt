package nl.lrvdlinden.tunr.wear

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.net.URI
import java.net.URLEncoder
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * Zenderlogo's (SPEC §1): tabel van tunr.online per land `u[uuid]` → `n[naam]` → `_world` `u` → `_world` `n` →
 * Google s2 (sz=256) → favicon (http → https) → `https://<host>/apple-touch-icon.png` → DuckDuckGo → monogram.
 * Tabellen 6 uur in het geheugen. [candidates] geeft de volgorde; de UI probeert ze één voor één.
 */
object StationIcons {
    private class Table(val time: Long, val u: Map<String, String>, val n: Map<String, String>)

    private val tables = ConcurrentHashMap<String, Table>()
    private val loading = ConcurrentHashMap<String, CompletableDeferred<Table>>()
    private const val TTL = 6L * 60 * 60 * 1000
    private val dropWords = setOf("radio", "fm", "online", "live", "the", "de", "het")

    /** Genormaliseerde naam (SPEC §1), bv. "NPO Radio 2" → "npo2" */
    fun normalize(name: String): String {
        val nfkd = Normalizer.normalize(name, Normalizer.Form.NFKD).replace(Regex("\\p{M}+"), "").lowercase()
        val words = nfkd.replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().split(' ').filter { it.isNotEmpty() }
        val kept = words.filterNot { it in dropWords }
        return (kept.ifEmpty { words }).joinToString("")
    }

    fun host(homepage: String): String? {
        var h = homepage.trim()
        if (h.isEmpty()) return null
        if (!h.contains("://")) h = "http://$h"
        return runCatching { URI(h).host }.getOrNull()?.takeIf { it.contains('.') }
    }

    suspend fun candidates(s: Station): List<String> {
        val out = mutableListOf<String>()
        val key = normalize(s.name)
        val cc = s.countryCode.uppercase()
        if (cc.length == 2) table(cc)?.let { t -> t.u[s.uuid]?.let(out::add); t.n[key]?.let(out::add) }
        table("_world")?.let { t -> t.u[s.uuid]?.let(out::add); t.n[key]?.let(out::add) }
        val h = host(s.homepage)
        if (h != null) out += "https://www.google.com/s2/favicons?domain=" + URLEncoder.encode(h, "UTF-8") + "&sz=256"
        val fav = s.favicon.trim()
        when {
            fav.startsWith("https://", true) -> out += fav
            fav.startsWith("http://", true) -> out += "https://" + fav.substring(7)
        }
        if (h != null) {
            out += "https://$h/apple-touch-icon.png"
            out += "https://icons.duckduckgo.com/ip3/$h.ico"
        }
        return out.filter { it.startsWith("https://") }.distinct()
    }

    /** Minimale maat: favicon-diensten geven bij niets een klein standaardicoon */
    fun minPx(url: String): Int = if (url.startsWith("https://www.google.com/s2/favicons")) 64 else 32

    private suspend fun table(cc: String): Table? {
        tables[cc]?.let { if (System.currentTimeMillis() - it.time < TTL) return it }
        val mine = CompletableDeferred<Table>()
        val existing = loading.putIfAbsent(cc, mine)
        if (existing != null) return existing.await()
        val t = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url("https://tunr.online/assets/data/icons/$cc.json").build()
                val body = Http.client.newCall(req).execute().use { if (it.isSuccessful) it.body?.string() else null }
                val obj = body?.let { Http.json.parseToJsonElement(it).jsonObject }
                Table(System.currentTimeMillis(), map(obj?.get("u") as? JsonObject), map(obj?.get("n") as? JsonObject))
            }.getOrElse { Table(System.currentTimeMillis(), emptyMap(), emptyMap()) }
        }
        tables[cc] = t
        loading.remove(cc)
        mine.complete(t)
        return t
    }

    private fun map(o: JsonObject?): Map<String, String> =
        o?.mapNotNull { (k, v) -> runCatching { k to v.jsonPrimitive.content }.getOrNull() }?.toMap() ?: emptyMap()
}
