@file:androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])

package nl.lrvdlinden.tunr.wear

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** Zenders per uuid (de MediaSession krijgt van de controller alleen het mediaId) */
object StationCache {
    private val map = ConcurrentHashMap<String, Station>()
    operator fun get(id: String?): Station? = id?.let { map[it] }
    fun putAll(list: List<Station>) = list.forEach { map[it.uuid] = it }
}

fun Station.toMediaItem(uri: String = streamUrl): MediaItem = MediaItem.Builder()
    .setMediaId(uuid)
    .setUri(uri)
    .setMimeType(if (hls != 0 || uri.contains(".m3u8", true)) MimeTypes.APPLICATION_M3U8 else null)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(displayName)
            .setStation(displayName)
            .setArtist(genreLine.ifEmpty { WearBrand.NAME })
            .setArtworkUri(favicon.takeIf { it.startsWith("https://") }?.let { Uri.parse(it) })
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
            .build()
    )
    .build()

/**
 * Afspelen op het horloge zelf: ExoPlayer + MediaSession (mediabediening van Wear OS, melding). Alleen via
 * Bluetooth-audio: `setSuppressPlaybackOnUnsuitableOutput` houdt het afspelen tegen zonder koptelefoon/speaker;
 * de UI vraagt dan om er een te koppelen ([AudioOutput]).
 */
class WearPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private lateinit var exo: ExoPlayer
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val retried = HashSet<String>()
    private var lastIcy: String? = null
    private var lastCounted: String? = null

    override fun onCreate() {
        super.onCreate()
        WearStore.init(this)
        val http = OkHttpDataSource.Factory(Http.client)
            .setUserAgent(WearBrand.userAgent)
            .setDefaultRequestProperties(mapOf("Icy-MetaData" to "1"))
        exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSuppressPlaybackOnUnsuitableOutput(true)
            .build()
        exo.addListener(listener)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, exo)
            .setSessionActivity(open)
            .setCallback(callback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    private val callback = object : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.mapNotNull { StationCache[it.mediaId]?.toMediaItem() }.toMutableList())
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId
            if (id == null || id == lastCounted) return
            lastCounted = id
            lastIcy = null
            WatchPlayer.setStreamTitle("")
            val s = StationCache[id] ?: return
            WearStore.noteWatchPlay(s)
            scope.launch { RadioApi.click(s.uuid) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_IDLE && exo.mediaItemCount == 0) lastCounted = null
        }

        override fun onPlaybackSuppressionReasonChanged(reason: Int) {
            if (reason == Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT) WatchPlayer.requestHeadphones()
        }

        override fun onMetadata(metadata: Metadata) {
            for (i in 0 until metadata.length()) {
                val e = metadata.get(i)
                if (e is IcyInfo) onIcy(e.title)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val item = exo.currentMediaItem ?: return
            val alt = StationCache[item.mediaId]?.fallbackUrl
            if (alt == null || !retried.add(item.mediaId)) { WatchPlayer.setFailed(true); return }
            exo.replaceMediaItem(exo.currentMediaItemIndex, StationCache[item.mediaId]!!.toMediaItem(alt))
            exo.prepare()
            exo.play()
        }
    }

    /** ICY "StreamTitle" → Nu speelt ("Titel - Artiest") en de mediabediening van Wear OS */
    private fun onIcy(raw: String?) {
        if (raw == lastIcy) return
        lastIcy = raw
        val item = exo.currentMediaItem ?: return
        val s = StationCache[item.mediaId]
        val t = raw?.trim()?.trim('\'', '"')?.trim().orEmpty()
        val clean = if (t == "-" || t.equals(s?.name?.trim(), true)) "" else t
        WatchPlayer.setStreamTitle(clean)
        val line = Track.line(clean)
        val meta = item.mediaMetadata.buildUpon()
            .setTitle(line.ifEmpty { s?.displayName ?: "" })
            .setArtist(if (line.isEmpty()) s?.genreLine?.ifEmpty { WearBrand.NAME } else s?.displayName)
            .build()
        // Zelfde URI: ExoPlayer werkt alleen de metadata bij
        exo.replaceMediaItem(exo.currentMediaItemIndex, item.buildUpon().setMediaMetadata(meta).build())
    }
}
