package it.tvlauncher.home.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import it.tvlauncher.home.weather.Condition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val SunColor = Color(0xFFFFC94D)
private val MoonColor = Color(0xFFE8ECFF)
private val CloudLight = Color(0xFFF2F5FA)
private val CloudDark = Color(0xFFAEB8C9)
private val RainColor = Color(0xFF6CB6FF)
private val BoltColor = Color(0xFFFFD84D)

/** Weather glyphs drawn with shapes: no icon font, no emoji, identical on every device. */
@Composable
fun WeatherIcon(condition: Condition, isDay: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val s = size.minDimension
        when (condition) {
            Condition.CLEAR -> if (isDay) sun(Offset(s * .5f, s * .5f), s * .22f) else moon(Offset(s * .5f, s * .5f), s * .27f)
            Condition.PARTLY -> {
                if (isDay) sun(Offset(s * .36f, s * .36f), s * .16f) else moon(Offset(s * .36f, s * .36f), s * .2f)
                cloud(s * .16f, s * .34f, s * .78f, CloudLight)
            }
            Condition.CLOUDY -> cloud(s * .08f, s * .24f, s * .86f, CloudLight)
            Condition.FOG -> {
                cloud(s * .1f, s * .12f, s * .8f, CloudDark)
                for (i in 0..2) {
                    val y = s * (.66f + i * .11f)
                    drawLine(CloudLight, Offset(s * .22f, y), Offset(s * .78f, y), strokeWidth = s * .05f, cap = StrokeCap.Round)
                }
            }
            Condition.DRIZZLE, Condition.RAIN -> {
                cloud(s * .1f, s * .1f, s * .8f, CloudDark)
                val drops = if (condition == Condition.RAIN) 3 else 2
                for (i in 0 until drops) {
                    val x = s * (.34f + i * .16f)
                    drawLine(RainColor, Offset(x, s * .64f), Offset(x - s * .05f, s * .84f), strokeWidth = s * .05f, cap = StrokeCap.Round)
                }
            }
            Condition.SNOW -> {
                cloud(s * .1f, s * .1f, s * .8f, CloudDark)
                for (i in 0..2) {
                    drawCircle(CloudLight, s * .035f, Offset(s * (.33f + i * .17f), s * (.70f + (i % 2) * .1f)))
                }
            }
            Condition.STORM -> {
                cloud(s * .1f, s * .08f, s * .8f, Color(0xFF8A94A8))
                val bolt = Path().apply {
                    moveTo(s * .54f, s * .52f)
                    lineTo(s * .40f, s * .76f)
                    lineTo(s * .50f, s * .76f)
                    lineTo(s * .44f, s * .96f)
                    lineTo(s * .64f, s * .68f)
                    lineTo(s * .53f, s * .68f)
                    close()
                }
                drawPath(bolt, BoltColor)
            }
        }
    }
}

private fun DrawScope.sun(c: Offset, r: Float) {
    drawCircle(SunColor, r, c)
    for (i in 0 until 8) {
        val a = i * PI / 4
        val d = Offset(cos(a).toFloat(), sin(a).toFloat())
        drawLine(SunColor, c + d * (r * 1.45f), c + d * (r * 1.85f), strokeWidth = r * .26f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.moon(c: Offset, r: Float) {
    val disc = Path().apply { addOval(Rect(c, r)) }
    val bite = Path().apply { addOval(Rect(Offset(c.x + r * .5f, c.y - r * .25f), r * .85f)) }
    drawPath(Path.combine(PathOperation.Difference, disc, bite), MoonColor)
}

/** A cloud of width [w] whose bounding box starts at ([x], [y]). */
private fun DrawScope.cloud(x: Float, y: Float, w: Float, color: Color) {
    val h = w * .55f
    drawCircle(color, w * .22f, Offset(x + w * .30f, y + h * .55f))
    drawCircle(color, w * .28f, Offset(x + w * .55f, y + h * .40f))
    drawCircle(color, w * .20f, Offset(x + w * .78f, y + h * .62f))
    drawRoundRect(color, Offset(x + w * .08f, y + h * .55f), Size(w * .84f, h * .45f), CornerRadius(h * .22f))
}
