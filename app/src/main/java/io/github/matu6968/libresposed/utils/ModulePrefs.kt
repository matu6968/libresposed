package io.github.matu6968.libresposed.utils

object ModulePrefs {
    const val HOOK_ACTIVE = "hookActive"
    const val TILE_REVEAL_DONE = "tileRevealDone"
    const val ADD_TILE_REQUESTED = "addTileRequested"
    const val HOOK_BEHAVIOR = "hookBehavior"
    const val RESTORE_ON_BOOT = "restoreOnBoot"
    const val LOG_ATTEMPTS = "logAttempts"
    const val SPOOFED_MAC = "spoofedMac"
    /** Boot id during which an explicit "Set MAC" apply is pending; cleared by the app. */
    const val APPLY_PENDING_BOOT_ID = "applyPendingBootId"
    /**
     * Incremented by every commit and written to the settings mirror alongside it, so the
     * system_server hook can tell which of the two copies is newer (see [HookStateMirror]).
     */
    const val MIRROR_SEQ = "mirrorSeq"

    /** Boolean keys the system_server hook reads, mirrored to [ModuleMarker.PREFS_MIRROR_FILE]. */
    val MIRRORED_BOOLEANS = listOf(HOOK_ACTIVE, RESTORE_ON_BOOT, LOG_ATTEMPTS)

    /** String keys the system_server hook reads, mirrored to [ModuleMarker.PREFS_MIRROR_FILE]. */
    val MIRRORED_STRINGS = listOf(SPOOFED_MAC, APPLY_PENDING_BOOT_ID)

    /** Legacy keys from earlier builds, removed on next write. */
    const val LEGACY_APPLY_PENDING = "applyPending"
    const val LEGACY_LAST_IFACE = "lastIface"

    const val BEHAVIOR_NONE = "none"
    const val BEHAVIOR_REAL = "real"
    const val BEHAVIOR_RANDOM = "random"
}
