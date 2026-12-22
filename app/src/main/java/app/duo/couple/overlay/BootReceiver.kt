package app.duo.couple.overlay

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.duo.couple.duo

/** Restarts the overlay after a reboot or app update, but only if the user turned that on. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val s = context.duo.settings.current
        if (s.overlayEnabled && s.startOnBoot && OverlayService.eligible(context)) OverlayService.start(context)
    }
}
