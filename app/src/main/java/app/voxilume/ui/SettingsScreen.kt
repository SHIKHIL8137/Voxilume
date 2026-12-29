package app.voxilume.ui

import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import app.voxilume.BuildConfig
import app.voxilume.R
import app.voxilume.control.Look

@Composable
fun SettingsScreen(
    apps: List<String>, popup: Boolean, popupAllowed: Boolean, look: Look, onApps: () -> Unit, onPopup: (Boolean) -> Unit, onLook: (Look) -> Unit,
    onPrivacy: () -> Unit, onLicences: () -> Unit, onBack: () -> Unit,
) = Page(
    stringResource(R.string.settings),
    start = { IconAction(R.drawable.ic_back, stringResource(R.string.back), onBack) },
) {
    Group(R.string.in_calls)
    Panel {
        LinkRow(R.drawable.ic_apps, stringResource(R.string.change_my_voice_in), apps.joinToString().ifEmpty { stringResource(R.string.no_app_yet) }, onApps)
        HorizontalDivider(color = colorScheme.line)
        SwitchRow(stringResource(R.string.popup), popup, stringResource(if (popupAllowed) R.string.popup_text else R.string.popup_missing), icon = R.drawable.ic_popup, onChange = onPopup)
    }

    Group(R.string.look)
    Panel {
        Row(Modifier.padding(4.dp).selectableGroup(), Arrangement.spacedBy(4.dp)) {
            for ((value, icon, text) in listOf(
                Triple(Look.SYSTEM, R.drawable.ic_system, R.string.look_system),
                Triple(Look.LIGHT, R.drawable.ic_light, R.string.look_light),
                Triple(Look.DARK, R.drawable.ic_dark, R.string.look_dark),
            )) {
                val chosen = look == value
                val ink = if (chosen) colorScheme.onPrimary else colorScheme.onBackground
                Column(
                    Modifier.weight(1f).clip(Corners).background(if (chosen) colorScheme.primary else colorScheme.background)
                        .selectable(chosen, role = Role.RadioButton) { onLook(value) }.padding(vertical = 12.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally,
                ) {
                    Icon(painterResource(icon), null, Modifier.size(20.dp), tint = ink)
                    Text(stringResource(text), color = ink, style = typography.labelLarge)
                }
            }
        }
    }

    Group(R.string.about)
    Panel {
        LinkRow(R.drawable.ic_shield, stringResource(R.string.privacy), stringResource(R.string.privacy_text), onPrivacy)
        HorizontalDivider(color = colorScheme.line)
        if (BuildConfig.PRIVACY_POLICY.isNotEmpty()) {
            val browser = LocalUriHandler.current
            LinkRow(R.drawable.ic_page, stringResource(R.string.privacy_policy), stringResource(R.string.privacy_policy_text)) {
                runCatching { browser.openUri(BuildConfig.PRIVACY_POLICY) }.onFailure { Log.w("Voice", "No browser", it) }
            }
            HorizontalDivider(color = colorScheme.line)
        }
        LinkRow(R.drawable.ic_code, stringResource(R.string.licences), stringResource(R.string.licences_text), onLicences)
    }
    Text(
        stringResource(R.string.version, BuildConfig.VERSION_NAME), Modifier.fillMaxWidth().padding(top = 24.dp),
        color = colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = typography.bodyMedium,
    )
}

@Composable
private fun Group(title: Int) =
    Text(stringResource(title), Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, style = typography.titleMedium)

@Composable
private fun LinkRow(@DrawableRes icon: Int, text: String, note: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
    Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
) {
    RowIcon(icon)
    Column(Modifier.weight(1f)) {
        Text(text, style = typography.bodyLarge)
        Text(note, color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
    }
    Icon(painterResource(R.drawable.ic_back), null, Modifier.size(18.dp).rotate(180f), tint = colorScheme.onSurfaceVariant)
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) = Page(
    stringResource(R.string.privacy),
    start = { IconAction(R.drawable.ic_back, stringResource(R.string.back), onBack) },
) {
    Text(stringResource(R.string.privacy_title), Modifier.padding(top = 8.dp, bottom = 16.dp), style = typography.headlineMedium)
    Promises()
}

/** Every line here is checked against the code; see "Security" in the README before changing one. */
@Composable
fun Promises() = Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
    Text(stringResource(R.string.consent), style = typography.bodyLarge)
    for ((title, text) in listOf(
        R.string.promise_offline to R.string.promise_offline_text,
        R.string.promise_memory to R.string.promise_memory_text,
        R.string.promise_mute to R.string.promise_mute_text,
        R.string.promise_apps to R.string.promise_apps_text,
        R.string.promise_shizuku to R.string.promise_shizuku_text,
        R.string.fair_use to R.string.fair_use_text,
    )) Column {
        Text(stringResource(title), style = typography.titleMedium)
        Text(stringResource(text), color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
    }
}

private val LICENCES = listOf(
    Triple("Kotlin, coroutines, AndroidX and Jetpack Compose", "Apache License 2.0", "apache-2.0.txt"),
    Triple("Shizuku API", "MIT License", "shizuku-api.txt"),
    Triple("Geist, the typeface", "SIL Open Font License 1.1", "geist.txt"),
)

@Composable
fun LicencesScreen(onBack: () -> Unit) = Page(
    stringResource(R.string.licences),
    start = { IconAction(R.drawable.ic_back, stringResource(R.string.back), onBack) },
) {
    val assets = LocalContext.current.assets
    var open by rememberSaveable { mutableStateOf("") }
    Panel(Modifier.padding(top = 8.dp)) {
        LICENCES.forEachIndexed { i, (work, licence, file) ->
            if (i > 0) HorizontalDivider(color = colorScheme.line)
            Column(Modifier.fillMaxWidth().clickable { open = if (open == file) "" else file }.padding(16.dp, 12.dp)) {
                Text(work, style = typography.bodyLarge)
                Text(licence, color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
            }
            if (open == file) {
                val text = remember { assets.open("licences/$file").bufferedReader().use { it.readText() } }
                SelectionContainer { Text(text, Modifier.padding(16.dp, 0.dp, 16.dp, 16.dp), color = colorScheme.onSurfaceVariant, style = typography.bodyMedium) }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun SettingsPreview() = VoiceTheme { SettingsScreen(listOf("Telegram", "WhatsApp"), true, true, Look.SYSTEM, {}, {}, {}, {}, {}, {}) }

@PreviewLightDark
@Composable
private fun PrivacyPreview() = VoiceTheme { PrivacyScreen {} }
