package io.github.matu6968.libresposed.utils

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import io.github.matu6968.libresposed.QuickTile
import io.github.matu6968.libresposed.R
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

object TileRequester {
    /**
     * Set when a request succeeded. Process-wide rather than returned to the caller, because the
     * screen that asked may be recreated (e.g. rotated) while Android's add-tile dialog is open;
     * the new screen then still shows the confirmation. Cleared by [consumeTileAdded].
     */
    private val tileAdded = MutableStateFlow(false)
    val tileAddedEvents: StateFlow<Boolean> = tileAdded

    fun consumeTileAdded() {
        tileAdded.value = false
    }

    suspend fun request(context: Context) {
        val added = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestWithStatusBar(context)
        } else {
            requestWithHook()
        }
        if (added) {
            tileAdded.value = true
        }
    }

    private suspend fun requestWithHook(): Boolean {
        return withContext(Dispatchers.IO) {
            val committed = PrefManager.commit {
                putBoolean(ModulePrefs.ADD_TILE_REQUESTED, true)
                putBoolean(ModulePrefs.TILE_REVEAL_DONE, false)
            }
            if (committed) {
                Shell.cmd("killall com.android.systemui || true").exec()
            }
            committed
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun requestWithStatusBar(context: Context): Boolean {
        val manager = context.getSystemService(StatusBarManager::class.java) ?: return false
        return suspendCancellableCoroutine { cont ->
            manager.requestAddTileService(
                ComponentName(context, QuickTile::class.java),
                context.getString(R.string.tile_label),
                Icon.createWithResource(context, R.drawable.ic_baseline_router_24),
                context.mainExecutor
            ) { result ->
                Log.i("Libresposed", "Tile add request result: $result (caller active: ${cont.isActive})")
                val added = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                    result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                if (added) {
                    // Even if the caller's coroutine was cancelled by a recreated screen.
                    tileAdded.value = true
                }
                if (cont.isActive) {
                    cont.resume(added)
                }
            }
        }
    }
}
