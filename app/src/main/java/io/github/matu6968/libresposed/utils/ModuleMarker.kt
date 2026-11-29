package io.github.matu6968.libresposed.utils

import com.topjohnwu.superuser.Shell
import java.io.File

/**
 * Records that the module was loaded into system_server during the current boot.
 *
 * Remote preferences are read-only inside hooked processes, so system_server writes the current
 * boot id to a file under /data/system (which it owns). The app reads it back through its root
 * shell; a matching boot id means the module is live, otherwise a reboot is still required.
 */
object ModuleMarker {
    const val BOOT_ID_FILE = "/proc/sys/kernel/random/boot_id"
    const val LOADED_FILE = "/data/system/libresposed_loaded"

    /** The app's copy of the settings the system_server hook needs; see [HookStateMirror]. */
    const val PREFS_MIRROR_FILE = "/data/system/libresposed_prefs"

    /** Broadcast from the system_server hook when it blocked Android's STA MAC change. */
    const val ACTION_MAC_CHANGE_BLOCKED = "io.github.matu6968.libresposed.action.MAC_CHANGE_BLOCKED"
    const val BLOCKED_RECEIVER = "io.github.matu6968.libresposed.MacBlockedReceiver"

    fun currentBootId(): String? {
        return try {
            File(BOOT_ID_FILE).readText().trim().ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    /** App side, requires root. Returns null if the module has never written the marker. */
    fun loadedBootId(): String? {
        val result = Shell.cmd("cat $LOADED_FILE 2>/dev/null").exec()
        if (!result.isSuccess) {
            return null
        }
        return result.out.firstOrNull()?.trim()?.ifEmpty { null }
    }

    /** App side, requires root: removes the marker and settings mirror, then uninstalls [packageName]. */
    fun uninstall(packageName: String) {
        Shell.cmd("rm -f $LOADED_FILE $PREFS_MIRROR_FILE", "pm uninstall $packageName").submit()
    }
}
