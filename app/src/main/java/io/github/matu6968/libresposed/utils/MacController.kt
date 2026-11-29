package io.github.matu6968.libresposed.utils

import android.content.SharedPreferences
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicInteger
import com.topjohnwu.superuser.Shell
import java.io.File

object MacController {
    /** Nesting count of app-driven MAC changes; see [isBusy]. */
    @PublishedApi
    internal val busyCount = AtomicInteger(0)

    /**
     * True while the app itself is changing the MAC. MacBlockedReceiver then skips caching the
     * interface MAC, which may still be mid-change.
     */
    val isBusy: Boolean
        get() = busyCount.get() > 0

    internal inline fun <T> busy(block: () -> T): T {
        busyCount.incrementAndGet()
        try {
            return block()
        } finally {
            busyCount.decrementAndGet()
        }
    }
    sealed class ApplyResult {
        data object Applied : ApplyResult()
        data object NotReady : ApplyResult()
        data object Failed : ApplyResult()
        data object PermanentUnavailable : ApplyResult()

        /** Wi-Fi could not reconnect with the new MAC, so the previous MAC was put back. */
        data object Reverted : ApplyResult()

        /** The override was turned off, but the permanent MAC could not be restored. */
        data object RestoreFailed : ApplyResult()
    }

    fun enableOverride(behavior: String): ApplyResult = busy { enableOverrideImpl(behavior) }

    private fun enableOverrideImpl(behavior: String): ApplyResult {
        return when (behavior) {
            ModulePrefs.BEHAVIOR_REAL -> {
                val permanent = permanentMac(detectInterface())
                if (permanent == null) {
                    val blocked = PrefManager.commit {
                        putBoolean(ModulePrefs.HOOK_ACTIVE, true)
                        remove(ModulePrefs.SPOOFED_MAC)
                        clearPendingApply()
                    }
                    if (!blocked) ApplyResult.NotReady else ApplyResult.PermanentUnavailable
                } else {
                    applyStoredMac(permanent)
                }
            }
            ModulePrefs.BEHAVIOR_RANDOM -> applyStoredMac(MacAddresses.random())
            else -> {
                // Upstream "Do Not Change": keep the current MAC but remember it, so "Restore on
                // boot" brings it back after a reboot.
                val current = currentMac()?.let { (MacAddresses.validate(it) as? MacAddresses.Validation.Ok)?.mac }
                val ok = PrefManager.commit {
                    putBoolean(ModulePrefs.HOOK_ACTIVE, true)
                    putOrRemove(ModulePrefs.SPOOFED_MAC, current)
                    clearPendingApply()
                }
                if (ok) ApplyResult.Applied else ApplyResult.NotReady
            }
        }
    }

    /**
     * Turns the override off and puts the permanent MAC back first. Some devices (e.g. Mi A1) can't
     * report a factory MAC to the framework, so Android treats the spoofed MAC as the factory one
     * and would otherwise keep it after the hook stops substituting. The stored spoofed MAC is
     * cleared too, so turning the override back on (app or tile) never re-applies a stale one.
     * Blocks; call off the main thread.
     */
    fun disableOverride(): ApplyResult = busy { disableOverrideImpl() }

    private fun disableOverrideImpl(): ApplyResult {
        val permanent = permanentMac(detectInterface())
        val current = currentMac()
        var restored = true
        if (permanent != null && current != null && !current.equals(permanent, ignoreCase = true)) {
            restored = applyMac(permanent) == true
        }
        val committed = PrefManager.commit {
            putBoolean(ModulePrefs.HOOK_ACTIVE, false)
            remove(ModulePrefs.SPOOFED_MAC)
            clearPendingApply()
        }
        return when {
            !committed -> ApplyResult.NotReady
            !restored -> ApplyResult.RestoreFailed
            else -> ApplyResult.Applied
        }
    }

    /**
     * Stores [mac], marks an apply as pending for the current boot and cycles Wi-Fi so the hook
     * substitutes it. The hook can't write preferences, so the pending flag is cleared here once
     * the interface reports the new address (or after a timeout). Blocks; call off the main thread.
     */
    fun applyStoredMac(mac: String): ApplyResult = busy { applyStoredMacImpl(mac) }

