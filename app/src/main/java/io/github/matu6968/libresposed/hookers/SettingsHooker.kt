package io.github.matu6968.libresposed.hookers

import android.annotation.SuppressLint
import android.content.Context
import io.github.matu6968.libresposed.BuildConfig
import io.github.matu6968.libresposed.R
import io.github.matu6968.libresposed.logE
import io.github.matu6968.libresposed.utils.ModulePrefs
import io.github.matu6968.libresposed.utils.XposedHelpers
import io.github.libxposed.api.XposedModule

/**
 * Settings app: while the override is on, the Wi-Fi details page shows the MAC the interface really
 * uses, titled "Custom MAC address". Without this, Settings labels it as a randomized or device MAC
 * (or hides it), because Android doesn't know the module replaced or blocked its MAC.
 */
class SettingsHooker {
    companion object {
        var module: XposedModule? = null

        private const val CONTROLLER =
            "com.android.settings.wifi.details2.WifiDetailPreferenceController2"

        /** WifiInfo's placeholder when the MAC is hidden or unknown. */
        private const val DEFAULT_MAC = "02:00:00:00:00:00"

        @SuppressLint("PrivateApi")
        fun hook(classLoader: ClassLoader, module: XposedModule) {
            this.module = module
            val refreshMacAddress = classLoader.loadClass(CONTROLLER)
                .getDeclaredMethod("refreshMacAddress")
            module.hook(refreshMacAddress).intercept { chain ->
                // refreshMacAddress() is void: skipping proceed() replaces Settings' implementation.
                if (showCustomMac(chain.thisObject)) null else chain.proceed()
            }
        }

        /** The MAC from the connected network's WifiInfo, or null when not connected. */
        private fun connectedMac(controller: Any): String? {
            return try {
                val wifiEntry = XposedHelpers.getObjectField(controller, "mWifiEntry") ?: return null
                val wifiInfo = XposedHelpers.getObjectField(wifiEntry, "mWifiInfo") ?: return null
                (XposedHelpers.getObjectField(wifiInfo, "mMacAddress") as? String)
                    ?.takeIf { it.isNotEmpty() && it != DEFAULT_MAC }
            } catch (_: Throwable) {
                null  // not connected, or a ROM without these fields
            }
        }

        /** Our app's string, so the title follows the module's translations. */
        private fun customMacTitle(controller: Any): CharSequence {
            return try {
                val context = XposedHelpers.getObjectField(controller, "mContext") as Context
                context.createPackageContext(BuildConfig.APPLICATION_ID, 0)
                    .getString(R.string.settings_custom_mac_title)
            } catch (_: Throwable) {
                "Custom MAC address"
            }
        }

        /** Shows the custom MAC on the details page; false leaves it to Settings' own code. */
        private fun showCustomMac(controller: Any?): Boolean {
            return try {
                val prefs = module?.getRemotePreferences(BuildConfig.APPLICATION_ID)
                if (prefs?.getBoolean(ModulePrefs.HOOK_ACTIVE, false) != true) {
                    return false  // override off: Settings shows Android's own MAC info
                }
                if (controller == null) {
                    return false
                }
                val pref = XposedHelpers.getObjectField(controller, "mMacAddressPref") ?: return false
                val prefClass = pref.javaClass
                prefClass.getMethod("setVisible", Boolean::class.javaPrimitiveType).invoke(pref, true)
                prefClass.getMethod("setTitle", CharSequence::class.java)
                    .invoke(pref, customMacTitle(controller))
                connectedMac(controller)?.let { mac ->
                    prefClass.getMethod("setSummary", CharSequence::class.java).invoke(pref, mac)
                }
                true
            } catch (t: Throwable) {
                // Fall through to Settings' own implementation.
                module?.logE("Settings MAC display failed", t)
                false
            }
        }
    }
}
