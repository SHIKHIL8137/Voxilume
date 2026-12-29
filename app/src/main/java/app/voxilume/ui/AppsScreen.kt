package app.voxilume.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import app.voxilume.R
import app.voxilume.control.AppInfo
import app.voxilume.control.COMMON_APPS

/** [apps] is null while the phone is being searched. */
@Composable
fun AppsScreen(apps: List<AppInfo>?, chosen: Set<String>, onApp: (String, Boolean) -> Unit, onBack: () -> Unit) = Page(
    stringResource(R.string.apps),
    start = { IconAction(R.drawable.ic_back, stringResource(R.string.back), onBack) },
) {
    var all by rememberSaveable { mutableStateOf(false) }
    // Fixed when the screen opens, so a row does not jump away when it is tapped.
    val main = remember(apps) { apps.orEmpty().filter { it.packageName in COMMON_APPS || it.packageName in chosen } }

    Text(stringResource(R.string.change_my_voice_in), Modifier.padding(top = 8.dp, bottom = 16.dp), style = typography.headlineMedium)
    if (apps.isNullOrEmpty()) {
        Text(stringResource(if (apps == null) R.string.looking_for_apps else R.string.no_apps), color = colorScheme.onSurfaceVariant)
    } else {
        val shown = if (all) main + (apps - main.toSet()) else main
        if (shown.isNotEmpty()) Panel {
            shown.forEachIndexed { i, app ->
                if (i > 0) HorizontalDivider(color = colorScheme.line)
                SwitchRow(app.label, app.packageName in chosen) { onApp(app.packageName, it) }
            }
        }
        if (shown.size < apps.size) QuietButton(stringResource(R.string.add_app), Modifier.padding(top = 12.dp).fillMaxWidth()) { all = true }
    }
    Spacer(Modifier.height(24.dp))
    Text(stringResource(R.string.no_sim), color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
}

@PreviewLightDark
@Composable
private fun AppsPreview() = VoiceTheme {
    val apps = listOf("com.whatsapp" to "WhatsApp", "com.snapchat.android" to "Snapchat", "a.recorder" to "Recorder")
    Column { AppsScreen(apps.map { AppInfo(it.first, it.second) }, setOf("com.whatsapp"), { _, _ -> }, {}) }
}
