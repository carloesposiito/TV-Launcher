package it.tvlauncher.home.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import it.tvlauncher.home.cast.CastStatus

private val LiveRed = Color(0xFFFF3B30)

/** A red dot that fades in and out slowly: "on air" without a distracting blinking text. */
@Composable
fun PulsingDot(modifier: Modifier = Modifier, size: Dp = 10.dp) {
    val transition = rememberInfiniteTransition(label = "live")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 900, easing = LinearEasing), RepeatMode.Reverse),
        label = "liveAlpha",
    )
    Box(
        modifier
            .size(size)
            .graphicsLayer { this.alpha = alpha }
            .background(LiveRed, CircleShape),
    )
}

/** "● Trasmettendo su 192.168.1.3:8767 · 2 spettatori". One place, used on the home and on the cast page. */
@Composable
fun CastStatusLine(ip: String, viewers: Int, modifier: Modifier = Modifier, alpha: Float = 0.85f) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        PulsingDot(size = 9.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            CastStatus.text(ip, viewers),
            color = Color.White.copy(alpha = alpha),
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
