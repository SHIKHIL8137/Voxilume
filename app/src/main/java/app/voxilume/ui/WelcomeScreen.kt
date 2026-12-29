package app.voxilume.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import app.voxilume.R
import app.voxilume.voice.BUILT_IN

/** Seen once: what the app does, then what it does with the owner's voice. Nothing uses the mic before "I agree". */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    var promised by rememberSaveable { mutableStateOf(false) }
    if (promised) {
        BackHandler { promised = false }
        Sheet(
            top = {
                Text(
                    stringResource(R.string.privacy_title), Modifier.padding(top = 40.dp, bottom = 24.dp).semantics { heading() },
                    style = typography.displaySmall,
                )
                Promises()
            },
            button = { MainButton(stringResource(R.string.agree), Modifier.fillMaxWidth(), onDone) },
        )
    } else {
        Sheet(
            top = { Demo() },
            bottom = {
                Text(stringResource(R.string.welcome_title), Modifier.semantics { heading() }, style = typography.displayMedium)
                Text(
                    stringResource(R.string.welcome_text), Modifier.padding(top = 12.dp, bottom = 12.dp),
                    color = colorScheme.onSurfaceVariant, style = typography.bodyLarge,
                )
            },
            button = { MainButton(stringResource(R.string.get_started), Modifier.fillMaxWidth()) { promised = true } },
        )
    }
}

/** One voice after the other passes by. */
@Composable
private fun ColumnScope.Demo() {
    var shown by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2800)
            shown = (shown + 1) % DEMO.size
        }
    }
    val tall = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * 0.34f).toDp() } // leaves room for the button on small phones
    VoiceWave(DEMO[shown].voice, changed = true, moving = true, Modifier.padding(top = 48.dp).toTheEdges().height(tall))
    Row(Modifier.padding(top = 20.dp).clearAndSetSemantics {}) {
        Text(stringResource(R.string.you), Modifier.weight(0.44f), style = typography.headlineMedium)
        AnimatedContent(DEMO[shown], Modifier.weight(0.56f).padding(start = 8.dp), label = "voice name") {
            Text(it.name, color = tint(it.voice.height), style = typography.headlineMedium)
        }
    }
    Spacer(Modifier.height(40.dp))
}

/** Undoes the margin of [Sheet]. */
private fun Modifier.toTheEdges() = layout { wave, room ->
    val margin = Margin.roundToPx()
    val placed = wave.measure(Constraints.fixedWidth(room.maxWidth + 2 * margin))
    layout(room.maxWidth, placed.height) { placed.place(-margin, 0) }
}

private val Margin = 24.dp

/** Neighbours that look different. */
private val DEMO = listOf("Younger", "Deep", "Woman", "Older", "Robot").map { name -> BUILT_IN.first { it.name == name } }

/** [button] is always in sight. The rest scrolls when it does not fit; until then [bottom] stays next to the button. */
@Composable
private fun Sheet(top: @Composable ColumnScope.() -> Unit, bottom: @Composable ColumnScope.() -> Unit = {}, button: @Composable () -> Unit) =
    Column(Modifier.fillMaxSize().safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.weight(1f).widthIn(max = PageWidth)) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).fillMaxWidth().padding(horizontal = Margin),
                Arrangement.SpaceBetween,
            ) {
                Column(Modifier.fillMaxWidth(), content = top)
                Column(Modifier.fillMaxWidth(), content = bottom)
            }
        }
        Box(Modifier.widthIn(max = PageWidth).padding(horizontal = Margin, vertical = 16.dp)) { button() }
    }

@PreviewLightDark
@Composable
private fun WelcomePreview() = VoiceTheme { WelcomeScreen {} }

@Preview(fontScale = 2f, widthDp = 360)
@Composable
private fun LargeWelcomePreview() = VoiceTheme { WelcomeScreen {} }
