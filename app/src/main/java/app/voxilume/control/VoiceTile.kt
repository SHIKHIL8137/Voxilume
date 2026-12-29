package app.voxilume.control

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import app.voxilume.ui.MainActivity

class VoiceTile : TileService() {
    private val controller by lazy { Controller.get(this) }
    private var watching: CoroutineScope? = null

    override fun onStartListening() {
        watching?.cancel()
        watching = MainScope().also { scope -> scope.launch { controller.state.collect { draw(it) } } }
    }

    override fun onStopListening() {
        watching?.cancel()
        watching = null
    }

    override fun onDestroy() {
        watching?.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        if (!controller.state.value.saved.welcomed) return unlockAndRun { openTheApp() } // not agreed to the use of the mic yet
        val on = !controller.state.value.saved.on
        controller.setOn(on)
        if (on && (!VoiceService.start(this) || controller.state.value.status == Status.SETUP)) unlockAndRun { openTheApp() }
    }

    private fun draw(ui: UiState) {
        val tile = qsTile ?: return
        tile.state = if (ui.saved.on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        // Without a subtitle Android shows its own "On" or "Off".
        tile.subtitle = if (ui.status == Status.READY) null else getString(ui.status.short)
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") // the new form does not exist before Android 14
    private fun openTheApp() {
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(openApp(this))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
