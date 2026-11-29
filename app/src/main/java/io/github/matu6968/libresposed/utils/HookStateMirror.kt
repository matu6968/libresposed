package io.github.matu6968.libresposed.utils

import android.content.SharedPreferences
import android.util.Log
import com.topjohnwu.superuser.Shell

/**
 * App side: copies the settings the system_server hook reads into [ModuleMarker.PREFS_MIRROR_FILE].
 *
 * Some frameworks never deliver remote preference changes to system_server: Vector hands system_server
 * a module service at boot that its cache later replaces, so system_server keeps the values it read
 * at boot (https://github.com/JingMatrix/Vector/issues/1083). App processes (SystemUI, Settings)
 * are not affected. The hook therefore also reads this root-written file, and uses whichever copy
 * carries the higher [ModulePrefs.MIRROR_SEQ] (see hookers.SystemServerPrefs).
 */
object HookStateMirror {
    private const val TAG = "Libresposed"

    /** Values are MACs, boot ids, booleans and numbers; anything else is left out of the file. */
    private val SAFE_VALUE = Regex("[0-9A-Za-z:._-]+")

    /**
     * Writes the current values of [prefs] to the mirror. Requires root; blocks until written so
     * a caller that changes the MAC right after committing sees the hook use the new values.
     * Returns whether the file was written.
     */
    @Synchronized
    fun write(prefs: SharedPreferences): Boolean {
        val content = buildString {
            append(ModulePrefs.MIRROR_SEQ).append('=')
                .append(prefs.getLong(ModulePrefs.MIRROR_SEQ, 0)).append('\n')
            for (key in ModulePrefs.MIRRORED_BOOLEANS) {
                if (prefs.contains(key)) {
                    append(key).append('=').append(prefs.getBoolean(key, false)).append('\n')
                }
            }
            for (key in ModulePrefs.MIRRORED_STRINGS) {
                val value = prefs.getString(key, null) ?: continue
                if (value.matches(SAFE_VALUE)) {
                    append(key).append('=').append(value).append('\n')
                }
            }
        }
        val file = ModuleMarker.PREFS_MIRROR_FILE
        val tmp = "$file.tmp"
        // Owned by system (uid 1000) like the rest of /data/system, and labelled like it, so
        // system_server can read it; written to a temp file first so it never sees half a file.
        val result = Shell.cmd(
            "umask 077 && printf '%s' ${shellQuote(content)} > $tmp && " +
                "chown 1000:1000 $tmp && restorecon $tmp && mv -f $tmp $file"
        ).exec()
        if (!result.isSuccess) {
            Log.w(TAG, "Could not write the settings mirror: ${result.err.joinToString(" ")}")
        }
        return result.isSuccess
    }

    private fun shellQuote(value: String): String {
        return "'" + value.replace("'", "'\\''") + "'"
    }
}
