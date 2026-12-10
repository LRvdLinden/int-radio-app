@file:OptIn(androidx.wear.compose.foundation.ExperimentalWearFoundationApi::class)

package nl.lrvdlinden.tunr.wear.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.rememberActiveFocusRequester
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.Text
import nl.lrvdlinden.tunr.wear.PhoneLink
import nl.lrvdlinden.tunr.wear.R
import nl.lrvdlinden.tunr.wear.WatchPlayer

/** Volume: van het horloge als het daar speelt, anders van de telefoon (opdrachten volup/voldown). Draaiknop of knoppen. */
@Composable
fun VolumeScreen() {
    val context = LocalContext.current
    val local by WatchPlayer.station.collectAsState()
    val onWatch = local != null
    var tick by remember { mutableIntStateOf(0) }
    val acc = remember { floatArrayOf(0f) }
    val focus = rememberActiveFocusRequester()

    fun change(up: Boolean) {
        if (onWatch) WatchPlayer.adjustVolume(context, up) else PhoneLink.command(if (up) "volup" else "voldown")
        tick++
    }

    val (vol, max) = remember(tick, onWatch) { WatchPlayer.volume(context) }
    Page {
        Box(
            Modifier.fillMaxSize()
                .onRotaryScrollEvent { ev ->
                    acc[0] += ev.verticalScrollPixels
                    if (kotlin.math.abs(acc[0]) > 40f) { change(acc[0] > 0); acc[0] = 0f }
                    true
                }
                .focusRequester(focus)
                .focusable(),
            contentAlignment = Alignment.Center,
        ) {
            if (onWatch) {
                CircularProgressIndicator(
                    progress = if (max > 0) vol.toFloat() / max else 0f,
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    indicatorColor = WTheme.accent,
                    strokeWidth = 5.dp,
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.volume))
                Text(stringResource(if (onWatch) R.string.on_watch else R.string.on_phone), color = WTheme.secondary)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Button(onClick = { change(false) }, colors = ButtonDefaults.secondaryButtonColors()) {
                        Icon(Icons.AutoMirrored.Filled.VolumeDown, contentDescription = "-")
                    }
                    Button(onClick = { change(true) }, colors = ButtonDefaults.secondaryButtonColors()) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "+")
                    }
                }
            }
        }
    }
}
