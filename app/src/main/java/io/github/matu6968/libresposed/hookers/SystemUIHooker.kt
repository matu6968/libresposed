package io.github.matu6968.libresposed.hookers

import android.annotation.SuppressLint
import android.util.ArraySet
import io.github.matu6968.libresposed.BuildConfig
import io.github.matu6968.libresposed.logI
import io.github.matu6968.libresposed.utils.ModulePrefs
import io.github.matu6968.libresposed.utils.XposedHelpers
import io.github.libxposed.api.XposedModule

class SystemUIHooker {
    companion object {
        var module: XposedModule? = null
        private const val tileId = "custom(${BuildConfig.APPLICATION_ID}/.QuickTile)"
        private var tileRevealed = false

        // Remote preferences are read-only in hooked processes. The tile flags are cleared by the
        // app from QuickTile.onTileAdded()/onStartListening() once the tile exists; tileRevealed
        // only prevents re-adding within this SystemUI process.

        /**
         * Hooks System UI to add and reveal the tile. Returns false without hooking when this System
         * UI has no legacy tile host to add tiles through: Android 16 replaced it with the new QS
         * pipeline (QSHostAdapter has no addTile) and Android 17 removed QSPanelControllerBase. The
         * app's "Add tile" button covers those releases through StatusBarManager.requestAddTileService.
         */
        @SuppressLint("PrivateApi")
        fun hook(classLoader: ClassLoader, module: XposedModule): Boolean {
            this.module = module

            val panelController = try {
                classLoader.loadClass("com.android.systemui.qs.QSPanelControllerBase")
            } catch (_: ClassNotFoundException) {
                return false
            }
            if (!hasLegacyAddTile(panelController)) {
                return false
            }

            module.hook(panelController.getDeclaredMethod("setTiles")).intercept { chain ->
                addTile(chain.thisObject)
                chain.proceed()
            }

            module.hook(
                classLoader.loadClass("com.android.systemui.qs.QSTileRevealController\$1")
                    .getDeclaredMethod("run")
            ).intercept { chain ->
                revealTile(chain.thisObject)
                chain.proceed()
            }
            return true
        }

        /** Whether the controller's tile host type has the two-argument addTile used by [addTile]. */
        private fun hasLegacyAddTile(panelController: Class<*>): Boolean {
            val hostType = try {
                panelController.getDeclaredField("mHost").type
            } catch (_: NoSuchFieldException) {
                return false
            }
            return (hostType.methods.asSequence() + hostType.declaredMethods.asSequence()).any { method ->
                method.name == "addTile" && method.parameterTypes.size == 2 &&
                    method.parameterTypes.toSet() == setOf(String::class.java, Int::class.javaPrimitiveType)
            }
        }

        private fun addTile(panelController: Any) {
            val requested = tileAddRequested()
            if (!tileRevealed || requested) {
                val tileHost = XposedHelpers.getObjectField(panelController, "mHost") as Any
                val tileHostClass = tileHost.javaClass as Class<*>

                /*
                According to the AOSP 13 source code, the addTile function was not changed,
                however, it was not hooking properly on the Android 13 Pixel 4a August 2022
                Factory Image. Listing the declared methods of the class revealed that the
                function's parameters had been reversed in the shipped image even though
                AOSP did not reflect this. To account for this discrepancy, we try calling
                the Android 13 Pixel variant first, and if it fails, we fall back to the
                other variant. Ideally, we would check the API version here with a proper
                conditional, but since it is possible that Android 13 builds will use the
                old variant of the function, this uglier but safer approach is used instead.
                 */
                try {
                    // Used by Android 13 Pixel 4a August 2022 Factory Image.
                    tileHostClass.getDeclaredMethod("addTile", Int::class.java, String::class.java)
                        .invoke(tileHost, -1, tileId)
                }
                catch (t: Throwable) {
                    // Used by Android 12, and possibly some Android 13 distros.
                    tileHostClass.getDeclaredMethod("addTile", String::class.java, Int::class.java)
                        .invoke(tileHost, tileId, -1)
                }

                module?.logI("Tile added to quick settings panel.")
                if (requested) {
                    tileRevealed = true
                }
            }
        }

        private fun tileAddRequested(): Boolean {
            return try {
                module?.getRemotePreferences(BuildConfig.APPLICATION_ID)
                    ?.getBoolean(ModulePrefs.ADD_TILE_REQUESTED, false) == true
            } catch (_: Throwable) {
                false
            }
        }

        private fun revealTile(revealRunnable: Any) {
            if (!tileRevealed) {
                // Properly fixing the unchecked cast warning with Kotlin adds more performance overhead than it is worth,
                // so we are suppressing the warning instead.
                @Suppress("UNCHECKED_CAST")
                val tilesToReveal = XposedHelpers.getObjectField(XposedHelpers.getSurroundingThis(revealRunnable),
                    "mTilesToReveal") as ArraySet<String>
                tilesToReveal.add(tileId)
                tileRevealed = true
                module?.logI("Tile quick settings panel animation played. " +
                        "Libresposed will not hook SystemUI on next reboot.")
            }
        }
    }
}
