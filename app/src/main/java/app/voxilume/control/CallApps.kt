package app.voxilume.control

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import app.voxilume.BuildConfig

data class AppInfo(val packageName: String, val label: String)

/** Shown first, in this order. */
val COMMON_APPS = listOf(
    "com.whatsapp", "org.telegram.messenger", "com.instagram.android", "com.snapchat.android", "com.whatsapp.w4b",
    "com.facebook.orca", "org.thoughtcrime.securesms", "com.google.android.apps.tachyon", "com.discord",
)

/** Installed launcher apps that ask for the mic, common ones first. Slow: not for the main thread. */
@SuppressLint("QueryPermissionsNeeded") // the manifest asks for exactly these apps
fun findCallingApps(context: Context): List<AppInfo> {
    val packages = context.packageManager
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val visible = packages.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }
        .filter { it != context.packageName || BuildConfig.DEBUG }.toSet() // a debug build holds the pretend call
    return packages.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        .filter { it.packageName in visible && it.requestedPermissions.orEmpty().contains(Manifest.permission.RECORD_AUDIO) }
        .map { AppInfo(it.packageName, it.applicationInfo?.loadLabel(packages)?.toString() ?: it.packageName) }
        .sortedWith(
            compareBy({ COMMON_APPS.indexOf(it.packageName).let { i -> if (i < 0) COMMON_APPS.size else i } }, { it.label.lowercase() }),
        )
}

/**
 * Apps that are not installed are skipped.
 * shortcut: a cloned app (second WhatsApp) has another uid and is not covered, add it when the owner uses one.
 */
fun uidsOf(context: Context, apps: Set<String>): IntArray = apps.mapNotNull {
    try {
        context.packageManager.getApplicationInfo(it, 0).uid
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
}.toIntArray()

fun namesOf(context: Context, apps: Set<String>): List<String> = context.packageManager.run {
    apps.mapNotNull { runCatching { getApplicationLabel(getApplicationInfo(it, 0)).toString() }.getOrNull() }.sorted()
}

fun labelOf(context: Context, uid: Int, chosen: Set<String>): String? {
    val names = context.packageManager.getPackagesForUid(uid) ?: return null
    val name = names.firstOrNull { it in chosen } ?: names.first()
    return runCatching { context.packageManager.run { getApplicationLabel(getApplicationInfo(name, 0)).toString() } }.getOrNull()
}
