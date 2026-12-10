@file:OptIn(androidx.wear.compose.foundation.ExperimentalWearFoundationApi::class)

package nl.lrvdlinden.tunr.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.rememberActiveFocusRequester
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CompactButton
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.Text
import nl.lrvdlinden.tunr.wear.PhoneLink
import nl.lrvdlinden.tunr.wear.R
import nl.lrvdlinden.tunr.wear.Station
import nl.lrvdlinden.tunr.wear.Track
import nl.lrvdlinden.tunr.wear.WatchPlayer
import nl.lrvdlinden.tunr.wear.WearStore

private enum class Source { WATCH, PHONE, NONE }

/**
 * Nu speelt: logo (of albumhoes van de telefoon), "OP HET HORLOGE"/"OP DE TELEFOON", zender, "Titel - Artiest",
 * vorige/afspelen/volgende, favoriet en volume. De draaiknop regelt het volume (horloge of telefoon).
 */
@Composable
fun NowPlayingPage(onVolume: () -> Unit) {
    val context = LocalContext.current
    val localStation by WatchPlayer.station.collectAsState()
    val localPlaying by WatchPlayer.isPlaying.collectAsState()
    val localTitle by WatchPlayer.streamTitle.collectAsState()
    val failed by WatchPlayer.failed.collectAsState()
    val phone by PhoneLink.nowPlaying.collectAsState()
    val favorites by WearStore.favorites.collectAsState()

    val source = when {
        localStation != null -> Source.WATCH
        phone != null -> Source.PHONE
        else -> Source.NONE
    }
    val station: Station? = if (source == Source.WATCH) localStation else phone?.station
    val playing = if (source == Source.WATCH) localPlaying else phone?.isPlaying == true
    val line = Track.line(if (source == Source.WATCH) localTitle else phone?.streamTitle.orEmpty())

    val focus: FocusRequester = rememberActiveFocusRequester()
    val acc = remember { floatArrayOf(0f) }
    LaunchedEffect(Unit) { PhoneLink.refresh() }

    Page {
        Box(
            Modifier
                .fillMaxSize()
                .onRotaryScrollEvent { ev ->
                    acc[0] += ev.verticalScrollPixels
                    if (kotlin.math.abs(acc[0]) > 40f && source != Source.NONE) {
                        val up = acc[0] > 0
                        acc[0] = 0f
                        if (source == Source.WATCH) WatchPlayer.adjustVolume(context, up)
                        else PhoneLink.command(if (up) "volup" else "voldown")
                    }
                    true
                }
                .focusRequester(focus)
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            if (station == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 18.dp)) {
                    Icon(Icons.Default.SettingsInputAntenna, contentDescription = null, tint = WTheme.accent, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(stringResource(R.string.nothing), fontWeight = FontWeight.Black, fontSize = 15.sp, textAlign = TextAlign.Center)
                    Text(stringResource(R.string.nothing_hint), fontSize = 12.sp, color = WTheme.secondary, textAlign = TextAlign.Center)
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 26.dp, bottom = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
                        StationLogo(station, 46.dp, artwork = if (source == Source.PHONE) phone?.artwork else null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Bars(playing)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    stringResource(if (source == Source.WATCH) R.string.on_watch else R.string.on_phone),
                                    fontSize = 9.sp, fontWeight = FontWeight.Black, color = WTheme.accent, maxLines = 1,
                                )
                            }
                            Text(station.displayName, fontSize = 15.sp, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (source == Source.WATCH && failed) stringResource(R.string.failed) else line.ifEmpty { station.subtitle },
                                fontSize = 11.sp, color = WTheme.secondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompactButton(
                            onClick = { if (source == Source.WATCH) WatchPlayer.step(-1) else PhoneLink.command("prev") },
                            colors = ButtonDefaults.iconButtonColors(),
                        ) { Icon(Icons.Default.SkipPrevious, contentDescription = stringResource(R.string.previous)) }
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(WTheme.gradient),
                            contentAlignment = Alignment.Center,
                        ) {
                            Button(
                                onClick = { if (source == Source.WATCH) WatchPlayer.toggle() else PhoneLink.command("toggle") },
                                colors = ButtonDefaults.buttonColors(backgroundColor = Color.Transparent),
                                modifier = Modifier.size(52.dp),
                            ) {
                                Icon(
                                    if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                                    tint = Color.White,
                                )
                            }
                        }
                        CompactButton(
                            onClick = { if (source == Source.WATCH) WatchPlayer.step(1) else PhoneLink.command("next") },
                            colors = ButtonDefaults.iconButtonColors(),
                        ) { Icon(Icons.Default.SkipNext, contentDescription = stringResource(R.string.next)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        val fav = favorites.any { it.uuid == station.uuid }
                        CompactButton(
                            onClick = { WearStore.toggleFavorite(station) },
                            colors = ButtonDefaults.iconButtonColors(),
                        ) {
                            Icon(
                                if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = stringResource(R.string.favorite),
                                tint = if (fav) WTheme.accent else Color.White,
                            )
                        }
                        CompactButton(onClick = onVolume, colors = ButtonDefaults.iconButtonColors()) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = stringResource(R.string.volume))
                        }
                    }
                }
            }
        }
    }
}