    private fun applyStoredMacImpl(mac: String): ApplyResult {
        val validation = MacAddresses.validate(mac)
        if (validation !is MacAddresses.Validation.Ok) {
            return ApplyResult.Failed
        }
        val previousMac = currentMac()
        val previousSpoof = PrefManager.remotePrefs()?.getString(ModulePrefs.SPOOFED_MAC, null)
        val wasConnected = isWifiConnected()

        val applied = applyMac(validation.mac)
        if (applied != true) {
            // Don't leave the new MAC stored: with "Restore on boot" the hook would apply it later.
            PrefManager.commit { putOrRemove(ModulePrefs.SPOOFED_MAC, previousSpoof) }
            return if (applied == null) ApplyResult.NotReady else ApplyResult.Failed
        }
        // Some drivers accept the new address but can't authenticate with it (the firmware keeps
        // using the factory MAC). Only judge this if Wi-Fi was connected before, otherwise there
        // may simply be no network in range.
        if (!wasConnected || awaitConnected()) {
            return ApplyResult.Applied
        }
        if (previousMac != null && !previousMac.equals(validation.mac, ignoreCase = true)) {
            applyMac(previousMac)
        }
        PrefManager.commit { putOrRemove(ModulePrefs.SPOOFED_MAC, previousSpoof) }
        return ApplyResult.Reverted
    }

    /**
     * Applies [mac]: first through Android's own MAC change (rewritten by the hook), then, if the
     * interface didn't take it, through upstream MACsposed's root command chain. Returns null if
     * the preferences could not be written, otherwise whether the interface now reports [mac].
     * Blocks; call off the main thread.
     */
    internal fun applyMac(mac: String): Boolean? {
        val viaHook = applyViaHook(mac) ?: return null
        if (viaHook) {
            return true
        }
        // The hook already has hookActive=true and the MAC stored, so Android's next attempt to
        // change the MAC is blocked (or rewritten to [mac]) and the root-written MAC sticks.
        return RootMacWriter.apply(mac, detectInterface())
    }

    /**
     * Has the module apply [mac]: stores it as the spoofed MAC with a pending apply for this boot,
     * then cycles Wi-Fi so Android runs its own MAC change, which the hook rewrites to [mac].
     * Returns null if the preferences could not be written, otherwise whether the interface
     * reported [mac] in time. The pending flag is always cleared afterwards.
     */
    private fun applyViaHook(mac: String): Boolean? {
        val bootId = ModuleMarker.currentBootId() ?: return false
        val committed = PrefManager.commit {
            putString(ModulePrefs.SPOOFED_MAC, mac)
            putString(ModulePrefs.APPLY_PENDING_BOOT_ID, bootId)
            putBoolean(ModulePrefs.HOOK_ACTIVE, true)
        }
        if (!committed) {
            return null
        }
        val cycle = Shell.cmd("svc wifi disable", "sleep 1", "svc wifi enable").exec()
        val applied = cycle.isSuccess && awaitMac(mac)
        PrefManager.commit { clearPendingApply() }
        return applied
    }

    private fun SharedPreferences.Editor.putOrRemove(key: String, value: String?) {
        if (value == null) remove(key) else putString(key, value)
    }

    internal fun isWifiEnabled(): Boolean {
        val result = Shell.cmd("cmd wifi status").exec()
        return result.out.any { it.trim() == "Wifi is enabled" }
    }

    internal fun isWifiConnected(): Boolean {
        val result = Shell.cmd("cmd wifi status").exec()
        return result.out.any { it.trim().startsWith("Wifi is connected to") }
    }

