package app.voxilume.control

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuProvider

enum class Need { INSTALL_SHIZUKU, START_SHIZUKU, ALLOW_SHIZUKU, ALLOW_ALERTS, ALLOW_POPUP, ALLOW_BACKGROUND }

/** Without these the voice cannot change at all. Only the first one that is missing is ever listed. */
val SHIZUKU_NEEDS = setOf(Need.INSTALL_SHIZUKU, Need.START_SHIZUKU, Need.ALLOW_SHIZUKU)

private const val SHIZUKU = ShizukuProvider.MANAGER_APPLICATION_ID
/** Google Play forbids sending people to an app outside of it. */
private const val SHIZUKU_PAGE = "https://play.google.com/store/apps/details?id=$SHIZUKU"

fun findNeeds(context: Context, popup: Boolean): List<Need> = listOfNotNull(
    shizukuNeed(context),
    Need.ALLOW_ALERTS.takeIf { !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled() },
    Need.ALLOW_POPUP.takeIf { popup && !Settings.canDrawOverlays(context) },
    Need.ALLOW_BACKGROUND.takeIf { !context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) },
)

private fun shizukuNeed(context: Context): Need? = when {
    Shizuku.pingBinder() -> when {
        Shizuku.isPreV11() -> Need.INSTALL_SHIZUKU // too old for us
        !isShizukuAllowed() -> Need.ALLOW_SHIZUKU
        else -> null
    }
    context.packageManager.getLaunchIntentForPackage(SHIZUKU) == null -> Need.INSTALL_SHIZUKU
    else -> Need.START_SHIZUKU
}

/** Shizuku may stop between any two calls to it. */
private fun isShizukuAllowed() =
    runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

fun fixNeed(need: Need, activity: Activity) = when (need) {
    Need.INSTALL_SHIZUKU -> activity.open(Intent(Intent.ACTION_VIEW, SHIZUKU_PAGE.toUri()))
    Need.START_SHIZUKU -> activity.openShizuku()
    Need.ALLOW_SHIZUKU -> runCatching {
        // After "Deny and don't ask again" only the Shizuku app itself can allow us.
        if (Shizuku.shouldShowRequestPermissionRationale()) activity.openShizuku() else Shizuku.requestPermission(0)
    }.getOrElse { Log.w("Voice", "Shizuku stopped while asking", it); Unit }
    Need.ALLOW_ALERTS -> activity.askForAlerts()
    Need.ALLOW_POPUP -> activity.open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${activity.packageName}".toUri()))
    // Asking directly needs a permission that Google Play allows to few apps.
    Need.ALLOW_BACKGROUND -> activity.open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

private fun Activity.openShizuku() =
    open(packageManager.getLaunchIntentForPackage(SHIZUKU) ?: Intent(Intent.ACTION_VIEW, SHIZUKU_PAGE.toUri()))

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
