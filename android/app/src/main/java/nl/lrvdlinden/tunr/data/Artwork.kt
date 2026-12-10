package nl.lrvdlinden.tunr.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.util.concurrent.ConcurrentHashMap

/** Wat er nu speelt, uit de ICY-titel ("Artiest - Titel"). */
data class NowPlaying(val artist: String?, val title: String) {
    /** "Artiest — Titel" of alleen de titel */
    val line: String get() = if (artist.isNullOrBlank()) title else "$artist — $title"

    companion object {
        /** Maakt van een ruwe StreamTitle iets bruikbaars; null als het leeg of reclame-achtig is. */
        fun parse(raw: String?): NowPlaying? {
            val t = raw?.trim()?.trim('\'', '"')?.trim().orEmpty()
            if (t.isEmpty() || t == "-" || t.length < 2) return null
            val i = t.indexOf(" - ")
            return if (i > 0) {
                val artist = t.substring(0, i).trim()
                val title = t.substring(i + 3).trim()
                if (title.isEmpty()) NowPlaying(null, artist) else NowPlaying(artist, title)
            } else NowPlaying(null, t)
        }
    }
}

/**
 * Albumhoes bij "Nu speelt" (SPEC §2): titel opschonen, jingles/reclame overslaan, eerst "Artiest - Titel" en bij geen
 * treffer omgekeerd ("Titel - Artiest"). Bronnen: iTunes Search (1000×1000) en Deezer (cover_xl, 1000 px), beide
 * sleutelloos en met artiestcontrole. Cache per opgeschoonde titel, ook "niets gevonden"; geen hoes → null (zenderlogo).
 */
object Artwork {
    @Serializable private data class ItunesResult(val artistName: String? = null, val artworkUrl100: String? = null)
    @Serializable private data class ItunesResponse(val resultCount: Int = 0, val results: List<ItunesResult> = emptyList())
    @Serializable private data class DeezerArtist(val name: String? = null)
    @Serializable private data class DeezerAlbum(@SerialName("cover_xl") val coverXl: String? = null)
    @Serializable private data class DeezerTrack(val artist: DeezerArtist? = null, val album: DeezerAlbum? = null)
    @Serializable private data class DeezerResponse(val data: List<DeezerTrack> = emptyList())

    private val cache = ConcurrentHashMap<String, String>()
    private const val NONE = ""

    private val PREFIX = Regex("^\\s*(now\\s*playing|nu\\s*speelt|nu|np|on\\s*air)\\s*[:\\-–|]\\s*", RegexOption.IGNORE_CASE)
    private val JINGLE = Regex("\\b(reclame|commercials?|advert\\w*|jingles?|nieuws|news|verkeer)\\b", RegexOption.IGNORE_CASE)
    private val BRACKETS = Regex("\\s*[\\(\\[][^\\)\\]]*[\\)\\]]")
    private val FEAT = Regex("\\s+(feat\\.?|ft\\.?|featuring)\\s+.*$", RegexOption.IGNORE_CASE)
    private val SEPARATOR = Regex("\\s+[-–—]\\s+")

    /** Opgeschoonde zoekvorm (artiest, titel) of null als het een jingle/reclame/zendernaam is. Openbaar voor tests. */
    fun clean(np: NowPlaying, stationName: String = ""): Pair<String?, String>? {
        val raw = (if (np.artist.isNullOrBlank()) np.title else "${np.artist} - ${np.title}").trim()
        val line = raw.replace(PREFIX, "").trim()
        if (line.isEmpty()) return null
        if (JINGLE.containsMatchIn(line)) return null
        val st = norm(stationName)
        if (st.isNotEmpty() && (norm(line) == st || norm(line.replace(SEPARATOR, " ")) == st)) return null
        val parts = line.split(SEPARATOR, limit = 2)
        fun tidy(x: String) = x.replace(BRACKETS, "").replace(FEAT, "").trim().trim('-', '–', '—', ' ', '"', '\'')
        val artist = if (parts.size == 2) tidy(parts[0]).ifEmpty { null } else null
        val title = tidy(if (parts.size == 2) parts[1] else parts[0])
        if (title.isEmpty()) return null
        if (st.isNotEmpty() && (norm(title) == st || (artist != null && norm(artist) == st && title.length < 3))) return null
        return artist to title
    }

    /** Kleine letters, accenten weg, alleen letters/cijfers als woorden met één spatie */
    private fun norm(x: String): String {
        val folded = java.text.Normalizer.normalize(x, java.text.Normalizer.Form.NFKD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase()
        return folded.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    }

    /** Lijkt de artiest van de treffer op de gezochte? (de een bevat de ander, of ≥ 60 % gemeenschappelijke woorden) */
    fun artistMatches(wanted: String, found: String?): Boolean {
        val a = norm(wanted); val b = norm(found.orEmpty())
        if (a.isEmpty() || b.isEmpty()) return false
        val ja = a.replace(" ", ""); val jb = b.replace(" ", "")
        if (ja.contains(jb) || jb.contains(ja)) return true
        val wa = a.split(' ').toSet(); val wb = b.split(' ').toSet()
        val common = wa.intersect(wb).size
        return common.toDouble() / maxOf(wa.size, wb.size) >= 0.6
    }

    suspend fun lookup(np: NowPlaying, stationName: String = ""): String? {
        val (artist, title) = clean(np, stationName) ?: return null
        if (artist.isNullOrBlank()) return null // alleen een titel: geen artiest om te controleren
        val key = "$artist - $title".lowercase()
        cache[key]?.let { return it.ifEmpty { null } }
        val found = withContext(Dispatchers.IO) {
            val tries = listOf(artist to title, title to artist)
            var hit: String? = null
            for ((a, t) in tries) {
                hit = itunes(a, t) ?: deezer(a, t)
                if (hit != null) break
            }
            hit
        }
        cache[key] = found ?: NONE
        return found
    }

    private fun itunes(artist: String, title: String): String? = runCatching {
        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("term", "$artist $title")
            .addQueryParameter("entity", "song")
            .addQueryParameter("limit", "5")
            .build()
        Http.json.decodeFromString(ItunesResponse.serializer(), Http.getString(url)).results
            .firstOrNull { !it.artworkUrl100.isNullOrBlank() && artistMatches(artist, it.artistName) }
            ?.artworkUrl100?.replace("100x100bb", "1000x1000bb")
    }.getOrNull()

    private fun deezer(artist: String, title: String): String? = runCatching {
        val q = "artist:\"${artist.replace("\"", "")}\" track:\"${title.replace("\"", "")}\""
        val url = "https://api.deezer.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("limit", "5")
            .build()
        Http.json.decodeFromString(DeezerResponse.serializer(), Http.getString(url)).data
            .firstOrNull { !it.album?.coverXl.isNullOrBlank() && artistMatches(artist, it.artist?.name) }
            ?.album?.coverXl?.takeIf { it.startsWith("https://") }
    }.getOrNull()
}
