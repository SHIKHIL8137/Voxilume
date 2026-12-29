@file:OptIn(ExperimentalMaterial3Api::class)

package app.voxilume.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.voxilume.R
import kotlin.math.roundToInt

internal val PageWidth = 560.dp

/** A fixed header over a page that scrolls, clear of the system bars. */
@Composable
fun Page(title: String, start: @Composable () -> Unit = {}, end: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    val bars = WindowInsets.safeDrawing
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(bars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.widthIn(max = PageWidth).fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            start()
            Text(title, Modifier.weight(1f).padding(horizontal = 12.dp).semantics { heading() }, style = typography.titleMedium)
            end()
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .windowInsetsPadding(bars.only(WindowInsetsSides.Bottom)).padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = PageWidth).fillMaxWidth(), content = content)
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().border(1.dp, colorScheme.line, Corners), content = content)

@Composable
fun IconAction(@DrawableRes icon: Int, label: String, onClick: () -> Unit) =
    IconButton(onClick) { Icon(painterResource(icon), label) }

private val ButtonPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Button(onClick, modifier.heightIn(min = 48.dp), shape = Corners, contentPadding = ButtonPadding) { Text(text) }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = OutlinedButton(
    onClick, modifier.heightIn(min = 48.dp), enabled, Corners, border = BorderStroke(1.dp, colorScheme.line), contentPadding = ButtonPadding,
) { Text(text) }

@Composable
fun RowIcon(@DrawableRes icon: Int) = Box(Modifier.size(36.dp).background(colorScheme.surfaceVariant, Corners), Alignment.Center) {
    Icon(painterResource(icon), null, Modifier.size(20.dp))
}

/** Only the picture of a switch; the row around it is what one taps. */
@Composable
fun Toggle(on: Boolean) =
    Switch(
        on, onCheckedChange = null,
        thumbContent = {}, // keeps the thumb the same size when off
        colors = SwitchDefaults.colors(
            checkedThumbColor = colorScheme.background, checkedTrackColor = colorScheme.primary,
            uncheckedThumbColor = colorScheme.background, uncheckedTrackColor = colorScheme.outline, uncheckedBorderColor = Color.Transparent,
        ),
    )

/** The whole row is the switch. */
@Composable
fun SwitchRow(
    text: String, on: Boolean, note: String? = null, style: TextStyle = typography.bodyLarge, @DrawableRes icon: Int? = null,
    onChange: (Boolean) -> Unit,
) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (icon != null) RowIcon(icon)
    Column(Modifier.weight(1f)) {
        Text(text, style = style)
        if (note != null) Text(note, color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
    }
    Toggle(on)
}

@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit) = Surface(
    selected, onClick, Modifier.semantics { role = Role.RadioButton },
    shape = Corners,
    color = if (selected) colorScheme.primary else colorScheme.background,
    contentColor = if (selected) colorScheme.onPrimary else colorScheme.onBackground,
    border = BorderStroke(1.dp, if (selected) colorScheme.primary else colorScheme.line),
) {
    Box(Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp), Alignment.Center) { Text(text, style = typography.labelLarge) }
}

/** [low] and [high] say in plain words what its two ends do. The filled part runs from [neutral], so it shows how far this is from the real voice. A double tap goes back there. */
@Composable
fun VoiceSlider(
    @StringRes name: Int, @StringRes low: Int, @StringRes high: Int, shown: String, value: Float, range: ClosedFloatingPointRange<Float>, neutral: Float, step: Float,
    onChange: (Float) -> Unit, onDone: () -> Unit,
) {
    val label = stringResource(name)
    val reset by rememberUpdatedState { onChange(neutral); onDone() }
    val resetLabel = stringResource(R.string.reset, label)
    val (rest, fill, back) = Triple(colorScheme.line, colorScheme.primary, colorScheme.background)
    Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
        // The slider itself speaks both texts.
        Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(label, Modifier.weight(1f), style = typography.labelLarge)
            Text(shown, color = colorScheme.onSurfaceVariant, style = typography.labelLarge.copy(fontFeatureSettings = "tnum"))
        }
        Slider(
            value, { onChange((it / step).roundToInt() * step) },
            Modifier.onDoubleTap { reset() }.semantics {
                contentDescription = label
                stateDescription = shown
                customActions = listOf(CustomAccessibilityAction(resetLabel) { reset(); true })
            },
            onValueChangeFinished = onDone,
            valueRange = range,
            thumb = { Box(Modifier.size(20.dp).background(back, CircleShape).border(2.dp, fill, CircleShape)) },
            track = {
                Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                    fun at(v: Float) = Offset(size.width * (v - range.start) / (range.endInclusive - range.start), center.y)
                    drawLine(rest, at(range.start), at(range.endInclusive), size.height, StrokeCap.Round)
                    drawLine(fill, at(neutral), at(value), size.height, StrokeCap.Round)
                }
            },
        )
        Row(Modifier.clearAndSetSemantics {}, Arrangement.SpaceBetween) {
            Text(stringResource(low), Modifier.weight(1f), color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
            Text(stringResource(high), color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
        }
    }
}

/** Sees touches before the slider does, and keeps the second tap from it. */
private fun Modifier.onDoubleTap(action: () -> Unit) = pointerInput(Unit) {
    var lastTap = -1000L
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.uptimeMillis - lastTap < viewConfiguration.doubleTapTimeoutMillis) {
            lastTap = -1000L
            down.consume()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
            action()
        } else {
            waitForUpOrCancellation(PointerEventPass.Initial)?.let { lastTap = it.uptimeMillis }
        }
    }
}
