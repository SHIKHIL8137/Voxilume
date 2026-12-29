package app.voxilume.control

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri

enum class Need { DEVELOPER, WIFI, PAIR, DEBUGGING, ALLOW_ALERTS, ALLOW_POPUP, ALLOW_BACKGROUND }

/** Without these the voice engine cannot start. Only the first one that is missing is ever listed. */
val ENGINE_NEEDS = setOf(Need.DEVELOPER, Need.WIFI, Need.PAIR, Need.DEBUGGING)

fun findNeeds(context: Context, engine: Need?, popup: Boolean): List<Need> = listOfNotNull(
    // The owner types the pairing code into a notification.
    Need.ALLOW_ALERTS.takeIf { !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() },
    engine,
    Need.ALLOW_POPUP.takeIf { popup && !Settings.canDrawOverlays(context) },
    Need.ALLOW_BACKGROUND.takeIf { !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) },
)

fun fixNeed(need: Need, activity: Activity) = when (need) {
    Need.DEVELOPER -> activity.open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
    Need.WIFI -> activity.open(Intent(Settings.ACTION_WIFI_SETTINGS))
    Need.PAIR -> if (activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
        VoiceService.start(activity, PAIR)
        activity.openDebugging()
    } else {
        activity.askForAlerts()
    }
    Need.DEBUGGING -> activity.openDebugging()
    Need.ALLOW_ALERTS -> activity.askForAlerts()
    Need.ALLOW_POPUP -> activity.open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${activity.packageName}".toUri()))
    // Asking directly needs a permission that Google Play allows to few apps.
    Need.ALLOW_BACKGROUND -> activity.open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

/** Android's own settings app scrolls to this line and marks it. */
private fun Activity.openDebugging() =
    open(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).putExtra(":settings:fragment_args_key", "toggle_adb_wireless"))

private fun Activity.askForAlerts() {
    val prefs = voicePrefs()
    // Android shows its question at most twice. After that only the settings page can turn them on.
    if (prefs.getBoolean("askedAlerts", false) && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
        open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    } else {
        prefs.edit { putBoolean("askedAlerts", true) }
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
    }
}

private fun Activity.open(intent: Intent) = try {
    startActivity(intent)
} catch (e: ActivityNotFoundException) {
    Log.w("Voice", "Nothing can open ${intent.action}", e)
    Unit
}
