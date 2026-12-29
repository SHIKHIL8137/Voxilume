package app.voxilume.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** After a phone restart or an update the switch is still on, but nothing would run or tell the owner that the real voice goes out. */
class Wake : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        VoiceService.startIfNeeded(context)
    }
}
