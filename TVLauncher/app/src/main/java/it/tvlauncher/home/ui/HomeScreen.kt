package it.tvlauncher.home.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import it.tvlauncher.home.WeatherUi
import it.tvlauncher.home.cast.CastStatus
import it.tvlauncher.home.data.AppEntry
import it.tvlauncher.home.data.TempUnit
import it.tvlauncher.home.weather.DayForecast
import it.tvlauncher.home.weather.Place
import it.tvlauncher.home.weather.Weather
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private val Ita: Locale = Locale.ITALIAN

/** 50/50 split: clock and weather on the left, app tiles on the right. */
@Composable
fun HomeScreen(
    apps: List<AppEntry>,
    weather: WeatherUi,
    address: String?,
    place: Place,
    unit: TempUnit,
    use24h: Boolean,
    accent: Color,
    homePresses: Int,
    sending: Boolean,
    viewers: Int,
    onLaunch: (AppEntry) -> Unit,
    onOpenCast: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 56.dp, vertical = 36.dp),
    ) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(end = 36.dp),
        ) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                ClockBlock(use24h)
                Column {
                    WeatherBlock(weather, place, unit)
                    Text(
                        address ?: "Rete non connessa",
                        color = Color.White.copy(alpha = 0.4f),
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    val ip = CastStatus.ip(address)
                    if (sending && ip != null) CastStatusLine(ip, viewers, Modifier.padding(top = 6.dp))
                }
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            AppGrid(apps, accent, homePresses, sending, onLaunch, onOpenCast, onOpenSettings)
        }
    }
}

// ---------------------------------------------------------------- clock

@Composable
private fun ClockBlock(use24h: Boolean) {
    val now by rememberMinuteClock()
    val time = now.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm", Ita))
    val suffix = if (use24h) "" else if (now.hour < 12) "AM" else "PM"
    val date = now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Ita)).replaceFirstChar { it.uppercase() }

    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(time, color = Color.White, fontSize = 92.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp)
            if (suffix.isNotEmpty()) {
                Text(suffix, color = Color.White.copy(alpha = 0.8f), fontSize = 24.sp, modifier = Modifier.padding(start = 10.dp, bottom = 22.dp))
            }
        }
        Text(date, color = Color.White.copy(alpha = 0.85f), fontSize = 24.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
private fun rememberMinuteClock(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        value = LocalDateTime.now()
        delay(60_000L - System.currentTimeMillis() % 60_000L + 50L) // wake just after the minute turns
    }
}

// ---------------------------------------------------------------- weather

@Composable
private fun WeatherBlock(ui: WeatherUi, place: Place, unit: TempUnit) {
    when (ui) {
        WeatherUi.Loading -> Text("Meteo in caricamento…", color = Color.White.copy(alpha = 0.7f), fontSize = 24.sp)
        WeatherUi.Unavailable -> Column {
            Text("Meteo non disponibile", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Light)
            Text("Controllo la rete e riprovo a breve.", color = Color.White.copy(alpha = 0.65f), fontSize = 20.sp)
        }
        is WeatherUi.Ready -> ReadyWeather(ui.weather, ui.stale, place, unit)
    }
}

