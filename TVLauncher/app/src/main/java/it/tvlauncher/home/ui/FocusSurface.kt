package it.tvlauncher.home.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * The one interactive building block of the launcher: a translucent glass surface that grows and
 * gets a bright ring when focused with the remote. Everything selectable is built on it.
 */
@Composable
fun FocusSurface(
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    focusRequester: FocusRequester? = null,
    focusedScale: Float = 1.08f,
    selected: Boolean = false,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) focusedScale else 1f, label = "focusScale")

    var m = modifier
        .zIndex(if (focused) 1f else 0f) // keep the grown tile above its neighbours
        .graphicsLayer { scaleX = scale; scaleY = scale }
    if (focusRequester != null) m = m.focusRequester(focusRequester)

    Box(
        modifier = m
            .clip(shape)
            .background(Color.White.copy(alpha = if (focused) 0.26f else 0.10f))
            .border(
                width = if (focused || selected) 3.dp else 1.dp,
                color = when {
                    focused -> accent
                    selected -> accent.copy(alpha = 0.7f)
                    else -> Color.White.copy(alpha = 0.10f)
                },
                shape = shape,
            )
            .onFocusChanged { focused = it.isFocused } // must sit before the focusable (clickable)
            .clickable(onClick = onClick),
    ) { content(focused) }
}
