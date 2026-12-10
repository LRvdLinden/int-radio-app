package nl.lrvdlinden.tunr.wear.ui

import android.app.RemoteInput
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import androidx.wear.input.RemoteInputIntentHelper
import kotlinx.coroutines.launch
import nl.lrvdlinden.tunr.wear.PhoneLink
import nl.lrvdlinden.tunr.wear.R
import nl.lrvdlinden.tunr.wear.RadioApi
import nl.lrvdlinden.tunr.wear.Station
import nl.lrvdlinden.tunr.wear.WatchPlayer
import nl.lrvdlinden.tunr.wear.WearStore
import java.util.Locale

/** Is deze zender nu actief (op het horloge of de telefoon)? */
@Composable
private fun activeId(): String? {
    val local by WatchPlayer.station.collectAsState()
    val phone by PhoneLink.nowPlaying.collectAsState()
    return local?.uuid ?: phone?.station?.uuid
}

@Composable
private fun Hint(text: String) {
    Text(text, fontSize = 13.sp, color = WTheme.secondary, modifier = Modifier.fillMaxWidth())
}

/** Bibliotheek: favorieten en recent (van de telefoon, aangevuld met wat op het horloge speelde) */
@Composable
fun LibraryPage() {
    val context = LocalContext.current
    val view = LocalView.current
    val favorites by WearStore.favorites.collectAsState()
    val phoneRecents by WearStore.recents.collectAsState()
    val watchRecents by WearStore.watchRecents.collectAsState()
    val recents = WearStore.allRecents(watchRecents, phoneRecents)
    val active = activeId()
    val state = rememberScalingLazyListState()
    Page(positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(state = state, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text(stringResource(R.string.library)) } }
            item { ListHeader { Text(stringResource(R.string.favorites), color = WTheme.accent) } }
            if (favorites.isEmpty()) item { Hint(stringResource(R.string.favorites_empty)) }
            items(favorites, key = { "f" + it.uuid }) { s ->
                StationChip(s, active == s.uuid) { playStation(context, view, s, favorites) }
            }
            if (recents.isNotEmpty()) {
                item { ListHeader { Text(stringResource(R.string.recents), color = WTheme.accent) } }
                items(recents.take(10), key = { "r" + it.uuid }) { s ->
                    StationChip(s, active == s.uuid) { playStation(context, view, s, recents) }
                }
            }
        }
    }
}

private const val SEARCH_KEY = "tunr_search"

/** Ontdekken: zoeken (spraak/toetsenbord van Wear OS) en populair in je land */
@Composable
fun DiscoverPage() {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val country by WearStore.country.collectAsState()
    var popular by remember { mutableStateOf<List<Station>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Station>?>(null) }
    var reload by remember { mutableStateOf(0) }
    val active = activeId()
    val state = rememberScalingLazyListState()

    LaunchedEffect(country, reload) {
        loading = true
        failed = false
        try {
            popular = if (country.isEmpty()) RadioApi.top() else RadioApi.popular(country)
        } catch (_: Exception) {
            failed = true
        }
        loading = false
    }

    val searchLabel = stringResource(R.string.search)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val q = res.data?.let { RemoteInput.getResultsFromIntent(it) }?.getCharSequence(SEARCH_KEY)?.toString()?.trim().orEmpty()
        if (q.length >= 2) scope.launch {
            results = runCatching { RadioApi.search(q, country) }.getOrDefault(emptyList())
        }
    }

    val popularTitle = if (country.isEmpty()) stringResource(R.string.popular_world)
    else stringResource(R.string.popular_in, Locale("", country).getDisplayCountry(Locale.getDefault()).ifEmpty { country })

    Page(positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(state = state, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text(stringResource(R.string.discover)) } }
            item {
                Chip(
                    onClick = {
                        val intent: Intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
                        RemoteInputIntentHelper.putRemoteInputsExtra(
                            intent, listOf(RemoteInput.Builder(SEARCH_KEY).setLabel(searchLabel).build()),
                        )
                        runCatching { launcher.launch(intent) }
                    },
                    label = { Text(searchLabel) },
                    icon = { Icon(Icons.Default.Search, contentDescription = null) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            results?.let { list ->
                item { ListHeader { Text(stringResource(R.string.results), color = WTheme.accent) } }
                if (list.isEmpty()) item { Hint(stringResource(R.string.no_results)) }
                items(list, key = { "s" + it.uuid }) { s ->
                    StationChip(s, active == s.uuid) { playStation(context, view, s, list) }
                }
            }
            item { ListHeader { Text(popularTitle, color = WTheme.accent) } }
            if (loading && popular.isEmpty()) item { CircularProgressIndicator() }
            if (failed && popular.isEmpty()) item {
                Chip(
                    onClick = { reload++ },
                    label = { Text(stringResource(R.string.retry)) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            items(popular, key = { "p" + it.uuid }) { s ->
                StationChip(s, active == s.uuid) { playStation(context, view, s, popular) }
            }
        }
    }
}
