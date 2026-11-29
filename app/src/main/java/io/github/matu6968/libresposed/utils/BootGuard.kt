package io.github.matu6968.libresposed.utils

import android.os.SystemClock
import android.util.Log
import com.topjohnwu.superuser.Shell

/**
 * After boot, makes sure a spoofed MAC restored by the module didn't leave the device without
 * Wi-Fi. Some drivers (e.g. Mi A1) accept a new MAC but can't authenticate with it, which would
 * otherwise break Wi-Fi on every boot while "Restore on boot" is on.
 */
object BootGuard {
    private const val BOOT_CONNECT_TIMEOUT_MS = 45_000L
    private const val SCAN_WAIT_MS = 4_000L
    private const val TAG = "Libresposed"

    /**
     * Blocks for up to ~2 minutes; call off the main thread with remote preferences loaded.
     * Returns the spoofed MAC that was dropped in favour of the permanent one, or null if nothing
     * had to change.
     */
    fun run(): String? = MacController.busy { runChecks() }

    private fun runChecks(): String? {
        val prefs = PrefManager.remotePrefs() ?: return null
        if (!prefs.getBoolean(ModulePrefs.HOOK_ACTIVE, false) ||
            !prefs.getBoolean(ModulePrefs.RESTORE_ON_BOOT, true)
        ) {
            return null
        }
        val spoofed = prefs.getString(ModulePrefs.SPOOFED_MAC, null)?.trim().orEmpty()
        if (spoofed.isEmpty()) {
            return null
        }
        // Only meaningful if the module is live in system_server this boot.
        val bootId = ModuleMarker.currentBootId()
        if (bootId == null || ModuleMarker.loadedBootId() != bootId) {
            log("Boot check skipped: module not loaded this boot.")
            return null
        }
        if (!MacController.isWifiEnabled()) {
            log("Boot check skipped: Wi-Fi is off.")
            return null
        }
        if (MacController.awaitConnected(BOOT_CONNECT_TIMEOUT_MS)) {
            log("Boot check passed: connected with the spoofed MAC.")
            return null
        }
        // Not connected: only blame the MAC if a saved network is actually in range.
        if (!savedNetworkInRange()) {
            log("Boot check skipped: no saved network in range.")
            return null
        }
        val permanent = MacController.permanentMac(MacController.detectInterface())
        if (permanent == null || permanent.equals(spoofed, ignoreCase = true)) {
            log("Boot check skipped: permanent MAC unknown or same as the spoofed one.")
            return null
        }
        log("Not connected with $spoofed although a saved network is in range; trying $permanent.")
        if (MacController.applyMac(permanent) == true && MacController.awaitConnected()) {
            log("Connected with the permanent MAC; dropped spoofed MAC $spoofed.")
            // The permanent MAC connects, so the spoofed one was the problem. Keep the override on
            // (blocking Android's changes) but stop restoring the spoofed MAC.
            PrefManager.commit { remove(ModulePrefs.SPOOFED_MAC) }
            return spoofed
        }
        // Still no connection with the permanent MAC: the MAC wasn't the cause. Put it back.
        log("Still not connected with the permanent MAC; restoring $spoofed.")
        MacController.applyMac(spoofed)
        return null
    }

    private fun savedNetworkInRange(): Boolean {
        val saved = savedSsids()
        if (saved.isEmpty()) {
            return false
        }
        Shell.cmd("cmd wifi start-scan").exec()
        SystemClock.sleep(SCAN_WAIT_MS)
        val scanLines = Shell.cmd("cmd wifi list-scan-results").exec().out.drop(1)
        return scanLines.any { line -> saved.any { ssid -> line.contains(" $ssid ") } }
    }

    /**
     * SSIDs from `cmd wifi list-networks`. Rows are "<id>  <SSID>  <security type>", and the
     * columns don't line up with the header, so strip the id and the last token instead.
     */
    private fun savedSsids(): List<String> {
        val row = Regex("^\\s*\\d+\\s+(.*?)\\s+\\S+\\s*$")
        return Shell.cmd("cmd wifi list-networks").exec().out.drop(1).mapNotNull { line ->
            row.find(line)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
        }
    }

    private fun log(message: String) {
        Log.i(TAG, message)
    }
}
