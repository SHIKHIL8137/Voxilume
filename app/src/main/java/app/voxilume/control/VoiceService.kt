package app.voxilume.control

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import app.voxilume.R
import app.voxilume.ui.MainActivity
import app.voxilume.ui.Popup

private const val ONGOING = 1
private const val ALERT = 2
private const val TURN_ON = "on"
private const val TURN_OFF = "off"
private const val RETRY = "retry"

/**
 * Keeps the app alive to watch for calls while the voice is on or the pop-up is wanted, and until the call ends after it was
 * switched off, so it can be switched on again from the notification.
 */
class VoiceService : Service() {
    private val controller by lazy { Controller.get(this) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val popup by lazy { Popup(this, controller) }
    private val scope = MainScope()
    private var lastStart = 0
    private var alerting = false

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        val state = NotificationChannel("state", getString(R.string.channel_state), NotificationManager.IMPORTANCE_LOW)
        val problem = NotificationChannel("problem", getString(R.string.channel_problem), NotificationManager.IMPORTANCE_HIGH)
        notifications.createNotificationChannels(listOf(state, problem))
        scope.launch {
            controller.state.distinctUntilChangedBy {
                listOf(it.saved.on, it.saved.popup, Need.ALLOW_POPUP in it.needs, it.status, it.callApp, it.chosenCall)
            }.collect { show(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStart = startId
        when (intent?.action) {
            TURN_ON -> controller.setOn(true)
            TURN_OFF -> controller.setOn(false)
            RETRY -> controller.retry()
        }
        show(controller.state.value)
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        popup.end()
        notifications.cancel(ALERT)
        super.onDestroy()
    }

    private fun show(ui: UiState) {
        try {
            startForeground(ONGOING, ongoing(ui))
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w("Voice", "Android refused the restart in the background", e)
            return stopSelf(lastStart)
        }
        alert(ui)
        popup.show(ui.wantsPopup)
        // With the number of the last start, so a start that is still on its way is not cut off.
        if (!isNeeded(this, ui.saved) && ui.engine !in IN_CALL) stopSelf(lastStart)
    }

    private fun ongoing(ui: UiState) = notification("state", ui)
        .setOnlyAlertOnce(true)
        .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(if (ui.saved.on) action(TURN_OFF, R.string.turn_off) else action(TURN_ON, R.string.turn_on))
        .build()

    private fun alert(ui: UiState) {
        val problem = ui.status == Status.PROBLEM
        if (problem == alerting) return
        alerting = problem
        if (!problem) return notifications.cancel(ALERT)
        notifications.notify(
            ALERT,
            notification("problem", ui)
                .setContentText(getString(R.string.problem_effect))
                .setCategory(Notification.CATEGORY_ERROR)
                .addAction(action(RETRY, R.string.try_again))
                .addAction(action(TURN_OFF, R.string.use_real_voice))
                .build(),
        )
        // Android holds back a notification's own vibration during a call, an alarm's it does not.
        getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300, 150, 300), -1),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
    }

    private fun notification(channel: String, ui: UiState) = Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_voice)
        .setContentTitle(ui.statusText(this))
        .setContentIntent(openApp(this))
        .setOngoing(true)
        .setShowWhen(false)

    private fun action(name: String, text: Int): Notification.Action {
        val intent = Intent(this, VoiceService::class.java).setAction(name)
        val pending = PendingIntent.getForegroundService(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_voice), getString(text), pending).build()
    }

    companion object {
        private fun isNeeded(context: Context, saved: Saved) = saved.on || saved.popup && Settings.canDrawOverlays(context)

        fun startIfNeeded(context: Context) {
            if (isNeeded(context, Controller.get(context).state.value.saved)) start(context)
        }

        /** False when Android does not allow it now, because the app is in the background. */
        fun start(context: Context): Boolean = try {
            context.startForegroundService(Intent(context, VoiceService::class.java))
            true
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w("Voice", "Android refused the start in the background", e)
            false
        }
    }
}

fun openApp(context: Context): PendingIntent =
    PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
