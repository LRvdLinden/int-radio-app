package nl.lrvdlinden.tunr.wear

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** De speler op het horloge zoals de schermen hem zien (MediaController naar [WearPlaybackService]). */
object WatchPlayer {
    private lateinit var app: Context
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pending: ((MediaController) -> Unit)? = null

    private val _station = MutableStateFlow<Station?>(null)
    val station: StateFlow<Station?> = _station.asStateFlow()
    private val _isPlaying = MutableStateFlow(false)
    /** Speelt of buffert */
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
    private val _failed = MutableStateFlow(false)
    val failed: StateFlow<Boolean> = _failed.asStateFlow()
    private val _streamTitle = MutableStateFlow("")
    val streamTitle: StateFlow<String> = _streamTitle.asStateFlow()
    /** Geen Bluetooth-audio: de UI vraagt om een koptelefoon te koppelen */
    private val _needsHeadphones = MutableStateFlow(false)
    val needsHeadphones: StateFlow<Boolean> = _needsHeadphones.asStateFlow()

    fun connect(context: Context) {
        if (future != null) return
        app = context.applicationContext
        val token = SessionToken(app, ComponentName(app, WearPlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: run { future = null; return@addListener }
            controller = c
            c.addListener(listener)
            sync(c)
            pending?.invoke(c)
            pending = null
        }, ContextCompat.getMainExecutor(app))
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else pending = block
    }

    fun play(s: Station, queue: List<Station>) {
        val list = queue.filter { it.streamUrl.isNotEmpty() }.distinctBy { it.uuid }
        val all = if (list.any { it.uuid == s.uuid }) list else listOf(s) + list
        val index = all.indexOfFirst { it.uuid == s.uuid }.coerceAtLeast(0)
        StationCache.putAll(all)
        _station.value = s
        _failed.value = false
        _streamTitle.value = ""
        _isPlaying.value = true
        withController { c ->
            c.setMediaItems(all.map { it.toMediaItem() }, index, 0L)
            c.prepare()
            c.play()
        }
    }

    fun toggle() = withController { c ->
        if (c.playWhenReady) c.pause() else {
            // Live radio: opnieuw verbinden, anders loopt de buffer achter
            _failed.value = false
            if (c.playbackState == Player.STATE_IDLE || c.playbackState == Player.STATE_ENDED) c.prepare()
            c.seekToDefaultPosition()
            c.play()
        }
    }

    fun step(delta: Int) = withController { c ->
        if (c.mediaItemCount < 2) return@withController
        val n = c.mediaItemCount
        val target = (c.currentMediaItemIndex + delta + n) % n // rondgaan, zoals op de Apple Watch
        c.seekToDefaultPosition(target)
        c.play()
    }

    fun stop() = withController { c ->
        c.stop(); c.clearMediaItems()
        _station.value = null
        _isPlaying.value = false
        _streamTitle.value = ""
    }

    val hasMedia: Boolean get() = _station.value != null

    // MARK: vanuit de dienst
    fun setStreamTitle(t: String) { _streamTitle.value = t }
    fun setFailed(f: Boolean) { _failed.value = f; if (f) _isPlaying.value = false }
    fun requestHeadphones() { _needsHeadphones.value = true }
    fun headphonesHandled() { _needsHeadphones.value = false }

    // MARK: volume (mediastroom van het horloge)
    fun volume(context: Context): Pair<Int, Int> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return am.getStreamVolume(AudioManager.STREAM_MUSIC) to am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    fun adjustVolume(context: Context, up: Boolean) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync(player)
    }

    private fun sync(p: Player) {
        _isPlaying.value = p.playWhenReady && p.mediaItemCount > 0 && !_failed.value
        if (p.isPlaying) _failed.value = false
        val item = p.currentMediaItem
        if (item == null) return
        StationCache[item.mediaId]?.let { if (it.uuid != _station.value?.uuid) { _station.value = it; _streamTitle.value = "" } }
    }
}
