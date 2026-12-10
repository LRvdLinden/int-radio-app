package nl.lrvdlinden.tunr.wear

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray

/**
 * Zender (sleutels van Radio Browser), dezelfde JSON-indeling als `Station` in de telefoon-app en `WStation` op de
 * Apple Watch, zodat favorieten/recent zonder omzetten over de Data Layer gaan.
 */
@Serializable
data class Station(
    @SerialName("stationuuid") val uuid: String = "",
    val name: String = "",
    val url: String = "",
    @SerialName("url_resolved") val urlResolved: String = "",
    val homepage: String = "",
    val favicon: String = "",
    val tags: String = "",
    val country: String = "",
    @SerialName("countrycode") val countryCode: String = "",
    val state: String = "",
    val language: String = "",
    val codec: String = "",
    val bitrate: Int = 0,
    val hls: Int = 0,
    val votes: Int = 0,
    @SerialName("clickcount") val clickCount: Int = 0,
    @SerialName("clicktrend") val clickTrend: Int = 0,
    @SerialName("lastcheckok") val lastCheckOk: Int = 1,
    @SerialName("geo_lat") val geoLat: Double? = null,
    @SerialName("geo_long") val geoLong: Double? = null,
) {
    val displayName: String get() = name.trim().replace(Regex("\\s+"), " ").ifEmpty { "Radio" }
    val streamUrl: String get() = urlResolved.trim().ifEmpty { url.trim() }
    /** Tweede poging: `url` als die anders is dan `url_resolved` */
    val fallbackUrl: String? get() = url.trim().takeIf { it.isNotEmpty() && it != streamUrl }
    val genreLine: String
        get() = tags.split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(2)
            .joinToString(" · ") { t -> t.replaceFirstChar { it.titlecase() } }
    /** Tweede regel in lijsten: genres, anders het land */
    val subtitle: String get() = genreLine.ifEmpty { country }
    val monogram: String
        get() = displayName.split(' ', '-').filter { it.isNotEmpty() }.take(2)
            .mapNotNull { it.firstOrNull()?.toString() }.joinToString("").uppercase().ifEmpty { "R" }

    companion object {
        val list = ListSerializer(serializer())

        /** Lijst uit JSON; kapotte items worden overgeslagen */
        fun listFrom(raw: String?): List<Station> {
            if (raw.isNullOrBlank()) return emptyList()
            runCatching { return Http.json.decodeFromString(list, raw).filter { it.uuid.isNotEmpty() } }
            val arr = runCatching { Http.json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: return emptyList()
            return arr.mapNotNull { runCatching { Http.json.decodeFromJsonElement(serializer(), it) }.getOrNull() }
                .filter { it.uuid.isNotEmpty() }
        }

        fun from(raw: String?): Station? =
            if (raw.isNullOrBlank()) null
            else runCatching { Http.json.decodeFromString(serializer(), raw) }.getOrNull()?.takeIf { it.uuid.isNotEmpty() }
    }
}

/** "Artiest - Titel" uit de stream; getoond als "Titel - Artiest" (zoals Nu speelt op de Apple Watch) */
object Track {
    fun split(raw: String): Pair<String, String>? {
        val t = raw.trim()
        if (t.length <= 3) return null
        val i = t.indexOf(" - ")
        if (i <= 0) return null
        val artist = t.substring(0, i).trim()
        val title = t.substring(i + 3).trim()
        if (artist.isEmpty() || title.isEmpty()) return null
        return artist to title
    }

    fun line(raw: String): String = split(raw)?.let { "${it.second} - ${it.first}" } ?: raw.trim()
}
