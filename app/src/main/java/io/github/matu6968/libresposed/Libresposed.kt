package io.github.matu6968.libresposed

import android.util.Log
import io.github.matu6968.libresposed.hookers.SettingsHooker
import io.github.matu6968.libresposed.hookers.SystemUIHooker
import io.github.matu6968.libresposed.hookers.WifiServiceHooker
import io.github.matu6968.libresposed.utils.ModuleMarker
import io.github.matu6968.libresposed.utils.ModulePrefs
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.libxposed.api.XposedModuleInterface.SystemServerStartingParam
import java.io.File

/** Log tag for everything the module writes to the Xposed framework log. */
const val TAG = "Libresposed"

fun XposedInterface.logI(msg: String) = log(Log.INFO, TAG, msg)

fun XposedInterface.logE(msg: String, t: Throwable? = null) = log(Log.ERROR, TAG, msg, t)

class Libresposed : XposedModule() {
    /**
     * Packages already hooked in this process. Vector re-sends onPackageReady when the app's
     * ApplicationInfo changes (e.g. theme overlays at boot), sometimes with a class loader that
     * has no dex path; hooking again would install duplicate hooks.
     */
    private val hookedPackages = mutableSetOf<String>()

    override fun onSystemServerStarting(param: SystemServerStartingParam) {
        // Remote preferences are read-only inside hooked processes, so record that the module
        // loaded this boot in a file system_server can write; the app reads it back via root.
        try {
            val bootId = File(ModuleMarker.BOOT_ID_FILE).readText().trim()
            File(ModuleMarker.LOADED_FILE).writeText(bootId)
        } catch (e: Exception) {
            logE("Could not record boot id", e)
        }

        try {
            WifiServiceHooker.hook(param.classLoader, this)
        } catch (e: Exception) {
            logE("Could not hook Wi-Fi service", e)
        }
    }

    override fun onPackageReady(param: PackageReadyParam) {
        // API 101 also reports packages loaded secondarily (shared UIDs, createPackageContext);
        // only the process's own package is hooked.
        if (!param.isFirstPackage) {
            return
        }

        val packageName = param.packageName
        if (packageName in hookedPackages) {
            return
        }

        when (packageName) {
            "com.android.systemui" -> {
                val prefs = getRemotePreferences(BuildConfig.APPLICATION_ID)
                val revealDone = prefs.getBoolean(ModulePrefs.TILE_REVEAL_DONE, false)
                val addRequested = prefs.getBoolean(ModulePrefs.ADD_TILE_REQUESTED, false)
                if (!revealDone || addRequested) {
                    try {
                        if (SystemUIHooker.hook(param.classLoader, this)) {
                            logI("Hooked System UI to add and reveal the quick settings tile.")
                        } else {
                            logI("This System UI has no legacy tile host; the tile is added from the app instead.")
                        }
                        hookedPackages.add(packageName)
                    } catch (e: Exception) {
                        logE("Could not hook System UI", e)
                    }
                }
            }
            "com.android.settings" -> {
                // Isolated like the other hooks: a ROM without this Settings page only loses this feature.
                try {
                    SettingsHooker.hook(param.classLoader, this)
                    hookedPackages.add(packageName)
                    logI("Hooked Settings Wi-Fi details.")
                } catch (e: Exception) {
                    logE("Could not hook Settings Wi-Fi details", e)
                }
            }
        }
    }
}
