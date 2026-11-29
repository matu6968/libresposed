package io.github.matu6968.libresposed.utils

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.SystemClock
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import io.github.matu6968.libresposed.BuildConfig
import com.topjohnwu.superuser.Shell
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

enum class InstallState {
    Checking,
    RootUnavailable,
    ModuleNotActivated,
    ScopeIncomplete,
    RebootRequired,
    Activated,
}

data class ModuleSnapshot(
    val installState: InstallState = InstallState.Checking,
    val hookActive: Boolean = false,
    val currentMac: String? = null,
    val behavior: String = ModulePrefs.BEHAVIOR_NONE,
    val restoreOnBoot: Boolean = true,
    val logAttempts: Boolean = true,
    /** The QS tile is already in Quick Settings (or an add is pending), so "Add tile" is hidden. */
    val tileAdded: Boolean = false,
    /**
     * Debug builds only: the app was updated since boot but the UI is shown anyway. The hook in
     * system_server stops receiving preference changes after an update, so MAC changes won't work
     * until a reboot.
     */
    val hookStale: Boolean = false,
) {
    companion object {
        /** Lets the last snapshot survive activity recreation (e.g. rotation) via rememberSaveable. */
        val Saver: Saver<ModuleSnapshot, Any> = listSaver(
            save = {
                listOf(
                    it.installState.name,
                    it.hookActive,
                    it.currentMac,
                    it.behavior,
                    it.restoreOnBoot,
                    it.logAttempts,
                    it.tileAdded,
                    it.hookStale,
                )
            },
            restore = {
                ModuleSnapshot(
                    installState = InstallState.valueOf(it[0] as String),
                    hookActive = it[1] as Boolean,
                    currentMac = it[2] as String?,
                    behavior = it[3] as String,
                    restoreOnBoot = it[4] as Boolean,
                    logAttempts = it[5] as Boolean,
                    tileAdded = it[6] as Boolean,
                    hookStale = it[7] as Boolean,
                )
            },
        )
    }
}

object ModuleStatus {
    private const val LSPD_DB = "/data/adb/lspd/config/modules_config.db"

    /** Must match META-INF/xposed/scope.list. "system" is LSPosed's name for system_server. */
    private val REQUIRED_SCOPE = listOf("system", "com.android.systemui", "com.android.settings")

    /** Scope requests already sent this process, so a refresh doesn't re-prompt every time. */
    private val scopeRequested = mutableSetOf<String>()

    suspend fun load(context: Context): ModuleSnapshot = withContext(Dispatchers.IO) {
        if (!hasRoot()) {
            return@withContext ModuleSnapshot(installState = InstallState.RootUnavailable)
        }

        val enabled = queryModuleEnabled(context)
        val prefsReady = awaitRemotePrefs()
        val bootId = ModuleMarker.currentBootId()
        val loadedBootId = ModuleMarker.loadedBootId()
        // The copy of the module running in system_server is the one loaded at boot. After an
        // update it stops receiving preference changes, so the new version needs a reboot too.
        val hookLoaded = prefsReady && bootId != null && loadedBootId == bootId
        val updated = updatedSinceBoot(context)
        // Debug builds keep the UI usable after an update so UI changes can be tested without a
        // reboot; release builds require the reboot. Either way the hook is stale until then.
        val bootedIn = hookLoaded && (!updated || BuildConfig.DEBUG)
        val hookStale = hookLoaded && updated

        val missingScope = if (prefsReady) missingScope() else emptyList()

        val state = when {
            enabled == false -> InstallState.ModuleNotActivated
            missingScope.isNotEmpty() -> InstallState.ScopeIncomplete
            enabled == true && bootedIn -> InstallState.Activated
            enabled == true -> InstallState.RebootRequired
            bootedIn -> InstallState.Activated
            prefsReady -> InstallState.RebootRequired
            else -> InstallState.ModuleNotActivated
        }

        ModuleSnapshot(
            installState = state,
            hookActive = PrefManager.isHookOn(),
            currentMac = if (state == InstallState.Activated) {
                MacController.currentMac()
            } else {
                null
            },
            behavior = PrefManager.hookBehavior(),
            restoreOnBoot = PrefManager.restoreOnBoot(),
            logAttempts = PrefManager.logAttempts(),
            tileAdded = state == InstallState.Activated && tileAdded(),
            hookStale = state == InstallState.Activated && hookStale,
        )
    }

