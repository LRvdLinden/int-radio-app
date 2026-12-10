package nl.lrvdlinden.tunr.wear.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.RadioButton
import androidx.wear.compose.material.Switch
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.ToggleChip
import androidx.wear.remote.interactions.RemoteActivityHelper
import nl.lrvdlinden.tunr.wear.BuildConfig
import nl.lrvdlinden.tunr.wear.PhoneLink
import nl.lrvdlinden.tunr.wear.PlaybackTarget
import nl.lrvdlinden.tunr.wear.R
import nl.lrvdlinden.tunr.wear.WearStore

/** Instellingen: Afspelen op (telefoon/horloge), anonieme statistieken, Meer apps-kaart, versie en verbinding */
@Composable
fun SettingsPage() {
    val context = LocalContext.current
    val target by WearStore.target.collectAsState()
    val stats by WearStore.shareStats.collectAsState()
    val reachable by PhoneLink.isReachable.collectAsState()
    val state = rememberScalingLazyListState()
    val opened = stringResource(R.string.opened_on_phone)

    Page(positionIndicator = { PositionIndicator(scalingLazyListState = state) }) {
        ScalingLazyColumn(state = state, modifier = Modifier.fillMaxWidth()) {
            item { ListHeader { Text(stringResource(R.string.settings)) } }
            item { ListHeader { Text(stringResource(R.string.play_on), color = WTheme.accent) } }
            for (t in PlaybackTarget.entries) item {
                ToggleChip(
                    checked = target == t,
                    onCheckedChange = { WearStore.setTarget(t) },
                    label = { Text(stringResource(if (t == PlaybackTarget.PHONE) R.string.target_phone else R.string.target_watch)) },
                    toggleControl = { RadioButton(selected = target == t) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(
                    stringResource(if (target == PlaybackTarget.PHONE) R.string.target_phone_hint else R.string.target_watch_hint),
                    fontSize = 11.sp, color = WTheme.secondary,
                )
            }
            item {
                ToggleChip(
                    checked = stats,
                    onCheckedChange = { WearStore.setShareStats(it) },
                    label = { Text(stringResource(R.string.stats), maxLines = 2) },
                    toggleControl = { Switch(checked = stats) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item { Text(stringResource(R.string.stats_hint), fontSize = 11.sp, color = WTheme.secondary) }
            item {
                MoreAppsCard(stringResource(R.string.more_apps), stringResource(R.string.more_apps_sub)) {
                    // Op het horloge is geen browser: openen op de gekoppelde telefoon
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(DeveloperBrand.URL)).addCategory(Intent.CATEGORY_BROWSABLE)
                    runCatching {
                        RemoteActivityHelper(context, ContextCompat.getMainExecutor(context)).startRemoteActivity(intent)
                        Toast.makeText(context, opened, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            item {
                Chip(
                    onClick = {},
                    label = { Text("Tunr") },
                    secondaryLabel = { Text("${BuildConfig.VERSION_NAME} (${BuildConfig.TUNR_BUILD})") },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Chip(
                    onClick = { PhoneLink.refresh() },
                    label = { Text(stringResource(R.string.phone)) },
                    secondaryLabel = { Text(stringResource(if (reachable) R.string.connected else R.string.not_connected)) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
