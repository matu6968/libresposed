package io.github.matu6968.libresposed.utils

import android.content.SharedPreferences
import io.github.matu6968.libresposed.BuildConfig
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class PrefManager {
    companion object {
        private var prefs: SharedPreferences? = null
        private var service: XposedService? = null
        private var registered = false
        private val listeners = CopyOnWriteArrayList<() -> Unit>()

        fun remotePrefs(): SharedPreferences? = prefs

        fun service(): XposedService? = service

        fun ensureLoaded(onUpdate: () -> Unit) {
            if (!listeners.contains(onUpdate)) {
                listeners.add(onUpdate)
            }
            if (prefs != null) {
                onUpdate()
            }
            if (registered) {
                return
            }
            registered = true
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(service: XposedService) {
                    XposedChecker.flagAsEnabled()
                    PrefManager.service = service
                    val remote = service.getRemotePreferences(BuildConfig.APPLICATION_ID)
                    prefs = remote
                    // Re-sync the system_server mirror with the framework's copy, so a mirror left
                    // over from an earlier install or a failed write can't override current values.
                    // Off the main thread: it needs the root shell.
                    thread(name = "libresposed-mirror-sync") { HookStateMirror.write(remote) }
                    listeners.toList().forEach { it() }
                }

                override fun onServiceDied(service: XposedService) {
                    PrefManager.service = null
                    prefs = null
                    listeners.toList().forEach { it() }
                }
            })
        }

        fun removeListener(onUpdate: () -> Unit) {
            listeners.remove(onUpdate)
        }

        fun isHookOn(): Boolean {
            return prefs?.getBoolean(ModulePrefs.HOOK_ACTIVE, false) == true
        }

        fun hookBehavior(): String {
            return prefs?.getString(ModulePrefs.HOOK_BEHAVIOR, ModulePrefs.BEHAVIOR_NONE)
                ?: ModulePrefs.BEHAVIOR_NONE
        }

        fun restoreOnBoot(): Boolean {
            return prefs?.getBoolean(ModulePrefs.RESTORE_ON_BOOT, true) ?: true
        }

        fun logAttempts(): Boolean {
            return prefs?.getBoolean(ModulePrefs.LOG_ATTEMPTS, true) ?: true
        }

        /** Runs [action] once, as soon as the remote preferences are available. */
        fun whenLoaded(action: () -> Unit) {
            var listener: (() -> Unit)? = null
            val once: () -> Unit = {
                if (prefs != null && listener != null) {
                    listener?.let { removeListener(it) }
                    listener = null
                    action()
                }
            }
            listener = once
            ensureLoaded(once)
        }

        /** Blocks until the remote preferences are available; false on timeout. Not on the main thread. */
        fun awaitLoaded(timeoutMs: Long): Boolean {
            val latch = CountDownLatch(1)
            whenLoaded { latch.countDown() }
            return latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        }

        /**
         * Commits [block] to the remote preferences and mirrors the result for the system_server
         * hook (see [HookStateMirror]). Requires root for the mirror; blocks until both are written.
         */
        @Synchronized
        fun commit(block: SharedPreferences.Editor.() -> Unit): Boolean {
            val current = prefs ?: return false
            val editor = current.edit()
            editor.block()
            editor.putLong(ModulePrefs.MIRROR_SEQ, current.getLong(ModulePrefs.MIRROR_SEQ, 0) + 1)
            if (!editor.commit()) {
                return false
            }
            HookStateMirror.write(current)
            return true
        }
    }
}
