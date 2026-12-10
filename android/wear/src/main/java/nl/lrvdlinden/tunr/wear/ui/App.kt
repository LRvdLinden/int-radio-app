@file:OptIn(androidx.wear.compose.foundation.ExperimentalWearFoundationApi::class)

package nl.lrvdlinden.tunr.wear.ui

import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.foundation.HierarchicalFocusCoordinator
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.HorizontalPageIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.PageIndicatorState
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.dialog.Alert
import androidx.wear.compose.material.dialog.Dialog
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import nl.lrvdlinden.tunr.wear.AudioOutput
import nl.lrvdlinden.tunr.wear.PhoneLink
import nl.lrvdlinden.tunr.wear.PlaybackTarget
import nl.lrvdlinden.tunr.wear.R
import nl.lrvdlinden.tunr.wear.Station
import nl.lrvdlinden.tunr.wear.WatchPlayer
import nl.lrvdlinden.tunr.wear.WearStore

/**
 * Tunr op Wear OS: vier pagina's naast elkaar (vegen): Nu speelt, Bibliotheek, Ontdekken, Instellingen; plus het
 * volumescherm. Zelfde indeling als de Apple Watch-app (TunrWatchApp.swift).
 */
@Composable
fun TunrWearApp() {
    TunrTheme {
        val nav = rememberSwipeDismissableNavController()
        SwipeDismissableNavHost(navController = nav, startDestination = "home") {
            composable("home") { Home(onVolume = { nav.navigate("volume") }) }
            composable("volume") { VolumeScreen() }
        }
        HeadphonesDialog()
    }
}

@Composable
private fun Home(onVolume: () -> Unit) {
    val pager = rememberPagerState(pageCount = { 4 })
    val indicator = object : PageIndicatorState {
        override val pageOffset: Float get() = pager.currentPageOffsetFraction
        override val selectedPage: Int get() = pager.currentPage
        override val pageCount: Int get() = 4
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        pageIndicator = { HorizontalPageIndicator(pageIndicatorState = indicator) },
    ) {
        HorizontalPager(state = pager) { page ->
            HierarchicalFocusCoordinator(requiresFocus = { page == pager.currentPage }) {
                when (page) {
                    0 -> NowPlayingPage(onVolume = onVolume)
                    1 -> LibraryPage()
                    2 -> DiscoverPage()
                    else -> SettingsPage()
                }
            }
        }
    }
}

/** Pagina met de tijd bovenaan */
@Composable
fun Page(positionIndicator: @Composable (() -> Unit)? = null, content: @Composable () -> Unit) {
    Scaffold(timeText = { TimeText() }, positionIndicator = positionIndicator) { content() }
}

/**
 * Een zender kiezen: op de telefoon (als die bereikbaar is en zo ingesteld) of op het horloge. Op het horloge zonder
 * Bluetooth-audio eerst vragen om een koptelefoon te koppelen (het afspelen start vanzelf zodra die verbonden is).
 */
fun playStation(context: Context, view: View?, s: Station, queue: List<Station>) {
    if (WearStore.target.value == PlaybackTarget.PHONE && PhoneLink.isReachable.value) {
        if (WatchPlayer.hasMedia) WatchPlayer.stop()
        PhoneLink.play(s, queue)
    } else {
        WatchPlayer.play(s, queue)
        if (!AudioOutput.hasSuitableOutput(context)) WatchPlayer.requestHeadphones()
    }
    view?.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
}

@Composable
private fun HeadphonesDialog() {
    val context = LocalContext.current
    val show by WatchPlayer.needsHeadphones.collectAsState()
    Dialog(showDialog = show, onDismissRequest = { WatchPlayer.headphonesHandled() }) {
        Alert(
            title = { Text(stringResource(R.string.headphones_title), textAlign = TextAlign.Center) },
            negativeButton = {
                Button(onClick = { WatchPlayer.headphonesHandled() }, colors = ButtonDefaults.secondaryButtonColors()) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel))
                }
            },
            positiveButton = {
                Button(onClick = {
                    WatchPlayer.headphonesHandled()
                    AudioOutput.openBluetoothSettings(context)
                }) {
                    Icon(Icons.Default.Bluetooth, contentDescription = stringResource(R.string.headphones_connect))
                }
            },
        ) {
            Column { Text(stringResource(R.string.headphones_text), textAlign = TextAlign.Center) }
        }
    }
}
