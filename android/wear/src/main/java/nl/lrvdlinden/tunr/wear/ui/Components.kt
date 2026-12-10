package nl.lrvdlinden.tunr.wear.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import nl.lrvdlinden.tunr.wear.StationIcons
import nl.lrvdlinden.tunr.wear.Station

/** Zenderlogo (SPEC §1-keten), met monogram op een kleurverloop als terugval */
@Composable
fun StationLogo(station: Station, size: Dp, artwork: String? = null) {
    val context = LocalContext.current
    val candidates by produceState(initialValue = listOfNotNull(artwork), station.uuid, artwork) {
        value = listOfNotNull(artwork) + StationIcons.candidates(station)
    }
    var index by remember(station.uuid, artwork) { mutableIntStateOf(0) }
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.22f)).background(WTheme.palette(station.displayName)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            station.monogram,
            fontSize = (size.value * 0.36f).sp,
            fontWeight = FontWeight.Black,
            color = Color.White,
            maxLines = 1,
        )
        val url = candidates.getOrNull(index)
        if (url != null) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(url).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                onError = { index++ },
                onSuccess = { st ->
                    val w = st.result.drawable.intrinsicWidth
                    if (w in 1 until StationIcons.minPx(url)) index++
                },
            )
        }
    }
}

/** Drie oranje balkjes die bewegen tijdens het afspelen */
@Composable
fun Bars(playing: Boolean) {
    val t = rememberInfiniteTransition(label = "bars")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "p")
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(11.dp)) {
        val lo = listOf(4f, 10f, 6f)
        val hi = listOf(9f, 5f, 11f)
        for (i in 0..2) {
            val h = if (playing) lo[i] + (hi[i] - lo[i]) * phase else 3f
            Box(Modifier.width(3.dp).height(h.dp).clip(CircleShape).background(WTheme.accent))
        }
    }
}

@Composable
fun StationChip(station: Station, active: Boolean, onClick: () -> Unit) {
    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ChipDefaults.secondaryChipColors(),
        icon = { StationLogo(station, 30.dp) },
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(station.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (active) { Box(Modifier.width(6.dp)); Bars(true) }
            }
        },
        secondaryLabel = if (station.subtitle.isNotEmpty()) {
            { Text(station.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis, color = WTheme.secondary) }
        } else null,
    )
}

/** Het "LR"-merk van lrvdlinden.app (ontwerpraster 512, paden letterlijk uit LRLogo in MoreAppsCard.swift) */
@Composable
fun LRLogo(size: Dp) {
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 512f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)
        drawRoundRect(DeveloperBrand.logoTile, cornerRadius = CornerRadius(116 * s, 116 * s))
        val letters = Path().apply {
            // L
            moveTo(132 * s, 146 * s); lineTo(132 * s, 370 * s); lineTo(232 * s, 370 * s)
            // R: stam + boog (middelpunt 340,208, straal 62, van -90° tot 90° met de klok mee)
            moveTo(292 * s, 370 * s); lineTo(292 * s, 146 * s); lineTo(340 * s, 146 * s)
            arcTo(Rect(p(340f, 208f), 62 * s), -90f, 180f, false)
            lineTo(292 * s, 270 * s)
            // R: poot
            moveTo(338 * s, 270 * s); lineTo(390 * s, 370 * s)
        }
        drawPath(letters, Color.White, style = Stroke(width = 46 * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val c = p(404f, 126f)
        drawCircle(DeveloperBrand.logoDot, radius = 34 * s, center = c)
        drawCircle(DeveloperBrand.logoTile, radius = 34 * s, center = c, style = Stroke(width = 14 * s))
    }
}

/** Kaart "Meer apps van de ontwikkelaar", compact (zoals op de Apple Watch): logo, titel, subtitel */
@Composable
fun MoreAppsCard(title: String, subtitle: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(DeveloperBrand.surface)
            .border(1.dp, DeveloperBrand.line, shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.border(1.dp, DeveloperBrand.line, RoundedCornerShape(40.dp * 116f / 512f))) { LRLogo(40.dp) }
        Box(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = DeveloperBrand.accent)
            Text(subtitle, fontSize = 12.sp, color = DeveloperBrand.muted)
        }
    }
}