    /**
     * Polls until Wi-Fi is connected or [timeoutMs] passes. While it isn't connected, a scan is
     * started every [SCAN_KICK_INTERVAL_MS]: Android runs network selection on every completed
     * scan, but after a Wi-Fi restart its own first scan can come back empty (seen on a Redmi 4X,
     * Android 16), and its next periodic scan is 20 s or more away, longer than this wait.
     */
    internal fun awaitConnected(timeoutMs: Long = CONNECT_TIMEOUT_MS): Boolean {
        val start = SystemClock.elapsedRealtime()
        val deadline = start + timeoutMs
        // Give Android's own post-enable scan a chance before adding ours.
        var nextScan = start + SCAN_KICK_DELAY_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (isWifiConnected()) {
                return true
            }
            val now = SystemClock.elapsedRealtime()
            if (now >= nextScan) {
                Shell.cmd("cmd wifi start-scan").exec()
                nextScan = now + SCAN_KICK_INTERVAL_MS
            }
            SystemClock.sleep(APPLY_POLL_MS)
        }
        return false
    }

    private fun SharedPreferences.Editor.clearPendingApply() {
        remove(ModulePrefs.APPLY_PENDING_BOOT_ID)
        remove(ModulePrefs.LEGACY_APPLY_PENDING)
        remove(ModulePrefs.LEGACY_LAST_IFACE)
    }

    /** Polls the station interface until it reports [expected]; Wi-Fi bring-up is asynchronous. */
    private fun awaitMac(expected: String): Boolean {
        val deadline = SystemClock.elapsedRealtime() + APPLY_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (currentMac().equals(expected, ignoreCase = true)) {
                return true
            }
            SystemClock.sleep(APPLY_POLL_MS)
        }
        return false
    }

    private const val APPLY_TIMEOUT_MS = 15_000L
    private const val APPLY_POLL_MS = 500L
    private const val CONNECT_TIMEOUT_MS = 25_000L
    private const val SCAN_KICK_DELAY_MS = 3_000L
    private const val SCAN_KICK_INTERVAL_MS = 6_000L
    private const val ZERO_MAC = "00:00:00:00:00:00"
    private const val WIFI_CONFIG_STORE = "/data/misc/apexdata/com.android.wifi/WifiConfigStore.xml"

    fun currentMac(): String? {
        val iface = detectInterface()
        val direct = readSysfs(iface)
        if (direct != null) {
            return direct
        }
        if (!isSafeIface(iface)) {
            return null
        }
        val result = Shell.cmd("cat /sys/class/net/${shellQuote(iface)}/address").exec()
        return result.out.firstOrNull()?.trim()?.uppercase()?.ifEmpty { null }
    }

    /**
     * The interface's burned-in MAC. Older kernels (e.g. Mi A1, 3.18) don't report `permaddr` in
     * `ip link`, so fall back to `ethtool -P` and then to the factory MAC the Wi-Fi framework caches.
     */
    fun permanentMac(iface: String): String? {
        if (!isSafeIface(iface)) {
            return null
        }
        val quoted = shellQuote(iface)
        val sources = listOf(
            "ip link show $quoted" to Regex("permaddr ([0-9a-fA-F:]{17})"),
            "ethtool -P $quoted 2>/dev/null" to Regex("Permanent address: ([0-9a-fA-F:]{17})"),
            "cat $WIFI_CONFIG_STORE 2>/dev/null" to
                Regex("name=\"wifi_sta_factory_mac_address\">([0-9a-fA-F:]{17})<"),
        )
        for ((command, pattern) in sources) {
            val text = Shell.cmd(command).exec().out.joinToString(" ")
            val mac = pattern.find(text)?.groupValues?.get(1) ?: continue
            val validation = MacAddresses.validate(mac)
            if (validation is MacAddresses.Validation.Ok && validation.mac != ZERO_MAC) {
                return validation.mac
            }
        }
        return null
    }

    fun detectInterface(): String {
        val found = wirelessInterfaces()
        val stations = found.filter { isStation(it) }
        return stations.firstOrNull { it == "wlan0" }
            ?: stations.firstOrNull()
            ?: found.firstOrNull { it == "wlan0" }
            ?: found.firstOrNull()
            ?: "wlan0"
    }

    private fun wirelessInterfaces(): List<String> {
        val listed = File("/sys/class/net").list()?.filter { name ->
            File("/sys/class/net/$name/phy80211").exists() || File("/sys/class/net/$name/wireless").exists()
        }.orEmpty()
        if (listed.isNotEmpty()) {
            return listed
        }
        val result = Shell.cmd(
            "ls -d /sys/class/net/*/phy80211 /sys/class/net/*/wireless 2>/dev/null || true"
        ).exec()
        return result.out.mapNotNull { line ->
            val parts = line.trim().split("/")
            if (parts.size >= 5) parts[4] else null
        }.distinct()
    }

    private fun readSysfs(iface: String): String? {
        if (!isSafeIface(iface)) {
            return null
        }
        return try {
            File("/sys/class/net/$iface/address").readText().trim().uppercase().ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    private fun isStation(name: String): Boolean {
        val normalized = name.lowercase()
        return !normalized.contains("p2p") && !normalized.startsWith("ap") && !normalized.contains("softap")
    }

    private fun isSafeIface(name: String): Boolean {
        return name.matches(Regex("[A-Za-z0-9._:-]+"))
    }

    private fun shellQuote(value: String): String {
        return "'" + value.replace("'", "'\\''") + "'"
    }
}
