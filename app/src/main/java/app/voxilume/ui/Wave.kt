package app.voxilume.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import app.voxilume.voice.VoiceSettings
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val BARS = 64
private const val BARS_PER_SECOND = 7

/** Loudness of a made-up sentence: words with a gap after each, never quite even. */
private val sentence = FloatArray(BARS).also { bars ->
    val random = Random(7)
    var at = 0
    for (word in listOf(8, 5, 10, 6, 9, 4, 7)) { // with the gaps 63 bars
        for (i in 0 until word) bars[at + i] = sin(PI * (i + 0.6) / (word + 0.2)).toFloat() * (0.45f + 0.55f * random.nextFloat())
        at += word + 2
    }
}

/** For pictures only: how far a voice is from an ordinary one of 130 Hz. */
val VoiceSettings.height get() = pitch + if (aim > 0) 12 * log2(aim / 130) else 0f

/** Low voices are blue, high ones coral, the owner's own pitch violet. Each can be seen on white and on black. */
fun tint(pitch: Float): Color =
    if (pitch < 0) lerp(Color(0xFF7C5CFC), Color(0xFF2F7DEB), (-pitch / 7).coerceAtMost(1f)) else lerp(Color(0xFF7C5CFC), Color(0xFFE8552F), (pitch / 7).coerceAtMost(1f))

/**
 * The owner's voice comes in from the left and leaves as [voice] on the right. Drawn from its real settings: a low voice is wide and
 * slow, a high one thin and dense, a robot even. Without [changed] it leaves as it came. Decoration, so screen readers skip it.
 */
@Composable
fun VoiceWave(voice: VoiceSettings, changed: Boolean, moving: Boolean, modifier: Modifier = Modifier) {
    val out = if (changed) voice else VoiceSettings()
    val pitch by animateFloatAsState(out.height, tween(500), label = "pitch")
    val tone by animateFloatAsState(out.tone + 0.3f * (out.height - out.pitch), tween(500), label = "tone")
    val lively by animateFloatAsState(out.lively, tween(500), label = "lively")
    val robot by animateFloatAsState(out.robot, tween(500), label = "robot")
    val colour by animateFloatAsState(if (changed) 1f else 0f, tween(500), label = "colour")
    // Android stops this by itself when the owner has turned animations off.
    val passed = if (!moving) null else rememberInfiniteTransition(label = "wave").animateFloat(
        0f, BARS.toFloat(), infiniteRepeatable(tween(BARS * 1000 / BARS_PER_SECOND, easing = LinearEasing)), label = "passed",
    )
    val own = colorScheme.onBackground
    val gate = colorScheme.outline
    Canvas(modifier.clipToBounds()) {
        val now = passed?.value ?: 20.5f
        val middle = size.width * 0.44f
        val near = 7.dp.toPx() // keeps the line itself clear
        val step = 8.dp.toPx()
        val outStep = step / 2f.pow(pitch / 14)
        val first = floor(now).toInt()
        var i = 0
        while (i * step < middle) {
            val k = first + 1 + i++
            bar(middle - near - (k - now) * step, loud(k), step * 0.42f, own)
        }
        i = 0
        while (middle + i * outStep < size.width) {
            val k = first - i++
            val even = (loud(k) * 3).roundToInt() / 3f
            val tall = (0.42f + (loud(k) - 0.42f) * lively).let { if (loud(k) == 0f) 0f else it + (even - it) * robot }
            bar(middle + near + (now - k) * outStep, tall, outStep * 0.42f * 2f.pow(-tone / 10), lerp(own, tint(pitch), colour))
        }
        drawLine(gate, Offset(middle, 0f), Offset(middle, size.height), 2.dp.toPx(), StrokeCap.Round)
    }
}

private fun loud(bar: Int) = sentence[bar.mod(BARS)]

private fun DrawScope.bar(x: Float, height: Float, width: Float, color: Color) {
    val half = max(0f, (size.height * height.coerceIn(0f, 1f) - width) / 2)
    drawLine(color, Offset(x, center.y - half), Offset(x, center.y + half), width, StrokeCap.Round)
}
