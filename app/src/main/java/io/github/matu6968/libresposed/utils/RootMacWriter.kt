package io.github.matu6968.libresposed.utils

import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.topjohnwu.superuser.Shell

/**
 * Writes a MAC with root shell commands, following upstream MACsposed's apply chain. Used as a
 * fallback when Android's own MAC change (rewritten by the hook) didn't change the interface.
 * The hook must already be active, so Android's later attempts to change the MAC are blocked.
 *
 * Each method is verified by reading sysfs, not by exit code: some commands succeed without the
 * driver accepting the MAC.
 */
object RootMacWriter {
    private const val TAG = "Libresposed"

    /**
     * Chipsets where upstream skips the Wi-Fi toggle and only does a raw interface down/up (the
     * framework toggle resets the MAC or `ip link` fails there). Matched against ro.hardware and
     * ro.board.platform so variants reporting the platform elsewhere are covered too.
     */
    private val DOWN_UP_ONLY = setOf("mt6877", "mt6893")

    private const val VERIFY_TIMEOUT_MS = 8_000L
    private const val POLL_MS = 500L

    /** Blocks for up to ~30 s. [mac] in any case; [iface] as detected by MacController. */
    fun apply(mac: String, iface: String): Boolean {
        if (!iface.matches(Regex("[A-Za-z0-9._:-]+"))) {
            return false
        }
        val target = mac.uppercase()
        if (needsDownUpOnly()) {
            return attempt("ifconfig down/up", target, iface) { downUp(target, iface) }
        }
        if (attempt("ip link", target, iface) { withWifiToggle("ip link set $iface address $target") }) {
            return true
        }
        if (attempt("ifconfig", target, iface) { withWifiToggle("ifconfig $iface hw ether $target") }) {
            return true
        }
        if (attempt("ifconfig down/up", target, iface) { downUp(target, iface) }) {
            return true
        }
        // Not upstream: taking the interface down under the framework can tear Wi-Fi down on some
        // devices (e.g. Mi A1), so restart Wi-Fi once to leave it usable after a failed chain.
        Shell.cmd("svc wifi disable", "sleep 1", "svc wifi enable").exec()
        return false
    }

    private fun attempt(method: String, target: String, iface: String, run: () -> Boolean): Boolean {
        val ok = run() && awaitMac(target, iface)
        Log.i(TAG, "Root MAC apply via $method on $iface: ${if (ok) "applied" else "failed"}.")
        return ok
    }

    /** Wi-Fi off, run [command], Wi-Fi back on (always, so a failed command never leaves it off). */
    private fun withWifiToggle(command: String): Boolean {
        val result = Shell.cmd("svc wifi disable", command).exec()
        Shell.cmd("svc wifi enable").exec()
        return result.isSuccess
    }

    /** Raw interface down/up; brings the interface back up if any step failed. */
    private fun downUp(target: String, iface: String): Boolean {
        val result = Shell.cmd(
            "ifconfig $iface down && ifconfig $iface hw ether $target && ifconfig $iface up"
        ).exec()
        if (!result.isSuccess) {
            Shell.cmd("ifconfig $iface up").exec()
        }
        return result.isSuccess
    }

    private fun awaitMac(target: String, iface: String): Boolean {
        val deadline = SystemClock.elapsedRealtime() + VERIFY_TIMEOUT_MS
        while (SystemClock.elapsedRealtime() < deadline) {
            if (readMac(iface) == target) {
                return true
            }
            SystemClock.sleep(POLL_MS)
        }
        return false
    }

    private fun readMac(iface: String): String? {
        return Shell.cmd("cat /sys/class/net/$iface/address").exec()
            .out.firstOrNull()?.trim()?.uppercase()
    }

    private fun needsDownUpOnly(): Boolean {
        val platform = Shell.cmd("getprop ro.board.platform").exec().out.firstOrNull()?.trim()
        return Build.HARDWARE.lowercase() in DOWN_UP_ONLY || platform?.lowercase() in DOWN_UP_ONLY
    }
}