    /**
     * Cheap, non-suspending check that the module is live in system_server this boot: the service
     * is bound, the hook wrote this boot's marker, and the app wasn't updated since. Needs root.
     */
    fun isLive(context: Context): Boolean {
        val bootId = ModuleMarker.currentBootId() ?: return false
        return PrefManager.remotePrefs() != null &&
            ModuleMarker.loadedBootId() == bootId &&
            !updatedSinceBoot(context)
    }

    /**
     * Scope entries missing from LSPosed. Like upstream, a scope request is sent for each one; LSPosed
     * shows it as a notification the user approves (a reboot is still needed afterwards).
     */
    private fun missingScope(): List<String> {
        val service = PrefManager.service() ?: return emptyList()
        val scope = try {
            service.scope
        } catch (_: Exception) {
            return emptyList()
        }
        val missing = REQUIRED_SCOPE.filter { it !in scope }
        val toRequest = missing.filter { scopeRequested.add(it) }
        if (toRequest.isNotEmpty()) {
            try {
                service.requestScope(toRequest, object : XposedService.OnScopeEventListener {})
            } catch (_: Exception) {
                scopeRequested.removeAll(toRequest.toSet())
            }
        }
        return missing
    }

    private fun tileAdded(): Boolean {
        if (PrefManager.remotePrefs()?.getBoolean(ModulePrefs.ADD_TILE_REQUESTED, false) == true) {
            return true
        }
        val tiles = Shell.cmd("settings get secure sysui_qs_tiles").exec().out.joinToString(",")
        return tiles.contains("custom(${BuildConfig.APPLICATION_ID}/.QuickTile)")
    }

    private suspend fun hasRoot(): Boolean = suspendCancellableCoroutine { cont ->
        Shell.getShell { shell ->
            if (cont.isActive) {
                cont.resume(shell.isRoot)
            }
        }
    }

    private suspend fun awaitRemotePrefs(): Boolean {
        if (PrefManager.remotePrefs() != null) {
            return true
        }
        var listener: (() -> Unit)? = null
        return try {
            withTimeoutOrNull(2000) {
                suspendCancellableCoroutine { cont ->
                    val current = {
                        if (PrefManager.remotePrefs() != null && cont.isActive) {
                            cont.resume(true)
                        }
                    }
                    listener = current
                    PrefManager.ensureLoaded(current)
                }
            } == true
        } finally {
            listener?.let { PrefManager.removeListener(it) }
        }
    }

    private fun updatedSinceBoot(context: Context): Boolean {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val bootTime = System.currentTimeMillis() - SystemClock.elapsedRealtime()
            info.lastUpdateTime > bootTime
        } catch (_: Exception) {
            false
        }
    }

    private fun queryModuleEnabled(context: Context): Boolean? {
        val dest = File(context.cacheDir, "lspd_modules.db")
        val companions = listOf("-wal", "-shm").map { File(dest.absolutePath + it) }
        companions.forEach { it.delete() }
        // The framework keeps the database in WAL mode (Vector does), so recent changes such as
        // enabling the module may only exist in the -wal file; copy it too. The copies are handed
        // to the app's uid so SQLite can create the -shm index it needs to read the WAL.
        val src = shellQuote(LSPD_DB)
        val dst = shellQuote(dest.absolutePath)
        val uid = context.applicationInfo.uid
        val command = "if [ -f $src ]; then " +
            "cp $src $dst && " +
            "{ [ ! -f $src-wal ] || cp $src-wal $dst-wal; } && " +
            "chown $uid:$uid $dst* && chmod 600 $dst* && echo OK; " +
            "else echo MISSING; fi"
        val result = Shell.cmd(command).exec()
        val marker = result.out.lastOrNull { it == "OK" || it == "MISSING" } ?: return null
        if (marker != "OK") {
            return null
        }
        return try {
            readEnabled(dest)
        } finally {
            dest.delete()
            companions.forEach { it.delete() }
        }
    }

    private fun readEnabled(dbFile: File): Boolean? {
        return try {
            SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            ).use { db ->
                db.rawQuery(
                    "SELECT enabled FROM modules WHERE module_pkg_name = ?",
                    arrayOf(BuildConfig.APPLICATION_ID)
                ).use { cursor ->
                    if (!cursor.moveToFirst()) false else cursor.getInt(0) != 0
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun shellQuote(value: String): String {
        return "'" + value.replace("'", "'\\''") + "'"
    }
}
