package io.github.matu6968.libresposed

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.matu6968.libresposed.utils.MacController
import io.github.matu6968.libresposed.utils.ModulePrefs
import io.github.matu6968.libresposed.utils.ModuleStatus
import io.github.matu6968.libresposed.utils.PrefManager

class QuickTile: TileService() {
    private val prefsListener = { setButtonState() }

    /** Whether the module is live this boot; the tile is unavailable otherwise (as upstream). */
    @Volatile
    private var live = false

    override fun onTileAdded() {
        super.onTileAdded()
        markTilePresent()
    }

    override fun onStartListening() {
        super.onStartListening()
        PrefManager.ensureLoaded(prefsListener)
        // Needs root, so check off the main thread and refresh the tile afterwards.
        Thread {
            live = ModuleStatus.isLive(this)
            setButtonState()
        }.start()
        // Only called while the tile exists, which also covers a re-request for a tile already added.
        markTilePresent()
    }

    /**
     * The SystemUI hook can't write preferences, so the app records that the tile is in place.
     * This stops the module from hooking SystemUI to add/reveal the tile on later boots.
     */
    private fun markTilePresent() {
        PrefManager.whenLoaded {
            val prefs = PrefManager.remotePrefs() ?: return@whenLoaded
            val revealDone = prefs.getBoolean(ModulePrefs.TILE_REVEAL_DONE, false)
            val requested = prefs.getBoolean(ModulePrefs.ADD_TILE_REQUESTED, false)
            if (!revealDone || requested) {
                PrefManager.commit {
                    putBoolean(ModulePrefs.TILE_REVEAL_DONE, true)
                    putBoolean(ModulePrefs.ADD_TILE_REQUESTED, false)
                }
            }
        }
    }

    override fun onDestroy() {
        PrefManager.removeListener(prefsListener)
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (!live) {
            return
        }
        // Same paths as the in-app toggle: turning on applies the configured hook behavior, turning
        // off restores the permanent MAC. Both may cycle Wi-Fi and wait, so run off the main thread.
        val turnOn = !PrefManager.isHookOn()
        qsTile?.let {
            it.state = Tile.STATE_UNAVAILABLE
            it.updateTile()
        }
        Thread {
            if (turnOn) {
                MacController.enableOverride(PrefManager.hookBehavior())
            } else {
                MacController.disableOverride()
            }
            setButtonState()
        }.start()
    }

    private fun setButtonState() {
        // qsTile is null while the tile isn't listening, e.g. when a background restore finishes
        // after the Quick Settings panel was closed.
        val tile = qsTile ?: return
        tile.state = when {
            !live -> Tile.STATE_UNAVAILABLE
            PrefManager.isHookOn() -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.updateTile()
    }
}
