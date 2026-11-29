package io.github.matu6968.libresposed.utils

import android.content.Context

/** App-local state (not shared with the module). */
object LocalState {
    private const val FILE = "libresposed_local"
    private const val BOOT_FALLBACK_MAC = "bootFallbackMac"

    fun setBootFallback(context: Context, droppedMac: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(BOOT_FALLBACK_MAC, droppedMac).apply()
    }

    /** Returns and clears the spoofed MAC the boot check dropped, if any. */
    fun takeBootFallback(context: Context): String? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val mac = prefs.getString(BOOT_FALLBACK_MAC, null) ?: return null
        prefs.edit().remove(BOOT_FALLBACK_MAC).apply()
        return mac
    }
}
