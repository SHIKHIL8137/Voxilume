package app.voxilume.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Service
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.util.Size
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme.colorScheme
import androidx.compose.material3.MaterialTheme.typography
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.core.animation.doOnEnd
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.voxilume.R
import app.voxilume.control.Controller
import app.voxilume.control.Look
import app.voxilume.control.Saved
import app.voxilume.control.Status
import app.voxilume.control.UiState
import app.voxilume.control.status
import app.voxilume.control.voicePrefs
import app.voxilume.engine.EngineState
import app.voxilume.voice.BUILT_IN
import app.voxilume.voice.VoiceSettings
import kotlin.math.abs

/**
 * The small switch over a call: a round button at the edge of the screen that opens into a card. It can be dragged and stays where
 * it was left. Android never shows it over the lock screen; the tile and the notification work there.
 */
class Popup(service: Service, private val controller: Controller) : SavedStateRegistryOwner {
    private val context: Context = service
        .createDisplayContext(service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
        .createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    private val windows = context.getSystemService(WindowManager::class.java)
    private val prefs = context.voicePrefs()
    private var onRight = prefs.getBoolean("popupRight", true)
    private var up = prefs.getFloat("popupUp", 0.3f) // share of the screen above it

    private val place = LayoutParams(
        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH, PixelFormat.TRANSLUCENT,
    ).apply { title = context.getString(R.string.app_name) } // for screen readers
    private var window: Window? = null
    private var open by mutableStateOf(false)
    private var hidden = false // by the owner, until this call ends

    // Compose needs these two, and a window of a service has no activity to get them from.
    override val lifecycle = LifecycleRegistry(this)
    private val states = SavedStateRegistryController.create(this).apply { performRestore(null) }
    override val savedStateRegistry get() = states.savedStateRegistry

    /** The service hears of a turned screen too, but before this window knows its new size. */
    private val turned = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) = settle()
        @Deprecated("Deprecated in Java") override fun onLowMemory() {}
    }

    init {
        context.registerComponentCallbacks(turned)
    }

    fun show(wanted: Boolean) {
        if (!wanted) hidden = false
        if (!wanted || hidden || !Settings.canDrawOverlays(context)) return close()
        if (window != null) return
        open = false
        lifecycle.currentState = Lifecycle.State.RESUMED
        window = Window(context).also {
            settle()
            windows.addView(it, place)
        }
    }

    fun end() {
        close()
        context.unregisterComponentCallbacks(turned)
        // Compose refuses to end what never began.
        if (lifecycle.currentState != Lifecycle.State.INITIALIZED) lifecycle.currentState = Lifecycle.State.DESTROYED
    }

    private fun close() {
        window?.let { windows.removeViewImmediate(it) }
        window = null
    }

    /** Puts it at its edge. Android itself keeps a tall card inside the screen. */
    private fun settle() {
        place.gravity = Gravity.TOP or if (onRight) Gravity.RIGHT else Gravity.LEFT
        place.x = 0
        place.y = (up * room().height).toInt()
        move()
    }

    private fun move() {
        window?.takeIf { it.isAttachedToWindow }?.let { windows.updateViewLayout(it, place) }
    }

    private fun room(): Size {
        val all = windows.currentWindowMetrics
        val bars = all.windowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        return Size(all.bounds.width() - bars.left - bars.right, all.bounds.height() - bars.top - bars.bottom)
    }

    /** Lets go of the button: it slides to the nearer edge. [x] counts from the edge it hung on. */
    private fun drop(width: Int) {
        val room = room()
        val left = if (onRight) room.width - width - place.x else place.x
        onRight = left + width / 2 > room.width / 2
        up = (place.y.toFloat() / room.height).coerceIn(0f, 0.9f)
        prefs.edit { putBoolean("popupRight", onRight).putFloat("popupUp", up) }
        place.gravity = Gravity.TOP or if (onRight) Gravity.RIGHT else Gravity.LEFT
        ValueAnimator.ofInt(if (onRight) room.width - width - left else left, 0).apply {
            duration = 180
            addUpdateListener { place.x = it.animatedValue as Int; move() }
            doOnEnd { settle() }
        }.start()
    }

    /** Sees drags before Compose does. Measured on the screen, because the window moves along with the finger. */
    private inner class Window(context: Context) : FrameLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var x = 0f
        private var y = 0f

        init {
            setViewTreeLifecycleOwner(this@Popup)
            setViewTreeSavedStateRegistryOwner(this@Popup)
            addView(ComposeView(context).apply { setContent { Shown() } })
        }

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                x = e.rawX
                y = e.rawY
            }
            return !open && e.actionMasked == MotionEvent.ACTION_MOVE && (abs(e.rawX - x) > slop || abs(e.rawY - y) > slop)
        }

        @SuppressLint("ClickableViewAccessibility") // the button inside is clickable; this only drags
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> open = false
                MotionEvent.ACTION_MOVE -> if (!open) {
                    place.x += ((e.rawX - x) * if (onRight) -1 else 1).toInt()
                    place.y = (place.y + (e.rawY - y).toInt()).coerceAtLeast(0)
                    x = e.rawX
                    y = e.rawY
                    move()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!open) drop(width)
            }
            return true
        }
    }

    @Composable
    private fun Shown() {
        val ui by controller.state.collectAsState()
        // Android applies the chosen look to activities, but not to a window like this.
        val dark = if (ui.saved.look == Look.SYSTEM) isSystemInDarkTheme() else ui.saved.look == Look.DARK
        Colours(dark) { Shown(ui) }
    }

    @Composable
    private fun Shown(ui: UiState) {
        if (!open) Bubble(ui) { open = true }
        else Card(
            ui,
            onSwitch = controller::setOn,
            onVoice = controller::setVoice,
            onVoiceDone = controller::saveVoice,
            onRetry = controller::retry,
            onApp = {
                open = false
                context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            },
            onHide = { hidden = true; close() },
            onClose = { open = false },
        )
    }
}