@Composable
private fun ReadyWeather(w: Weather, stale: Boolean, place: Place, unit: TempUnit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WeatherIcon(w.condition, w.isDay, Modifier.size(84.dp))
            Spacer(Modifier.width(16.dp))
            Text("${w.temperature.roundToInt()}", color = Color.White, fontSize = 76.sp, fontWeight = FontWeight.Light)
            Text(unit.symbol, color = Color.White.copy(alpha = 0.7f), fontSize = 28.sp, modifier = Modifier.padding(start = 4.dp, bottom = 30.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(w.condition.label, color = Color.White, fontSize = 26.sp)
        Text(place.name, color = Color.White.copy(alpha = 0.9f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Text("Min ${temp(w.todayMin)}   Max ${temp(w.todayMax)}", color = Color.White.copy(alpha = 0.7f), fontSize = 18.sp)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            w.days.take(5).forEachIndexed { i, d -> DayChip(i, d, Modifier.weight(1f)) }
        }
        Spacer(Modifier.height(8.dp))
        val at = Instant.ofEpochMilli(w.fetchedAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm", Ita))
        Text(
            if (stale) "Offline, ultimo aggiornamento $at" else "Aggiornato alle $at",
            color = Color.White.copy(alpha = if (stale) 0.5f else 0.4f),
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun DayChip(index: Int, d: DayForecast, modifier: Modifier = Modifier) {
    val label = if (index == 0) "Oggi" else d.date.format(DateTimeFormatter.ofPattern("EEE", Ita)).replaceFirstChar { it.uppercase() }
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 1)
        WeatherIcon(d.condition, isDay = true, Modifier.size(34.dp).padding(vertical = 2.dp))
        Text(temp(d.max), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(temp(d.min), color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp)
    }
}

private fun temp(t: Double): String = "${t.roundToInt()}°"

// ---------------------------------------------------------------- apps

@Composable
private fun AppGrid(
    apps: List<AppEntry>,
    accent: Color,
    homePresses: Int,
    sending: Boolean,
    onLaunch: (AppEntry) -> Unit,
    onOpenCast: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val first = remember { FocusRequester() }
    // Land on the first app at start and every time HOME is pressed.
    LaunchedEffect(apps.isNotEmpty(), homePresses) {
        if (apps.isEmpty()) return@LaunchedEffect
        repeat(10) {
            if (runCatching { first.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(80) // the tile is not attached on the very first frame
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(apps, key = { it.key }) { app ->
            val isFirst = app.key == apps.first().key
            FocusSurface(
                accent = accent,
                onClick = { onLaunch(app) },
                modifier = Modifier.aspectRatio(1f),
                focusRequester = if (isFirst) first else null,
            ) { focused -> TileContent(app.label, focused) { AppIcon(app) } }
        }
        item(key = "__aircast__") {
            FocusSurface(
                accent = accent,
                onClick = onOpenCast,
                modifier = Modifier.aspectRatio(1f),
                focusRequester = if (apps.isEmpty()) first else null,
            ) { focused -> TileContent("TVAirCast", focused) { CastIcon(sending) } }
        }
        item(key = "__settings__") {
            FocusSurface(
                accent = accent,
                onClick = onOpenSettings,
                modifier = Modifier.aspectRatio(1f),
            ) { focused -> TileContent("Impostazioni", focused) { GearIcon() } }
        }
    }
}

@Composable
private fun TileContent(label: String, focused: Boolean, icon: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun AppIcon(app: AppEntry) {
    val icon = app.icon
    if (icon != null) {
        Image(icon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(0.92f))
    } else {
        Text(app.label.take(1).uppercase(), color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Light)
    }
}

/** A screen with broadcast waves coming out of its corner; a pulsing red dot while sharing. */
@Composable
private fun CastIcon(sending: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize(0.66f)
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val stroke = size.minDimension * 0.08f
                    drawRoundRect(
                        Color.White,
                        topLeft = Offset(stroke / 2, h * 0.14f),
                        size = Size(w - stroke, h * 0.72f),
                        cornerRadius = CornerRadius(stroke * 1.6f),
                        style = Stroke(stroke),
                    )
                    val origin = Offset(w * 0.18f, h * 0.78f)
                    for (i in 1..3) {
                        val r = size.minDimension * 0.16f * i
                        drawArc(
                            Color.White,
                            startAngle = 270f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(origin.x - r, origin.y - r),
                            size = Size(2 * r, 2 * r),
                            style = Stroke(stroke, cap = StrokeCap.Round),
                        )
                    }
                    drawCircle(Color.White, stroke * 0.9f, origin)
                },
        )
        if (sending) PulsingDot(Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 2.dp), size = 14.dp)
    }
}

@Composable
private fun GearIcon() {
    Box(
        Modifier
            .fillMaxSize(0.62f)
            .drawBehind {
                val c = center
                val r = size.minDimension * 0.28f
                val stroke = size.minDimension * 0.11f
                drawCircle(Color.White, r, c, style = Stroke(stroke))
                for (i in 0 until 8) {
                    val a = i * Math.PI / 4
                    val d = Offset(cos(a).toFloat(), sin(a).toFloat())
                    drawLine(Color.White, c + d * (r + stroke * 0.4f), c + d * (r + stroke * 1.9f), strokeWidth = stroke, cap = StrokeCap.Round)
                }
            },
    )
}
