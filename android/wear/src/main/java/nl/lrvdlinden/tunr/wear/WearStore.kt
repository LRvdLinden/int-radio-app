package nl.lrvdlinden.tunr.wear

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Waar het horloge afspeelt: op de telefoon (afstandsbediening) of op het horloge zelf (Bluetooth-audio) */
enum class PlaybackTarget { PHONE, WATCH }

/**
 * Favorieten, recent en land op het horloge. Bron: de telefoon-app via de Data Layer ([PhoneLink], `/tunr/library`).
 * Lokaal bewaard, zodat de lijsten ook zonder telefoon in de buurt werken. Zelfde rol als WatchStore.swift.
 */
object WearStore {
    private const val PREFS = "tunr_wear"
    private lateinit var prefs: SharedPreferences

    private val _favorites = MutableStateFlow<List<Station>>(emptyList())
    val favorites: StateFlow<List<Station>> = _favorites.asStateFlow()
    private val _recents = MutableStateFlow<List<Station>>(emptyList())
    val recents: StateFlow<List<Station>> = _recents.asStateFlow()
    /** Zenders die op het horloge zelf speelden (nieuwste eerst, max. 20) */
    private val _watchRecents = MutableStateFlow<List<Station>>(emptyList())
    val watchRecents: StateFlow<List<Station>> = _watchRecents.asStateFlow()
    private val _country = MutableStateFlow("")
    val country: StateFlow<String> = _country.asStateFlow()
    private val _target = MutableStateFlow(PlaybackTarget.PHONE)
    val target: StateFlow<PlaybackTarget> = _target.asStateFlow()
    private val _shareStats = MutableStateFlow(true)
    val shareStats: StateFlow<Boolean> = _shareStats.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _favorites.value = Station.listFrom(prefs.getString("favorites", null))
        _recents.value = Station.listFrom(prefs.getString("recents", null))
        _watchRecents.value = Station.listFrom(prefs.getString("watchRecents", null))
        _country.value = prefs.getString("country", null)
            ?: Locale.getDefault().country.uppercase().takeIf { it.length == 2 }.orEmpty()
        _target.value = runCatching { PlaybackTarget.valueOf(prefs.getString("target", "PHONE")!!) }.getOrDefault(PlaybackTarget.PHONE)
        _shareStats.value = prefs.getBoolean("shareStats", true)
    }

    fun setTarget(t: PlaybackTarget) { _target.value = t; prefs.edit().putString("target", t.name).apply() }
    fun setShareStats(on: Boolean) { _shareStats.value = on; prefs.edit().putBoolean("shareStats", on).apply() }

    /** Gegevens van de telefoon (`/tunr/library`) */
    fun applyPhone(favorites: String?, recents: String?, country: String?, stamp: Long) {
        if (favorites != null && stamp >= prefs.getLong("favoritesStamp", 0L)) {
            _favorites.value = Station.listFrom(favorites)
            prefs.edit().putString("favorites", favorites).putLong("favoritesStamp", stamp).apply()
        }
        if (recents != null) {
            _recents.value = Station.listFrom(recents)
            prefs.edit().putString("recents", recents).apply()
        }
        val cc = country?.uppercase().orEmpty()
        if (cc.length == 2 && cc != _country.value) {
            _country.value = cc
            prefs.edit().putString("country", cc).apply()
        }
    }

    fun isFavorite(s: Station) = _favorites.value.any { it.uuid == s.uuid }

    /** Favoriet aan/uit: hier meteen, en via de telefoon (die bewaart en publiceert de lijst opnieuw) */
    fun toggleFavorite(s: Station) {
        val list = _favorites.value
        _favorites.value = if (list.any { it.uuid == s.uuid }) list.filterNot { it.uuid == s.uuid } else listOf(s) + list
        prefs.edit()
            .putString("favorites", Http.json.encodeToString(Station.list, _favorites.value))
            .putLong("favoritesStamp", System.currentTimeMillis())
            .apply()
        PhoneLink.send("favorite", s)
    }

    fun noteWatchPlay(s: Station) {
        _watchRecents.value = (listOf(s) + _watchRecents.value.filterNot { it.uuid == s.uuid }).take(20)
        prefs.edit().putString("watchRecents", Http.json.encodeToString(Station.list, _watchRecents.value)).apply()
    }

    /** Recent: wat op het horloge speelde plus die van de telefoon (max. 25) */
    fun allRecents(watch: List<Station>, phone: List<Station>): List<Station> =
        (watch + phone).distinctBy { it.uuid }.take(25)
}
