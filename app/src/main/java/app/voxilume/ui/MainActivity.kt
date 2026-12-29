package app.voxilume.ui

import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.voxilume.control.AppInfo
import app.voxilume.control.Controller
import app.voxilume.control.Need
import app.voxilume.control.VoiceService
import app.voxilume.engine.Test

class MainActivity : ComponentActivity() {
    private val controller by lazy { Controller.get(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        volumeControlStream = AudioManager.STREAM_MUSIC // the volume keys are for the test recording, also while it is quiet
        setContent { VoiceTheme { Screens() } }
    }

    override fun onResume() {
        super.onResume()
        controller.refresh() // the owner may come back from Shizuku or the phone's settings
        VoiceService.startIfNeeded(this)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) controller.test(Test.FORGET) // promised on the privacy page
    }

    @Composable
    private fun Screens() {
        val ui by controller.state.collectAsState()
        var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
        if (!ui.saved.welcomed) return WelcomeScreen(controller::welcomed)

        val back = { screen = if (screen == Screen.SETTINGS) Screen.HOME else Screen.SETTINGS }
        BackHandler(screen != Screen.HOME, back)
        when (screen) {
            Screen.HOME -> HomeScreen(
                ui,
                onSwitch = {
                    controller.setOn(it)
                    if (it) VoiceService.start(this)
                },
                onVoice = controller::setVoice,
                onVoiceDone = controller::saveVoice,
                onSave = controller::savePreset,
                onDelete = controller::deletePreset,
                onTest = controller::test,
                onRetry = controller::retry,
                onRealVoice = controller::useRealVoice,
                onFix = { controller.fix(it, this) },
                onSettings = { screen = Screen.SETTINGS },
            )
            Screen.SETTINGS -> SettingsScreen(
                remember(ui.saved.apps) { controller.appNames() },
                ui.saved.popup,
                popupAllowed = Need.ALLOW_POPUP !in ui.needs,
                ui.saved.look,
                onApps = { screen = Screen.APPS },
                onPopup = {
                    controller.setPopup(it)
                    if (Need.ALLOW_POPUP in controller.state.value.needs) controller.fix(Need.ALLOW_POPUP, this) else VoiceService.startIfNeeded(this)
                },
                controller::setLook,
                onPrivacy = { screen = Screen.PRIVACY },
                onLicences = { screen = Screen.LICENCES },
                back,
            )
            Screen.APPS -> {
                val apps by produceState<List<AppInfo>?>(null) { value = withContext(Dispatchers.Default) { controller.callingApps() } }
                AppsScreen(apps, ui.saved.apps, controller::setApp, back)
            }
            Screen.PRIVACY -> PrivacyScreen(back)
            Screen.LICENCES -> LicencesScreen(back)
        }
    }

    private enum class Screen { HOME, SETTINGS, APPS, PRIVACY, LICENCES }
}
