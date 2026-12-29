package app.voxilume.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import app.voxilume.R
import app.voxilume.control.ENGINE_NEEDS
import app.voxilume.control.Need
import app.voxilume.control.Saved
import app.voxilume.control.Status
import app.voxilume.control.UiState
import app.voxilume.control.status
import app.voxilume.control.statusText
import app.voxilume.engine.EngineState
import app.voxilume.engine.RECORDED
import app.voxilume.engine.Test
import app.voxilume.engine.UNHEARD
import app.voxilume.voice.BUILT_IN
import app.voxilume.voice.Preset
import app.voxilume.voice.VoiceSettings
import java.text.DecimalFormat
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    ui: UiState,
    onSwitch: (Boolean) -> Unit,
    /** Every step while a slider moves; [onVoiceDone] follows when it stops. */
    onVoice: (VoiceSettings) -> Unit,
    onVoiceDone: () -> Unit,
    onSave: (String) -> Boolean,
    onDelete: (String) -> Unit,
    onTest: (Test) -> Unit,
    onRetry: () -> Unit,
    onRealVoice: () -> Unit,
    onFix: (Need) -> Unit,
    onSettings: () -> Unit,
) = Page(
    stringResource(R.string.app_name),
    end = { IconAction(R.drawable.ic_gear, stringResource(R.string.settings), onSettings) },
) {
    StatusLine(ui)
    val heard = ui.status == Status.CALL_CHANGED || ui.status == Status.PREVIEW_PLAYING
    VoiceWave(
        // Like the words above it, it never shows a changed voice while the real one may be going out.
        ui.saved.voice, changed = heard || ui.saved.on && ui.status == Status.READY, moving = heard,
        Modifier.padding(bottom = 24.dp).fillMaxWidth().height(64.dp),
    )
    when (ui.status) {
        Status.PROBLEM -> Problem(ui, onRetry, onRealVoice)
        Status.OFFLINE -> QuietButton(stringResource(R.string.try_again), Modifier.padding(bottom = 24.dp), onClick = onRetry)
        else -> {}
    }
    SetupSteps(ui.needs, onFix)
    Panel {
        val note = if (ui.saved.apps.isEmpty()) stringResource(R.string.no_app_chosen) else null
        SwitchRow(stringResource(R.string.change_my_voice), ui.saved.on, note, typography.titleMedium, onChange = onSwitch)
    }
    Hear(ui, onTest)
    Voices(ui.saved, onPick = { onVoice(it); onVoiceDone() }, onSave, onDelete)
    Spacer(Modifier.height(16.dp))
    Sliders(ui.saved.voice, onVoice, onVoiceDone)
}

/** One sentence of the owner repeats while they tap and slide. Its height hardly changes, so nothing moves away from under a finger. */
@Composable
private fun Hear(ui: UiState, onTest: (Test) -> Unit) = Panel(Modifier.padding(top = 12.dp, bottom = 20.dp)) {
    val recording = ui.engine == EngineState.PREVIEW_RECORDING
    val playing = ui.engine == EngineState.PREVIEW_PLAYING
    val recorded = playing || ui.detail == RECORDED
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Column {
            Text(stringResource(R.string.hear), Modifier.semantics { heading() }, style = typography.titleMedium)
            Text(
                stringResource(
                    when {
                        ui.needs.any(ENGINE_NEEDS::contains) -> R.string.hear_setup
                        recording -> R.string.hear_recording
                        recorded -> R.string.hear_change
                        ui.detail == UNHEARD -> R.string.hear_unheard
                        else -> R.string.hear_start
                    },
                ),
                color = colorScheme.onSurfaceVariant, minLines = 2, style = typography.bodyMedium,
            )
        }
        if (recording) Box(Modifier.height(48.dp).fillMaxWidth(), Alignment.Center) {
            val passed = remember { Animatable(0f) }
            LaunchedEffect(Unit) { passed.animateTo(1f, tween(5000, easing = LinearEasing)) }
            LinearProgressIndicator({ passed.value }, Modifier.fillMaxWidth(), trackColor = colorScheme.line)
        } else if (recorded) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MainButton(stringResource(if (playing) R.string.stop else R.string.listen), Modifier.weight(1f)) { onTest(if (playing) Test.STOP else Test.PLAY) }
            QuietButton(stringResource(R.string.speak_again), Modifier.weight(1f)) { onTest(Test.RECORD) }
        } else QuietButton(stringResource(R.string.speak), Modifier.fillMaxWidth(), ui.engine == EngineState.READY) { onTest(Test.RECORD) }
    }
}

