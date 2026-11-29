package io.github.matu6968.libresposed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.matu6968.libresposed.utils.MacAddresses
import io.github.matu6968.libresposed.utils.MacController
import io.github.matu6968.libresposed.utils.ModuleMarker
import io.github.matu6968.libresposed.utils.ModulePrefs
import io.github.matu6968.libresposed.utils.PrefManager

/**
 * Sent by the system_server hook when it blocked Android's attempt to change the MAC. Remembers
 * the MAC that stays on the interface as the one "Restore on boot" brings back, like upstream's
 * cache refresh. That includes MACs set by third-party spoofers.
 *
 * Only senders holding LOCAL_MAC_ADDRESS (system_server, not ordinary apps) can deliver this
 * broadcast; see the manifest.
 */
class MacBlockedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ModuleMarker.ACTION_MAC_CHANGE_BLOCKED) {
            return
        }
        val pending = goAsync()
        Thread {
            try {
                cacheCurrentMac()
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun cacheCurrentMac() {
        // The app's own apply/revert flows manage the stored MAC themselves.
        if (MacController.isBusy || !PrefManager.awaitLoaded(PREFS_TIMEOUT_MS)) {
            return
        }
        val prefs = PrefManager.remotePrefs() ?: return
        if (!prefs.getBoolean(ModulePrefs.HOOK_ACTIVE, false)) {
            return
        }
        val current = MacController.currentMac() ?: return
        val mac = (MacAddresses.validate(current) as? MacAddresses.Validation.Ok)?.mac ?: return
        if (mac != prefs.getString(ModulePrefs.SPOOFED_MAC, null) && !MacController.isBusy) {
            PrefManager.commit { putString(ModulePrefs.SPOOFED_MAC, mac) }
        }
    }

    private companion object {
        const val PREFS_TIMEOUT_MS = 8_000L
    }
}
