package io.github.matu6968.libresposed.hookers

import android.content.SharedPreferences
import io.github.matu6968.libresposed.BuildConfig
import io.github.matu6968.libresposed.logE
import io.github.matu6968.libresposed.logI
import io.github.matu6968.libresposed.utils.ModuleMarker
import io.github.matu6968.libresposed.utils.ModulePrefs
import io.github.libxposed.api.XposedModule
import java.io.File
import java.util.Properties

/**
 * The module's settings as seen from system_server: the framework's remote preferences, or the
 * app's root-written mirror when that is newer. The mirror only wins while the framework fails to
 * deliver preference updates to system_server (Vector #1083); once updates arrive, both copies
 * carry the same sequence number and the remote preferences are used again.
 */
internal object SystemServerPrefs {
    private class Mirror(val stamp: Pair<Long, Long>, val prefs: ReadOnlyPrefs)

    @Volatile
    private var cached: Mirror? = null

    @Volatile
    private var usingMirror = false

    fun get(module: XposedModule?): SharedPreferences? {
        val remote = try {
            module?.getRemotePreferences(BuildConfig.APPLICATION_ID)
        } catch (t: Throwable) {
            module?.logE("Could not read remote preferences", t)
            null
        }
        val mirror = readMirror(module)
        val remoteSeq = remote?.getLong(ModulePrefs.MIRROR_SEQ, 0) ?: -1
        val useMirror = mirror != null && mirror.getLong(ModulePrefs.MIRROR_SEQ, 0) > remoteSeq
        if (useMirror != usingMirror) {
            usingMirror = useMirror
            module?.logI(
                if (useMirror) {
                    "Using the app's settings mirror: the framework's preferences in system_server are out of date."
                } else {
                    "Using the framework's remote preferences."
                }
            )
        }
        return if (useMirror) mirror else remote
    }

    /** The parsed mirror, re-read only when the file changes. */
    private fun readMirror(module: XposedModule?): SharedPreferences? {
        val file = File(ModuleMarker.PREFS_MIRROR_FILE)
        val stamp = file.lastModified() to file.length()
        if (stamp.first == 0L) {
            cached = null
            return null  // never written (or removed on uninstall)
        }
        cached?.takeIf { it.stamp == stamp }?.let { return it.prefs }
        return try {
            val properties = Properties()
            file.inputStream().use { properties.load(it) }
            val values = mutableMapOf<String, Any>()
            properties.getProperty(ModulePrefs.MIRROR_SEQ)?.toLongOrNull()?.let {
                values[ModulePrefs.MIRROR_SEQ] = it
            }
            for (key in ModulePrefs.MIRRORED_BOOLEANS) {
                properties.getProperty(key)?.let { values[key] = it.toBoolean() }
            }
            for (key in ModulePrefs.MIRRORED_STRINGS) {
                properties.getProperty(key)?.let { values[key] = it }
            }
            ReadOnlyPrefs(values).also { cached = Mirror(stamp, it) }
        } catch (t: Throwable) {
            module?.logE("Could not read the settings mirror", t)
            null
        }
    }

    private class ReadOnlyPrefs(private val values: Map<String, Any>) : SharedPreferences {
        override fun getAll(): Map<String, *> = values
        override fun getString(key: String, defValue: String?): String? = values[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? =
            values[key] as? Set<String> ?: defValues
        override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = values[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = values[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = values.containsKey(key)
        override fun edit(): SharedPreferences.Editor = throw UnsupportedOperationException("Read only")
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {}
    }
}