/** The one large thing on the screen. It has a colour only when the changed voice is live or something is wrong. */
@Composable
private fun StatusLine(ui: UiState) = Text(
    ui.statusText(LocalContext.current),
    Modifier.padding(top = 8.dp, bottom = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
    color = ui.status.colour(),
    minLines = 2, // the controls below stay in place when the text changes
    style = typography.headlineMedium,
)

@Composable
fun Status.colour() = when (this) {
    Status.CALL_CHANGED -> colorScheme.live
    Status.PROBLEM -> colorScheme.error
    else -> colorScheme.onBackground
}

@Composable
fun Problem(ui: UiState, onRetry: () -> Unit, onRealVoice: () -> Unit) {
    Text(stringResource(if (ui.detail == "mic") R.string.problem_mic else R.string.problem_effect), color = colorScheme.onSurfaceVariant)
    FlowRow(
        Modifier.padding(top = 12.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MainButton(stringResource(R.string.try_again), onClick = onRetry)
        QuietButton(stringResource(R.string.use_real_voice), onClick = onRealVoice)
    }
}

@Composable
private fun Voices(saved: Saved, onPick: (VoiceSettings) -> Unit, onSave: (String) -> Boolean, onDelete: (String) -> Unit) {
    var naming by rememberSaveable { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (preset in BUILT_IN + saved.mine) {
            Choice(preset.name, preset.voice == saved.voice) { onPick(preset.voice) }
        }
        OutlinedIconButton({ naming = true }, shape = Corners, border = BorderStroke(1.dp, colorScheme.line)) {
            Icon(painterResource(R.drawable.ic_add), stringResource(R.string.save_voice), Modifier.size(20.dp))
        }
    }
    // The sliders keep the deleted voice, so "+" brings it back.
    saved.mine.filter { it.voice == saved.voice }.forEach { preset ->
        TextButton({ onDelete(preset.name) }, shape = Corners) { Text(stringResource(R.string.delete_voice, preset.name)) }
    }
    if (naming) NameDialog(onSave) { naming = false }
}

@Composable
private fun NameDialog(onSave: (String) -> Boolean, onClose: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var refused by rememberSaveable { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val save = { if (onSave(name)) onClose() else refused = true }
    AlertDialog(
        onClose,
        confirmButton = { TextButton(save, shape = Corners) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClose, shape = Corners) { Text(stringResource(R.string.cancel)) } },
        title = { Text(stringResource(R.string.save_voice), style = typography.titleMedium) },
        text = {
            LaunchedEffect(Unit) { focus.requestFocus() } // in here, because the field exists only once the dialog does
            OutlinedTextField(
                name, { name = it.take(24); refused = false },
                Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text(stringResource(R.string.voice_name)) },
                supportingText = if (refused) ({ Text(stringResource(R.string.name_refused)) }) else null,
                isError = refused,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                singleLine = true,
                shape = Corners,
            )
        },
        shape = Corners,
        containerColor = colorScheme.background,
    )
}

@Composable
private fun Sliders(voice: VoiceSettings, onVoice: (VoiceSettings) -> Unit, onDone: () -> Unit) = Column {
    var all by rememberSaveable { mutableStateOf(false) }
    PitchSlider(voice, onVoice, onDone)
    VoiceSlider(R.string.tone, R.string.thicker, R.string.thinner, shown(voice.tone, voice), voice.tone, -6f..6f, 0f, 0.5f, { onVoice(voice.copy(tone = it)) }, onDone)
    if (all) {
        VoiceSlider(R.string.bright, R.string.muffled, R.string.clear, signed(voice.bright), voice.bright, -6f..6f, 0f, 0.5f, { onVoice(voice.copy(bright = it)) }, onDone)
        VoiceSlider(R.string.breath, R.string.firm, R.string.airy, percent(voice.breath), voice.breath, 0f..1f, 0f, 0.05f, { onVoice(voice.copy(breath = it)) }, onDone)
        VoiceSlider(R.string.lively, R.string.flat, R.string.lively_end, percent(voice.lively), voice.lively, 0f..2f, 1f, 0.05f, { onVoice(voice.copy(lively = it)) }, onDone)
        VoiceSlider(R.string.shake, R.string.steady, R.string.shaky, percent(voice.shake), voice.shake, 0f..1f, 0f, 0.05f, { onVoice(voice.copy(shake = it)) }, onDone)
        VoiceSlider(R.string.robot, R.string.human, R.string.robot, percent(voice.robot), voice.robot, 0f..1f, 0f, 0.05f, { onVoice(voice.copy(robot = it)) }, onDone)
    }
    VoiceSlider(R.string.volume, R.string.quieter, R.string.louder, percent(voice.volume), voice.volume, 0f..2f, 1f, 0.05f, { onVoice(voice.copy(volume = it)) }, onDone)
    TextButton({ all = !all }, Modifier.offset(x = (-12).dp), shape = Corners) { // its text in line with the labels
        Text(stringResource(if (all) R.string.fewer_sliders else R.string.more_sliders))
    }
}

@Composable
fun PitchSlider(voice: VoiceSettings, onVoice: (VoiceSettings) -> Unit, onDone: () -> Unit) =
    VoiceSlider(R.string.pitch, R.string.lower, R.string.higher, shown(voice.pitch, voice), voice.pitch, -12f..12f, 0f, 0.5f, { onVoice(voice.copy(pitch = it)) }, onDone)

/** A voice with an aim finds its own pitch and tone, and the slider adds to that. */
@Composable
private fun shown(value: Float, voice: VoiceSettings) = when {
    voice.aim == 0f -> signed(value)
    value == 0f -> stringResource(R.string.auto)
    else -> stringResource(R.string.auto_and, signed(value))
}

private fun signed(value: Float) = if (value == 0f) "0" else DecimalFormat("+0.#;-0.#").format(value)

@Composable
private fun percent(value: Float) = stringResource(R.string.percent, (value * 100).roundToInt())

private class States : PreviewParameterProvider<UiState> {
    private val mine = listOf(Preset("Old man", VoiceSettings(pitch = -6f)))
    private val connected = EngineState.entries.map { UiState(Saved(on = true, mine = mine), engine = it, callApp = "WhatsApp") }
    override val values = connected.asSequence() + sequenceOf(
        UiState(engine = EngineState.READY, detail = RECORDED),
        UiState(engine = EngineState.READY, detail = UNHEARD),
        UiState(),
        UiState(needs = listOf(Need.PAIR, Need.ALLOW_ALERTS, Need.ALLOW_BACKGROUND)),
        UiState(Saved(on = true, apps = emptySet()), listOf(Need.DEVELOPER)),
        UiState(Saved(on = true), listOf(Need.WIFI), muted = true),
    )
}

@Composable
private fun Shown(ui: UiState) = VoiceTheme { HomeScreen(ui, {}, {}, {}, { false }, {}, {}, {}, {}, {}, {}) }

@PreviewLightDark
@Composable
private fun HomePreview(@PreviewParameter(States::class) ui: UiState) = Shown(ui)

@Preview(fontScale = 2f, widthDp = 360, heightDp = 1600)
@Composable
private fun LargeTextPreview() = Shown(States().values.first { it.status == Status.PROBLEM })
