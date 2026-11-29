package io.github.matu6968.libresposed.hookers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.MacAddress
import android.os.UserHandle
import io.github.matu6968.libresposed.BuildConfig
import io.github.matu6968.libresposed.utils.ModuleMarker
import io.github.matu6968.libresposed.logE
import io.github.matu6968.libresposed.logI
import io.github.matu6968.libresposed.utils.ModulePrefs
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedModule
import java.io.File
import java.lang.reflect.Method

class WifiServiceHooker {
    companion object {
        var module: XposedModule? = null

        // Remote preferences are read-only in hooked processes, so this hooker never writes them.
        // A pending apply is only honoured during the boot it was requested in; the app clears it.
        private val bootId: String? by lazy {
            try {
                File(ModuleMarker.BOOT_ID_FILE).readText().trim().ifEmpty { null }
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Upstream's one-shot restore: the stored MAC is swapped into the first STA MAC change after
         * system_server starts; later attempts are blocked, so whatever MAC is on the interface then
         * (ours or a third-party spoofer's) stays. In memory only, so it resets every boot.
         */
        @Volatile
        private var restoredThisBoot = false

        /**
         * The Wi-Fi service lives in its own APEX jar, so its classes are only reachable once
         * SystemServiceManager has loaded WifiService through the APEX class loader; the MAC
         * setters are hooked from that point.
         */
        @SuppressLint("PrivateApi")
        fun hook(classLoader: ClassLoader, module: XposedModule) {
            this.module = module
            module.hook(findLoadClassFromLoader(classLoader)).intercept { chain ->
                val result = chain.proceed()
                if (chain.getArg(0) == "com.android.server.wifi.WifiService") {
                    hookWifiService(chain.getArg(1) as ClassLoader)
                }
                result
            }
        }

        @SuppressLint("PrivateApi")
        private fun hookWifiService(wifiClassLoader: ClassLoader) {
            try {
                val wifiVendorHal = wifiClassLoader.loadClass("com.android.server.wifi.WifiVendorHal")
                val setStaMacAddress = findMacSetter(wifiVendorHal, "setStaMacAddress")
                val setApMacAddress = findMacSetter(wifiVendorHal, "setApMacAddress")
                if (setStaMacAddress != null) {
                    module?.hook(setStaMacAddress)?.intercept(::interceptMacSetter)
                } else {
                    module?.logI("setStaMacAddress was not found.")
                }
                if (setApMacAddress != null) {
                    module?.hook(setApMacAddress)?.intercept(::interceptMacSetter)
                } else {
                    module?.logI("setApMacAddress was not found.")
                }
                hookRandomizationGate(wifiClassLoader)
                val deoptimized = deoptimizeCallers(wifiClassLoader)
                module?.logI(
                    "Hooked Wi-Fi service (STA setter: ${setStaMacAddress != null}, " +
                        "AP setter: ${setApMacAddress != null}, deoptimized callers: $deoptimized)."
                )
            } catch (t: Throwable) {
                module?.logE("Could not hook WifiVendorHal", t)
            }
        }

        private fun findLoadClassFromLoader(classLoader: ClassLoader): Method {
            val clazz = classLoader.loadClass("com.android.server.SystemServiceManager")
            return try {
                clazz.getDeclaredMethod(
                    "loadClassFromLoader",
                    String::class.java,
                    ClassLoader::class.java
                )
            } catch (_: NoSuchMethodException) {
                clazz.declaredMethods.first { method ->
                    method.name == "loadClassFromLoader" && method.parameterTypes.size >= 2
                }
            }
        }

        private fun findMacSetter(clazz: Class<*>, name: String): Method? {
            try {
                return clazz.getDeclaredMethod(name, String::class.java, MacAddress::class.java)
            } catch (_: NoSuchMethodException) {
            }
            val methods = clazz.declaredMethods.filter { method ->
                method.name == name && method.parameterTypes.isNotEmpty()
            }
            return methods.firstOrNull { method ->
                method.parameterTypes[0] == String::class.java &&
                    method.parameterTypes.any { MacAddress::class.java.isAssignableFrom(it) }
            } ?: methods.firstOrNull { method ->
                method.parameterTypes[0] == String::class.java
            }
        }

        /**
         * The spoofed MAC the hook should apply right now, or null when Android's own value should
         * be blocked or allowed instead. A pending apply only counts for the boot it was requested in.
         */
        private fun substitutionTarget(prefs: SharedPreferences?): String? {
            if (prefs?.getBoolean(ModulePrefs.HOOK_ACTIVE, false) != true) {
                return null
            }
            val spoofed = prefs.getString(ModulePrefs.SPOOFED_MAC, null)?.trim().orEmpty()
            if (spoofed.isEmpty()) {
                return null
            }
            val restorePending = prefs.getBoolean(ModulePrefs.RESTORE_ON_BOOT, true) && !restoredThisBoot
            return if (isApplyPending(prefs) || restorePending) spoofed else null
        }

        /** An explicit apply from the app, honoured only during the boot it was requested in. */
        private fun isApplyPending(prefs: SharedPreferences): Boolean {
            val pendingBoot = prefs.getString(ModulePrefs.APPLY_PENDING_BOOT_ID, null)
            return pendingBoot != null && pendingBoot == bootId
        }

        /**
         * Tells the app that Android's MAC change was blocked, so it can remember the MAC that's
         * kept on the interface as the one to restore at the next boot (upstream's cache refresh;
         * this also picks up MACs set by third-party spoofers). The receiver only accepts senders
         * holding LOCAL_MAC_ADDRESS, which system_server has and ordinary apps don't.
         */
        // Runs inside system_server, which holds INTERACT_ACROSS_USERS for sendBroadcastAsUser.
        @SuppressLint("PrivateApi", "MissingPermission")
        private fun notifyBlocked() {
            try {
                val activityThread = Class.forName("android.app.ActivityThread")
                val thread = activityThread.getMethod("currentActivityThread").invoke(null)
                val context = activityThread.getMethod("getSystemContext").invoke(thread) as Context
                val intent = Intent(ModuleMarker.ACTION_MAC_CHANGE_BLOCKED)
                    .setClassName(BuildConfig.APPLICATION_ID, ModuleMarker.BLOCKED_RECEIVER)
                context.sendBroadcastAsUser(intent, UserHandle.getUserHandleForUid(0))
            } catch (_: IllegalStateException) {
                // Too early in boot to broadcast; the next attempt will report it.
            } catch (t: Throwable) {
                module?.logE("Could not report blocked MAC change", t)
            }
        }

        private fun replacementFor(current: Any?, mac: String): Any? {
            return try {
                when (current) {
                    is MacAddress -> MacAddress.fromString(mac)
                    is String -> mac
                    null -> MacAddress.fromString(mac)
                    else -> null
                }
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        /**
         * Methods that call the hooked gate or MAC setters. The Wi-Fi service is AOT-compiled, and
         * small callees like WifiGlobals.isConnectedMacRandomizationEnabled get inlined into these
         * callers, so the hook never runs (seen on a Mi A1, Android 14). Deoptimizing the callers
         * makes them call through the hooked methods. Names missing on a given release are skipped.
         */
        private val INLINING_CALLERS = mapOf(
            "com.android.server.wifi.ClientModeImpl" to setOf(
                "updateWifiConfigOnStartConnection",
                "configureRandomizedMacAddress",
                "setCurrentMacToFactoryMac",
                "onUpChanged",
            ),
            // Android 17 moved ConnectableState's random-MAC setter call into processMessageImpl.
            "com.android.server.wifi.ClientModeImpl\$ConnectableState" to setOf("enterImpl", "processMessageImpl"),
            "com.android.server.wifi.ClientModeImpl\$ConnectingOrConnectedState" to setOf("exitImpl"),
            "com.android.server.wifi.WifiNative" to setOf("setStaMacAddress", "setApMacAddress"),
        )

        /** Deoptimizes [INLINING_CALLERS]; returns how many methods were deoptimized. */
        private fun deoptimizeCallers(classLoader: ClassLoader): Int {
            var count = 0
            for ((className, names) in INLINING_CALLERS) {
                val clazz = try {
                    classLoader.loadClass(className)
                } catch (_: ClassNotFoundException) {
                    continue
                }
                for (method in clazz.declaredMethods) {
                    if (method.name !in names) {
                        continue
                    }
                    try {
                        if (module?.deoptimize(method) == true) {
                            count++
                        }
                    } catch (t: Throwable) {
                        module?.logE("Could not deoptimize ${clazz.simpleName}.${method.name}", t)
                    }
                }
            }
            return count
        }

        /**
         * On devices whose overlay disables connected MAC randomization (e.g. Mi A1), Android never
         * calls setStaMacAddress while connecting, so a spoofed MAC could never be substituted.
         * Reporting randomization as enabled while a spoofed MAC should be applied makes Android
         * run its own MAC change (supplicant disconnect + HAL set), which interceptMacSetter
         * then rewrites to the spoofed address. Changing the MAC from the shell instead takes the
         * interface down under the framework, which tears Wi-Fi down.
         */
        private fun hookRandomizationGate(classLoader: ClassLoader) {
            try {
                val globals = classLoader.loadClass("com.android.server.wifi.WifiGlobals")
                val gate = globals.getDeclaredMethod("isConnectedMacRandomizationEnabled")
                module?.hook(gate)?.intercept { chain ->
                    // An exception from the original method propagates out of proceed() untouched.
                    val result = chain.proceed()
                    if (result == true) {
                        return@intercept result
                    }
                    try {
                        val prefs = SystemServerPrefs.get(module)
                        if (substitutionTarget(prefs) != null) {
                            module?.logI("Reporting connected MAC randomization as enabled to apply the stored MAC.")
                            true
                        } else {
                            result
                        }
                    } catch (t: Throwable) {
                        module?.logE("Randomization gate check failed", t)
                        result
                    }
                }
            } catch (t: Throwable) {
                module?.logE("Could not hook MAC randomization gate", t)
            }
        }

        /** What the MAC setter hook does with one call. */
        private sealed class MacDecision(val logAttempts: Boolean) {
            /** Android's change goes through unchanged. */
            class Allow(logAttempts: Boolean) : MacDecision(logAttempts)
            /** The spoofed MAC is passed to the HAL instead of Android's. */
            class Substitute(logAttempts: Boolean, val args: Array<Any?>) : MacDecision(logAttempts)
            /** The call is skipped and reported as successful. */
            object Block : MacDecision(false)
        }

        /** Hooker for WifiVendorHal.setStaMacAddress / setApMacAddress. */
        private fun interceptMacSetter(chain: Chain): Any? {
            val decision = try {
                decide(chain)
            } catch (t: Throwable) {
                module?.logE("MAC setter hook failed", t)
                MacDecision.Allow(logAttempts = false)
            }

            return when (decision) {
                MacDecision.Block -> true
                is MacDecision.Substitute -> {
                    val result = chain.proceed(decision.args)
                    if (decision.logAttempts) {
                        module?.logI("Applied MAC address ${decision.args.getOrNull(1)} on ${decision.args.getOrNull(0)}.")
                    }
                    result
                }
                is MacDecision.Allow -> {
                    val result = chain.proceed()
                    if (decision.logAttempts) {
                        module?.logI("Allowed MAC address change to ${chain.args.getOrNull(1)} on ${chain.args.getOrNull(0)}.")
                    }
                    result
                }
            }
        }

        private fun decide(chain: Chain): MacDecision {
            val prefs = SystemServerPrefs.get(module)
            val logAttempts = prefs?.getBoolean(ModulePrefs.LOG_ATTEMPTS, true) == true

            val hookActive = prefs?.getBoolean(ModulePrefs.HOOK_ACTIVE, false) == true
            if (!hookActive) {
                return MacDecision.Allow(logAttempts)
            }

            // Only the client (STA) MAC is spoofed and restored; the hotspot (AP) setter is
            // just blocked so a spoofed client MAC never ends up on the hotspot interface.
            val args = chain.args
            val isSta = chain.executable.name == "setStaMacAddress"
            val spoofed = if (isSta) substitutionTarget(prefs) else null
            if (spoofed != null && args.size > 1) {
                val replacement = replacementFor(args[1], spoofed)
                if (replacement != null) {
                    if (!isApplyPending(prefs)) {
                        restoredThisBoot = true
                    }
                    val newArgs = args.toTypedArray()
                    newArgs[1] = replacement
                    return MacDecision.Substitute(logAttempts, newArgs)
                }
            }

            if (isSta) {
                notifyBlocked()
            }
            if (logAttempts) {
                module?.logI("Blocked MAC address change to ${args.getOrNull(1)} on ${args.getOrNull(0)}.")
            }
            return MacDecision.Block
        }
    }
}