/** Filled with the colour of the voice only while that voice is really going out. */
@Composable
private fun Bubble(ui: UiState, onClick: () -> Unit) {
    val (fill, ink) = when (ui.status) {
        Status.CALL_CHANGED -> tint(ui.saved.voice.height) to Color.White
        Status.PROBLEM -> colorScheme.error to colorScheme.background
        else -> colorScheme.background to colorScheme.onBackground
    }
    val label = stringResource(R.string.popup_open, stringResource(ui.status.short))
    Box(
        // Without the exclusion a drag from the edge would be Android's "back".
        Modifier.systemGestureExclusion().padding(8.dp).size(52.dp).shadow(6.dp, CircleShape).background(fill, CircleShape).border(1.dp, colorScheme.line, CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_voice), null, Modifier.size(28.dp), tint = ink) }
}

@Composable
private fun Card(
    ui: UiState, onSwitch: (Boolean) -> Unit, onVoice: (VoiceSettings) -> Unit, onVoiceDone: () -> Unit,
    onRetry: () -> Unit, onApp: () -> Unit, onHide: () -> Unit, onClose: () -> Unit,
) = Surface(
    Modifier.padding(8.dp).width(312.dp).border(1.dp, colorScheme.line, RoundedCornerShape(20.dp)),
    shape = RoundedCornerShape(20.dp), shadowElevation = 8.dp,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(ui.callApp ?: stringResource(R.string.app_name), color = colorScheme.onSurfaceVariant, style = typography.bodyMedium)
                Text(
                    stringResource(ui.status.short), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = ui.status.colour(), style = typography.titleMedium,
                )
            }
            IconAction(R.drawable.ic_close, stringResource(R.string.close), onClose)
        }
        if (ui.status == Status.PROBLEM) Column(Modifier.padding(horizontal = 16.dp)) { Problem(ui, onRetry) { onSwitch(false) } }
        else {
            val heard = ui.status == Status.CALL_CHANGED
            VoiceWave(ui.saved.voice, heard, heard, Modifier.padding(16.dp, 8.dp).fillMaxWidth().height(36.dp))
        }
        SwitchRow(stringResource(R.string.change_my_voice), ui.saved.on, onChange = onSwitch)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
            for (preset in BUILT_IN + ui.saved.mine) Choice(preset.name, preset.voice == ui.saved.voice) { onVoice(preset.voice); onVoiceDone() }
        }
        Box(Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp)) { PitchSlider(ui.saved.voice, onVoice, onVoiceDone) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.SpaceBetween) {
            TextButton(onHide, shape = Corners) { Text(stringResource(R.string.popup_hide)) }
            TextButton(onApp, shape = Corners) { Text(stringResource(R.string.popup_app)) }
        }
    }
}

@PreviewLightDark
@Composable
private fun PopupPreview() = VoiceTheme {
    Column {
        for (engine in listOf(EngineState.CALL_NORMAL, EngineState.CALL_CHANGED, EngineState.PROBLEM)) {
            val ui = UiState(Saved(on = engine != EngineState.CALL_NORMAL), engine = engine, callApp = "Calls", chosenCall = true)
            Bubble(ui) {}
            Card(ui, {}, {}, {}, {}, {}, {}, {})
        }
    }
}
