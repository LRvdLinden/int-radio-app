package nl.lrvdlinden.tunr.wear

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.Request
import java.io.IOException

/** Radio Browser op het horloge: populair per land, top wereldwijd, zoeken op naam, klik tellen. */
object RadioApi {
    private val fallback = listOf("de1.api.radio-browser.info", "de2.api.radio-browser.info", "fi1.api.radio-browser.info")
    @Volatile private var servers: List<String> = emptyList()

    private fun get(url: String): String {
        val req = Request.Builder().url(url).header("Accept", "application/json").build()
        Http.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: throw IOException("leeg")
        }
    }

    private fun serverList(): List<String> {
        if (servers.isNotEmpty()) return servers
        val list = runCatching {
            Http.json.parseToJsonElement(get("https://all.api.radio-browser.info/json/servers")).jsonArray
                .mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content }.distinct()
        }.getOrDefault(emptyList())
        servers = list.ifEmpty { fallback }.shuffled()
        return servers
    }

    private suspend fun stations(path: String, query: Map<String, String>): List<Station> = withContext(Dispatchers.IO) {
        var last: Exception = IOException("geen server")
        for (host in serverList().take(3)) {
            val b = HttpUrl.Builder().scheme("https").host(host).encodedPath(path)
            query.forEach { (k, v) -> b.addQueryParameter(k, v) }
            try {
                return@withContext Station.listFrom(get(b.build().toString()))
                    .filter { it.lastCheckOk != 0 && it.streamUrl.isNotEmpty() }.distinctBy { it.uuid }
            } catch (e: Exception) {
                last = e
            }
        }
        throw last
    }

    suspend fun popular(country: String, limit: Int = 40): List<Station> = stations(
        "/json/stations/search",
        mapOf("countrycode" to country, "order" to "clickcount", "reverse" to "true", "hidebroken" to "true", "limit" to "$limit"),
    )

    suspend fun top(limit: Int = 40): List<Station> = stations("/json/stations/topclick/$limit", mapOf("hidebroken" to "true"))

    suspend fun search(name: String, country: String?): List<Station> {
        val q = mutableMapOf("name" to name, "order" to "clickcount", "reverse" to "true", "hidebroken" to "true", "limit" to "40")
        if (!country.isNullOrEmpty()) q["countrycode"] = country
        val local = stations("/json/stations/search", q)
        if (local.isNotEmpty() || country.isNullOrEmpty()) return local
        return search(name, null)
    }

    suspend fun click(uuid: String) {
        runCatching { withContext(Dispatchers.IO) { get("https://${serverList().first()}/json/url/$uuid") } }
    }
}
